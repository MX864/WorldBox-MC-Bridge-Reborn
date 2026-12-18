package local.wbmc;

import java.util.*;
import java.util.concurrent.*;
import net.minecraft.block.*;
import net.minecraft.entity.*;
import net.minecraft.particle.*;
import net.minecraft.sound.*;
import net.minecraft.util.math.*;
import net.minecraft.server.world.ServerWorld;
import org.joml.Vector3f;

// Geometry and damage share muzzle positions. A beam is a short lease renewed by WorldBox's arm controller.
final class Titans {
    record Beam(long id,int entity,Vec3d target,float yaw,int expiry){}
    record Burst(double x,double y,double z,int dim,int born){}
    final ConcurrentMap<Integer,Beam> lasers=new ConcurrentHashMap<>();
    final Map<Long,Integer> last=new HashMap<>();
    final Set<Long> destroyed=new HashSet<>();
    final List<Burst> bursts=new CopyOnWriteArrayList<>();
    static final DustParticleEffect BLUE=new DustParticleEffect(new Vector3f(.08f,.81f,1),1.9f);
    void reset(){lasers.clear();last.clear();destroyed.clear();bursts.clear();}
    void control(BridgeView.Session s,Link.Msg m){
        if(m.n()!=s.atlas.serial||s.atlas.dim<0)return;
        var r=s.atlas.maps[s.atlas.dim];
        long id=m.l();boolean end=m.u()!=0;
        double sx=r.west+(double)m.f(),sz=r.north+(double)m.f();
        int x=m.n(),z=m.n();
        if(r.index(MathHelper.floor(sx),MathHelper.floor(sz))<0||destroyed.contains(id))return;
        var u=s.units.get(id);
        if(end){
            int y=r.topForMob(MathHelper.floor(sx),MathHelper.floor(sz))+1;
            if(u!=null)detonate(s,r,id,u.getX(),u.getY(),u.getZ());
            else if(y>r.world.getBottomY())detonate(s,r,id,sx,y,sz);
            return;
        }
        if(u==null||!u.species.equals("crabzilla")||!u.isAlive()||x<0||z<0||x>=r.width||z>=r.height)return;
        x+=r.west;z+=r.north;
        if(!r.loaded(x,z)||Math.hypot(x-u.getX(),z-u.getZ())>154)return;
        double y=Math.max(u.getY()-18,r.floor(x,z)+1);
        Vec3d target=new Vec3d(x+.5,y,z+.5);
        float angle=(float)Math.atan2(u.getX()-target.x,u.getZ()-target.z);
        if(!lasers.containsKey(u.getId()))System.out.println("[WBMC] claw beams "+id+" -> "+target);
        lasers.put(u.getId(),new Beam(id,u.getId(),target,angle,s.ticks+8));
    }
    void detonate(BridgeView.Session s,Atlas.Region r,long id,double x,double y,double z){
        if(!destroyed.add(id))return;
        int a=MathHelper.floor(x),b=MathHelper.floor(z);
        if(!r.loaded(a,b))return;
        lasers.values().removeIf(beam->beam.id==id);
        s.powers.casts.add(new Powers.Cast(r,Powers.Kind.crab_death,a,MathHelper.floor(y),b));
        bursts.add(new Burst(x,y+3,z,r.d,s.ticks));
        var w=r.world;
        w.spawnParticles(ParticleTypes.FLASH,x,y+4,z,14,3,2,3,.02);
        w.spawnParticles(ParticleTypes.ELECTRIC_SPARK,x,y+5,z,780,4,3,4,1);
        w.playSound(null,BlockPos.ofFloored(x,y,z),SoundEvents.ENTITY_WARDEN_SONIC_BOOM,SoundCategory.HOSTILE,6,.55f);
        System.out.println("[WBMC] crab detonation "+id+" "+a+","+y+","+b);
    }
    static Vec3d claw(int side,float yaw){
        return new Vec3d(6.94*side,4.8,-8.05).rotateY(yaw);
    }
    static boolean smash(Atlas.Region r,BlockPos p){
        var w=r.world;
        if(!r.loaded(p.getX(),p.getZ())||!Powers.removable(w,p,false)||!w.getBlockState(p).getFluidState().isEmpty())return false;
        w.setBlockState(p,Blocks.AIR.getDefaultState(),Block.NOTIFY_ALL);
        return true;
    }
    void walk(WbUnit u,Atlas.Region r,int tick){
        double dx=u.targetX-u.getX(),dz=u.targetZ-u.getZ(),dist=Math.hypot(dx,dz);
        double gain=dist<.01?0:Math.min(.82,1.45/dist);
        double x=u.getX()+dx*gain,z=u.getZ()+dz*gain;
        int a=MathHelper.floor(x),b=MathHelper.floor(z);
        if(!r.loaded(a,b))return;
        // Sample outside the swept hull so its own trench cannot lower the next stride.
        int[] rim=new int[12];int countRim=0;
        for(int i=0;i<12;i++){
            int ax=a+(int)Math.round(Math.cos(i*Math.PI/6)*10);
            int az=b+(int)Math.round(Math.sin(i*Math.PI/6)*10);
            if(!r.loaded(ax,az))continue;
            int y0=r.topForMob(ax,az)+1;
            if(y0>r.world.getBottomY())rim[countRim++]=y0;
        }
        Arrays.sort(rim,0,countRim);
        double y=u.getY();
        if(countRim>=5)y+=MathHelper.clamp(rim[countRim*2/3]-y,-.095,.30);
        u.setVelocity(Vec3d.ZERO);u.setPosition(x,y,z);u.fallDistance=0;
        if(dist>.1)u.setYaw((float)(Math.atan2(-dx,dz)*180/Math.PI));
        var pos=BlockPos.ofFloored(x,y,z);
        if(pos.equals(u.trail)||dist<.05&&u.trail!=null)return;
        boolean step=u.trail==null||!u.trail.isWithinDistance(pos,1.9);
        if(!step&&(tick&1)!=0)return;
        if(step)u.trail=pos;
        var w=r.world;int count=0;
        for(int i=-6;i<=6;i++)for(int j=-6;j<=6;j++){
            int sq=i*i+j*j;if(sq>40)continue;
            boolean foot=step&&sq>11&&sq<39;
            int high=sq<=22?8:3;
            for(int h=foot?-2:0;h<high;h++){
                if(smash(r,pos.add(i,h,j)))count++;
            }
        }
        if(count>0){
            w.spawnParticles(ParticleTypes.POOF,x,y+1,z,Math.min(count,70),3,1,3,.12);
            w.playSound(null,pos,SoundEvents.BLOCK_STONE_BREAK,SoundCategory.HOSTILE,2,.57f);
        }
        if(!step)return;
        if(count>0)System.out.println("[WBMC] stomp "+u.key+" blocks="+count);
        w.playSound(null,pos,SoundEvents.ENTITY_GENERIC_EXPLODE.value(),SoundCategory.HOSTILE,1,.5f);
        for(var e:w.getEntitiesByClass(LivingEntity.class,new Box(pos).expand(6,4,6),v->v!=u&&!v.isSpectator())){
            e.damage(w.getDamageSources().cramming(),17);
            e.addVelocity(e.getPos().subtract(u.getPos()).normalize().multiply(.85).add(0,.45,0));e.velocityModified=true;
        }
    }
    void tick(BridgeView.Session s,Atlas.Region r){
        bursts.removeIf(b->s.ticks-b.born>35);
        var w=r.world;
        for(var beam:lasers.values()){
            var u=s.units.get(beam.id);
            if(u==null||!u.isAlive()||s.ticks>beam.expiry){lasers.remove(beam.entity);continue;}
            if(s.ticks-last.getOrDefault(beam.id,-100)<3)continue;
            last.put(beam.id,s.ticks);
            var end=beam.target;BlockPos target=BlockPos.ofFloored(end);
            if(!r.loaded(target.getX(),target.getZ()))continue;
            for(int side:new int[]{-1,1}){
                Vec3d start=u.getPos().add(claw(side,beam.yaw)),delta=end.subtract(start);
                int n=Math.min(195,(int)Math.ceil(delta.length()/.84));
                for(int j=0;j<=n;j++){
                    var pos=start.lerp(end,j/(double)Math.max(n,1));
                    BlockPos p=BlockPos.ofFloored(pos);
                    for(int a=-1;a<=1;a++)for(int b=-1;b<=1;b++)for(int c=-1;c<=1;c++)
                        if(a*a+b*b+c*c<=2)smash(r,p.add(a,b,c));
                    if(j%6==0)w.spawnParticles(BLUE,pos.x,pos.y,pos.z,3,.36,.36,.36,.01);
                }
                for(var e:w.getEntitiesByClass(LivingEntity.class,new Box(start,end).expand(2.8),v->v!=u&&!v.isSpectator())){
                    var box=e.getBoundingBox().expand(1.7);
                    if(!box.contains(start)&&!box.contains(end)&&box.raycast(start,end).isEmpty())continue;
                    e.damage(w.getDamageSources().magic(),22);e.setOnFireFor(6);
                }
            }
            for(int a=-4;a<=4;a++)for(int b=-4;b<=4;b++)for(int h=-4;h<=3;h++)
                if(a*a+b*b+h*h<=17)smash(r,target.add(a,h,b));
            w.spawnParticles(ParticleTypes.ELECTRIC_SPARK,end.x,end.y,end.z,140,1.75,1.5,1.75,.64);
            w.spawnParticles(ParticleTypes.EXPLOSION,end.x,end.y,end.z,6,1.8,1.5,1.8,.22);
            w.playSound(null,target,SoundEvents.ENTITY_GUARDIAN_ATTACK,SoundCategory.HOSTILE,2.2f,1.5f);
        }
    }
}
