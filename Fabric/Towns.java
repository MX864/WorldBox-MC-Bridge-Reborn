package local.wbmc;

import java.nio.file.*;
import java.util.*;
import java.io.*;
import net.minecraft.block.*;
import net.minecraft.util.math.BlockPos;
import static net.minecraft.block.Blocks.*;

final class Towns {
    // On while linked. Existing player blocks, inventories and liquids are never replaced.
    record Build(Atlas.Region r,int x,int z,long key,String type){}
    record Site(Build plan,Map<BlockPos,Block> blocks){}
    final ArrayDeque<Build> queue=new ArrayDeque<>();
    final ArrayDeque<Site> watch=new ArrayDeque<>();
    final Set<String> done=new HashSet<>();
    final Path log;
    final Link link;
    boolean enabled;
    Towns(Atlas atlas){
        link=atlas.link;
        log=atlas.anchors.resolveSibling("wbmc-buildings.txt");
        try{if(Files.exists(log))done.addAll(Files.readAllLines(log));}catch(IOException ex){System.err.println(ex);}
    }
    void enable(boolean yes){
        enabled=yes;queue.clear();watch.clear();
        link.send(new Link.Msg(16,2).u(yes?1:0));
        BridgeView.message(yes?"城镇投影已开启。将在空旷地面放置真实方块，拆掉后不会重建。":"城镇投影已关闭，已建成的方块会保留。");
    }
    void offer(Atlas.Region r,Link.Msg m){
        int x=m.n()+r.west,z=m.n()+r.north;long id=m.l();String type=m.str();
        if(!done.contains(r.d+","+x+","+z+","+type)&&enabled&&r.known(x,z)&&queue.size()<192&&type.matches("[a-zA-Z0-9_$.-]{1,120}"))queue.add(new Build(r,x,z,id,type));
    }
    static Map<BlockPos,Block> design(BlockPos p,String name){
        Map<BlockPos,Block> blocks=new LinkedHashMap<>();
        Block wall=STONE_BRICKS,cap=GLOWSTONE;
        switch(name){
            case "monolith"->{wall=POLISHED_BLACKSTONE;cap=CRYING_OBSIDIAN;}
            case "ice_tower"->{wall=PACKED_ICE;cap=BLUE_ICE;}
            case "flame_tower"->{wall=RED_NETHER_BRICKS;cap=MAGMA_BLOCK;}
            case "angle_tower"->{wall=QUARTZ_BRICKS;cap=GOLD_BLOCK;}
            case "cybercore"->{wall=CUT_COPPER;cap=SEA_LANTERN;}
            case "tumor","corrupted_brain"->{wall=CRIMSON_HYPHAE;cap=SHROOMLIGHT;}
            case "golden_brain"->{wall=GOLD_BLOCK;cap=GLOWSTONE;}
            case "biomass","geyser_acid"->{wall=MOSS_BLOCK;cap=SLIME_BLOCK;}
            case "beehive"->{wall=HONEYCOMB_BLOCK;cap=BEE_NEST;}
            case "geyser"->{wall=TUFF;cap=LIGHT_BLUE_STAINED_GLASS;}
            case "training_dummy"->{wall=HAY_BLOCK;cap=TARGET;}
            case "super_pumpkin"->{wall=PUMPKIN;cap=JACK_O_LANTERN;}
        }
        if(name.equals("flame_tower")||name.equals("ice_tower")||name.equals("angle_tower")){
            for(int h=0;h<11;h++){
                int radius=h<2||h==8?2:1;
                for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++){
                    if(Math.abs(x)+Math.abs(z)>radius+1)continue;
                    blocks.put(p.add(x,h,z),h%4==0&&x*z==0?cap:wall);
                }
            }
            for(int x:new int[]{-2,2})for(int z:new int[]{-1,1}){
                blocks.put(p.add(x,9,z),wall);blocks.put(p.add(x,10,z),cap);
                blocks.put(p.add(x,11,z),wall);
            }
            blocks.put(p.up(11),name.equals("flame_tower")?SHROOMLIGHT:SEA_LANTERN);
            return blocks;
        }
        if(wall!=STONE_BRICKS||name.contains("tower")||name.startsWith("waypoint_")){
            int h=name.contains("tower")||name.equals("monolith")?7:3;
            for(int y=0;y<h;y++)blocks.put(p.up(y),wall);blocks.put(p.up(h),cap);
            if(h>3)for(int k:new int[]{0,h-2})for(var dir:net.minecraft.util.math.Direction.Type.HORIZONTAL)
                blocks.put(p.up(k).offset(dir),wall);
            return blocks;
        }
        boolean hall=name.contains("hall")||name.contains("barrack")||name.contains("temple");
        int radius=hall?3:2;
        for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++){
            int edge=Math.max(Math.abs(x),Math.abs(z));
            blocks.put(p.add(x,0,z),COBBLESTONE);
            if(edge==radius)for(int y=1;y<=3;y++){
                if(x==0&&z==radius&&y<=2)continue;
                blocks.put(p.add(x,y,z),Math.abs(x)==radius&&Math.abs(z)==radius?SPRUCE_LOG:
                    y==2&&(x==0||z==0)?GLASS_PANE:hall?STONE_BRICKS:OAK_PLANKS);
            }
            blocks.put(p.add(x,4+radius-Math.abs(x),z),hall?DARK_OAK_PLANKS:SPRUCE_PLANKS);
        }
        blocks.put(p.add(-1,1,-1),CRAFTING_TABLE);
        blocks.put(p.add(1,1,-1),name.contains("librar")?BOOKSHELF:FURNACE);
        blocks.put(p.add(0,2,-radius),GLASS);
        blocks.put(p.add(0,3,0),SHROOMLIGHT);
        return blocks;
    }
    static boolean natural(BlockState s){
        return s.isIn(net.minecraft.registry.tag.BlockTags.DIRT)||s.isIn(net.minecraft.registry.tag.BlockTags.SAND)
            ||s.isOf(STONE)||s.isOf(END_STONE)||s.isOf(NETHERRACK)||s.isOf(GRAVEL)||s.isOf(SNOW_BLOCK)||s.isOf(PACKED_ICE)
            ||s.isOf(BASALT)||s.isOf(CRIMSON_NYLIUM)||s.isOf(WARPED_NYLIUM);
    }
    Map<BlockPos,Block> site(Build b,int x,int z){
        var r=b.r;var w=r.world;
        int span=b.type.contains("tower")||b.type.equals("monolith")?1:2;
        int top=w.getBottomY(),bottom=w.getTopY();
        for(int i=-span;i<=span;i++)for(int j=-span;j<=span;j++){
            if(!r.loaded(x+i,z+j))return null;
            int y=r.topForMob(x+i,z+j);
            if(y<=w.getBottomY()||y>w.getTopY()-14||!natural(w.getBlockState(new BlockPos(x+i,y,z+j))))return null;
            bottom=Math.min(bottom,y);top=Math.max(top,y);
            if(top-bottom>4)return null;
        }
        var blocks=design(new BlockPos(x,top+1,z),b.type);
        for(var p:new ArrayList<>(blocks.keySet())){
            if(!r.loaded(p.getX(),p.getZ())||!w.getWorldBorder().contains(p))return null;
            if(p.getY()!=top+1)continue;
            var f=p.down();
            while(f.getY()>=top-4&&w.getBlockState(f).isReplaceable()){
                blocks.put(f,COBBLESTONE);f=f.down();
            }
            if(!natural(w.getBlockState(f)))return null;
        }
        for(var p:blocks.keySet()){
            var state=w.getBlockState(p);
            if(!state.isReplaceable()||state.hasBlockEntity()||!state.getFluidState().isEmpty())return null;
            if(!w.getOtherEntities(null,new net.minecraft.util.math.Box(p),v->v instanceof net.minecraft.entity.player.PlayerEntity&&!v.isSpectator()).isEmpty())return null;
        }
        return blocks;
    }
    void make(Build b){
        var r=b.r;var w=r.world;
        String token=r.d+","+b.x+","+b.z+","+b.type;
        if(done.contains(token)||!r.loaded(b.x,b.z))return;
        Map<BlockPos,Block> blocks=null;
        // Small offsets and short foundations handle hills without erasing existing builds.
        for(int radius=0;radius<=5&&blocks==null;radius++)
            for(int i=-radius;i<=radius&&blocks==null;i++)for(int j=-radius;j<=radius&&blocks==null;j++){
                if(Math.max(Math.abs(i),Math.abs(j))!=radius)continue;
                blocks=site(b,b.x+i,b.z+j);
            }
        if(blocks==null)return;
        try{Files.writeString(log,token+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);}
        catch(IOException e){System.err.println("[WBMC] town ledger "+e);return;}
        done.add(token);
        for(var entry:blocks.entrySet())w.setBlockState(entry.getKey(),entry.getValue().getDefaultState(),Block.NOTIFY_ALL);
        watch.add(new Site(b,blocks));r.update(link,b.x,b.z,4);
        System.out.println("[WBMC] placed "+token+" count="+blocks.size());
    }
    void tick(int t){
        if(!enabled)return;
        if(t%4==0&&!queue.isEmpty())make(queue.remove());
        if(t%8!=0||watch.isEmpty())return;
        Site s=watch.remove();var r=s.plan.r;
        int lost=0;
        for(var e:s.blocks.entrySet()){
            var p=e.getKey();
            if(!r.loaded(p.getX(),p.getZ())){watch.add(s);return;}
            if(!r.world.getBlockState(p).isOf(e.getValue()))lost++;
        }
        if(lost*2>=s.blocks.size())link.send(new Link.Msg(17,16).l(s.plan.key));
        else watch.add(s);
    }
}
