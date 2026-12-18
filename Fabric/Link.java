package local.wbmc;

import java.nio.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.io.*;
import java.net.*;
import java.security.SecureRandom;

// Only bounded, length-prefixed records. Neither side accepts commands, paths or arbitrary NBT.
final class Link implements AutoCloseable {
    static final int MAX=524288;
    static final Path INFO=Path.of(System.getenv().getOrDefault("LOCALAPPDATA",System.getProperty("user.home")),"WbMcAtlas","current.txt");
    static final class Msg {
        final ByteBuffer b;
        Msg(int type,int cap){b=ByteBuffer.allocate(cap).order(ByteOrder.LITTLE_ENDIAN);u(type);}
        Msg(byte[] data){b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);}
        Msg u(int i){b.put((byte)i);return this;}
        Msg n(int i){b.putInt(i);return this;}
        Msg l(long i){b.putLong(i);return this;}
        Msg f(float v){b.putFloat(v);return this;}
        Msg str(String s){byte[] a=s.getBytes(StandardCharsets.UTF_8);n(a.length);b.put(a);return this;}
        Msg raw(byte[] a){b.put(a);return this;}
        int u(){return b.get()&255;}
        int n(){return b.getInt();}
        long l(){return b.getLong();}
        float f(){float v=b.getFloat();if(!Float.isFinite(v))throw new IllegalArgumentException();return v;}
        byte[] read(int len){if(len<0||len>8192)throw new IllegalArgumentException();byte[] a=new byte[len];b.get(a);return a;}
        String str(){return new String(read(n()),StandardCharsets.UTF_8);}
        int left(){return b.remaining();}
    }
    volatile boolean closed,connected;
    volatile int generation,width,height;
    private volatile ServerSocket listener;
    private volatile Socket peer;
    private final BlockingQueue<Msg> out=new ArrayBlockingQueue<>(512);
    final BlockingQueue<Msg> in=new ArrayBlockingQueue<>(256);
    final String token;
    Link(){
        byte[] k=new byte[24];new SecureRandom().nextBytes(k);
        token=HexFormat.of().formatHex(k);
        Thread.ofPlatform().name("WBMC localhost").daemon().start(this::listen);
    }
    static Msg receive(DataInputStream d)throws IOException {
        int len=Integer.reverseBytes(d.readInt());
        if(len<1||len>MAX)throw new IOException("bad record size");
        byte[] a=new byte[len];d.readFully(a);return new Msg(a);
    }
    void send(Msg m){if(connected && !out.offer(m))drop();}
    void drop(){try{var p=peer;if(p!=null)p.close();}catch(IOException ignored){}}
    private void writeLoop(Socket s){
        try{
            DataOutputStream output=new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));
            while(!s.isClosed()&&!closed){
                Msg m=out.take();
                output.writeInt(Integer.reverseBytes(m.b.position()));
                output.write(m.b.array(),0,m.b.position());output.flush();
            }
        }catch(Exception ignored){} finally{try{s.close();}catch(IOException ignored){}}
    }
    private void listen(){
        try(ServerSocket ss=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){
            listener=ss;
            Files.createDirectories(INFO.getParent());
            if(closed)return;
            Files.writeString(INFO,ss.getLocalPort()+"\n"+token+"\n");
            while(!closed){
                Thread writer=null;
                try(Socket s=ss.accept()){
                    peer=s;s.setTcpNoDelay(true);s.setSoTimeout(4000);
                    var d=new DataInputStream(new BufferedInputStream(s.getInputStream()));
                    Msg h=receive(d);
                    if(h.u()!=1||!token.equals(h.str()))continue;
                    int x=h.n(),y=h.n();
                    if(x<32||y<32||x>2048||y>2048)continue;
                    width=x;height=y;in.clear();out.clear();
                    s.setSoTimeout(0);generation++;connected=true;
                    writer=Thread.ofPlatform().name("WBMC send").daemon().start(()->writeLoop(s));
                    while(!closed){Msg v=receive(d);if(!in.offer(v))break;}
                }catch(Exception ex){if(!closed&&!(ex instanceof EOFException))System.err.println("[WBMC] "+ex);}
                finally{
                    connected=false;peer=null;
                    if(writer!=null){writer.interrupt();writer.join(500);}
                }
            }
        }catch(Exception e){if(!closed)System.err.println("[WBMC] link failed "+e);}
        finally{
            closed=true;
            try{if(Files.readString(INFO).contains(token))Files.deleteIfExists(INFO);}catch(IOException ignored){}
        }
    }
    public void close(){
        closed=true;drop();try{if(listener!=null)listener.close();}catch(IOException ignored){}
    }
}
