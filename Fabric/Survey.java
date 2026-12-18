package local.wbmc;

import java.util.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.minecraft.entity.LivingEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.util.math.*;
import net.minecraft.world.Heightmap;

// Separate the scrollable chunk atlas from WB's fixed tiles and kingdom simulation.
// All iteration and block reads are performed on the integrated server thread.
final class Survey {
    static final Map<ServerWorld,Set<ChunkPos>> loaded=new IdentityHashMap<>();
    static void init(){
        ServerChunkEvents.CHUNK_LOAD.register((w,c)->loaded.computeIfAbsent(w,v->new HashSet<>()).add(c.getPos()));
        ServerChunkEvents.CHUNK_UNLOAD.register((w,c)->{var list=loaded.get(w);if(list!=null)list.remove(c.getPos());});
        ServerLifecycleEvents.SERVER_STOPPED.register(s->loaded.clear());
    }
    final Atlas atlas;
    final Link link;
    final Map<ChunkPos,int[]> last=new HashMap<>();
    final ArrayDeque<ChunkPos> todo=new ArrayDeque<>();
    int d=-1,layer,y,epoch;
    Survey(Atlas a){atlas=a;link=a.link;}
    void select(Link.Msg msg){
        epoch=msg.n();int dim=msg.u();layer=msg.u();y=MathHelper.clamp(msg.n(),-64,319);
        d=dim<3&&layer<=2?dim:-1;
        todo.clear();last.clear();
        if(d>=0)System.out.println("[WBMC] survey "+d+" layer="+layer+" Y="+y);
    }
    static boolean onSurface(LivingEntity e,Atlas.Region r){
        int x=e.getBlockX(),z=e.getBlockZ();
        var chunk=r.world.getChunkManager().getWorldChunk(x>>4,z>>4);
        if(chunk==null)return false;
        int top=r.d==1?r.ground(chunk,x,z):chunk.sampleHeightmap(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES,x&15,z&15);
        int feet=e.getBlockY();
        if(r.d==1)return Math.abs(feet-top-1)<=5;
        if(feet>=top-1)return true;
        // Water and tree canopies are not cave ceilings.
        var pos=new BlockPos.Mutable(x,feet,z);
        for(int h=feet+2;h<=top;h++){
            var b=chunk.getBlockState(pos.setY(h));
            if(b.isSolidBlock(r.world,pos)&&!b.isIn(net.minecraft.registry.tag.BlockTags.LEAVES))return false;
        }
        return true;
    }
    int cell(Atlas.Region r,WorldChunk c,int x,int z){
        if(layer==0)return r.sample(x,z);
        if(y<r.world.getBottomY()||y>=r.world.getTopY())return 0;
        if(layer==1)return r.encode(c,x,y,z,false);
        // Choose a covered cavity with headroom near the requested elevation.
        var p=new BlockPos.Mutable(x,y,z);
        int roof=c.sampleHeightmap(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES,x&15,z&15);
        int high=Math.min(y+18,Math.min(r.world.getTopY()-1,roof-1)),low=Math.max(y-16,r.world.getBottomY());
        int air=0,best=999,bestY=0;
        for(int h=high;h>=low;h--){
            var b=c.getBlockState(p.setY(h));
            if(b.isAir()||b.isReplaceable()&&b.getFluidState().isEmpty()){air++;continue;}
            if(air>=2&&Math.abs(y-h)<best){best=Math.abs(y-h);bestY=h;}
            air=0;if(h<y&&y-h>=best)break;
        }
        return best==999?0:r.encode(c,x,bestY,z,false);
    }
    void scan(ServerPlayerEntity player,int tick){
        if(d<0)return;
        var r=atlas.maps[d];if(r==null)return;
        var w=r.world;Set<ChunkPos> keys=loaded.getOrDefault(w,Set.of());
        if(todo.isEmpty()){
            last.keySet().removeIf(pos->{
                if(keys.contains(pos))return false;
                link.send(new Link.Msg(33,15).n(epoch).n(pos.x).n(pos.z));return true;
            });
            var list=new ArrayList<>(keys);
            int cx=player.getWorld()==w?player.getBlockX():r.west+r.width/2;
            int cz=player.getWorld()==w?player.getBlockZ():r.north+r.height/2;
            list.sort(Comparator.comparingDouble(k->Math.hypot(k.getCenterX()-cx,k.getCenterZ()-cz)));
            todo.addAll(list);
        }
        long end=System.nanoTime()+3200000L;
        for(int k=0;k<24&&!todo.isEmpty();k++){
            ChunkPos pos=todo.remove();WorldChunk chunk=w.getChunkManager().getWorldChunk(pos.x,pos.z);
            if(chunk==null)continue;
            int[] cells=new int[256];
            for(int i=0;i<256;i++)cells[i]=cell(r,chunk,pos.getStartX()+(i&15),pos.getStartZ()+(i>>4));
            if(!Arrays.equals(last.put(pos,cells),cells)){
                var packet=new Link.Msg(31,1040).n(epoch).n(pos.x).n(pos.z);
                for(int c:cells)packet.n(c);link.send(packet);
            }
            if(System.nanoTime()>end)break;
        }
        if(tick%5!=0)return;
        var m=new Link.Msg(32,65536).n(epoch).n(keys.size()).n(r.west+r.width/2).n(r.north+r.height/2);
        for(var ent:w.iterateEntities()){
            if(!(ent instanceof LivingEntity e)||!e.isAlive()||e.isSpectator())continue;
            int x=e.getBlockX(),z=e.getBlockZ(),h=e.getBlockY();
            if(layer==0?!onSurface(e,r):layer==1?Math.abs(h-y)>2:Math.abs(h-y)>18||onSurface(e,r))continue;
            if(layer==2){
                int[] arr=last.get(e.getChunkPos());
                if(arr==null)continue;
                int a=arr[(x&15)+16*(z&15)];if(a==0||Math.abs(h-((a>>20)-128)-1)>3)continue;
            }
            int flag=e==player?1:e instanceof WbUnit?2:e instanceof net.minecraft.entity.mob.HostileEntity?3:4;
            m.u(flag).n(x).n(z).n(h);if(m.left()<13)break;
        }
        link.send(m);
    }
}
