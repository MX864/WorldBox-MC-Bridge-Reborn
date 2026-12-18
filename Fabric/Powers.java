package local.wbmc;

import net.minecraft.block.*;
import net.minecraft.entity.*;
import net.minecraft.entity.effect.*;
import net.minecraft.particle.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.*;
import net.minecraft.util.math.*;
import net.minecraft.world.World;
import org.joml.Vector3f;
import java.util.*;

final class Powers {
    enum Kind {
        atomic_bomb(27,46),czar_bomba(35,56),antimatter_bomb(30,48),bomb(10,32),grenade(6,21),
        tnt(7,29),tnt_timed(7,65),napalm_bomb(11,35),water_bomb(5,32),crab_bomb(6,38),santa_bomb(6,36),
        meteorite(12,42),heatray(2,14),lightning(0,1),acid(2,17),lava(1,16),tornado(6,135),earthquake(24,4),force(16,1),infinity_coin(0,1),grey_goo(0,1),crab_death(24,1);
        final int radius,duration;
        Kind(int r,int t){radius=r;duration=t;}
    }
    record Model(int dimension,Kind kind,double x,double y,double z,double top,int age,int duration){}
    static volatile List<Model> models=List.of();
    static final class Cast {
        final Atlas.Region r;
        final Kind kind;
        final int x,y,z,top;
        int age,pass;
        Cast(Atlas.Region r,Kind k,int x,int y,int z){
            this.r=r;kind=k;this.x=x;this.y=y;this.z=z;
            int ceiling=Math.min(r.world.getTopY()-1,y+(k==Kind.acid||k==Kind.lava?14:58));
            if(r.d==1)for(int j=y+2;j<ceiling;j++)if(!r.world.isAir(new BlockPos(x,j,z))){ceiling=j-1;break;}
            top=Math.max(y+1,ceiling);
        }
    }
    final ArrayList<Cast> casts=new ArrayList<>();
    final Link link;
    final Goo goo=new Goo();
    void pulse(Cast c){
        var w=c.r.world;BlockPos p=new BlockPos(c.x,c.y,c.z);
        if(c.kind==Kind.infinity_coin){
            List<LivingEntity> victims=new ArrayList<>();
            for(var e:w.iterateEntities())if(e instanceof LivingEntity a&&a.isAlive()&&!a.isPlayer()&&!(a instanceof WbUnit))victims.add(a);
            Collections.shuffle(victims);
            int count=victims.size()/2;
            for(int i=0;i<count;i++){
                var e=victims.get(i);particles(w,ParticleTypes.SOUL,e.getX(),e.getY(),e.getZ(),13,.6);
                e.kill();
            }
            BridgeView.message("弹指 · 当前维度消散 "+count+" 个已加载的 MC 生物");
            System.out.println("[WBMC] snap "+count+"/"+victims.size());
        }else{
            for(var e:w.getOtherEntities(null,new Box(p).expand(c.kind.radius),a->!a.isSpectator()&&a.isAlive())){
                Vec3d dir=e.getPos().subtract(c.x+.5,c.y,c.z+.5);
                double f=Math.max(0,1-dir.length()/c.kind.radius);
                if(f==0)continue;
                e.addVelocity(dir.normalize().multiply(2.6*f).add(0,f*(c.kind==Kind.earthquake?.63:1.2),0));e.velocityModified=true;
            }
        }
        w.playSound(null,p,SoundEvents.ENTITY_GENERIC_EXPLODE.value(),SoundCategory.BLOCKS,2.8f,.63f);
        particles(w,ParticleTypes.FLASH,c.x,c.y+1,c.z,4,1.3);
    }
    final ArrayDeque<Dig> work=new ArrayDeque<>();
    final EnumMap<Kind,Long> next=new EnumMap<>(Kind.class);
    static final DustParticleEffect RED=new DustParticleEffect(new Vector3f(1f,.06f,.015f),1.7f);
    static final DustParticleEffect GREEN=new DustParticleEffect(new Vector3f(.62f,1f,.04f),1.1f);
    record Dig(Atlas.Region r,BlockPos p,boolean heat){}
    Powers(Link link){this.link=link;}
    boolean start(Atlas.Region r,String type,int x,int z,long tick){
        if(r!=null)tick=r.world.getTime();
        Kind k;try{k=Kind.valueOf(type);}catch(Exception e){return false;}
        if(r==null||!r.loaded(x,z)||casts.size()>=16||work.size()>48000||next.getOrDefault(k,0L)>tick)return false;
        int y=r.floor(x,z)+1;
        if(y<=r.world.getBottomY()||!r.world.getWorldBorder().contains(new BlockPos(x,y,z)))return false;
        if(k==Kind.grey_goo){boolean ok=goo.start(r,x,z);if(!ok)BridgeView.message("灰色粘滞正在扩散或超出此存档的 12 区块限制");return ok;}
        next.put(k,tick+(k==Kind.infinity_coin?50:k==Kind.heatray?3:k==Kind.acid?4:k.radius>=10?52:10));
        Cast c=new Cast(r,k,x,y,z);casts.add(c);
        if(k.radius>=10)r.world.playSound(null,new BlockPos(x,y,z),SoundEvents.ENTITY_WITHER_SPAWN,SoundCategory.HOSTILE,1.4f,.83f);
        if(k==Kind.heatray)r.world.playSound(null,new BlockPos(x,y,z),SoundEvents.BLOCK_BEACON_ACTIVATE,SoundCategory.BLOCKS,1.4f,1.8f);
        System.out.println("[WBMC] launch "+k+" dimension="+r.d+" xyz="+x+","+y+","+z);
        return true;
    }
    static boolean removable(ServerWorld w,BlockPos p,boolean acid){
        if(p.getY()<w.getBottomY()||p.getY()>=w.getTopY()||!w.getWorldBorder().contains(p))return false;
        var s=w.getBlockState(p);
        return !s.isAir()&&s.getHardness(w,p)>=0&&(!acid||(!s.hasBlockEntity()&&s.getHardness(w,p)<5&&s.getFluidState().isEmpty()))
            &&s.getBlock().getBlastResistance()<1200;
    }
    static void particles(ServerWorld w,ParticleEffect fx,double x,double y,double z,int count,double size){
        w.spawnParticles(fx,x+.5,y,z+.5,count,size,size*.65,size,.055);
    }
    void carve(Cast c){
        var w=c.r.world;int r=c.kind.radius;
        for(int a=-r;a<=r;a++)for(int b=-r;b<=r;b++){
            int x=c.x+a,z=c.z+b;
            double norm=(a*a+b*b)/(double)(r*r);
            if(norm>1||!c.r.loaded(x,z))continue;
            int depth=(int)Math.ceil((1-norm)*r*.76);
            if(c.kind==Kind.earthquake){
                if(Math.abs(a-2*Math.sin(b*.8))>1.9)continue;depth=17;
            }
            int surface=c.kind==Kind.earthquake?c.r.floor(x,z)+1:c.y;
            for(int h=Math.min(w.getTopY()-1,surface+depth/2);h>=surface-depth;h--){
                if(work.size()>=145000)return;
                work.add(new Dig(c.r,new BlockPos(x,h,z),false));
            }
        }
    }
    void impact(Cast c){
        ServerWorld w=c.r.world;
        BlockPos p=new BlockPos(c.x,c.y,c.z);
        double x=c.x+.5,y=c.y+.25,z=c.z+.5;
        switch(c.kind){
            case lightning->{
                var bolt=EntityType.LIGHTNING_BOLT.create(w);
                if(bolt!=null){bolt.refreshPositionAfterTeleport(x,y,z);w.spawnEntity(bolt);}
            }
            case lava->w.setBlockState(p,Blocks.LAVA.getDefaultState());
            case water_bomb->{
                for(int a=-2;a<=2;a++)for(int b=-2;b<=2;b++){
                    BlockPos q=p.add(a,0,b);if(w.isAir(q))w.setBlockState(q,Blocks.WATER.getDefaultState());
                }
                particles(w,ParticleTypes.SPLASH,c.x,c.y,c.z,90,2);
            }
            case acid->{
                if(w.getBlockState(p).isReplaceable())w.setBlockState(p,Corrosion.ACID.getDefaultState());
                particles(w,GREEN,c.x,c.y,c.z,55,1);
                w.playSound(null,p,SoundEvents.BLOCK_FIRE_EXTINGUISH,SoundCategory.BLOCKS,1,1.6f);
            }
            case heatray,tornado->{}
            case earthquake->{pulse(c);carve(c);}
            case force,infinity_coin->pulse(c);
            default->{
                float strength=Math.min(8,c.kind.radius*.88f);
                w.createExplosion(null,x,y,z,strength,true,World.ExplosionSourceType.TNT);
                if(c.kind.radius>=5){
                    carve(c);
                    particles(w,ParticleTypes.FLASH,c.x,c.y,c.z,6,2);
                    particles(w,ParticleTypes.EXPLOSION_EMITTER,c.x,c.y+3,c.z,7,3);
                    for(var e:w.getEntitiesByClass(LivingEntity.class,new Box(p).expand(c.kind.radius*1.32),e->e.isAlive())){
                        Vec3d dv=e.getPos().subtract(x,y,z);
                        double intensity=Math.max(0,1-dv.length()/(c.kind.radius*1.32));
                        if(intensity<=0||e.isSpectator())continue;
                        e.damage(w.getDamageSources().explosion(null,null),(float)(intensity*55));
                        e.addVelocity(dv.normalize().multiply(intensity*1.85).add(0,intensity*.56,0));
                        e.velocityModified=true;
                    }
                }
                if(c.kind==Kind.napalm_bomb){
                    for(int i=0;i<68;i++){
                        int a=c.x+w.random.nextInt(15)-7,b=c.z+w.random.nextInt(15)-7;
                        BlockPos f=new BlockPos(a,c.r.floor(a,b)+1,b);
                        if(c.r.loaded(a,b)&&w.isAir(f)&&Blocks.FIRE.getDefaultState().canPlaceAt(w,f))w.setBlockState(f,Blocks.FIRE.getDefaultState());
                    }
                }
            }
        }
        if(link!=null)c.r.update(link,c.x,c.z,Math.min(12,c.kind.radius+1));
        System.out.println("[WBMC] impact "+c.kind+" terrain queue="+work.size());
    }
    boolean step(Cast c,List<Model> draw){
        var w=c.r.world;Kind k=c.kind;int t=++c.age,stop=k.duration;
        if(!c.r.loaded(c.x,c.z))return true;
        if(k==Kind.crab_death&&t==1){impact(c);return false;}
        if(t<=stop){
            double u=t/(double)stop;
            double h=c.top-(c.top-c.y)*u*u;
            double x=c.x+(k==Kind.meteorite?(1-u)*15:0);
            draw.add(new Model(c.r.d,k,x+.5,k==Kind.heatray?c.y-Math.min(14,t):h,c.z+.5,c.top,t,stop));
            if(k==Kind.heatray){
                int deep=c.y-t;
                for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++)if(i*i+j*j<=1)
                    work.add(new Dig(c.r,new BlockPos(c.x+i,deep,c.z+j),true));
                particles(w,RED,c.x,deep+1,c.z,15,.7);
                particles(w,ParticleTypes.FLAME,c.x,deep+1,c.z,14,.6);
                for(var ent:w.getEntitiesByClass(LivingEntity.class,new Box(c.x-1,deep,c.z-1,c.x+2,c.top,c.z+2),e->e.isAlive())){
                    ent.setOnFireFor(5);ent.damage(w.getDamageSources().magic(),9);
                }
            }
            else if(k==Kind.tornado){
                double a=t*.32;
                for(int i=0;i<10;i++)particles(w,ParticleTypes.CLOUD,c.x+Math.cos(a+i)*(.7+i*.38),c.y+i,c.z+Math.sin(a+i)*(.7+i*.38),3,.5);
                for(var ent:w.getEntitiesByClass(LivingEntity.class,new Box(new BlockPos(c.x,c.y,c.z)).expand(6,10,6),e->!e.isSpectator())){
                    ent.addVelocity(Math.cos(a)*.14,.13,Math.sin(a)*.14);ent.velocityModified=true;
                }
            }else if(k!=Kind.lightning&&k!=Kind.earthquake)
                particles(w,k==Kind.acid?GREEN:k==Kind.meteorite?ParticleTypes.FLAME:ParticleTypes.SMOKE,x,h+1,c.z,4,.19);
            if(t==stop)impact(c);
            return false;
        }
        int after=t-stop;
        if(k==Kind.acid){
            if(after%12==0){
                int y=c.y-after/12;
                BlockPos p=new BlockPos(c.x,y,c.z);
                if(!w.getBlockState(p.up()).isOf(Corrosion.ACID)||!removable(w,p,true))return true;
                w.setBlockState(p.up(),Blocks.AIR.getDefaultState());
                w.setBlockState(p,Corrosion.ACID.getDefaultState());
                particles(w,GREEN,c.x,y+1,c.z,22,.55);
                if(link!=null)c.r.update(link,c.x,c.z,4);
            }
            return after>=60;
        }
        if(k==Kind.force||k==Kind.earthquake||k==Kind.infinity_coin){
            if(after>15)return true;
            for(int n=0;n<40;n++){
                double angle=Math.PI*2*n/40,radius=after*(k==Kind.earthquake?1.6:1.1);
                particles(w,k==Kind.infinity_coin?ParticleTypes.END_ROD:ParticleTypes.CLOUD,c.x+radius*Math.cos(angle),c.y+.65,c.z+radius*Math.sin(angle),2,.32);
            }
            return false;
        }
        if(k.radius<4)return true;
        if(after%5==0&&after<=60){
            int radius=k.radius;
            for(int i=0;i<Math.max(5,radius);i++){
                double angle=w.random.nextDouble()*Math.PI*2,rad=radius*(.38+.68*w.random.nextDouble());
                int a=c.x+(int)(rad*Math.cos(angle)),b=c.z+(int)(rad*Math.sin(angle));
                if(!c.r.loaded(a,b))continue;
                BlockPos f=new BlockPos(a,c.r.floor(a,b)+1,b);
                if(!w.isInBuildLimit(f)||!w.getWorldBorder().contains(f))continue;
                particles(w,ParticleTypes.FLAME,a,f.getY()+.3,b,9,.69);
                if(w.isAir(f)&&Blocks.FIRE.getDefaultState().canPlaceAt(w,f))w.setBlockState(f,Blocks.FIRE.getDefaultState());
            }
        }
        if(k==Kind.crab_death&&after<42){
            for(int j=0;j<72;j++){
                double angle=j*Math.PI/36,rad=1.1*after;
                particles(w,after%4<2?ParticleTypes.ELECTRIC_SPARK:ParticleTypes.CLOUD,c.x+rad*Math.cos(angle),c.y+2+Math.sin(after*.18)*1.8,c.z+rad*Math.sin(angle),3,.62);
            }
            if(after%7==0)w.playSound(null,new BlockPos(c.x,c.y,c.z),SoundEvents.ENTITY_GENERIC_EXPLODE.value(),SoundCategory.HOSTILE,3.6f,.6f+after*.018f);
        }
        if(after<=60){
            double y=c.y+Math.min(after*.58,26);
            particles(w,ParticleTypes.CAMPFIRE_COSY_SMOKE,c.x,y,c.z,8,1.5);
            for(int i=0;i<12;i++){
                double a=i*Math.PI/6+after*.12;
                double r=Math.min(12,after*.33);
                particles(w,after<24?ParticleTypes.FLAME:ParticleTypes.LARGE_SMOKE,c.x+Math.cos(a)*r,y,c.z+Math.sin(a)*r,2,1);
                if(after<20)particles(w,ParticleTypes.CLOUD,c.x+Math.cos(a)*after*1.25,c.y+1,c.z+Math.sin(a)*after*1.25,3,.6);
            }
        }
        if(after==25||after==65)if(link!=null)c.r.update(link,c.x,c.z,k.radius+1);
        return after>=68;
    }
    void tick(){
        goo.tick();
        List<Model> visuals=new ArrayList<>();
        casts.removeIf(c->step(c,visuals));models=List.copyOf(visuals);
        long until=System.nanoTime()+3500000;
        for(int n=0;n<1700&&!work.isEmpty();n++){
            if((n&31)==0&&System.nanoTime()>until)break;
            Dig op=work.remove();ServerWorld w=op.r.world;BlockPos p=op.p;
            if(!op.r.loaded(p.getX(),p.getZ())||!removable(w,p,false))continue;
            w.setBlockState(p,Blocks.AIR.getDefaultState(),Block.NOTIFY_ALL);
        }
    }
}
