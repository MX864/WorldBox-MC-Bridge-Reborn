package local.wbmc;

import net.minecraft.entity.*;
import net.minecraft.entity.data.*;
import net.minecraft.entity.attribute.*;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.world.*;
import net.minecraft.util.math.*;
import java.util.*;
import static net.minecraft.entity.attribute.EntityAttributes.*;

// Native MC hit box, path finding, damage and aggro, with identity and civil simulation in WB.
// Never serialized into chunks: no duplicate inhabitants after reload.
final class WbUnit extends PathAwareEntity {
    private static final TrackedData<String> FORM=DataTracker.registerData(WbUnit.class,TrackedDataHandlerRegistry.STRING);
    private static final TrackedData<Byte> MOTION=DataTracker.registerData(WbUnit.class,TrackedDataHandlerRegistry.BYTE);
    Bestiary model;
    int poseBits;
    int strikeStart=-100;
    private static final TrackedData<Long> STRIKE=DataTracker.registerData(WbUnit.class,TrackedDataHandlerRegistry.LONG);
    @Override public void swingHand(net.minecraft.util.Hand hand){
        super.swingHand(hand);
        if(!getWorld().isClient)dataTracker.set(STRIKE,getWorld().getTime());
    }
    @Override protected void initDataTracker(DataTracker.Builder b){
        super.initDataTracker(b);b.add(FORM,"");b.add(MOTION,(byte)0);b.add(STRIKE,-1L);
    }
    void syncModel(int flags){
        dataTracker.set(FORM,species);
        dataTracker.set(MOTION,(byte)(flags&0xb4));
        if((flags&64)!=0)swingHand(net.minecraft.util.Hand.MAIN_HAND);
    }
    @Override public void onTrackedDataSet(TrackedData<?> key){
        super.onTrackedDataSet(key);
        if(STRIKE.equals(key)&&getWorld().isClient){
            long stamp=dataTracker.get(STRIKE);
            if(stamp>=0 && stamp>=getWorld().getTime()-20)strikeStart=age;
        }
        if(FORM.equals(key)||MOTION.equals(key)){
            int prior=poseBits;
            poseBits=dataTracker.get(MOTION)&255;
            if(FORM.equals(key))model=Bestiary.resolve(dataTracker.get(FORM));
            if(FORM.equals(key)||((prior^poseBits)&16)!=0)calculateDimensions();
        }
    }
    @Override protected EntityDimensions getBaseDimensions(EntityPose p){
        if(model==null||model.rig()==Bestiary.Rig.TITAN)return super.getBaseDimensions(p);
        float k=(poseBits&16)!=0?.63f:1;
        return EntityDimensions.changing(model.width()*k,model.height()*k).withEyeHeight(model.height()*k*.77f);
    }
    @Override public Box getVisibilityBoundingBox(){
        Box base=super.getVisibilityBoundingBox();
        return model==null?base:base.expand((model.rig()==Bestiary.Rig.DRAGON?10:2)*getScale());
    }
    long key;
    long validUntil,hold;
    double targetX,targetZ;
    boolean hostile,civil,king;
    String species="",society="",alliance="";
    int seenHealth=-1;
    String traits="";
    int rest;
    boolean mirroring;
    BlockPos trail;
    void footstep(ServerWorld w,int frame){
        BlockPos pos=getBlockPos();
        if(species.equals("cold_one")&&isOnGround()&&!pos.equals(trail)){
            var snow=net.minecraft.block.Blocks.SNOW.getDefaultState();
            if(w.isAir(pos)&&snow.canPlaceAt(w,pos)){
                w.setBlockState(pos,snow);
                w.spawnParticles(net.minecraft.particle.ParticleTypes.SNOWFLAKE,getX(),getY()+.2,getZ(),6,.4,.2,.4,.02);
                trail=pos;
            }
        }
    }
    void correct(Atlas.Region r){
        var s=BridgeView.session;if(s!=null)s.link.send(new Link.Msg(34,21).l(key).u(r.d).f((float)(getX()-r.west)).f((float)(getZ()-r.north)));
    }
    WbUnit(EntityType<? extends WbUnit> type,World w){super(type,w);setPersistent();}
    static DefaultAttributeContainer.Builder attributes(){
        return MobEntity.createMobAttributes().add(GENERIC_MAX_HEALTH,20).add(GENERIC_MOVEMENT_SPEED,.245)
          .add(GENERIC_ARMOR,0).add(GENERIC_ATTACK_DAMAGE,3).add(GENERIC_FOLLOW_RANGE,25);
    }
    public boolean canImmediatelyDespawn(double distanceSquared){return false;}
    public boolean damage(DamageSource source,float amount){
        float before=getHealth();
        boolean result=super.damage(source,amount);
        if(!mirroring&&result&&getWorld() instanceof ServerWorld&&before>getHealth()){
            BridgeView.injured(this,before-getHealth());
            hold=getWorld().getTime()+9;
            if(source.getAttacker() instanceof LivingEntity other&&other!=this)setTarget(other);
        }
        return result;
    }
    void stat(net.minecraft.registry.entry.RegistryEntry<EntityAttribute> id,double val){
        var attr=getAttributeInstance(id);if(attr!=null&&attr.getBaseValue()!=val)attr.setBaseValue(val);
    }
    void state(int hp,int max,float atk,float armor,String effects,String name){
        stat(GENERIC_MAX_HEALTH,MathHelper.clamp(max*.2,1,1024));
        stat(GENERIC_ARMOR,MathHelper.clamp(armor*.22,0,25));
        stat(GENERIC_ATTACK_DAMAGE,MathHelper.clamp(atk*.2,1,80));
        if(!traits.equals(effects)){traits=effects;Traits.apply(this,effects,false);}
        if(seenHealth!=hp&&getWorld().getTime()>=hold){
            mirroring=true;
            try{
                float real=Math.max(.2f,getMaxHealth()*hp/Math.max(1f,max));
                if(seenHealth>=0&&real<getHealth())animateDamage(0f);
                setHealth(real);seenHealth=hp;
            }finally{mirroring=false;}
        }
        String label=(king?"♛ ":"")+name+(society.isBlank()?"":" · "+society);
        if(!getName().getString().equals(label))setCustomName(Text.literal(label));
    }
    static boolean validEnemy(LivingEntity ent){
        return ent!=null&&ent.isAlive()&&!ent.isSpectator()&&!(ent instanceof PlayerEntity p&&p.isCreative());
    }
    void think(Atlas.Region region,int frame){
        ServerWorld w=region.world;
        if(species.equals("crabzilla")){
            setTarget(null);getNavigation().stop();setNoGravity(true);noClip=true;
            stat(GENERIC_SCALE,4.2);
            BridgeView.session.titans.walk(this,region,frame);
            return;
        }
        boolean flying=model!=null&&model.rig()==Bestiary.Rig.DRAGON&&(poseBits&32)!=0;
        if(flying!=hasNoGravity())setNoGravity(flying);
        if(flying){
            int x=getBlockX(),z=getBlockZ();
            if(region.loaded(x,z)){
                double rise=region.topForMob(x,z)+4-getY();
                setVelocity(getVelocity().x,MathHelper.clamp(rise*.18,-.32,.38),getVelocity().z);
                fallDistance=0;
            }
        }
        if((poseBits&128)!=0){
            setTarget(null);getNavigation().stop();setVelocity(0,getVelocity().y,0);return;
        }
        footstep(w,frame);
        var foe=getTarget();
        if(!validEnemy(foe)||squaredDistanceTo(foe)>24*24||foe.getWorld()!=w||foe instanceof WbUnit)foe=null;
        if(Traits.has(this,"peaceful")||Traits.has(this,"pacifist")){foe=null;setTarget(null);}
        else if((frame+getId())%10==0){
            double min=14*14;
            for(LivingEntity e:w.getEntitiesByClass(LivingEntity.class,getBoundingBox().expand(14,6,14),
              a->!(a instanceof WbUnit)&&validEnemy(a))){
                double d=squaredDistanceTo(e);
                if(e instanceof HostileEntity mob&&mob.getTarget()==null&&d<10*10 &&mob.canSee(this)){
                    if(mob instanceof WardenEntity guardian){
                        guardian.increaseAngerAt(this,150,true);guardian.updateAttackTarget(this);
                    }else if(!(mob instanceof EndermanEntity)&&!(mob instanceof ZombifiedPiglinEntity))mob.setTarget(this);
                }
                if((hostile||Traits.has(this,"madness")||civil&&e instanceof HostileEntity)&&d<min&&canSee(e)&&getTarget()==null){foe=e;min=d;}
            }
        }
        setTarget(foe);
        if(rest>0)rest--;

        if(foe!=null){
            if(frame%2==0)correct(region);
            getLookControl().lookAt(foe,35,35);
            if(frame%6==0)getNavigation().startMovingTo(foe,1.12);
            if(rest==0&&squaredDistanceTo(foe)<Math.pow(1.6+(getWidth()+foe.getWidth())*.5,2)&&canSee(foe)){
                rest=20;swingHand(net.minecraft.util.Hand.MAIN_HAND);tryAttack(foe);
            }
            return;
        }
        int x=MathHelper.floor(targetX),z=MathHelper.floor(targetZ);
        if(!region.loaded(x,z))return;
        double dx=targetX-getX(),dz=targetZ-getZ(),dist=Math.hypot(dx,dz);
        if(dist<.12){getNavigation().stop();return;}
        if(dist>3.5&&frame%2==0&&!species.equals("crabzilla"))correct(region);
        if(getWorld().getTime()<hold-5)return;
        double speed=Math.min(species.equals("crabzilla")?.55:.216+Math.min(.085,dist*.025),dist*.47);
        // Track small steps by velocity. Keep collision and vertical movement in Minecraft.
        if(horizontalCollision&&!species.equals("crabzilla")){
            if(isOnGround())getJumpControl().setActive();
            if(frame%8==0)getNavigation().startMovingTo(targetX,region.topForMob(x,z)+1,targetZ,1.1);
        }else getNavigation().stop();
        setVelocity(dx*speed/dist,getVelocity().y,dz*speed/dist);
        getLookControl().lookAt(targetX,getEyeY(),targetZ,40,30);
    }
}
