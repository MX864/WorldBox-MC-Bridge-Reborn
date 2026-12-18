package local.wbmc;

import java.util.*;
import java.io.*;
import java.nio.file.*;
import net.minecraft.block.*;
import net.minecraft.util.math.*;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.util.WorldSavePath;

// A finite wave, not a placeable spreading block. Persist the whitelist before the first edit.
// Quota shared by all casts and all dimensions in this save, even after reopening.
final class Goo {
    record Column(int x,int y,int z){}
    final Set<String> claimed=new HashSet<>();
    final ArrayDeque<Column> front=new ArrayDeque<>();
    Atlas.Region region;
    int consumed;
    String key(int d,int a,int b){return d+":"+a+":"+b;}
    boolean start(Atlas.Region r,int x,int z){
        if(!front.isEmpty())return false;
        var path=r.world.getServer().getSavePath(WorldSavePath.ROOT).resolve("wbmc-goo-chunks.txt");
        try{
            {
                claimed.clear();
                if(Files.exists(path))claimed.addAll(Files.readAllLines(path));
            }
            if(claimed.size()>12)return false;
            var cells=new ArrayList<ChunkPos>();
            for(int a=-3;a<=3;a++)for(int b=-3;b<=3;b++){
                ChunkPos cp=new ChunkPos((x>>4)+a,(z>>4)+b);
                if(r.loaded(cp.getStartX(),cp.getStartZ()))cells.add(cp);
            }
            cells.sort(Comparator.comparingDouble(p->Math.hypot(p.getCenterX()-x,p.getCenterZ()-z)));
            if(!claimed.contains(key(r.d,x>>4,z>>4))&&claimed.size()>=12)return false;
            for(var cp:cells){
                if(claimed.size()>=12)break;
                String id=key(r.d,cp.x,cp.z);
                if(claimed.contains(id))continue;
                Files.writeString(path,id+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
                claimed.add(id);
            }
            var cols=new ArrayList<Column>();
            for(var cp:cells){
                if(!claimed.contains(key(r.d,cp.x,cp.z)))continue;
                for(int i=0;i<256;i++){
                    int a=cp.getStartX()+(i&15),b=cp.getStartZ()+(i>>4);
                    if(Math.hypot(a-x,b-z)<36)cols.add(new Column(a,r.floor(a,b),b));
                }
            }
            cols.sort(Comparator.comparingDouble(p->Math.hypot(p.x-x,p.z-z)));
            front.addAll(cols);region=r;consumed=0;
            System.out.println("[WBMC] grey_goo claimed="+claimed.size()+" columns="+front.size());
            return !front.isEmpty();
        }catch(IOException ex){System.err.println("[WBMC] Cannot reserve goo area "+ex);return false;}
    }
    void tick(){
        if(front.isEmpty())return;
        var w=region.world;
        for(int i=0;i<22&&!front.isEmpty();i++){
            var c=front.remove();
            if(!region.loaded(c.x,c.z)||!claimed.contains(key(region.d,c.x>>4,c.z>>4)))continue;
            var start=new BlockPos(c.x,c.y,c.z);
            if(i%3==0)Powers.particles(w,ParticleTypes.ASH,c.x,c.y+.6,c.z,18,1.2);
            for(int h=0;h<8;h++){
                var p=start.down(h);if(!Powers.removable(w,p,false))continue;
                if(w.getBlockState(p).hasBlockEntity())break;
                if(h==0||h==7)w.spawnParticles(new net.minecraft.particle.DustParticleEffect(new org.joml.Vector3f(.47f,.51f,.54f),1.8f),c.x+.5,c.y-h+.6,c.z+.5,2,.35,.3,.35,.03);
                w.setBlockState(p,Blocks.AIR.getDefaultState(),Block.NOTIFY_ALL);
                consumed++;
            }
        }
        if(front.isEmpty())System.out.println("[WBMC] grey_goo finished blocks="+consumed+" chunks="+claimed.size());
    }
}
