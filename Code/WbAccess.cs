using System;
using System.Reflection;
using UnityEngine;
using HarmonyLib;
namespace WbMcBridge {
    static class WbAccess {
        static readonly FieldInfo Asset=AccessTools.Field(typeof(Building),"asset");
        public static BuildingAsset BuildingOf(Building b){return Asset.GetValue(b) as BuildingAsset;}
        static readonly MethodInfo Move=AccessTools.Method(typeof(Actor),"spawnOn",new[]{typeof(WorldTile),typeof(float)});
        static readonly FieldInfo Stats=AccessTools.Field(typeof(BaseSimObject),"stats");
        static readonly FieldInfo Data=AccessTools.Field(typeof(Actor),"data");
        static readonly MethodInfo Demolish=AccessTools.Method(typeof(Building),"startMakingRuins");
        static readonly MethodInfo Hit=AccessTools.Method(typeof(Actor),"getHit",new[]{typeof(float),typeof(bool),typeof(AttackType),
            typeof(BaseSimObject),typeof(bool),typeof(bool),typeof(bool)});
        public static void Ruin(Building b){if(b!=null&&b.isAlive())Demolish?.Invoke(b,null);}
        public static void Position(Actor unit,WorldTile t,Vector2 p){
            if(unit.current_tile!=t)Move.Invoke(unit,new object[]{t,0f});
            unit.stopMovement();unit.current_position=p;
        }
        public static void SetName(Actor unit,string name){
            var d=Data.GetValue(unit) as ActorData;if(d!=null){d.name=name;d.custom_name=true;}
        }
        public static float Stat(Actor a,string stat){
            var b=Stats.GetValue(a) as BaseStats;return b!=null&&b.hasStat(stat)?b[stat]:0;
        }
        public static void Hurt(Actor a,float loss,Actor attacker,bool fatal){
            if(a==null||!a.isAlive())return;
            int hp=a.getHealth();
            if(Hit!=null)Hit.Invoke(a,new object[]{loss,true,AttackType.Weapon,attacker,false,false,true});
            if(!a.isAlive())return;
            // MC has already applied armor. Avoid counting native armor a second time.
            if(fatal)a.dieAndDestroy(AttackType.Weapon);
            else if(a.getHealth()>0)a.setHealth(Math.Max(1,hp-Mathf.RoundToInt(loss)),false);
        }
    }
}
