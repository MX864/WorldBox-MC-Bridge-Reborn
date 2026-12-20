package local.wbmc;

import java.nio.*;
import java.util.*;
import net.fabricmc.fabric.api.client.rendering.v1.*;
import net.minecraft.client.*;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.render.*;
import net.minecraft.client.render.entity.*;
import net.minecraft.client.texture.*;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.*;
import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

final class Visuals {
    static final Identifier STEEL=BridgeView.id("textures/fx/alloy.png");
    static final Identifier RAY=BridgeView.id("textures/fx/core.png");
    static final Map<Integer,Frame> views=new HashMap<>();
    static BridgeView.Session last;
    static SimpleFramebuffer target;
    static class Frame {
        final Identifier id;
        final NativeImage image=new NativeImage(32,32,false);
        final NativeImageBackedTexture texture=new NativeImageBackedTexture(image);
        BridgeView.Picture lastPicture;
        Frame(int eid){
            id=BridgeView.id("portrait/"+eid);
            MinecraftClient.getInstance().getTextureManager().registerTexture(id,texture);
        }
        void update(BridgeView.Picture p){
            if(p==lastPicture)return;
            ByteBuffer pixels=ByteBuffer.wrap(p.pixels()).order(ByteOrder.LITTLE_ENDIAN);
            for(int y=0;y<32;y++)for(int x=0;x<32;x++)image.setColor(x,y,pixels.getInt());
            texture.upload();lastPicture=p;
        }
        void close(){MinecraftClient.getInstance().getTextureManager().destroyTexture(id);}
    }
    static class ActorRenderer extends EntityRenderer<WbUnit> {
        ActorRenderer(EntityRendererFactory.Context c){super(c);}
        public Identifier getTexture(WbUnit u){var f=views.get(u.getId());return f==null?RAY:f.id;}
        public void render(WbUnit u,float yaw,float delta,MatrixStack stack,VertexConsumerProvider out,int light){
            var s=BridgeView.session;if(s==null)return;
            if(s.crabs.contains(u.getId())){
                var beam=s.titans.lasers.get(u.getId());
                float heading=beam==null?(float)Math.toRadians(180-u.getYaw()):beam.yaw();
                stack.push();stack.multiply(RotationAxis.POSITIVE_Y.rotation(heading));stack.scale(1.34f,1.34f,1.34f);
                crab(stack,out,u.age+delta,u.hurtTime>0);
                stack.pop();
                if(beam!=null){
                    Vec3d relative=beam.target().subtract(u.getLerpedPos(delta));
                    for(int side:new int[]{-1,1})arc(stack,out,Titans.claw(side,heading),relative,u.age+delta,side);
                }
                return;
            }
            if(u.model!=null&&u.model.rig()!=Bestiary.Rig.TITAN){
                CreatureModels.render(u,delta,stack,out,light);
                if(u==MinecraftClient.getInstance().targetedEntity)renderLabelIfPresent(u,u.getName(),stack,out,light,delta);
                return;
            }
            var p=s.images.get(u.getId());
            if(p!=null){
                var f=views.computeIfAbsent(u.getId(),Frame::new);
                f.update(p);
                stack.push();
                stack.translate(0,u.getHeight()*.5f,0);
                stack.multiply(dispatcher.getRotation());
                var v=out.getBuffer(RenderLayer.getEntityCutoutNoCull(f.id));
                float a=u.getHeight()*.5f;
                int rgb=u.hurtTime>0?0xffff6767:0xffffffff;
                var mat=stack.peek().getPositionMatrix();
                float l=p.flip()?1:0;
                vert(v,mat,-a,-a,0,l,0,rgb);vert(v,mat,a,-a,0,1-l,0,rgb);
                vert(v,mat,a,a,0,1-l,1,rgb);vert(v,mat,-a,a,0,l,1,rgb);
                stack.pop();
            }
            if(u==MinecraftClient.getInstance().targetedEntity)renderLabelIfPresent(u,u.getName(),stack,out,light,delta);
        }
    }
    static void init(){
        HudRenderCallback.EVENT.register((ctx,time)->{
            var s=BridgeView.session;var mc=MinecraftClient.getInstance();
            if(s!=last){
                views.values().forEach(Frame::close);views.clear();last=s;
                if(target!=null){target.delete();target=null;}
            }
            if(s==null||mc.world==null||mc.getServer()==null)return;
            views.entrySet().removeIf(e->{if(s.images.containsKey(e.getKey()))return false;e.getValue().close();return true;});
            var p=s.capture.poll();if(p==null)return;
            if(mc.world.getEntityById(p.eid()) instanceof LivingEntity e){
                try{capture(s,p,e,ctx);}catch(Exception ex){System.err.println("[WBMC] portrait: "+ex);}
            }else s.drawn.remove(p.type());
        });
        WorldRenderEvents.AFTER_ENTITIES.register(Visuals::draw);
    }
    static void capture(BridgeView.Session s,BridgeView.Portrait req,LivingEntity e,DrawContext context){
        MinecraftClient mc=MinecraftClient.getInstance();
        var window=mc.getWindow();int w=window.getFramebufferWidth(),h=window.getFramebufferHeight();
        float scale=(float)window.getScaleFactor();
        ByteBuffer pixels=BufferUtils.createByteBuffer(4096);
        try{
            if(target==null)target=new SimpleFramebuffer(32,32,true,false);
            target.setClearColor(0,0,0,0);target.clear(false);target.beginWrite(false);
            RenderSystem.viewport(0,0,w,h);
            float size=25f/scale/Math.max(.25f,Math.max(e.getWidth(),e.getHeight()));
            InventoryScreen.drawEntity(context,16f/scale,(h-2f)/scale,size,new Vector3f(),
                new Quaternionf().rotationZ((float)Math.PI).rotateY(.38f),null,e);
            target.beginWrite(false);
            GL11.glReadPixels(0,0,32,32,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,pixels);
        }finally{mc.getFramebuffer().beginWrite(true);}
        byte[] bytes=new byte[4096];pixels.get(bytes);
        s.link.send(new Link.Msg(4,4900).str(req.type()).raw(bytes));
    }
    static void vert(VertexConsumer v,Matrix4f m,float x,float y,float z,float u,float t,int color){
        v.vertex(m,x,y,z).color(color).texture(u,t).overlay(OverlayTexture.DEFAULT_UV).light(15728880).normal(0,0,1);
    }
    static final int[][] FACES={{0,1,3,2},{5,4,6,7},{4,0,2,6},{1,5,7,3},{2,3,7,6},{4,5,1,0}};
    static void box(VertexConsumer v,Matrix4f m,float x,float y,float z,float w,float h,float d,int c){
        for(int[] face:FACES)for(int j=0;j<4;j++){
            int i=face[j];vert(v,m,x+((i&1)>0?w:0),y+((i&2)>0?h:0),z+((i&4)>0?d:0),j==1||j==2?1:0,j<2?1:0,c);
        }
    }
    static void crab(MatrixStack st,VertexConsumerProvider out,float time,boolean hit){
        // Segmented legs, two articulated pincers and a raised double shell.
        var v=out.getBuffer(RenderLayer.getEntityCutoutNoCull(STEEL));
        int red=hit?0xffffba94:0xffe34c31,tip=0xffff8551,foot=0xff86212d;
        st.push();
        st.translate(0,.36+Math.sin(time*.18)*.13,0);
        var m=st.peek().getPositionMatrix();
        box(v,m,-3.4f,2,-2.25f,6.8f,2.05f,4.5f,red);
        box(v,m,-2.65f,4,-1.85f,5.3f,.77f,3.7f,tip);
        box(v,m,-2.9f,1.55f,-1.92f,5.8f,.8f,3.84f,0xffffbe86);
        for(int i:new int[]{-1,1}){
            box(v,m,i*1.53f-.32f,3.8f,-2,.64f,1.46f,.66f,red);
            box(v,m,i*1.53f-.42f,4.78f,-2.22f,.84f,.84f,.88f,0xff24192a);
            box(v,m,i*1.53f-.27f,5.14f,-2.24f,.26f,.22f,.1f,0xfffdf6db);
            for(int j=0;j<4;j++){
                st.push();st.translate(i*2.6,2.45,-1.48+j*.99);
                st.multiply(RotationAxis.POSITIVE_Y.rotation(i*(j-1.5f)*-.32f));
                st.multiply(RotationAxis.POSITIVE_Z.rotation(i*(float)Math.sin(time*.29+j*2+i)*.095f));
                var leg=st.peek().getPositionMatrix();
                box(v,leg,i<0?-2.25f:0,-.35f,-.28f,2.25f,.69f,.56f,red);
                box(v,leg,i*2.17f-.35f,-1.76f,-.33f,.7f,1.92f,.66f,tip);
                box(v,leg,i*2.27f-.26f,-2.52f,-.25f,.52f,.91f,.5f,foot);st.pop();
            }
            st.push();st.translate(i*2.67f,2.94,-1.6);
            st.multiply(RotationAxis.POSITIVE_Y.rotation(-i*.48f));st.multiply(RotationAxis.POSITIVE_X.rotation(.18f+(float)Math.sin(time*.15f+i)*.17f));
            var arm=st.peek().getPositionMatrix();
            box(v,arm,-.47f,-.47f,-2.85f,.94f,.94f,3,foot);
            box(v,arm,-1.1f,-.86f,-4.29f,2.2f,1.88f,2.17f,red);
            box(v,arm,-1.02f,.26f,-5.89f,2.04f,.75f,1.64f,tip);
            box(v,arm,-.74f,-.82f,-5.55f,1.48f,.61f,1.34f,tip);st.pop();
        }
        st.pop();
    }
    static void arc(MatrixStack st,VertexConsumerProvider out,Vec3d muzzle,Vec3d target,float t,int side){
        Vec3d dir=target.subtract(muzzle);float length=(float)dir.length();if(length<.01f||length>200)return;
        st.push();st.translate(muzzle.x,muzzle.y,muzzle.z);
        st.multiply(new Quaternionf().rotationTo(0,0,1,(float)dir.x/length,(float)dir.y/length,(float)dir.z/length));
        var v=out.getBuffer(RenderLayer.getEntityTranslucent(RAY));
        var m=st.peek().getPositionMatrix();
        float size=.37f+.055f*(float)Math.sin(t*1.7);
        box(v,m,-size,-size,0,2*size,2*size,length,0xffeeffff);
        box(v,m,-.63f,-.63f,0,1.26f,1.26f,length,0x9842efff);
        box(v,m,-.92f,-.92f,0,1.84f,1.84f,length,0x453967ff);
        for(int i=0;i<length*2;i++){
            float a=i*.34f+side*t*.43f;
            float x=(float)Math.cos(a)*.97f,y=(float)Math.sin(a)*.97f;
            box(v,m,x-.12f,y-.12f,i*.5f,.24f,.24f,.65f,0xcb70fff9);
            if(i%10==0)box(v,m,-1.05f,-1.05f,(i*.5f+(t*.65f)%5)%length,2.1f,2.1f,.18f,0xcecbffff);
        }
        st.pop();
    }
    static void shock(WorldRenderContext c,BridgeView.Session s){
        var st=c.matrixStack();var eye=c.camera().getPos();
        for(var b:s.titans.bursts){
            if(b.dim()!=Atlas.dimension(c.world()))continue;
            float t=s.ticks-b.born()+c.tickCounter().getTickDelta(false);
            if(t<0||t>35)continue;
            st.push();st.translate(b.x()-eye.x,b.y()-eye.y,b.z()-eye.z);
            var out=c.consumers().getBuffer(RenderLayer.getEntityTranslucent(RAY));
            int alpha=(int)(225*(1-t/36));
            for(int ring=0;ring<3;ring++){
                float radius=1.33f*t-ring*4;if(radius<0)continue;
                for(int j=0;j<72;j++){
                    st.push();st.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(j*5));
                    float w=radius*.091f;
                    box(out,st.peek().getPositionMatrix(),-w*.5f,ring*1.9f,radius,w,.43f,.7f,(alpha<<24)|(ring==1?0xff8423:0x63eeff));st.pop();
                }
            }
            for(int j=0;j<24;j++){
                st.push();st.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(j*137));
                st.multiply(RotationAxis.POSITIVE_X.rotationDegrees((j%8)*10-75));
                box(out,st.peek().getPositionMatrix(),-.38f,-.38f,t*.82f,.76f,.76f,t*.52f+2,(alpha<<24)|0xffd482);st.pop();
            }
            st.pop();
        }
    }
    static void draw(WorldRenderContext context){
        var models=Powers.models;
        if(context.matrixStack()==null||context.consumers()==null)return;
        var session=BridgeView.session;if(session!=null)shock(context,session);
        if(models.isEmpty())return;
        var stack=context.matrixStack();var eye=context.camera().getPos();
        for(var model:models){
            if(model.dimension()!=Atlas.dimension(context.world()))continue;
            var kind=model.kind();
            if(kind==Powers.Kind.infinity_coin||kind==Powers.Kind.force||kind==Powers.Kind.lightning||kind==Powers.Kind.tornado||kind==Powers.Kind.earthquake)continue;
            stack.push();
            stack.translate(model.x()-eye.x,model.y()-eye.y,model.z()-eye.z);
            boolean beam=kind==Powers.Kind.heatray;
            var out=context.consumers().getBuffer(beam?RenderLayer.getEntityTranslucent(RAY):RenderLayer.getEntityCutoutNoCull(STEEL));
            if(beam){
                float length=(float)(model.top()-model.y())+48;
                var m=stack.peek().getPositionMatrix();
                box(out,m,-.13f,0,-.13f,.26f,length,.26f,0xfffff9bf);
                box(out,m,-.32f,0,-.32f,.64f,length,.64f,0x8aff3410);
                box(out,m,-.62f,0,-.62f,1.24f,length,1.24f,0x39ff1809);
            }else{
                stack.multiply(RotationAxis.POSITIVE_Y.rotation(model.age()*.1f));
                var m=stack.peek().getPositionMatrix();
                if(kind==Powers.Kind.meteorite){
                    stack.multiply(RotationAxis.POSITIVE_X.rotation(model.age()*.16f));
                    box(out,m,-1.5f,-1.4f,-1.4f,3,2.8f,2.8f,0xff76361b);
                    box(out,m,-1.6f,-.35f,-1.45f,3.2f,.7f,3,0xffff7916);
                }else if(kind==Powers.Kind.acid||kind==Powers.Kind.water_bomb||kind==Powers.Kind.lava){
                    int tint=kind==Powers.Kind.acid?0xffb1fe2b:kind==Powers.Kind.lava?0xffff7014:0xff46a7ff;
                    box(out,m,-.29f,0,-.29f,.58f,.62f,.58f,tint);box(out,m,-.15f,.6f,-.15f,.3f,.26f,.3f,tint);
                }else{
                    float size=kind.radius>=10?1.52f:.72f;
                    stack.scale(size,size,size);
                    int body=kind==Powers.Kind.antimatter_bomb?0xff9064f0:kind==Powers.Kind.napalm_bomb?0xffc13716:0xff89949b;
                    int band=kind==Powers.Kind.czar_bomba?0xfffa5347:0xffffc62c;
                    box(out,m,-.44f,.24f,-.44f,.88f,1.58f,.88f,body);
                    box(out,m,-.31f,.05f,-.31f,.62f,.3f,.62f,0xff404953);
                    box(out,m,-.46f,.4f,-.46f,.92f,.16f,.92f,band);
                    box(out,m,-.46f,1.44f,-.46f,.92f,.16f,.92f,band);
                    box(out,m,-.27f,1.8f,-.27f,.54f,.65f,.54f,0xff526269);
                    box(out,m,-.75f,1.89f,-.08f,1.5f,.76f,.16f,body);
                    box(out,m,-.08f,1.89f,-.75f,.16f,.76f,1.5f,body);
                    box(out,m,-.27f,.8f,-.46f,.54f,.5f,.94f,0xff242a33);
                    box(out,m,-.085f,.94f,-.47f,.17f,.17f,.96f,band);
                }
            }
            stack.pop();
        }
    }
}
