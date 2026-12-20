package local.wbmc;

import net.minecraft.block.*;
import net.minecraft.registry.tag.*;
import net.minecraft.util.math.*;
import net.minecraft.server.world.ServerWorld;
import java.util.*;

// One brush pixel is one MC column. Never trust a client-provided height or block ID.
final class Terrain {
    static final Block[] MATERIAL={Blocks.AIR,Blocks.WATER,Blocks.WATER,Blocks.WATER,Blocks.SAND,
        Blocks.DIRT,Blocks.GRASS_BLOCK,Blocks.MOSS_BLOCK,Blocks.STONE,Blocks.SNOW_BLOCK,
        Blocks.STONE_BRICKS,Blocks.RED_NETHER_BRICKS,Blocks.CHISELED_SANDSTONE,Blocks.OAK_PLANKS,
        Blocks.MOSSY_STONE_BRICKS,Blocks.IRON_BLOCK,Blocks.GLOWSTONE};
    static final int[] LIFT={0,-1,-1,-1,0,0,2,5,11,17,4,4,4,4,4,4,4};
    static final int[] DEPTH={0,10,5,2};
    static final int MAX=32768;
    record Pixel(int tool,int stroke){}
    record Change(BlockState before,BlockState after){}
    static final class Backup {
        final int surface;
        final Map<Integer,Change> blocks=new TreeMap<>();
        Backup(int v){surface=v;}
    }
    final LinkedHashMap<Integer,Pixel> queue=new LinkedHashMap<>();
    final Map<Integer,Backup> history=new HashMap<>();
    int skipped,done,notifyAt,recorded,stroke,key,prior;
    boolean undoing,overflow;
    void clear(){queue.clear();history.clear();recorded=skipped=done=notifyAt=0;overflow=undoing=false;}
    void undo(Atlas atlas,Link.Msg m){
        if(m.left()!=5||m.n()!=atlas.serial||m.u()!=atlas.dim)return;
        if(!queue.isEmpty()||overflow||history.isEmpty()){
            atlas.link.send(new Link.Msg(9,180).str(!queue.isEmpty()?"正在施工，请稍后撤销":overflow?"上一笔超过撤销容量":"没有可以撤销的地形"));
            return;
        }
        undoing=true;done=skipped=0;
        for(int k:history.keySet())queue.put(k,new Pixel(0,stroke));
    }
    boolean revert(Atlas.Region r,int k,int x,int z){
        var backup=history.get(k);
        if(backup==null)return false;
        var p=new BlockPos.Mutable(x,0,z);
        for(var pair:backup.blocks.entrySet()){
            int h=pair.getKey();
            var b=r.world.getBlockState(p.setY(h));
            if(!b.equals(pair.getValue().after)||protectedBlock(r.world,p,b))return false;
            if(!pair.getValue().before.isAir())for(var player:r.world.getPlayers())
                if(!player.isSpectator()&&player.getBoundingBox().intersects(x,h,z,x+1,h+1,z+1))return false;
        }
        for(var pair:backup.blocks.entrySet())
            r.world.setBlockState(p.setY(pair.getKey()),pair.getValue().before,Block.NOTIFY_ALL);
        r.prev[k]=backup.surface;
        return true;
    }
    void receive(Atlas atlas,Link.Msg m){
        if(undoing||m.left()<9||m.n()!=atlas.serial||m.u()!=atlas.dim)return;
        int seq=m.n();
        if(m.left()>8*MAX||m.left()%8!=0)return;
        var r=atlas.maps[atlas.dim];
        while(m.left()>0){
            int k=m.n(),op=m.n();
            if(k<0||k>=r.prev.length||r.prev[k]==0||op<1||op==20||op>26&&(op<32||op-32>=r.prev.length))continue;
            if(queue.size()>=MAX){skipped++;continue;}
            if(op<=16&&op==mode(r.prev[k])&&!queue.containsKey(k))continue;
            queue.remove(k);queue.put(k,new Pixel(op,seq));
        }
    }
    // In a type 13 cell the usual RGB565 field holds the local datum and brush ID.
    // The metadata is valid only while the actual block and elevation still match.
    static int mode(int v){return ((v>>>16)&15)==13&&(v&31)<=16?v&31:0;}
    static int stamp(int base,int y,int op){return ((y+128)<<20)|(13<<16)|((base+128)<<5)|op;}
    static int keep(Atlas.Region r,int x,int z,int actual){
        int k=r.index(x,z);
        if(k<0)return actual;
        int old=r.prev[k],op=mode(old);
        if(op==0||(old>>>20)!=(actual>>>20))return actual;
        int y=(actual>>>20)-128;
        var b=r.world.getBlockState(new BlockPos(x,y,z));
        if(!b.isOf(MATERIAL[op])&&!(op==5&&b.isOf(Blocks.GRASS_BLOCK)))return actual;
        return old;
    }
    void tick(Atlas.Region r,Link link,int now){
        if(queue.isEmpty()&&skipped==0&&done==0)return;
        long stop=System.nanoTime()+3000000L;
        var packet=new Link.Msg(2,2+8*256).u(r.d);
        int count=0;
        while(!queue.isEmpty()&&count++<256){
            var e=queue.pollFirstEntry();
            int k=e.getKey(),x=r.west+k%r.width,z=r.north+k/r.width;
            var pixel=e.getValue();
            if(pixel.stroke!=stroke){
                recorded=0;overflow=false;history.clear();stroke=pixel.stroke;
            }
            key=k;prior=r.prev[k];
            if(!r.loaded(x,z)||!r.world.getWorldBorder().contains(new BlockPos(x,64,z))||
              !(undoing?revert(r,k,x,z):edit(r,k,x,z,pixel.tool)))skipped++;
            else{
                done++;
                int v=r.sample(x,z);
                if(v!=0){r.prev[k]=v;packet.n(k).n(v);}
            }
            if(System.nanoTime()>=stop)break;
        }
        if(packet.b.position()>2)link.send(packet);
        if(now>=notifyAt||undoing&&queue.isEmpty()){
            link.send(new Link.Msg(9,240).str((undoing?"撤销 ":"地形 ")+done+" 列，待处理 "+queue.size()+(skipped>0?"，跳过 "+skipped+"（保护或无效）":"")));
            done=skipped=0;notifyAt=now+15;
        }
        if(undoing&&queue.isEmpty()){history.clear();recorded=0;undoing=false;}
    }
    static boolean protectedBlock(ServerWorld w,BlockPos p,BlockState b){
        return b.hasBlockEntity()||b.getHardness(w,p)<0||b.isIn(BlockTags.PORTALS)
            ||b.isOf(Blocks.NETHER_PORTAL)||b.isOf(Blocks.END_PORTAL_FRAME);
    }
    static boolean liquid(BlockState b){return b.isOf(Blocks.WATER)||b.isOf(Blocks.LAVA);}
    boolean replace(ServerWorld w,BlockPos p,Block b){
        BlockState before=w.getBlockState(p),after=b.getDefaultState();
        if(before.equals(after))return true;
        if(protectedBlock(w,p,before)||!w.setBlockState(p,after,Block.NOTIFY_ALL))return false;
        if(!overflow){
            var backup=history.computeIfAbsent(key,k->new Backup(prior));
            var old=backup.blocks.get(p.getY());
            if(old==null)recorded++;
            backup.blocks.put(p.getY(),new Change(old==null?before:old.before,after));
            if(recorded>131072){overflow=true;history.clear();}
        }
        return true;
    }
    boolean edit(Atlas.Region r,int k,int x,int z,int op){
        var w=r.world;
        int v=r.sample(x,z),y=(v>>>20)-128;
        if(v==0||y<w.getBottomY()||((v>>>16)&15)==1)return false;
        var p=new BlockPos.Mutable(x,y,z);
        var old=w.getBlockState(p);
        if(protectedBlock(w,p,old))return false;
        int last=mode(v),base=last!=0?((v>>>5)&2047)-128:y;
        if(Math.abs(base-y)>24)base=y;
        if(last==0&&old.isOf(Blocks.WATER)&&op<=9)base=y+1;
        Block selected=null;
        if(op>=32){
            int source=op-32,sx=r.west+source%r.width,sz=r.north+source/r.width;
            if(!r.loaded(sx,sz))return false;
            int sample=r.sample(sx,sz);
            op=mode(sample);
            if(op==0){
                var b=w.getBlockState(new BlockPos(sx,(sample>>>20)-128,sz));
                if(b.isOf(Blocks.WATER))op=3;
                else if(b.isOf(Blocks.SAND))op=4;
                else if(b.isIn(BlockTags.DIRT)||b.isIn(BlockTags.BASE_STONE_OVERWORLD)||b.isIn(BlockTags.BASE_STONE_NETHER)
                    ||b.isOf(Blocks.END_STONE)||b.isOf(Blocks.SNOW_BLOCK)||b.isOf(Blocks.GRAVEL)||b.isOf(Blocks.CLAY))
                    selected=b.getBlock();
                else return false;
            }
        }
        if(op>=1&&op<=16){
            if(r.d==1&&op<=3)return false;
            int dest=base+LIFT[op],bottom=op<=3?dest-DEPTH[op]:Math.min(y,dest);
            // Restore a solid shore when covering a previously excavated pool.
            if(last>=1&&last<=3)bottom=Math.min(bottom,y-DEPTH[last]);
            if(op==4)bottom=Math.min(bottom,dest-1);
            if(last==0&&old.isOf(Blocks.WATER)&&op>3){
                while(bottom>Math.max(w.getBottomY(),y-24)&&w.getBlockState(p.setY(bottom)).isOf(Blocks.WATER))bottom--;
            }
            int high=Math.max(y,dest);
            if(dest>=w.getTopY()||bottom<w.getBottomY()||r.d==1&&(dest>124||bottom<1)||high-bottom>45)return false;
            if(r.d==1&&(!w.isAir(p.setY(high+1))||!w.isAir(p.setY(high+2))))return false;
            // Whole-column preflight before changing a single block.
            for(int h=bottom;h<=high;h++){
                var b=w.getBlockState(p.setY(h));
                if(protectedBlock(w,p,b)||h>y&&!b.isAir()&&!b.isReplaceable())return false;
            }
            if(dest>y&&op>3)for(var player:w.getPlayers()){
                if(!player.isSpectator()&&player.getBoundingBox().intersects(x,y+1,z,x+1,dest+1,z+1))return false;
            }
            for(int h=y;h>dest;h--)replace(w,p.setY(h),Blocks.AIR);
            for(int h=bottom;h<=dest;h++){
                Block b;
                if(op<=3)b=h>dest-DEPTH[op]?Blocks.WATER:Blocks.CLAY;
                else if(op>=10)b=h==base?Blocks.STONE:MATERIAL[op];
                else if(h==dest)b=MATERIAL[op];
                else if(op==4)b=Blocks.SANDSTONE;
                else if(op<=7&&h>=dest-3)b=Blocks.DIRT;
                else b=r.d==1?Blocks.NETHERRACK:r.d==2?Blocks.END_STONE:Blocks.STONE;
                if(!replace(w,p.setY(h),b))return false;
            }
            r.prev[k]=stamp(base,dest,op);
            return true;
        }
        if(op==17){
            if(y+1>=w.getTopY()||r.d==1&&(y>=124||!w.isAir(p.up(2))||!w.isAir(p.up(3))))return false;
            p.setY(y+1);
            if(!w.getBlockState(p).isReplaceable()||protectedBlock(w,p,w.getBlockState(p)))return false;
            for(var player:w.getPlayers())if(!player.isSpectator()&&player.getBoundingBox().intersects(x,y+1,z,x+1,y+2,z+1))return false;
            selected=old.isOf(Blocks.GRASS_BLOCK)?Blocks.GRASS_BLOCK:
                r.d==1?Blocks.NETHERRACK:r.d==2?Blocks.END_STONE:old.isIn(BlockTags.DIRT)||liquid(old)?Blocks.DIRT:Blocks.STONE;
        }else if(op==18)selected=Blocks.AIR;
        else if(op==19){
            if(!liquid(old))return false;
            for(int j=0;j<32&&y-j>=w.getBottomY();j++){
                var b=w.getBlockState(p.setY(y-j));if(!liquid(b))break;
                replace(w,p,Blocks.AIR);
            }
            return true;
        }else if(op==21){
            if(old.isOf(Blocks.WATER))selected=Blocks.ICE;
            else if(old.isOf(Blocks.LAVA))selected=Blocks.OBSIDIAN;
            else if(!old.isIn(BlockTags.ICE)&&!old.isOf(Blocks.SNOW)&&y+1<w.getTopY()&&w.isAir(p.up())){
                selected=Blocks.SNOW;p.setY(y+1);
                if(!selected.getDefaultState().canPlaceAt(w,p))return false;
            }
        }else if(op==22){
            if(old.isIn(BlockTags.ICE))selected=r.d==1?Blocks.AIR:Blocks.WATER;
            else if(old.isOf(Blocks.SNOW)||old.isOf(Blocks.SNOW_BLOCK)||old.isOf(Blocks.POWDER_SNOW))selected=Blocks.AIR;
        }else if(op==23){
            for(int j=0;j<32&&y-j>=w.getBottomY();j++){
                var b=w.getBlockState(p.setY(y-j));
                if((!b.isIn(BlockTags.LOGS)&&!b.isIn(BlockTags.LEAVES))||protectedBlock(w,p,b))return j>0;
                replace(w,p,Blocks.AIR);
            }
            return true;
        }else if(op==24){
            if(last>=10){
                for(int h=y;h>base;h--){
                    if(!w.getBlockState(p.setY(h)).isOf(MATERIAL[last]))break;
                    replace(w,p,Blocks.AIR);
                }
                return true;
            }
            if(old.isIn(BlockTags.PICKAXE_MINEABLE))selected=Blocks.AIR;
        }else if(op==25&&old.isIn(BlockTags.DIRT))selected=Blocks.DIRT;
        else if(op==26){
            int h=r.floor(x,z);
            var b=w.getBlockState(p.setY(h));
            if(b.isIn(BlockTags.FLOWERS)||b.isOf(Blocks.SHORT_GRASS)||b.isOf(Blocks.TALL_GRASS)||b.isIn(BlockTags.CROPS))selected=Blocks.AIR;
        }
        if(selected==null||protectedBlock(w,p,w.getBlockState(p)))return false;
        if(!replace(w,p,selected))return false;
        r.prev[k]=0;
        return true;
    }
}
