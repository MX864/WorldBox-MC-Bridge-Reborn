package local.wbmc;

import net.minecraft.client.render.*;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.*;
import static local.wbmc.Bestiary.mix;

// Local coordinates: feet at y=0, facing -Z. Each rig stands about 16 units tall.
final class CreatureModels {
    static final int INK=0x231d30,BONE=0xffeac0,GOLD=0xffc040,RED=0xe53b26;
    static final int[] SIDES={-1,1}, SHADE={9,16,21,12,0,32};
    final MatrixStack s;
    final VertexConsumer v;
    final Bestiary f;
    final String n;
    final int c,a,d,eye,light;
    final boolean hurt,air,asleep,king;
    final float t,breath,stride,step,bite,look,attack,cast;
    boolean glowing,carving;
    static float sin(float x){return MathHelper.sin(x);}
    static float cos(float x){return MathHelper.cos(x);}
    CreatureModels(WbUnit u,float delta,MatrixStack stack,VertexConsumerProvider out,int light,float yaw){
        s=stack;this.light=light;v=out.getBuffer(RenderLayer.getEntityCutoutNoCull(Visuals.STEEL));
        f=u.model;n=f.name();c=f.coat();a=f.trim();d=mix(c,INK,43);
        air=(u.poseBits&32)!=0;asleep=(u.poseBits&128)!=0;king=(u.poseBits&4)!=0;
        hurt=u.hurtTime>0;t=(asleep?0:u.age+delta)+(u.getId()%97)*7;
        attack=asleep?1:MathHelper.clamp((u.age-u.strikeStart+delta)/15f,0,1);
        cast=attack>=1?0:sin(3.14159f*attack);
        breath=sin(t*.105f);stride=asleep?0:Math.min(1,u.limbAnimator.getSpeed(delta)*1.7f);
        step=u.limbAnimator.getPos(delta)*.73f;
        bite=asleep?0:Math.max(sin(u.getHandSwingProgress(delta)*3.14159f),cast*.85f);
        look=MathHelper.clamp(MathHelper.wrapDegrees(yaw-MathHelper.lerpAngleDegrees(delta,u.prevHeadYaw,u.headYaw)),-42,42)*.0174533f;
        eye=f.zombie()?0xff4432:INK;
    }
    // A ship's prow carries a fixed scale carving of its founding species.
    private CreatureModels(CreatureModels ship, Bestiary figure){
        carving=true;f=figure;n=f.name();s=ship.s;v=ship.v;light=ship.light;
        c=f.coat();a=f.trim();d=mix(c,INK,43);eye=INK;
        hurt=air=asleep=king=false;
        t=7;breath=stride=step=bite=cast=look=0;attack=1;
    }
    static void render(WbUnit u,float delta,MatrixStack stack,VertexConsumerProvider out,int light){
        float yaw=MathHelper.lerpAngleDegrees(delta,u.prevBodyYaw,u.bodyYaw);
        var m=new CreatureModels(u,delta,stack,out,light,yaw);
        stack.push();
        try{
            stack.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180-yaw));
            float sy=u.getHeight()/16, sx=u.getWidth()/m.span();
            stack.scale(sx,sy,sx);
            if(m.asleep){stack.translate(0,2,0);stack.scale(1,.58f,1);}
            if(u.hurtTime>0)m.x(-.12f*sin((u.hurtTime-delta)*.31f));
            if(u.deathTime>0)m.z(Math.min(1,(u.deathTime+delta)/14)*1.57f);
            m.draw();
        }finally{stack.pop();}
    }
    float span(){if(upright())return 7;return switch(f.rig()){
        case PERSON->6;case DRAGON->14;case BEAST,BIRD->10;case LOW,BUG,SHIP,SAUCER,FISH->18;
        default->12;
    };}
    boolean upright(){return f.citizen()&&f.rig()!=Bestiary.Rig.PERSON;}
    void draw(){
        if(f.zombie()&&f.rig()!=Bestiary.Rig.DRAGON){
            z(.048f*sin(.19f*t)+.035f);x(-.035f);
        }
        if(upright())townsfolk();
        else switch(f.rig()){
            case DRAGON->dragon();
            case PERSON->person();
            case BEAST->beast();
            case BIRD->bird();
            case LOW->low();
            case BUG->bug();
            case SERPENT->snake();
            case SPIRIT->spirit();
            case FISH->fish();
            case PLANT->plant();
            case BLOB->blob();
            case SHIP,HOUSE,SAUCER->construct();
            case TITAN->throw new IllegalStateException("Titan has its own renderer");
        }
        if(f.zombie()&&f.rig()!=Bestiary.Rig.DRAGON){
            // Torn shoulder and exposed ribs hang from the torso, leaving the face clear.
            float r=span()*.39f;
            at(-r,9,0);z(.18f);
            for(int k=0;k<3;k++)box(0,1-k,0,1.6f-k*.2f,.56f,span()*.66f,BONE);
            box(0,2,0,1.8f,1.35f,span()*.57f,0x753131);end();
            if(f.id().equals("zombie")){box(1.4f,15,0,2.6f,2.6f,4,0xc15d74);box(1.8f,16.5f,0,1.3f,.6f,2.6f,0xe9a18e);}
        }
        if(king){
            at(0,16+breath*.14f,0);box(0,0,0,6,1,6,GOLD);
            for(int i:SIDES)for(int j:SIDES)box(i*2.45f,1,j*2.45f,1,1.7f,1,GOLD);
            box(0,.55f,-3,.95f,1.45f,.5f,RED);end();
        }
    }
    void at(float x,float y,float z){s.push();s.translate(x,y,z);}
    void end(){s.pop();}
    void x(float r){s.multiply(RotationAxis.POSITIVE_X.rotation(r));}
    void y(float r){s.multiply(RotationAxis.POSITIVE_Y.rotation(r));}
    void z(float r){s.multiply(RotationAxis.POSITIVE_Z.rotation(r));}
    void box(float x,float y,float z,float w,float h,float l,int color){
        var m=s.peek().getPositionMatrix();
        if(carving){
            int tone=(((color>>16)&255)+((color>>8)&255)+(color&255))/3;
            color=mix(0x52260e,0xffdd82,tone*100/255);
        }
        if(hurt)color=mix(color,0xff3020,45);
        float left=x-w*.5f,base=y-h*.5f,back=z-l*.5f;
        for(int side=0;side<6;side++){
            int rgb=0xff000000|mix(color,0x120e20,SHADE[side]);
            for(int j=0;j<4;j++){
                int i=Visuals.FACES[side][j];
                v.vertex(m,left+((i&1)>0?w:0),base+((i&2)>0?h:0),back+((i&4)>0?l:0))
                 .color(rgb).texture(j==1||j==2?.68f:.32f,j<2?.68f:.32f)
                 .overlay(OverlayTexture.DEFAULT_UV).light(glowing?15728880:light).normal(0,1,0);
            }
        }
    }
    void eyes(float gap,float h,float depth){
        for(int i:SIDES)box(i*gap,h,depth,.85f,asleep||t%83<2?.21f:1.19f,.32f,eye);
    }
    void legs(float gap,float h,float length,float w,int tint){
        for(int i:SIDES)for(int j:SIDES){
            at(gap*i,h,j*length);x(stride*sin(step)*.69f*i*j);
            box(0,-h*.44f,0,w,h*.88f,w,tint);box(0,-h*.9f,-.31f,w+.18f,.2f*h,w+.8f,d);end();
        }
    }
    void horn(float side,float h,float base,float size,int tint){
        at(side*base,h,0);z(-side*.36f);x(.46f);
        box(0,size*.29f,0,1.2f,size*.6f,1.3f,tint);box(0,size*.79f,.22f,.74f,size*.48f,.78f,tint);end();
    }
    void glow(float x,float y,float z,float side,int rgb){
        glowing=true;box(x,y,z,side,side,side,rgb);glowing=false;
    }
    void fire(float x,float y,float z,float size){
        at(x,y,z);s.scale(size,size,size);
        for(int k=-1;k<=1;k++){
            float h=2.15f+sin(t*.54f+k*2)*.78f+(k==0?1:0);
            box(k*.76f,h*.5f,0,.95f,h,1.16f,k==0?0xff7615:0xf4421b);
        }
        glow(0,.84f,-.33f,1.37f,0xffdc58);end();
    }
    void orbit(float radius,float height,float size,int amount,int color){
        for(int k=0;k<amount;k++){
            float phase=t*.13f+6.283185f*k/amount;
            glow(sin(phase)*radius,height+.45f*sin(phase*2),cos(phase)*radius,size,color);
        }
    }
    void dragon(){
        float flap=air?sin(t*.29f)*.6f:.1f*breath;
        if(f.zombie()){
            for(int i:SIDES)for(int j=0;j<3;j++){
                at(i*4.5f,10,2*j);z(-i*.48f);
                box(0,2,0,1.35f,6-j,.93f,BONE);end();
            }
        }
        at(0,7+breath*.34f+stride*.4f*cos(step*2),0);
        box(0,0,0,11,8,17,c);box(0,-2.8f,-2,9,3.5f,14,a);
        box(0,.4f,-6,12,8,7,c);
        for(int j=-6;j<=7;j+=3)box(0,4.6f,j,1.4f,2.3f,1.9f,d);
        for(int i:SIDES){
            for(int j:SIDES){
                at(4.6f*i,-1.2f,j*5.5f);x(air?-.72f:i*j*stride*.55f*sin(step));
                box(0,-1,0,3.2f,4.6f,4,c);box(0,-3.8f,.65f,2.45f,3.3f,2.65f,d);
                box(0,-5.22f,-.5f,3.1f,1.5f,4,d);
                for(int k=-1;k<=1;k++)box(k,-5.45f,-2.8f,.65f,.92f,1.55f,BONE);end();
            }
            at(i*4,3,-4);z(i*(.68f+flap));y(-i*(air?.09f:.38f));
            box(i*5,0,0,11,1.75f,2.1f,d);
            for(int k=0;k<5;k++)box(i*(1+k*2),0,6,2.1f,.42f,12+k*.65f,mix(c,a,22+k*5));
            box(i*10.2f,1,0,1.12f,3,1.24f,BONE);
            at(i*10,0,0);z(i*((air?-.53f:-1.02f)+flap*.5f));
            s.scale(1.44f,1,1);
            for(int k=0;k<9;k++){
                float len=15-k*1.46f;
                float back=k*.94f;
                if(!f.zombie()||k%4!=2)box(i*(k*1.05f+1),0,back+len*.5f,2.12f,.39f,len,mix(c,a,46-4*k));
                box(i*(k*1.05f+1),.1f,back,2.2f,1.1f,1.63f,d);
                if(k%3==0)box(i*(k*1.05f+.4f),.12f,back+len*.52f,.64f,.65f,len+1,d);
            }
            end();end();
            for(int k=0;k<4;k++)box(i*5.4f,-.53f,2.56f+k*1.65f,.72f,1.04f,1,mix(c,a,45));
            if(f.zombie())for(int j=0;j<4;j++)box(i*5.55f,-.3f,j*2,1,5,.89f,BONE);
        }
        at(0,0,7);
        for(int k=0;k<8;k++){
            y(.16f*sin(t*.119f-.41f*k)+.04f);x(.048f*cos(t*.14f-k*.4f));
            float r=5.7f-k*.61f;
            box(0,0,1.42f,r,r*.81f,3.46f,c);box(0,r*.42f,1.48f,.85f,1.6f,1.4f,d);
            s.translate(0,0,2.8f);
        }
        box(0,0,0,2.82f,1.12f,3.8f,a);end();
        at(0,1,-7);y(look*.79f);x(.44f+breath*.075f-bite*.42f);
        for(int k=0;k<3;k++){
            box(0,0,-1.5f,5.6f-k*.46f,5,4,c);box(0,-2,-1.5f,4,1.36f,3.75f,a);
            box(0,3,-1.5f,1.1f,2.2f,1.76f,d);s.translate(0,0,-2.7f);
        }
        x(-.41f);
        box(0,0,0,7.6f,5.8f,6,c);box(0,-.41f,-4.5f,5.4f,2.66f,4.7f,c);
        for(int i:SIDES){
            horn(i,2,2.38f,5.6f,BONE);
            at(3.12f*i,1.82f,-2.93f);z(i*.31f);
            box(0,0,0,2.23f,.63f,1.2f,d);end();
            box(i*3.8f,.78f,-2.24f,.41f,1.11f,1.68f,f.zombie()?RED:GOLD);
            box(i*4,.78f,-2.42f,.32f,1.1f,.4f,INK);
            for(int k=0;k<3;k++)box(i*3.79f,.22f-k*.92f,.88f+k*.62f,.84f,.57f,3.12f,d);
            box(i*1.54f,.54f,-6.84f,1.11f,.63f,.35f,INK);

            box(i*2.93f,.79f,-3.08f,1.34f,1.5f,.51f,f.zombie()?RED:0xffeb48);
            box(i*2.93f,.79f,-3.4f,.38f,1.3f,.24f,INK);
            box(i*1.67f,.89f,-5.92f,.85f,.39f,1.05f,INK);
            box(i*2,-2.3f,-5.7f,.71f,1.65f,.7f,BONE);
        }
        if(cast>.03f){
            // Jaw-local breath follows the neck and the head. No extra damage packets.
            at(0,-2.4f,-6);x(.04f);
            int core=f.zombie()?0xcfffab:0xffec88;
            int middle=f.zombie()?0x62ff79:0xffa322;
            int outer=f.zombie()?0x17ad82:0xff4715;
            float reach=18*cast;
            for(int k=0;k<13;k++){
                float p=k/13f;
                at(.38f*sin(t*.76f-k)*p,.38f*cos(t-k)*p,-p*reach);
                z(t*.38f+k*.8f);y(.21f*sin(k+t*.22f));
                glow(0,0,0,cast*(1.63f+.85f*sin(p*3)),p<.51f?core:middle);end();
            }
            for(int k=0;k<38;k++){
                float p=(k*.618f+attack*2.42f)%1;
                float theta=2.4f*k+t*.12f;
                float radius=cast*(.48f+3.24f*p)*(.79f+.21f*sin(k*3.1f));
                float size=cast*(.84f+.83f*sin(p*3.14159f))*(.81f+.2f*sin(k*2.4f));
                at(radius*cos(theta),radius*sin(theta)+p*p*1.68f,-p*reach);
                z(theta);x(.41f*sin(theta)+.21f);y(.18f*cos(theta));
                glowing=true;
                box(0,0,0,size,size,1.81f*size,k%3==0?middle:outer);
                glowing=false;
                if(k%2==0)glow(radius*.66f,1,-.72f,.51f*cast,k%4==0?core:middle);
                end();
            }
            end();
        }
        at(0,-1.79f,-1);x(-.1f-.61f*bite-.05f*breath);
        box(0,-.92f,-2.65f,5,1.52f,5.9f,a);box(0,-.09f,-2.45f,3.86f,.5f,5,0x982334);end();end();end();
    }
    void person(){
        boolean mage=n.endsWith("_mage")||n.equals("necromancer")||n.equals("druid");
        boolean bones=n.equals("skeleton"),wings=n.equals("fairy")||n.equals("angle")||n.equals("demon");
        boolean golem=n.equals("crystal_golem");
        if(n.equals("fairy")||n.equals("angle"))s.translate(0,1+.82f*sin(t*.21f),0);
        if(golem){
            s.translate(0,-1.1f*cast,0);
            if(attack>.42f&&attack<1)orbit(4+6*attack,1.6f,.79f*cast,12,a);
        }
        if(n.equals("snowman")){
            box(0,15.35f,0,6.7f,.56f,6.7f,INK);box(0,16.45f,0,4.4f,2.1f,4.4f,INK);
            box(0,10.4f,0,7.15f,1.24f,7.15f,RED);box(1.86f,8,-3.52f,1.34f,4,.45f,RED);
            for(int i=0;i<3;i++)box(0,4.7f+i*1.85f,-3.68f,.84f,.84f,1,INK);
            if(cast>0)box(0,10,-5-9*attack,2*cast,2*cast,2*cast,c);
            box(0,3,0,8,6,8,c);box(0,8,0,6.8f,5,6.8f,c);box(0,13,0,5.5f,5.5f,5.5f,c);
            eyes(1.3f,13,-2.8f);box(0,12,-3.8f,.95f,.9f,3,a);
            for(int i:SIDES){at(i*3,9,0);z(.44f*i+i*bite);box(i*2,0,0,5,.65f,.65f,0x72391e);end();}return;
        }
        for(int i:SIDES){
            at(i*1.12f,5,0);x(i*stride*sin(step)*.84f);
            box(0,-2.3f,0,bones?1:1.89f,4.65f,2,bones?c:d);
            box(0,-4.3f,-.32f,1.96f,1.4f,2.6f,bones?c:INK);end();
        }
        at(0,.11f*breath+.2f*stride*cos(step*2),0);
        if(bones){
            box(0,8,.8f,1,6,1,c);for(int k=0;k<4;k++)box(0,6+k*1.3f,0,4.4f,.71f,2.6f,c);
        }else{
            box(0,7.93f,0,4.65f,5.86f,3,c);box(0,6,0,4.91f,.82f,3.32f,d);
            box(0,6,-1.8f,1.04f,.86f,.4f,GOLD);box(0,10,-1.52f,2.27f,1,.42f,a);
            if(n.equals("human")||n.equals("elf")||n.equals("orc")){
                at(0,8,-1.57f);z(-.69f);box(0,0,0,.75f,5.95f,.32f,0x814024);end();
            }
            if(mage||king)box(0,6,1.83f,5.11f,8.84f,.8f,d);
            if(mage)box(0,4.3f,0,5.34f,4,3.62f,c);
        }
        costume();
        for(int i:SIDES){
            at(i*3.12f,10.24f,0);
            float swing=(i==1?bite*1.93f:bite*.48f);
            if(golem)swing=attack<.37f?attack*6.9f:Math.max(0,2.55f-(attack-.37f)*8);
            if(mage)swing=cast*(i==1?.44f:1.51f);
            x((f.zombie()?1.37f:0)-i*stride*sin(step)*.72f+swing);
            z(i*(.09f+.04f*breath));
            float w=bones?1:1.86f;
            box(0,-1.46f,0,w,3.55f,w,c);box(0,-4,0,w*.9f,2.1f,w*.91f,a);
            if(golem){box(i*.65f,0,0,3.95f,3.8f,4,c);box(i*.66f,-3.8f,0,3.5f,3.38f,3.3f,a);}
            if(i==1)tool();
            if(mage&&i==1){
                box(.65f,0,-1,.54f,12,.54f,0x744323);
            }
            end();
            if(wings){
                at(i*1.5f,10,1.61f);y(-i*(.83f+.57f*sin(t*(n.equals("fairy")?1.22f:.32f))));
                for(int k=0;k<4;k++)box(i*(1+k*1.42f),.61f*k,0,1.58f,6-k,.68f,n.equals("angle")?BONE:c);
                end();
            }
        }
        at(0,13.2f,-.52f*bite);y(look);x(-bite*.38f+.045f*breath);
        box(0,0,0,5.28f,5,4.91f,a);eyes(1.32f,.03f,-2.49f);
        if(!bones)box(0,-1.21f,-2.48f,1.19f,.24f,.19f,mix(a,INK,46));
        if(bones||n.equals("necromancer"))box(0,-1.41f,-2.47f,2.41f,.68f,.31f,INK);
        if(!bones&&!n.equals("alien")){
            int hair=n.equals("human")?0x622f1c:n.equals("elf")?0xf6ce6b:d;
            box(0,2.19f,0,5.61f,1.24f,5.18f,hair);box(0,.64f,2.19f,5.51f,3.4f,1,hair);
            for(int i:SIDES)box(i*2.53f,.99f,0,.49f,1.9f,5.09f,hair);
            box(-1.61f,1.49f,-2.42f,1.43f,.76f,.44f,hair);
        }
        for(int i:SIDES)switch(n){
            case "elf"->{at(2.7f*i,.32f,0);z(i*.44f);box(i*.64f,0,0,2,1.1f,1,a);end();}
            case "orc"->box(1.38f*i,-1.44f,-2.62f,.67f,1.72f,.63f,BONE);
            case "demon","cold_one","druid","crystal_golem"->horn(i,2.45f,1.82f,2.87f,n.equals("demon")?INK:a);
            case "alien"->box(i*1.2f,.13f,-2.48f,1.57f,2,.35f,INK);
            case "liliar","lemon_man","garlic_man","fire_elemental"->horn(i,2.5f,.72f,1.7f,n.equals("fire_elemental")?a:0x659337);
        }
        if(n.equals("dwarf")||mage)box(0,-2,-2.2f,3.8f,2.8f,1.25f,n.equals("dwarf")?0xbb5019:BONE);
        if(mage||n.equals("plague_doctor")||n.equals("acid_gentleman")){
            box(0,2.44f,0,7,.65f,6.71f,c);box(0,3.64f,0,4,2.18f,4,d);
            if(mage)box(.47f,5.1f,0,2,1.47f,2,c);
            if(n.equals("plague_doctor"))box(0,-.97f,-3.72f,1.24f,1.31f,3.17f,BONE);
        }
        if(n.equals("bandit"))box(0,-1.41f,-2.36f,5.32f,1.81f,.77f,0x932129);
        headdress();
        end();end();
    }
    void cap(float h){
        box(0,h,0,9.4f,1.7f,8.7f,RED);box(0,h+1.21f,0,6.41f,1.5f,6,BONE);
        for(int i:SIDES)box(i*2,h,-4.4f,1,1,.39f,BONE);
    }
    void costume(){
        switch(n){
            case "elf" -> {
                box(-1.9f,9,2.32f,1.72f,6.4f,1.6f,0x7c4829);
                for(int k=0;k<3;k++)box(-2.5f+k*.56f,12,2.4f,.23f,3+k*.4f,.25f,BONE);
            }
            case "orc","dwarf" -> {
                for(int i:SIDES){
                    box(i*3.1f,10.32f,0,2.58f,1.9f,3.31f,n.equals("orc")?d:0x8393a3);
                    if(n.equals("orc"))horn(i,11,3,1.8f,BONE);
                }
            }
            case "cold_one" -> {
                for(int i:SIDES)for(int k=0;k<3;k++)horn(i,9+k,2.5f+k*.51f,2.2f+k*.49f,0x89dbff);
                orbit(4+cast*2,3+cast*6,.48f+cast*.5f,6,0xafedff);
            }
            case "fire_elemental" -> {
                for(int i:SIDES)fire(i*3.19f,9,0,1.21f);
                orbit(3.3f,4+cast*5,.6f,5,GOLD);
            }
            case "angle" -> {
                for(int i:SIDES)for(int k=0;k<4;k++)
                    box(i*(3.1f+k),7+k+sin(.26f*t),2,1.29f,4,.88f,0xfffcf2);
            }
            case "demon" -> {
                at(0,6,1);x(.5f);
                for(int k=0;k<7;k++){x(-.23f);y(.18f*sin(t*.18f+k*.45f));box(0,0,.68f,.85f,.81f,1.61f,a);s.translate(0,0,1.27f);}
                fire(0,0,0,.61f);end();
            }
            case "fairy" -> orbit(3.7f,8+breath,.49f,6,0xffdf95);
            case "plague_doctor" -> {box(2,6,-1.58f,1.8f,2,1,0x935434);glow(2,6,-2.1f,.69f,0x8cfa76);}
            case "tumor_monster_unit","greg" -> tendrils(8,2.2f,n.equals("greg")?2:4);
            case "assimilator" -> {box(0,8,2,4.7f,5,2.3f,d);for(int i:SIDES)box(3*i,11,0,2.5f,1.88f,2.55f,c);}
            case "necromancer","druid","white_mage","evil_mage" -> {
                if(cast>0)orbit(3+4*attack,2+attack*8,cast,8,spellColor());
                if(n.equals("necromancer"))for(int i:SIDES){
                    at(i*4,11+cast*3+.57f*sin(t*.18f+i),-cast*4);box(0,0,0,2,2,2,BONE);
                    for(int k:SIDES)glow(k*.49f,0,-1,.43f,0xc657ff);end();
                }
            }
        }
    }
    void tendrils(float h,float depth,int pairs){
        for(int i:SIDES)for(int k=0;k<pairs;k++){
            at(i,h+k,depth);z(i*(.7f+.32f*k));x(-cast-.15f);
            for(int j=0;j<5;j++){
                x(.24f*sin(.2f*t+.8f*j+k)-.1f);z(.21f);
                box(0,-.8f,0,.85f,1.84f,.76f,j==4?a:c);s.translate(0,-1.52f,0);
            }end();
        }
    }
    int spellColor(){return switch(n){
        case "necromancer"->0xcf69fa;case "druid"->0x80ec71;case "evil_mage"->0xff411b;default->0x90f4ff;
    };}
    void tool(){
        at(.55f,-4,-1.2f);
        switch(n){
            case "orc","dwarf"->{
                box(0,1,0,.56f,7,.56f,0x693b26);
                box(0,4,0,1.46f,2.2f,3.6f,0x8793a2);
                if(n.equals("orc"))box(0,4,-2,.66f,3.44f,.96f,BONE);
            }
            case "bandit"->{box(0,1,0,1.17f,.37f,2.47f,GOLD);box(0,3,0,.41f,4,1.19f,0xb9cedc);}
            case "demon"->{
                box(0,1,0,.46f,10,.58f,INK);box(0,6,0,.58f,.5f,3,RED);
                for(int k=-1;k<=1;k++)box(0,7,k*1.32f,.52f,k==0?3.64f:2.4f,.52f,GOLD);
            }
            case "assimilator","alien"->{box(0,.48f,0,1.49f,2.51f,1.48f,INK);glow(0,1.92f,0,1.07f,a);}
            case "acid_gentleman"->{box(0,0,0,.57f,6,.57f,d);glow(0,3,0,1,GOLD);}
            case "white_mage","evil_mage","necromancer","druid" -> {
                at(0,10,0);y(t*.1f);
                for(int i:SIDES)horn(i,-1.51f,.81f,n.equals("druid")?3.3f:2.23f,n.equals("evil_mage")?INK:GOLD);
                glow(0,.21f,0,1.57f+cast*1.31f,spellColor());end();
            }
        }end();
    }
    void headdress(){
        switch(n){
            case "dwarf"->{box(0,2,0,6.15f,2,5.8f,0x768998);box(0,1.95f,-3,1,1.46f,.66f,GOLD);}
            case "elf"->box(0,-1.26f,2.62f,5.62f,5.47f,.95f,0xf0bb59);
            case "alien"->{box(0,2,0,6,2.3f,5.31f,a);for(int i:SIDES){horn(i,2,1.51f,2.5f,c);glow(i*2.3f,4.1f,1,1,0x99ff43);}}
            case "greg"->{box(0,1,-2.48f,4,3.4f,.62f,BONE);box(0,1,-2.9f,2,2.52f,.42f,INK);glow(0,1,-3.12f,.72f,GOLD);}
            case "angle"->orbit(2.91f,4.1f,.82f,16,GOLD);
            case "fairy"->{for(int i:SIDES)horn(i,2,1.28f,2.17f,GOLD);box(0,1.82f,3.83f,3,3,3,0xfacc46);}
            case "demon"->{for(int i:SIDES)box(i*1.31f,-1.45f,-2.63f,.51f,1.2f,.56f,BONE);}
            case "plague_doctor"->{for(int i:SIDES)box(i*1.34f,.09f,-2.56f,1.62f,1.51f,.56f,INK);}
            case "evil_mage"->{horn(-1,3,1,3.8f,INK);horn(1,3,1,3.8f,INK);glow(0,3,-2.31f,1.03f,RED);}
            case "white_mage"->{box(.86f,6.4f,0,1.32f,1.35f,1.43f,c);box(0,3,0,4.47f,.5f,4.36f,GOLD);}
            case "druid"->{for(int i:SIDES)for(int j=0;j<3;j++)horn(i,j+3,2+j*.48f,2.65f,0x944521);}
            case "skeleton"->{for(int k=-1;k<=1;k++)box(k,-1.95f,-2.53f,.71f,.9f,.43f,BONE);}
            case "mush_unit"->cap(3);
            case "fire_elemental"->fire(0,2,0,1.7f);
            case "assimilator"->{box(0,.24f,-2.68f,5.65f,1.4f,.73f,INK);glow(1.86f*sin(.25f*t),.24f,-3.1f,.83f,RED);}
            case "lemon_man"->{box(0,2.37f,0,4.76f,2.33f,4.72f,a);box(1.5f,4,0,3.27f,.8f,1.8f,0x578a23);}
            case "garlic_man"->{for(int i:SIDES)box(i*2.42f,-.37f,0,2.18f,4.15f,4.5f,BONE);box(0,3,0,2,2.54f,2,BONE);}
            case "liliar"->{for(int i:SIDES)for(int k=0;k<3;k++){at(i*2,1,k-1);z(-i*(k+.9f)*.53f);box(0,1,0,1.83f,4,1.3f,a);end();}}
            case "candy_man"->{for(int i:SIDES)horn(i,1.01f,3.1f,2.91f,BONE);for(int k=-2;k<=2;k++)box(k*1.13f,2.2f,0,1.1f,1.4f,5.52f,k%2==0?c:BONE);}
            case "acid_gentleman"->{box(0,5,0,4.31f,2.66f,4.37f,d);box(0,3.35f,0,4.45f,.52f,4.55f,a);}
        }
    }
    // Torso width, depth, length, legs, paw width, head, muzzle, ears, tail.
    record Shape(float width,float depth,float length,float leg,float paw,float skull,
                 float snout,float ear,float tail,float tuft){}
    static final java.util.Map<String,Shape> shapes=java.util.Map.ofEntries(
        java.util.Map.entry("fox",new Shape(6.8f,5f,12f,5.4f,1.6f,6.2f,2.8f,3f,9f,3.8f)),
        java.util.Map.entry("buffalo",new Shape(10f,8f,14f,5.4f,2.6f,7.4f,2.3f,1.1f,5f,1.1f)),
        java.util.Map.entry("hyena",new Shape(7.7f,6f,12f,6.4f,2f,6f,3f,2.2f,5f,2f)),
        java.util.Map.entry("monkey",new Shape(6f,5.8f,8.6f,5.9f,1.8f,6.5f,1f,1f,11f,.85f)),
        java.util.Map.entry("rhino",new Shape(10f,8f,16f,5f,3.2f,7.8f,4f,1.4f,4f,.74f)),
        java.util.Map.entry("dog",new Shape(7f,5.3f,11f,6f,1.9f,6.7f,2.5f,3.2f,6f,1.6f)),
        java.util.Map.entry("wolf",new Shape(7.7f,6.1f,13f,6.2f,2.15f,6.5f,3.4f,2.5f,7f,2.6f)),
        java.util.Map.entry("bear",new Shape(10.6f,9f,14.3f,4.9f,3.34f,7.8f,2.3f,1.4f,2f,1.8f)),
        java.util.Map.entry("rabbit",new Shape(7.2f,6.3f,9f,4.1f,1.74f,6.6f,.78f,5.9f,2.2f,2.8f)),
        java.util.Map.entry("cat",new Shape(6.4f,5.3f,10f,5.3f,1.66f,6.9f,.63f,2.6f,8f,1.2f)),
        java.util.Map.entry("raccoon",new Shape(7.8f,6.1f,11.2f,4.9f,2.16f,6.9f,1.8f,1.8f,7.3f,3.2f)),
        java.util.Map.entry("unicorn",new Shape(7.7f,5.4f,13f,7.5f,1.66f,5.3f,3.67f,1.6f,8f,2.35f)),
        java.util.Map.entry("rat",new Shape(7f,6f,10f,3.3f,1.43f,6f,2.3f,2.6f,10f,.68f)),
        java.util.Map.entry("sheep",new Shape(9f,6.4f,12f,5.4f,1.9f,6.4f,1.4f,1f,2f,1.84f)),
        java.util.Map.entry("cow",new Shape(8.5f,6.7f,14.5f,5.88f,2.3f,7f,1.7f,1.1f,6f,.8f)),
        java.util.Map.entry("armadillo",new Shape(8.8f,6.8f,13.5f,4.1f,2f,5.6f,2.73f,2.12f,6.5f,1.25f)),
        java.util.Map.entry("alpaca",new Shape(7.2f,5.1f,10f,6f,1.72f,5.3f,1.8f,2.1f,3f,2.2f)),
        java.util.Map.entry("capybara",new Shape(9.6f,7.5f,13.6f,4.42f,2.3f,7.6f,3.2f,1f,1f,1.22f)),
        java.util.Map.entry("goat",new Shape(7.6f,5.9f,11.92f,5.2f,1.64f,6.2f,1.9f,1.64f,3f,1.86f)),
        java.util.Map.entry("fire_elemental_horse",new Shape(8.45f,6f,13.8f,7.28f,1.86f,5.4f,3.51f,1.38f,7.6f,2f)),
        java.util.Map.entry("mush_animal",new Shape(9.1f,5.7f,10.3f,4.2f,1.9f,6.8f,.84f,1.2f,4f,1.5f)),
        java.util.Map.entry("tumor_monster_animal",new Shape(9.6f,7.1f,11.5f,5.27f,2.5f,7.5f,3.43f,1.4f,5f,1.8f))
    );
    void beast(){
        var b=shapes.get(n);
        boolean horse=n.equals("unicorn")||n.equals("fire_elemental_horse"),rabbit=n.equals("rabbit");
        float gait=step*(rabbit?1.38f:1), lift=Math.abs(sin(gait))*stride;
        float h=b.leg,front=b.length*.333f;
        if(rabbit)s.translate(0,lift*3,0);
        if(horse||n.equals("bear")){s.translate(0,0,front);x(.44f*cast);s.translate(0,0,-front);}
        if(n.equals("rhino")||n.equals("buffalo"))s.translate(0,0,-2*cast);
        for(int i:SIDES)for(int j:SIDES){
            boolean rear=j>0;
            float w=b.paw*(rabbit&&rear?1.62f:1);
            at((b.width-w)*.44f*i,h,j*front);
            float beat=stride*sin(gait+(horse?i*.61f:0))*(horse||rabbit?j:i*j);
            x(beat*.62f+(horse&&!rear?cast*.94f:0));
            box(0,-h*.19f,0,w*1.14f,h*.73f,w*1.3f,n.equals("sheep")?a:c);
            s.translate(0,-h*.53f,0);x(.35f*Math.abs(beat)*(rear?-1:1));
            box(0,-h*.18f,0,w*.86f,h*.46f,w*.91f,f.zombie()&&i==1?BONE:c);
            box(0,-h*.37f,-w*.17f,w,h*.21f,w*(rabbit?1.86f:1.27f),d);
            if(n.equals("bear"))for(int k=-1;k<=1;k++)box(k*.83f,-h*.42f,-w*.82f,.46f,.55f,1.1f,BONE);
            end();
        }
        at(0,h+b.depth*.4f+breath*.13f+lift*.31f,0);
        box(0,0,0,b.width,b.depth,b.length,c);
        box(0,-b.depth*.38f,-.4f,b.width*.86f,b.depth*.35f,b.length*.84f,mix(c,a,35));
        switch(n){
            case "sheep"->box(0,.45f,0,10.3f,7.9f,13.74f,c);
            case "wolf","buffalo"->box(0,1,-front,b.width+1.6f,b.depth+1.7f,5.37f,d);
            case "tumor_monster_animal"->tendrils(2,2,3);
            case "cow","hyena"->{for(int i:SIDES)for(int k=0;k<3;k++)box(i*b.width*.5f,k%2,3-k*3,.45f,2+k%2,n.equals("cow")?2.66f:1.3f,a);}
            case "armadillo"->{for(int k=0;k<6;k++)box(0,1,k*2.18f-5.4f,9.6f,7.6f,1.88f,d);}
            case "cat"->{for(int k=-1;k<=1;k++)box(0,1.9f,k*2,6.68f,1.95f,1,d);}
        }
        at(0,1,b.length*.47f);
        x(switch(n){case "cat","monkey","goat"->-1.22f;case "cow","buffalo","unicorn","fire_elemental_horse"->1.07f;case "dog","fox"->-.38f;default->.38f;});
        int count=b.tail>3?6:1;
        float seg=b.tail/count;
        for(int k=0;k<count;k++){
            y((n.equals("dog")?.41f:.11f)*sin(t*(n.equals("dog")?.45f:.16f)-k*.55f));
            if(n.equals("monkey"))x(-.56f);if(n.equals("cat"))x(.18f);
            float w=b.tuft*(k==count-1?.81f:1);
            box(0,0,seg*.5f,w,w,seg+.19f,n.equals("raccoon")&&k%2==0?INK:k>=count-2?a:c);
            if(n.equals("fire_elemental_horse")&&k%2==0)fire(0,0,0,1);
            s.translate(0,0,seg);
        }end();
        float neck=horse?4.3f:n.equals("alpaca")?5.1f:0;
        if(neck>0){
            box(0,neck*.61f,-front,4.3f,neck+2.4f,4,c);
            if(horse)for(int k=0;k<5;k++){
                if(n.equals("unicorn"))box(0,1+k,-front+2+k*.31f,2,2,2.3f,a);
                else fire(0,k+1,-front+2,.98f);
            }
        }
        at(0,neck+(neck>0?.12f:n.equals("rhino")?-.4f:1.65f),-b.length*.54f-bite*1.21f);
        y(look);x(-.52f*bite+.067f*breath);
        animalHead(b);
        end();end();
    }
    void animalHead(Shape b){
        float w=b.skull*.5f,l=b.snout;
        boolean rat=n.equals("rat"),dog=n.equals("dog"),rabbit=n.equals("rabbit");
        int skin=n.equals("sheep")?a:c;
        box(0,0,0,w*2,w*1.76f,5.58f,skin);
        if(n.equals("raccoon"))box(0,.49f,-2.84f,w*2.07f,1.74f,.38f,a);
        eyes(w*.61f,.54f,-3.03f);
        box(0,-1,-2.7f-l*.5f,w*1.21f,2.41f,l+.41f,n.equals("cow")?0xe49e96:mix(skin,BONE,46));
        box(0,-.63f,-3-l,w*.49f,.83f,.45f,rat||rabbit?0xe99796:INK);
        for(int i:SIDES){
            at(i*w*.76f,w*.68f,0);
            z(i*(dog?2.72f:n.equals("monkey")?-1.47f:-.32f)+.11f*sin(t*.22f+i));
            float ew=rat?2.74f:dog?2.18f:1.61f;
            box(0,b.ear*.42f,0,ew,b.ear+.43f,1.54f,skin);
            if(rabbit||rat||n.equals("fox")||n.equals("cat"))box(0,b.ear*.46f,-.84f,ew*.65f,b.ear*.69f,.3f,rat||rabbit?0xffad9e:INK);
            end();
            switch(n){
                case "buffalo"->{box(i*4.1f,1,0,4.8f,1.8f,2,BONE);horn(i,1,5.61f,3,BONE);}
                case "goat","cow"->horn(i,1.9f,2.8f,n.equals("cow")?2.41f:4.21f,BONE);
                case "cat","rat","raccoon"->{for(int k=0;k<2;k++)box(i*2.89f,-1+k*.54f,-3.12f-l,3.44f,.16f,.19f,BONE);}
                case "monkey"->box(i*3,.5f,-.89f,2,2.5f,.74f,a);
                case "wolf","fox"->box(i*2.78f,-1.2f,-1.3f,2.38f,1.88f,3.53f,a);
                case "bear","hyena"->box(i*1.56f,-2.09f,-3.5f,.61f,1.34f,.7f,BONE);
            }
        }
        switch(n){
            case "goat"->box(0,-3,-3.22f,2.31f,2.93f,1.71f,a);
            case "dog"->{box(0,-2.48f,.63f,6.1f,1.12f,5.58f,RED);box(0,-3.4f,-2.1f,1.46f,1.26f,.51f,GOLD);}
            case "unicorn","rhino"->{
                at(0,n.equals("rhino")?0:2,-l-1.48f);x(-.47f);
                for(int k=0;k<4;k++)box(0,k+.55f,0,1.81f-k*.4f,1.12f,1.81f-k*.4f,k%2==0?BONE:a);
                if(n.equals("unicorn"))glow(0,4.23f,0,.61f+cast,0xffdcff);
                end();
            }
            case "mush_animal"->cap(3);
            case "alpaca"->box(0,2,0,6,2.32f,5.94f,a);
            case "fire_elemental_horse"->fire(0,2,0,1.2f);
        }
    }
    void townsfolk(){
        int uniform=mix(d,0x254975,69);
        for(int i:SIDES){
            at(i*1.32f,5,0);x(i*stride*sin(step)*.78f);
            box(0,-2,0,2.18f,4.3f,2.2f,uniform);box(0,-4.29f,-.27f,2.27f,1.42f,2.91f,d);end();
        }
        at(0,7.9f+stride*.24f*cos(2*step)+.13f*breath,0);
        box(0,0,0,5.44f,6,3.8f,uniform);box(0,-1.37f,0,5.8f,.86f,4.08f,0x683723);
        box(0,-1.36f,-2.18f,1.28f,1.16f,.52f,GOLD);
        box(0,2.46f,0,6.07f,1.4f,4.36f,0xb9312e);box(-1.46f,1,-2.1f,1.36f,3.25f,.41f,0xd84a39);
        switch(n){
            case "turtle","beetle","armadillo"->{
                box(0,0,2.6f,7,7,2.67f,d);
                for(int k=-1;k<=1;k++)box(0,k*1.81f,3.91f,n.equals("beetle")?5:6,1.51f,1.41f,c);
            }
            case "scorpion"->{at(0,0,1);stinger();end();}
            case "penguin","chicken"->box(0,0,-1.9f,3,3,.42f,BONE);
            case "snake","crocodile","piranha","seal"->{
                at(0,-2,1);x(.55f);
                for(int k=0;k<4;k++){y(.21f*sin(t*.21f-k));box(0,0,1,3-k*.44f,2,2.4f,c);s.translate(0,0,1.95f);}end();
            }
        }
        for(int i:SIDES){
            at(3.55f*i,2,0);z(.13f*i);x((f.zombie()?1.1f:0)-i*sin(step)*stride*.69f+(i==1?1.75f:.39f)*bite);
            box(0,-.81f,0,2.2f,2.56f,2.6f,uniform);
            if(n.equals("crab")||n.equals("scorpion")){
                box(0,-3.44f,0,2.28f,3,3,c);box(0,-5.15f,-1,1.37f,2,1,a);
                at(0,-4,1);x(.39f+cast*.6f);box(0,-1,0,1.28f,2.1f,1,c);end();
            }else box(0,-3.53f,0,1.85f,3.3f,n.equals("penguin")?3.3f:1.89f,c);
            end();
        }
        at(0,5.33f,-.45f);y(look);x(-.37f*bite+.06f*breath);
        if(f.rig()==Bestiary.Rig.BEAST){s.scale(.87f,.87f,.87f);animalHead(shapes.get(n));}
        else{
            box(0,0,0,6,5.41f,5.71f,c);eyes(1.6f,.42f,-2.87f);
            switch(n){
                case "chicken","penguin"->{box(0,-.72f,-3.56f,3,1.2f,2,GOLD);if(n.equals("chicken"))box(0,3.21f,0,1.4f,1.91f,4,RED);}
                case "crab"->{for(int i:SIDES){box(i*2,2.64f,0,.48f,3,.6f,c);box(i*2,4,0,1.51f,1.6f,1.6f,INK);}}
                case "scorpion"->{for(int i:SIDES)box(i,-2.26f,-3,.63f,2.6f,1,BONE);}
                case "beetle"->{box(0,2.41f,-2.6f,1,4,1.2f,a);box(0,4.5f,-3.51f,1,1,3,a);}
                case "seal"->{box(0,-1,-3.3f,4.22f,2,1.62f,a);box(0,-.5f,-4.32f,1.28f,.86f,.55f,INK);}
                case "frog"->{for(int i:SIDES)box(i*1.86f,2.6f,-1,2.65f,1.75f,2.6f,c);box(0,-1,-2.91f,5.76f,.51f,.43f,RED);}
                case "piranha"->{box(0,2.81f,0,.82f,2.6f,4,a);for(int k=-2;k<=2;k++)box(k,-1.46f,-3,.66f,1.04f,.45f,BONE);}
                case "crocodile"->{box(0,-1,-4.43f,5,1.87f,4,a);for(int i:SIDES)box(i*2,-2,-5.84f,.62f,1.66f,.62f,BONE);}
                case "snake"->{box(0,-1.21f,-3.94f,.47f,.32f,3.11f+sin(.38f*t),RED);box(0,0,2,9,6,2,a);}
                case "turtle"->box(0,-1.74f,-2.98f,4,1.42f,1.26f,a);
            }
        }
        end();end();
    }
    void stinger(){
        x(-.47f-bite*.91f);
        for(int k=0;k<6;k++){
            x(-.51f+.07f*sin(.17f*t-k*.5f));
            box(0,0,1.13f,2.29f-k*.15f,2.26f-k*.15f,2.5f,k==5?a:c);s.translate(0,0,2.24f);
        }
        x(-.7f);box(0,0,1.33f,.84f,.85f,3.33f,a);
    }
    void low(){
        boolean croc=n.equals("crocodile"),frog=n.equals("frog"),shell=n.equals("turtle");
        if(frog)s.translate(0,Math.abs(sin(step))*stride*5,0);
        if(shell||n.equals("seal"))s.translate(0,cast,-cast*3);
        if(n.equals("seal")){
            s.translate(0,-2+Math.abs(stride*sin(step))*1.4f,0);
            for(int i:SIDES){
                at(i*5,6,0);z(i*(-.27f+stride*.48f*sin(step)));
                box(i*4,0,0,9,2.1f,5,a);end();
            }
        }else legs(6,5,5,4,a);box(0,7,0,13,8,croc?24:16,c);
        if(shell){box(0,10,0,16,5,17,d);box(0,13,0,12,3,13,c);}
        if(!frog&&!shell){
            at(0,7,8);for(int k=0;k<4;k++){y(.21f*sin(t*.21f-k*.61f));box(0,0,3,10-2*k,6-k,7,c);s.translate(0,0,5);}end();
        }
        if(frog)for(int i:SIDES){box(i*4,12,-8,4,4,4,c);box(i*4,13,-10,2,2,.6f,eye);}
        if(croc)for(int j=-4;j<5;j++)box(0,11,j*2.44f,2,3,1.71f,d);
        at(0,9,croc?-14:-8+(shell&&hurt?5:0));y(look);box(0,0,0,10,7,8,a);if(!frog)eyes(3,2,-4);
        if(croc){
            box(0,0,-7,8,3,9,c);x(-.61f*bite);
            box(0,-3,-7,8,2.76f,9,a);
            for(int i:SIDES)for(int k=0;k<4;k++)box(i*3.7f,-1,k*2-10,.74f,2,.74f,BONE);
        }
        if(frog)box(0,-1,-4-bite*4,1.58f,1,bite*8+.3f,0xff8888);
        end();
    }
    void bird(){
        boolean tall=n.equals("ostrich"),hen=n.equals("chicken");
        if(n.equals("penguin"))z(stride*.22f*sin(step));
        if(tall){box(0,9,4,5,3,6,d);box(0,12,-3,2.66f,7,2.5f,a);}
        for(int i:SIDES){
            at(i*1.92f,5,0);x(stride*sin(step)*i*.92f);
            box(0,-2,0,1,4.5f,1,GOLD);box(0,-4.5f,-.76f,2.1f,1,3.1f,GOLD);end();
        }
        at(0,7.25f+breath*.16f,0);box(0,0,0,7.43f,7,8,c);
        box(0,-.41f,-3.7f,5.82f,5.52f,1,hen?BONE:a);
        for(int i:SIDES){
            at(i*3.8f,2,0);z(i*(.21f+(air?1.12f+.89f*sin(t):stride*.41f)));box(0,-2,0,1.36f,5,6,d);end();
        }
        if(tall)box(0,3,-3,2,7,2,a);
        at(0,tall?7:5.55f,-3);y(look);x(-bite-.18f*stride*sin(step));
        box(0,0,0,5,5,4.7f,tall?a:c);eyes(1.32f,.24f,-2.45f);
        box(0,-.67f,-3,2.74f,1.39f,2.1f,GOLD);
        if(hen){box(0,3,0,1.42f,1.8f,3,a);box(0,-1.92f,-2.51f,1.32f,1.64f,1,a);}end();end();
    }
    void bug(){
        boolean wings=n.equals("bee")||n.equals("fly")||n.equals("butterfly");
        boolean claws=n.equals("crab")||n.equals("scorpion");
        if(n.equals("bee")){s.translate(0,2*cast,-3*cast);y(3.14f*cast);}
        else if(n.equals("butterfly"))z(6.283185f*attack);
        else if(!claws)s.translate(0,2*cast,-5*cast);
        if(n.equals("grasshopper"))s.translate(0,6*stride*Math.abs(sin(step)),0);
        at(0,wings?9+sin(t*.31f):7,0);
        box(0,0,2,10,7,12,c);box(0,.41f,-5,7,6,5,d);eyes(2,.81f,-7.52f);
        switch(n){
            case "fly"->{for(int i:SIDES)box(3*i,1,-6,4,5,5,a);}
            case "bee"->{box(0,0,9,2,2,4,INK);box(0,0,11,1,1,2,INK);}
            case "butterfly"->{for(int i:SIDES)horn(i,2,2,6,c);}
            case "grasshopper"->{for(int i:SIDES){at(i*4,0,3);x(.81f);box(0,4,0,2.6f,9,3,a);s.translate(0,8,0);x(-1.34f+stride*sin(step)*.6f);box(0,-6,0,1.17f,13,1.47f,c);end();}}
            case "beetle"->{box(0,4,1,11,3,11,a);box(0,6,-5,1.4f,7,1.6f,c);box(0,9,-7,1.51f,1.64f,5,c);}
            case "sand_spider"->{box(0,1,7,13,10,10,c);for(int i:SIDES){box(i*2,-2,-8,1.43f,4,1.25f,BONE);glow(i*3,2,-7.5f,1.21f,RED);}}
            case "ant_red"->{for(int i:SIDES)box(i*2,-1,-9,1.61f,2,4.76f,a);}
            case "ant_black"->box(0,0,6,11,9,8,c);
            case "ant_green"->{at(0,3,2);z(.76f);box(0,3,0,6,7,1,a);box(0,6.6f,0,3,2,1,a);end();}
            case "ant_blue"->{for(int i:SIDES)horn(i,3,3,5,a);box(0,4,3,1,4,7,a);}
            case "crab"->{box(0,2,0,14,5,12,c);for(int i:SIDES){box(i*3,5,-5,1,4,1,c);box(i*3,7,-5,2,2,2,eye);}}
        }
        if(n.equals("bee")||n.startsWith("ant_"))for(int k=0;k<2;k++)box(0,0,2+k*4,10.3f,7.28f,1.83f,a);
        for(int i:SIDES){
            for(int k=0;k<(claws||n.equals("sand_spider")?4:3);k++){
                at(i*4,0,k*2.8f-3);x(.59f*i*sin(step*1.72f+k*3)*stride);
                box(i*2,0,0,5,1.23f,1.2f,d);box(i*4,-3,0,1.2f,7,1.22f,c);end();
            }
            if(wings){
                at(i*2,3,0);z(i*(.45f+.72f*sin(t*1.74f)));
                box(i*4,0,0,9,.53f,7,n.equals("butterfly")?a:0xb4ebff);
                if(n.equals("butterfly")){box(i*9,0,-1,4,.7f,10,d);box(i*8,.46f,-2,3,.46f,4,a);}end();
            }else if(claws){
                at(i*5,1,-5);y(-i*(.36f-bite*.72f));
                box(0,0,-2,4,4,6,a);box(i,0,-6,2,3,3,c);box(-i*1.37f,0,-6,1,3,3,c);end();
            }else horn(i,2,2.6f,4,a);
        }
        if(n.equals("scorpion")){
            at(0,1,6);stinger();end();
        }
        end();
    }
    void snake(){
        if(n.equals("worm")){
            at(0,5+cast*3,-7-5*cast);
            for(int k=0;k<9;k++){
                float r=7-.31f*k;
                box(0,1.7f*sin(t*.35f-k),0,r,r,3.28f,k%2==0?a:c);s.translate(0,0,3);
            }end();return;
        }
        at(0,9,-6-bite*3);y(look*.42f);
        box(0,0,0,8,6,7,c);eyes(2,1,-3.63f);box(0,-1,-5,1,.41f,4+bite*3,RED);
        for(int k=0;k<9;k++){
            y(.32f*sin(t*.22f-k*.9f));
            s.translate(0,k<3?-2:0,3);box(0,0,0,5.8f-k*.44f,5-k*.41f,4,k%3==1?a:c);
            if(n.equals("fire_elemental_snake")&&k%2==0)fire(0,2,0,1.65f-.12f*k);
        }
        end();
    }
    void fish(){
        at(0,8+sin(t*.2f),0);y(.16f*sin(t*.4f));
        box(0,0,0,9,11,15,c);box(0,-4,-1,8,4,14,a);eyes(3,2,-7.6f);
        box(0,6,1,1.5f,4,7,a);
        at(0,-1,-6);x(-bite*.97f);box(0,-2,-2,8,3,5,a);
        for(int k=-2;k<=2;k++)box(k*1.49f,0,-4,.71f,2,1,BONE);end();
        for(int i:SIDES)box(i*5,0,0,3,1,5,a);
        at(0,0,7);y(.69f*sin(t*.59f));box(0,0,4,2,12,8,d);end();end();
    }
    void spirit(){
        float bounce=n.equals("jumpy_skull")?Math.abs(sin(.22f*t))*6-3:breath;
        at(0,8+bounce,0);y(look);
        switch(n){
            case "crystal_sword"->{
                y(t*.09f);z(attack<1?attack*6.283185f:0);x(-bite*1.56f);
                box(0,2,0,2.52f,9,1,c);box(0,7,0,1.34f,1.33f,1,c);
                box(0,-3,0,8,1.5f,2,a);box(0,-6,0,1.53f,5,1.5f,d);glow(0,-3,-1,1.52f,GOLD);
            }
            case "god_finger"->{
                box(0,4,0,9,7,6,c);box(-3,-3-bite,0,2.72f,9,3,c);box(-3,-6-bite,-1.51f,2,.99f,.5f,a);
                for(int k=0;k<3;k++)box(k*2.3f-.37f,1,-2,2.2f,4.56f-k*.69f,3,a);
                if(cast>0)orbit(5*attack,-7,.71f*cast,10,GOLD);
            }
            case "ghost"->{
                box(0,1,0,10,9,9,c);eyes(2.47f,1.53f,-4.53f);box(0,-1,-4.62f,4,1,.46f,d);
                for(int k=-2;k<=2;k++)box(k*1.92f,-4+sin(t*.34f+k),0,1.74f,4,5,a);
                for(int i:SIDES){at(i*5,2,0);x(.72f+cast);box(0,-2,0,2,5,2,c);end();}
            }
            default->{
                box(0,1,0,10,8,9,c);
                for(int i:SIDES){box(i*2.41f,1,-4.56f,3,3,.4f,INK);glow(i*2.42f,1,-4.82f,1.17f,a);}
                at(0,-2,0);x(-bite*.69f-.1f*breath);box(0,-2,-1,7,2,6,c);
                for(int k=-2;k<=2;k++)box(k*1.44f,-.91f,-3.55f,1,1.8f,1,BONE);end();
                if(n.equals("fire_skull"))for(int i=-1;i<=1;i++)fire(i*3,3,1,1.56f);
            }
        }end();
    }
    void blob(){
        float squash=.09f*breath+.19f*stride*sin(step)+.12f*bite;
        s.scale(1-squash*.5f,1+squash,1-squash*.5f);
        if(n.endsWith("_snail")||n.endsWith("_slug")){
            box(0,3,0,10,6,19,c);box(0,6,-6,9,6,7,c);
            for(int i:SIDES){
                at(i*2.67f,8,-8);z(.14f*sin(.23f*t+i)-i*.13f);box(0,2,0,.81f,6,.82f,d);
                box(0,5,0,2,2,2,BONE);box(0,5,-1,1.04f,1.32f,.5f,eye);end();
            }
            if(n.equals("lemon_snail")){
                box(0,9,3,11,11,12,a);box(0,14,3,8,4,8,c);
                for(int i:SIDES){box(i*5.61f,9,3,1,7,7,c);box(i*6,9,3,1,3,3,d);}
            }else for(int j=0;j<4;j++)fire(0,5,-2+j*3,2.4f-.3f*j);
            return;
        }
        box(0,5,0,11,10,11,c);box(0,11,1,9,6,9,a);eyes(3,7,-5.6f);
        switch(n){
            case "smore"->{box(0,8,0,12,3,12,a);box(0,13.9f,0,13,2,13,c);box(0,11,0,10.6f,3.4f,10.6f,BONE);}
            case "fire_elemental_blob"->fire(0,11,1,2.2f);
            case "acid_blob"->{for(int k=0;k<4;k++)glow(3*sin(k*3.5f),12+(t*.14f+k*1.4f)%6,3*cos(k*2),1.26f,a);}
            case "bioblob"->{tendrils(7,1,2);glow(0,9,-5.6f,3,0x99ffea);}
        }
    }
    void plant(){
        legs(2,4,1.48f,2,c);at(0,4,0);z(.08f*breath);x(-.36f*bite);
        box(0,3,0,4,7,4,c);box(0,7,0,11,8,10,n.equals("lil_pumpkin")?c:a);eyes(2,7,-5.1f);
        switch(n){
            case "living_plants"->{
                box(0,4,0,5,8,5,c);box(0,11,0,8,4,7,a);
                for(int i:SIDES){
                    at(i*2,5,0);x(.32f+cast*1.3f);z(i*.87f);
                    for(int k=0;k<4;k++){z(-i*.21f);box(0,-1,0,1.51f,2.62f,1.52f,c);s.translate(0,-2,0);}
                    box(0,0,0,4,3,4,a);end();
                }
            }
            case "flower_bud"->{for(int i:SIDES){at(i*3,6,0);z(-i*(.55f+.45f*breath));box(0,3,0,4,8,7,a);end();}box(0,11,0,4,4,4,GOLD);}
            case "garl"->{for(int k=-1;k<=1;k++)box(k*4,6,0,5,7,9,c);box(0,11,0,3,5,3,a);}
            case "lil_pumpkin"->{box(0,11.83f,0,2,2,2,0x496525);for(int i:SIDES)box(i*4,7,0,4,9,9,0xcb5d10);box(0,5,-5,5,.6f,.64f,INK);}
        }end();
    }
    void ship(){
        boolean trader=n.equals("boat_trading"),fisher=n.equals("boat_fishing");
        z(.06f*breath);
        box(0,3,0,14,5,26,c);box(0,5.2f,0,16,1.6f,28,d);
        for(int k=0;k<3;k++)box(0,4+k*.61f,-14-2*k,12-k*3,4,3,c);
        for(int i:SIDES){
            box(i*7,6,0,1,2,28,c);
            for(int k=-1;k<=1;k++){
                at(i*7,5,k*7);y(i*stride*sin(step));z(-i*.21f);
                box(i*4,0,0,10,.58f,.84f,BONE);box(i*9,0,0,4,.81f,2,c);end();
            }
        }
        if(fisher){
            box(0,7,6,9,4,7,c);box(0,10,6,11,2,8,d);
            at(0,6,-6);x(-.76f);box(0,5,0,.71f,11,.68f,BONE);end();
        }else{
            box(0,11,0,1,13,1,c);
            for(int j=0;j<6;j++)box(0,8+j*1.39f,-1-sin(j*.53f),trader?14:14-j,1.5f,1,j%2==1&&trader?BONE:a);
            if(trader){
                for(int k=-1;k<=1;k++)box(k*4,8,9,3.71f,4,5,0xc68743);
                box(0,13,10,1,9,1,d);box(0,16,9,8,4,.6f,BONE);
            }else for(int i:SIDES)for(int k=-1;k<=1;k++)box(i*8,5,k*7,1,4,4,a);
            if(f.figure()!=null){
                box(0,7,-15,6,1.3f,6,GOLD);
                at(0,7.6f,-15);s.scale(.46f,.46f,.46f);new CreatureModels(this,f.figure()).draw();end();
            }
        }
    }
    void construct(){
        if(f.rig()==Bestiary.Rig.SHIP){ship();return;}
        if(n.equals("living_house")){
            legs(3,4,3,2.34f,d);at(0,4+stride*.51f*cos(2*step),0);z(.07f*stride*sin(step));
            box(0,4,0,10,8,10,c);box(0,3,-5,3,6,.4f,INK);
            at(-1.5f,3,-5);y(.14f+.97f*cast);box(1.5f,0,-.37f,3,6,.7f,d);end();
            for(int i=0;i<4;i++)box(0,8+i,0,13-i*3,1.2f,12,a);
            for(int i:SIDES)box(i*3,5,-5,2,2,.5f,GOLD);
            box(3,10,2,2,5,2,d);end();return;
        }
        if(n.equals("printer")){
            box(0,5,0,16,8,13,c);box(0,11,1,14,5,12,d);box(0,6,-6.48f,14,3,.68f,INK);
            box(0,5,-7,11,.34f,3+6*(1+breath)+cast*8,BONE);glow(5*sin(t*.31f),7,-7,1.22f,a);return;
        }
        at(0,8+breath,0);y(t*.1f);
        box(0,1,0,10,5,10,c);box(0,4,0,7,4,7,a);
        for(int j=0;j<8;j++){
            at(0,0,0);y(j*.7853982f);box(0,0,7,6,2.31f,4,d);
            glow(0,-.51f,9,1.19f,j%2==0?a:GOLD);end();
        }
        float beam=cast+.51f+.48f*sin(t*.14f);
        for(int k=0;k<4;k++)box(0,-2-k*beam,0,1+k*beam,.41f,1+k*beam,a);
        end();
    }
}
