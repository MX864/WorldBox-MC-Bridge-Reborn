package local.wbmc;
import java.nio.file.*;
import net.minecraft.client.MinecraftClient;

// Call on the render thread after a client world has loaded. Never included in the release jar.
public final class GeometryCheck {
    public static void check(MinecraftClient mc,Path root)throws Exception{
        int count=0;
        var unique=new java.util.HashMap<String,String>();
        var report=new java.util.ArrayList<String>();
        report.add("ID\tvertices\tgeometry");
        int attacks=0;
        var u=BridgeView.unit.create(mc.world);
        for(String raw:Files.readAllLines(root.resolve("species.txt"))){
            u.species=raw.split(" ")[0];u.syncModel(0);
            String idle=null;
            for(int flags:new int[]{0,52,128,64}){
                u.syncModel(flags);u.age=70;u.strikeStart=flags==64?65:-100;
                u.lastHandSwingProgress=u.handSwingProgress=flags==64?.5f:0;
                var stack=new net.minecraft.client.util.math.MatrixStack();
                try(var alloc=new net.minecraft.client.util.BufferAllocator(262144)){
                    var b=new net.minecraft.client.render.BufferBuilder(alloc,net.minecraft.client.render.VertexFormat.DrawMode.QUADS,net.minecraft.client.render.VertexFormats.POSITION_COLOR_TEXTURE_OVERLAY_LIGHT_NORMAL);
                    if(u.model.rig()==Bestiary.Rig.TITAN)Visuals.crab(stack,r->b,u.age,false);
                    else CreatureModels.render(u,.5f,stack,r->b,15728880);
                    try(var result=b.end()){
                        if(!stack.isEmpty())throw new AssertionError(u.species);
                        var buf=result.getBuffer().order(java.nio.ByteOrder.nativeOrder());
                        int size=net.minecraft.client.render.VertexFormats.POSITION_COLOR_TEXTURE_OVERLAY_LIGHT_NORMAL.getVertexSizeByte();
                        int vertices=buf.remaining()/size;
                        var points=new java.util.TreeSet<String>();
                        for(int j=0;j<vertices;j++){
                            float xx=buf.getFloat(j*size)/u.getWidth(),yy=buf.getFloat(j*size+4)/u.getHeight(),zz=buf.getFloat(j*size+8)/u.getWidth();
                            if(!Float.isFinite(xx+yy+zz))throw new AssertionError(u.species);
                            points.add(Math.round(xx*1000)+","+Math.round(yy*1000)+","+Math.round(zz*1000));
                        }
                        String digest=java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(String.join(";",points).getBytes()));
                        if(flags==0){
                            idle=digest;String previous=unique.put(digest,u.species);
                            if(previous!=null)System.out.println("QA DUP "+previous+" "+u.species);
                            report.add(u.species+"\t"+vertices+"\t"+digest);
                        }
                        if(flags==64&&!idle.equals(digest))attacks++;
                        else if(flags==64&&!u.species.startsWith("boat_"))System.out.println("QA static "+u.species);
                    }
                    count++;
                }
            }
        } Files.write(root.resolve("geometry.tsv"),report);
        if(count!=1288||unique.size()!=322||attacks!=214)
            throw new AssertionError("draws="+count+" unique="+unique.size()+" attack poses="+attacks);
    }
}
