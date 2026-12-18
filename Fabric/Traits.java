package local.wbmc;

import java.util.*;
import net.minecraft.entity.*;
import net.minecraft.entity.attribute.*;
import net.minecraft.entity.damage.*;
import net.minecraft.entity.effect.*;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.*;
import net.minecraft.block.Blocks;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import static net.minecraft.entity.attribute.EntityAttributes.*;
import static net.minecraft.entity.effect.StatusEffects.*;

final class Traits {
    static final String PREFIX="wbmc.";
    static final List<RegistryEntry<EntityAttribute>> MODIFIED=List.of(GENERIC_SCALE,GENERIC_MOVEMENT_SPEED,
            GENERIC_MAX_HEALTH,GENERIC_ARMOR,GENERIC_ATTACK_DAMAGE,GENERIC_ATTACK_SPEED,GENERIC_KNOCKBACK_RESISTANCE,
            GENERIC_LUCK,PLAYER_BLOCK_BREAK_SPEED,GENERIC_FOLLOW_RANGE,GENERIC_STEP_HEIGHT);
    static final Map<UUID,Set<String>> cache=new HashMap<>();
    static final Map<UUID,LivingEntity> affected=new HashMap<>();
    static boolean has(Entity e,String id){return e!=null&&cache.getOrDefault(e.getUuid(),Set.of()).contains(id);}
    static String saved(LivingEntity e){
        StringJoiner j=new StringJoiner(",");
        for(String s:e.getCommandTags())if(s.startsWith(PREFIX)&&j.length()<3200)j.add(s.substring(PREFIX.length()));
        return j.toString();
    }
    static void change(LivingEntity e,RegistryEntry<EntityAttribute> attr,double amount,boolean relative){
        var a=e.getAttributeInstance(attr);
        if(a==null)return;
        Identifier id=BridgeView.id("trait");
        a.removeModifier(id);
        if(amount!=0)a.addTemporaryModifier(new EntityAttributeModifier(id,amount,relative?
            EntityAttributeModifier.Operation.ADD_MULTIPLIED_BASE:EntityAttributeModifier.Operation.ADD_VALUE));
    }
    static void clear(LivingEntity e){
        cache.remove(e.getUuid());affected.remove(e.getUuid());
        for(var a:MODIFIED)change(e,a,0,false);
        var damage=e.getAttributeInstance(GENERIC_ATTACK_DAMAGE);
        if(damage!=null)damage.removeModifier(BridgeView.id("power"));
    }
    static void reset(){for(var e:new ArrayList<>(affected.values()))clear(e);cache.clear();}
    static void apply(LivingEntity e,String csv,boolean save){
        Set<String> ids=new TreeSet<>();
        for(String s:csv.split(","))if(!s.isEmpty()&&s.length()<96&&s.matches("[A-Za-z0-9_.$-]+"))ids.add(s);
        if(ids.equals(cache.get(e.getUuid()))&&affected.get(e.getUuid())==e)return;
        if(save){
            for(String t:new ArrayList<>(e.getCommandTags()))if(t.startsWith(PREFIX)&&!ids.contains(t.substring(PREFIX.length())))e.removeCommandTag(t);
            for(String s:ids)e.addCommandTag(PREFIX+s);
        }
        if(cache.containsKey(e.getUuid()))clear(e);
        if(ids.isEmpty())return;
        cache.put(e.getUuid(),ids);affected.put(e.getUuid(),e);
        // Consume multipliers from this WB instance, including those of modded traits.
        // The WB actor already includes health, damage and armor modifiers in its evaluated stats.
        var s=BridgeView.session;
        Map<String,Double> mods=new HashMap<>();
        if(s!=null)for(String t:ids){
            var row=s.catalog.get(t);
            if(row==null)continue;
            for(var kv:row.stats().entrySet())mods.merge(kv.getKey(),(double)kv.getValue(),Double::sum);
        }
        java.util.function.ToDoubleFunction<String> value=k->mods.getOrDefault(k,0d);
        double scale=value.applyAsDouble("scale")*10;
        double speed=value.applyAsDouble("multiplier_speed");
        double hp=value.applyAsDouble("multiplier_health");
        double armor=value.applyAsDouble("armor");
        double as=value.applyAsDouble("multiplier_attack_speed")+value.applyAsDouble("attack_speed")/100;
        double kb=value.applyAsDouble("multiplier_mass");
        double luck=(ids.contains("lucky")?4:0)-(ids.contains("unlucky")?4:0);
        double reach=value.applyAsDouble("accuracy")*.05;
        if(ids.contains("miner"))change(e,PLAYER_BLOCK_BREAK_SPEED,.65,true);
        if(ids.contains("dash"))speed+=.15;
        if(ids.contains("weightless"))kb-=.25;
        change(e,GENERIC_SCALE,MathHelper.clamp(scale,-.85,3),true);
        change(e,GENERIC_MOVEMENT_SPEED,MathHelper.clamp(speed,-.85,4),true);
        if(!(e instanceof WbUnit)){
            change(e,GENERIC_MAX_HEALTH,MathHelper.clamp(hp,-.9,100),true);
            change(e,GENERIC_ARMOR,armor,false);
            change(e,GENERIC_ATTACK_DAMAGE,value.applyAsDouble("damage")*.2,false);
            var a=e.getAttributeInstance(GENERIC_ATTACK_DAMAGE);
            if(a!=null&&value.applyAsDouble("multiplier_damage")!=0){
                a.addTemporaryModifier(new EntityAttributeModifier(BridgeView.id("power"),
                    MathHelper.clamp(value.applyAsDouble("multiplier_damage"),-.95,20),EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            }
        }
        change(e,GENERIC_ATTACK_SPEED,Math.max(-.85,as),true);
        change(e,GENERIC_LUCK,luck,false);
        change(e,GENERIC_FOLLOW_RANGE,Math.max(-.75,reach),true);
        change(e,GENERIC_KNOCKBACK_RESISTANCE,kb,false);
        if(scale>0)change(e,GENERIC_STEP_HEIGHT,.5,false);
        if(e.getHealth()>e.getMaxHealth())e.setHealth(e.getMaxHealth());
    }
    static void effect(LivingEntity e,RegistryEntry<StatusEffect> type,int duration,int level){
        var current=e.getStatusEffect(type);
        if(current==null||current.getDuration()<25&&current.getAmplifier()<=level)
            e.addStatusEffect(new StatusEffectInstance(type,duration,level,true,false,false));
    }
    static void tick(){
        for(var e:new ArrayList<>(affected.values())){
            if(!e.isAlive()||e.isRemoved()){clear(e);continue;}
            var w=(ServerWorld)e.getWorld();
            for(String t:cache.getOrDefault(e.getUuid(),Set.of()))switch(t){
                case "regeneration"->{if(e.age%20<10)e.heal(1);}
                case "fire_proof","immunity_fire"->{e.extinguish();effect(e,FIRE_RESISTANCE,60,0);}
                case "poison_immune","immune"->{e.removeStatusEffect(POISON);if(t.equals("immune")){e.removeStatusEffect(WITHER);e.removeStatusEffect(WEAKNESS);e.removeStatusEffect(HUNGER);}}
                case "freeze_proof","immunity_cold"->e.setFrozenTicks(0);
                case "weightless"->effect(e,SLOW_FALLING,60,0);
                case "titan_lungs","bubble_defense"->effect(e,WATER_BREATHING,60,0);
                case "gluttonous"->effect(e,HUNGER,60,0);
                case "plague","infected","tumor_infection"->effect(e,POISON,80,0);
                case "shiny","light_lamp","generate_light"->effect(e,GLOWING,60,0);
                case "nightchild","moonchild"->{if(w.isNight()){effect(e,NIGHT_VISION,260,0);effect(e,STRENGTH,60,0);}}
                case "sunblessed"->{if(w.isDay())effect(e,RESISTANCE,60,0);}
                case "heliophobia"->{if(w.isDay()&&w.isSkyVisible(e.getBlockPos()))e.setOnFireFor(2);}
                case "healing_aura","cold_aura"->{
                    if(e.age%20>=10)continue;
                    for(var o:w.getEntitiesByClass(LivingEntity.class,e.getBoundingBox().expand(4),v->v!=e&&v.isAlive())){
                        if(t.equals("healing_aura"))o.heal(1);else effect(o,SLOWNESS,60,1);
                    }
                    Powers.particles(w,t.equals("healing_aura")?ParticleTypes.HAPPY_VILLAGER:ParticleTypes.SNOWFLAKE,e.getX()-.5,e.getY()+1,e.getZ()-.5,8,1);
                }
                case "flower_prints"->{if(w.isAir(e.getBlockPos())&&Blocks.DANDELION.getDefaultState().canPlaceAt(w,e.getBlockPos())&&e.getRandom().nextFloat()<.25f)w.setBlockState(e.getBlockPos(),Blocks.DANDELION.getDefaultState());}
                case "death_mark"->effect(e,WITHER,80,1);
                case "contagious"->{if(has(e,"infected")||has(e,"plague"))for(var o:w.getEntitiesByClass(LivingEntity.class,e.getBoundingBox().expand(2),v->v!=e&&!has(v,"immune")))effect(o,POISON,90,0);}
                case "burning_feet"->{if(w.isAir(e.getBlockPos())&&Blocks.FIRE.getDefaultState().canPlaceAt(w,e.getBlockPos()))w.setBlockState(e.getBlockPos(),Blocks.FIRE.getDefaultState());}
            }
        }
    }
    static boolean allow(LivingEntity e,DamageSource s,float amount){
        if(cache.isEmpty())return true;
        if(has(s.getAttacker(),"pacifist")||has(s.getAttacker(),"peaceful"))return false;
        if(!cache.containsKey(e.getUuid()))return true;
        if(s.isIn(DamageTypeTags.IS_FIRE)&&(has(e,"fire_proof")||has(e,"immunity_fire")))return false;
        if(s.isIn(DamageTypeTags.IS_FREEZING)&&(has(e,"freeze_proof")||has(e,"immunity_cold")))return false;
        if(s.isIn(DamageTypeTags.IS_FALL)&&has(e,"weightless"))return false;
        if(s.isOf(DamageTypes.LIGHTNING_BOLT)&&has(e,"energized"))return false;
        if(s.isIn(DamageTypeTags.IS_PROJECTILE)&&has(e,"deflect_projectile"))return false;
        if(s.getAttacker()!=null&&has(e,"block")&&e.getRandom().nextFloat()<.22f)return false;
        if(s.getAttacker()!=null&&has(e,"dodge")&&e.getRandom().nextFloat()<.2f)return false;
        return true;
    }
    static void init(){
        ServerLivingEntityEvents.ALLOW_DAMAGE.register(Traits::allow);
        ServerLivingEntityEvents.AFTER_DAMAGE.register((e,s,base,taken,blocked)->{
            if(cache.isEmpty()||blocked||taken<=0||!(s.getAttacker() instanceof LivingEntity a)||a==e)return;
            if(has(a,"venomous")||has(a,"acid_touch"))effect(e,POISON,70,0);
            if(has(a,"pyromaniac")||has(a,"cast_fire")||has(e,"fire_blood"))(has(e,"fire_blood")?a:e).setOnFireFor(4);
            if(has(e,"poisonous")||has(e,"acid_blood"))effect(a,POISON,80,0);
            if(has(e,"thorns")&&!s.isOf(DamageTypes.THORNS))a.damage(e.getDamageSources().thorns(e),Math.min(taken*.3f,6));
            if(has(a,"flesh_eater"))a.heal(1);
            if(has(e,"backstep")){e.takeKnockback(.82,a.getX()-e.getX(),a.getZ()-e.getZ());e.velocityModified=true;}
            if(has(a,"whirlwind")){e.takeKnockback(1.65,a.getX()-e.getX(),a.getZ()-e.getZ());e.velocityModified=true;}
            if(has(a,"bomberman")&&a.getRandom().nextFloat()<.08f)BridgeView.atDeath(e,"grenade");
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((e,s)->{
            String power=has(e,"death_nuke")?"atomic_bomb":has(e,"death_bomb")?"bomb":has(e,"energized")?"lightning":null;
            if(power!=null)BridgeView.atDeath(e,power);
        });
    }
}
