using System;
using System.Collections.Concurrent;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Threading;

namespace WbMcBridge {
    // Never access a Unity object off the game thread.
    sealed class LocalLink : IDisposable {
        readonly TcpClient socket=new TcpClient(AddressFamily.InterNetwork);
        public readonly ConcurrentQueue<byte[]> Incoming=new ConcurrentQueue<byte[]>();
        readonly BlockingCollection<byte[]> outgoing=new BlockingCollection<byte[]>(256);
        public volatile bool Closed;
        public volatile string Failure;
        public LocalLink(int width,int height){
            new Thread(()=>Run(width,height)){IsBackground=true,Name="WBMC receive"}.Start();
        }
        public static void Put(BinaryWriter b,string text){
            byte[] raw=Encoding.UTF8.GetBytes(text??"");b.Write(raw.Length);b.Write(raw);
        }
        public static string Read(BinaryReader reader){
            int len=reader.ReadInt32();
            if(len<0||len>8192)throw new InvalidDataException("string length");
            return Encoding.UTF8.GetString(reader.ReadBytes(len));
        }
        public void Send(byte op,Action<BinaryWriter> encode){
            if(Closed)return;
            using(var ms=new MemoryStream())using(var b=new BinaryWriter(ms)){
                b.Write(op);encode(b);
                if(!outgoing.TryAdd(ms.ToArray()))Dispose();
            }
        }
        void Run(int w,int h){
            try{
                var file=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"WbMcAtlas","current.txt");
                string[] lines=File.ReadAllLines(file);
                int port=int.Parse(lines[0]);string key=lines[1];
                if(key.Length!=48||port<1024||port>65535)throw new InvalidDataException();
                socket.Connect(IPAddress.Loopback,port);socket.NoDelay=true;
                var stream=socket.GetStream();
                Send(1,b=>{Put(b,key);b.Write(w);b.Write(h);});
                new Thread(()=>WriteLoop(stream)){IsBackground=true,Name="WBMC transmit"}.Start();
                using(var reader=new BinaryReader(stream)){
                    while(!Closed){
                        int len=reader.ReadInt32();
                        if(len<=0||len>524288||Incoming.Count>=1024)throw new InvalidDataException("record length");
                        byte[] bytes=reader.ReadBytes(len);if(bytes.Length!=len)throw new EndOfStreamException();
                        Incoming.Enqueue(bytes);
                    }
                }
            }catch(Exception ex){if(!Closed)Failure=ex.GetType().Name;}
            finally{Dispose();}
        }
        void WriteLoop(Stream stream){
            try{
                using(var writer=new BinaryWriter(stream)){
                    while(!Closed){
                        byte[] packet;if(!outgoing.TryTake(out packet,300))continue;
                        writer.Write(packet.Length);writer.Write(packet);writer.Flush();
                    }
                }
            }catch(Exception){Dispose();}
        }
        public void Dispose(){Closed=true;try{socket.Close();}catch(Exception){}}
    }
}
