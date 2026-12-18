using System;
using System.Collections.Generic;
using System.IO;
using UnityEngine;
namespace WbMcBridge {
    static class Settlements {
        static bool enabled;
        static readonly Dictionary<long,Building> Sent=new Dictionary<long,Building>();
        static readonly HashSet<string> Landmarks=new HashSet<string>{
            "monolith","geyser","geyser_acid","ice_tower","angle_tower","flame_tower","golden_brain","corrupted_brain",
            "tumor","biomass","super_pumpkin","cybercore","training_dummy","beehive"
        };
        static int cursor;
        static readonly Dictionary<long,float> retry=new Dictionary<long,float>();
        static float time;
        public static bool Special(string id){return id!=null&&(Landmarks.Contains(id)||id.StartsWith("waypoint_"));}
        public static void Set(bool value){enabled=value;cursor=0;Sent.Clear();retry.Clear();}
        public static void Ruin(long id){
            Building b;
            if(enabled&&Sent.TryGetValue(id,out b)&&b!=null&&b.isAlive()&&b.getID()==id)WbAccess.Ruin(b);
        }
        public static void Tick(MapBox world){
            if(!enabled||Time.realtimeSinceStartup<time)return;
            if(Sent.Count>16000){Sent.Clear();retry.Clear();}
            time=Time.realtimeSinceStartup+.16f;
            var r=Atlas.Maps[Atlas.Active];
            if(r==null)return;
            // Bounded rolling window. Only the canonical anchor of a WB building creates one structure.
            for(int j=0;j<1180;j++){
                int dx=Frontier.ViewX+cursor%137-68,dz=Frontier.ViewZ+cursor/137-68;
                cursor=(cursor+1)%(137*137);
                int x=dx+r.X,y=r.Y+r.H-1-dz;
                if(!r.Contains(x,y))continue;
                WorldTile t=world.GetTile(x,y);
                var b=t.building;
                if(b==null||b.current_tile!=t||!b.isAlive()||b.isUnderConstruction()||b.isOnRemove())continue;
                var a=WbAccess.BuildingOf(b);
                if(a==null||(!a.city_building&&a.building_type!=BuildingType.Building_Civ&&!Landmarks.Contains(a.id)&&!a.id.StartsWith("waypoint_")))continue;
                long key=b.getID();
                float wait;if(retry.TryGetValue(key,out wait)&&wait>time)continue;
                retry[key]=time+9;
                Sent[key]=b;
                Main.Link.Send(16,p=>{p.Write((byte)r.D);p.Write(dx);p.Write(dz);p.Write(key);LocalLink.Put(p,a.id);});
            }
        }
    }
}
