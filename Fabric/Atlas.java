package local.wbmc;

import java.nio.file.*;
import java.util.*;
import java.io.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.*;
import net.minecraft.world.*;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.block.*;
import net.minecraft.registry.tag.*;
import net.minecraft.registry.Registries;

final class Atlas {
    static final String[] NAMES={"主世界","下界","末地"};
    static int dimension(World w){
        var key=w.getRegistryKey();
        return key==World.OVERWORLD?0:key==World.NETHER?1:key==World.END?2:-1;
    }
    static final class Region {
        final ServerWorld world;
        final int d,x0,y0,width,height,west,north,reference;
        final int[] prev;
        final int[] order;
        int cursor;
        Region(ServerWorld world,int x0,int y0,int width,int height,int x,int z,int ref){
            this.world=world;this.d=dimension(world);this.x0=x0;this.y0=y0;
            this.width=width;this.height=height;
            west=x-width/2;north=z-height/2;reference=ref;prev=new int[width*height];
            // Nearest chunks first. Iteration never asks the server for a chunk ticket.
            List<Integer> areas=new ArrayList<>();
            for(int b=0;b<height;b+=16)for(int a=0;a<width;a+=16)areas.add(a+b*width);
            areas.sort(Comparator.comparingDouble(k->Math.hypot(k%width+8-width*.5,k/width+8-height*.5)));
            order=new int[prev.length];int j=0;
            for(int k:areas)for(int b=k/width;b<Math.min(height,k/width+16);b++)
            for(int a=k%width;a<Math.min(width,k%width+16);a++)order[j++]=b*width+a;
        }
        boolean current;
        void announce(Link link){link.send(new Link.Msg(6,40).u(d).n(x0).n(y0).n(width).n(height).n(west).n(north).n(reference));}
        int index(int x,int z){int dx=x-west,dz=z-north;return dx<0||dz<0||dx>=width||dz>=height?-1:dx+dz*width;}
        boolean known(int x,int z){int k=index(x,z);return k>=0&&prev[k]!=0;}
        boolean loaded(int x,int z){return world.getChunkManager().getWorldChunk(x>>4,z>>4)!=null;}
        int floor(int x,int z){
            var c=world.getChunkManager().getWorldChunk(x>>4,z>>4);
            return c==null?world.getBottomY()-1:ground(c,x,z);
        }
        int ground(WorldChunk c,int x,int z){
            if(d!=1)return c.sampleHeightmap(Heightmap.Type.WORLD_SURFACE,x&15,z&15);
            // Find a floor with two blocks of headroom closest to the arrival stratum, not the Nether roof.
            int best=-1,score=200;
            // Keep the painted floor selected in stacked Nether caverns.
            int k=index(x,z),old=k<0?0:prev[k];
            boolean marked=Terrain.mode(old)!=0;
            int target=marked?MathHelper.clamp((old>>>20)-128,1,124):reference;
            var pos=new BlockPos.Mutable(x,0,z);
            int air=0;
            for(int y=126;y>=1;y--){
                var state=c.getBlockState(pos.setY(y));
                if(state.isAir()||state.isReplaceable()&&state.getFluidState().isEmpty()){air++;continue;}
                if(air>=2 && !state.isOf(Blocks.BEDROCK)){
                    int cost=Math.abs(y-target)+(!marked&&y>target+3?8:0);
                    if(cost<score){best=y;score=cost;}
                    if(y<target-6&&target-y>score)break;
                }
                air=0;
            }
            return best<0?MathHelper.clamp(reference,5,120):best;
        }
        int topForMob(int x,int z){
            var c=world.getChunkManager().getWorldChunk(x>>4,z>>4);
            if(c==null)return world.getBottomY()-1;
            return d==1?ground(c,x,z):c.sampleHeightmap(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES,x&15,z&15);
        }
        int sample(int x,int z){
            var chunk=world.getChunkManager().getWorldChunk(x>>4,z>>4);
            if(chunk==null)return 0;
            int y=ground(chunk,x,z),bottom=world.getBottomY();
            return Terrain.keep(this,x,z,encode(chunk,x,y,z,true));
        }
        int encode(WorldChunk chunk,int x,int y,int z,boolean surface){
            int bottom=world.getBottomY();
            var pos=new BlockPos.Mutable(x,y,z);
            BlockState b=chunk.getBlockState(pos);
            for(int j=0;surface && j<5 && y>bottom && b.getFluidState().isEmpty() &&
                (b.isOf(Blocks.SHORT_GRASS)||b.isOf(Blocks.TALL_GRASS)||b.isIn(BlockTags.FLOWERS)||b.isOf(Blocks.FIRE));j++)
                b=chunk.getBlockState(pos.setY(--y));
            int kind;
            if(y<bottom||b.isAir())kind=1;
            else if(b.getFluidState().isIn(FluidTags.WATER))kind=2;
            else if(b.getFluidState().isIn(FluidTags.LAVA))kind=3;
            else if(b.isOf(Blocks.SAND)||b.isOf(Blocks.RED_SAND)||b.isOf(Blocks.END_STONE))kind=4;
            else if(b.isIn(BlockTags.LEAVES))kind=5;
            else if(b.isIn(BlockTags.LOGS)||b.isIn(BlockTags.PLANKS))kind=6;
            else if(b.isOf(Blocks.SNOW_BLOCK)||b.isOf(Blocks.SNOW)||b.isIn(BlockTags.ICE))kind=7;
            else if(b.isOf(Blocks.GRASS_BLOCK)||b.isOf(Blocks.MOSS_BLOCK))kind=8;
            else if(b.isOf(Blocks.DIRT)||b.isOf(Blocks.COARSE_DIRT)||b.isOf(Blocks.ROOTED_DIRT))kind=9;
            else if(b.isOf(Blocks.NETHERRACK)||b.isOf(Blocks.CRIMSON_NYLIUM)||b.isOf(Blocks.WARPED_NYLIUM))kind=10;
            else if(b.isOf(Corrosion.ACID))kind=11;
            else kind=12;
            int color=switch(kind){
                case 1->0x151128;case 2->0x3e80df;case 3->0xff650d;
                case 5->0x346331;case 8->0x7eb452;case 11->0xb3ed26;
                default->b.getMapColor(world,pos).color;
            };
            if(color==0)color=0xa4b4bb;
            // RGB565, material and signed elevation. Store one chart cell per actual block column.
            return ((y+128)<<20)|(kind<<16)|((color>>8)&0xf800)|((color>>5)&0x7e0)|((color>>3)&31);
        }
        void visit(Link.Msg msg,int k){
            int value=sample(west+k%width,north+k/width);
            if(value!=0&&value!=prev[k]){prev[k]=value;msg.n(k).n(value);}
        }
        void scan(Link link,int count,long deadline){
            var msg=new Link.Msg(2,2+count*8).u(d);
            for(int j=0;j<count;j++){
                if((j&63)==0 && System.nanoTime()>deadline)break;
                visit(msg,order[cursor]);if(++cursor==order.length)cursor=0;
            }
            if(msg.b.position()>2)link.send(msg);
        }
        void update(Link link,int x,int z,int radius){
            if(!current)return;
            int size=2*radius+1;
            var msg=new Link.Msg(2,2+size*size*8).u(d);
            for(int a=x-radius;a<=x+radius;a++)for(int b=z-radius;b<=z+radius;b++){
                int k=index(a,b);if(k>=0)visit(msg,k);
            }
            if(msg.b.position()>2)link.send(msg);
        }
    }
    final Region[] maps=new Region[3];
    final Link link;
    final Path anchors;
    final Properties settings=new Properties();
    final MinecraftServer server;
    final Path directory;
    final String uid;
    int dim=-1,serial,focusX,focusZ,sectorX,sectorZ,playerD=-1;
    boolean manual,waiting,ready;
    int tx,tz;
    boolean home;
    ChunkPos held;
    static final ChunkTicketType<ChunkPos> VIEW=ChunkTicketType.create("wbmc_sector",Comparator.comparingLong(ChunkPos::toLong));
    Atlas(MinecraftServer server,Link link){
        this.link=link;this.server=server;
        anchors=server.getSavePath(WorldSavePath.ROOT).resolve("wbmc-frontier.properties");
        if(Files.isRegularFile(anchors))try(var f=Files.newInputStream(anchors)){settings.load(f);}catch(IOException ex){throw new UncheckedIOException(ex);}
        uid=settings.computeIfAbsent("atlas",k->UUID.randomUUID().toString()).toString();
        directory=anchors.resolveSibling("wbmc-sectors").resolve(link.width+"x"+link.height);
        try{Files.createDirectories(directory);}catch(IOException e){throw new UncheckedIOException(e);}
        for(var w:server.getWorlds()){
            int n=dimension(w);if(n<0)continue;
            String saved=settings.getProperty("last."+n);
            if(saved==null)continue;
            String[] v=saved.split(",");
            maps[n]=new Region(w,0,0,link.width,link.height,Integer.parseInt(v[0]),Integer.parseInt(v[1]),Integer.parseInt(v[2]));
        }
    }
    Path cache(Region r){return directory.resolve(r.d+"_"+r.west+"_"+r.north+".bin");}
    void release(){
        if(held!=null&&dim>=0)maps[dim].world.getChunkManager().removeTicket(VIEW,held,6,held);
        held=null;
    }
    void observe(int x,int z){
        if(dim<0||waiting)return;
        var r=maps[dim];if(r.index(x,z)<0)return;
        focusX=x;focusZ=z;var next=new ChunkPos(x>>4,z>>4);
        if(held!=null&&Math.abs(next.x-held.x)<2&&Math.abs(next.z-held.z)<2)return;
        release();held=next;
        r.world.getChunkManager().addTicket(VIEW,held,6,held);
    }
    void request(int dx,int dz){
        if(waiting||Math.abs((long)dx)+Math.abs((long)dz)>1)return;
        if(dx==0&&dz==0)home=true;else{tx=dx;tz=dz;}
    }
    void ack(int n){
        if(!waiting||serial!=n)return;
        var r=maps[dim];waiting=false;ready=true;r.current=true;r.announce(link);
        link.send(new Link.Msg(7,4).u(dim));restore(r);
        observe(focusX,focusZ);
        System.out.println("[WBMC] playing sector "+dim+" "+sectorX+" "+sectorZ+" focus="+focusX+","+focusZ);
    }
    void flush(){
        for(Region r:maps)if(r!=null&&r.current)try{
            Path dst=cache(r);
            Path tmp=Files.createTempFile(dst.getParent(),"wbmc",".tmp");
            try{
                try(var out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp)))){
                    out.writeInt(0x57424d31);out.writeInt(r.width);out.writeInt(r.height);
                    out.writeInt(r.west);out.writeInt(r.north);out.writeInt(r.reference);
                    for(int value:r.prev)out.writeInt(value);
                }
                Files.move(tmp,dst,StandardCopyOption.REPLACE_EXISTING);
            }finally{Files.deleteIfExists(tmp);}
        }catch(Exception e){System.err.println("[WBMC] cannot save surface: "+e);}
    }
    void restore(Region r){
        if(!Files.isRegularFile(cache(r)))return;
        try(var in=new DataInputStream(new BufferedInputStream(Files.newInputStream(cache(r))))){
            if(in.readInt()!=0x57424d31||in.readInt()!=r.width||in.readInt()!=r.height||
               in.readInt()!=r.west||in.readInt()!=r.north)return;
            int ground=in.readInt();if(r.d==1&&ground!=r.reference)return;
            if(Files.size(cache(r))!=24L+r.prev.length*4)return;
            int count=0;
            for(int i=0;i<r.prev.length;){
                var msg=new Link.Msg(2,262146).u(r.d);
                int end=Math.min(r.prev.length,i+32768);
                for(;i<end;i++){
                    int v=in.readInt();
                    if(v==0||v<0||((v>>16)&15)<1||((v>>16)&15)>13)continue;
                    r.prev[i]=v;msg.n(i).n(v);count++;
                }
                if(msg.b.position()>2)link.send(msg);
            }
            System.out.println("[WBMC] cached surface "+r.d+" cells="+count);
        }catch(IOException ex){System.err.println("[WBMC] surface ignored "+ex);}
    }
    void open(ServerWorld world,int sx,int sz,int ox,int oz,int x,int z,int y,boolean browsing){
        flush();release();
        if(dim>=0)maps[dim].current=false;
        int width=link.width,height=link.height;
        int cx=ox+sx*width,cz=oz+sz*height;
        dim=dimension(world);manual=browsing;sectorX=sx;sectorZ=sz;
        var r=new Region(world,0,0,width,height,cx,cz,y);maps[dim]=r;
        focusX=MathHelper.clamp(x,r.west,r.west+width-1);focusZ=MathHelper.clamp(z,r.north,r.north+height-1);
        settings.setProperty("last."+dim,cx+","+cz+","+y);
        try(var stream=Files.newOutputStream(anchors)){settings.store(stream,"WorldBox playable regions");}catch(IOException e){throw new UncheckedIOException(e);}
        ready=false;waiting=true;serial++;
        link.send(new Link.Msg(40,128).n(serial).str(uid).u(dim).n(sx).n(sz).n(focusX-r.west).n(focusZ-r.north).u(browsing?1:0));
        System.out.println("[WBMC] open "+dim+" "+sx+","+sz+" center="+cx+","+cz);
    }
    Region tick(ServerPlayerEntity p,boolean recenter,int ticks){
        int d=dimension(p.getWorld());if(d<0||waiting)return null;
        var w=p.getServerWorld();
        int px=p.getBlockX(),pz=p.getBlockZ();
        int ox=Integer.parseInt(settings.computeIfAbsent("x"+d,k->""+px).toString());
        int oz=Integer.parseInt(settings.computeIfAbsent("z"+d,k->""+pz).toString());
        int sx=Math.floorDiv(px-ox+link.width/2,link.width),sz=Math.floorDiv(pz-oz+link.height/2,link.height);
        boolean back=home||recenter||playerD!=d;home=false;playerD=d;
        if(back||!manual&&(sx!=sectorX||sz!=sectorZ)){
            tx=tz=0;
            if(!recenter&&dim==d&&sx==sectorX&&sz==sectorZ){manual=false;observe(px,pz);link.send(new Link.Msg(44,4));}
            else{open(w,sx,sz,ox,oz,px,pz,p.getBlockY()-1,false);return null;}
        }
        var r=maps[dim];
        if(tx!=0||tz!=0){
            int dx=tx,dz=tz;tx=tz=0;
            int x=dx==0?focusX:dx>0?r.west+r.width+24:r.west-25;
            int z=dz==0?focusZ:dz>0?r.north+r.height+24:r.north-25;
            if(Math.abs((long)x)<29999900&&Math.abs((long)z)<29999900&&w.getWorldBorder().contains(new BlockPos(x,64,z))){
                open(w,sectorX+dx,sectorZ+dz,ox,oz,x,z,r.reference,true);return null;
            }
            link.send(new Link.Msg(9,128).str("已到达 MC 世界边界"));
        }
        if(!ready)return null;
        if(ticks%2400==0)flush();
        r.scan(link,d==1?950:3200,System.nanoTime()+2400000L);
        if(ticks%4==0)r.update(link,px,pz,6);
        if(ticks%2==0){
            int nx=focusX-48+((ticks/2)%6)*16,nz=focusZ-48+((ticks/12)%6)*16;
            r.update(link,nx+8,nz+8,8);
        }
        return r;
    }
}
