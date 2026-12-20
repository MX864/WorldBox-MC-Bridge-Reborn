using System;
using System.Collections.Generic;
using HarmonyLib;
using UnityEngine;

namespace WbMcBridge {
    // Replace only the per-pixel action. WorldBox still owns brush size, shape, drag and line interpolation.
    static class Terrain {
        static readonly string[] tools={
            "", "tile_deep_ocean","tile_close_ocean","tile_shallow_waters","tile_sand","tile_soil",
            "tile_high_soil","tile_hills","tile_mountains","tile_summit",
            "wall_order","wall_evil","wall_ancient","wall_wild","wall_green","wall_iron","wall_light",
            "shovel_plus","shovel_minus","bucket","finger","temperature_minus","temperature_plus",
            "axe","pickaxe","spade","sickle"
        };
        static readonly int[] colors={0,0x183d88,0x2068b9,0x45a9d7,0xead68b,0x995e40,
            0x7eb452,0x708458,0x878992,0xf2f8ff,0x81858a,0x541d29,0xa79269,0x996837,0x5d874e,0xd3d7d9,0xffe289};
        static readonly int[] kinds={0,2,2,2,4,9,8,12,12,7,12,12,12,6,12,12,12};
        static readonly Dictionary<GodPower,PowerActionWithID> original=new Dictionary<GodPower,PowerActionWithID>();
        static readonly Dictionary<int,int> pending=new Dictionary<int,int>();
        static readonly Dictionary<int,float> repeat=new Dictionary<int,float>();
        static readonly System.Reflection.FieldInfo First=AccessTools.Field(typeof(PlayerControl),"first_pressed_tile");
        static Chart chart;
        static float warnAt;
        static int frame=-1,stroke,lastOp;
        static float lastTime;
        public static void Undo(){
            if(!Main.Active||Frontier.Loading||Atlas.Maps[Atlas.Active]==null)return;
            Flush();
            Main.Link.Send(52,b=>{b.Write(Frontier.Version);b.Write((byte)Atlas.Active);});
            lastOp=0;
        }
        public static void Start(){
            Stop();
            for(int i=1;i<tools.Length;i++){
                var p=AssetManager.powers.get(tools[i]);
                if(p==null||p.click_action==null){Main.Log("Terrain unavailable: "+tools[i]);continue;}
                var prior=p.click_action;
                int op=i;
                original.Add(p,prior);
                p.click_action=(tile,id)=>{
                    if(!Main.Active)return prior(tile,id);
                    if(Frontier.Loading||Config.worldLoading||tile==null)return false;
                    Queue(tile,op);
                    // Preserve creature temperature effects and native vegetation management.
                    if(op>=21)return prior(tile,id);
                    return true;
                };
            }
            Main.Log("Terrain brush bindings="+original.Count);
        }
        public static void Stop(){
            foreach(var pair in original)pair.Key.click_action=pair.Value;
            original.Clear();Clear();warnAt=0;
        }
        public static void Clear(){chart=null;pending.Clear();repeat.Clear();frame=-1;}
        static void Warn(string text){
            if(Time.realtimeSinceStartup<warnAt)return;
            warnAt=Time.realtimeSinceStartup+2;Main.Notify(text);
        }
        static void Queue(WorldTile t,int op){
            var r=Atlas.Maps[Atlas.Active];
            if(r==null||!r.Contains(t.x,t.y)){Warn("地形工具需要已加载的 MC 地表");return;}
            if(r!=chart){Clear();chart=r;}
            if(frame!=Time.frameCount){
                frame=Time.frameCount;
                if(Input.GetMouseButtonDown(0)||Time.realtimeSinceStartup-lastTime>.44f||op!=lastOp){
                    stroke++;repeat.Clear();
                }
                if(repeat.Count>65536)repeat.Clear();
                lastOp=op;lastTime=Time.realtimeSinceStartup;
            }
            int k=r.Index(t.x,t.y);
            if(op==20){
                var first=First==null?null:First.GetValue(MapBox.instance.player_control) as WorldTile;
                if(first==null||!r.Contains(first.x,first.y))return;
                int source=r.Index(first.x,first.y);
                if(source==k)return;
                op=32+source;
            }
            if(op==17||op==18||op==24){
                int key=k*32+op;float due;
                if(repeat.TryGetValue(key,out due)&&Time.realtimeSinceStartup<due)return;
                repeat[key]=Time.realtimeSinceStartup+.17f;
            }
            if(pending.Count>=32768){Warn("画笔范围过大，请分次绘制");return;}
            pending[k]=op;
        }
        public static void Flush(){
            if(pending.Count==0)return;
            if(chart!=Atlas.Maps[Atlas.Active]||Frontier.Loading){Clear();return;}
            Main.Link.Send(51,b=>{
                b.Write(Frontier.Version);b.Write((byte)chart.D);b.Write(stroke);
                foreach(var cell in pending){b.Write(cell.Key);b.Write(cell.Value);}
            });
            pending.Clear();
        }
        public static int Mode(int v){int op=v&31;return ((v>>16)&15)==13&&op>0&&op<=16?op:0;}
        public static int Visual(int v){
            int op=Mode(v);if(op==0)return v;
            int c=colors[op];
            return (v&~0xfffff)|(kinds[op]<<16)|((c>>8)&0xf800)|((c>>5)&0x7e0)|((c>>3)&31);
        }
        public static void Apply(WorldTile t,int op,int elevation){
            var p=AssetManager.powers.get(tools[op]);
            if(p==null)return;
            var main=op<=9?AssetManager.tiles.get(p.tile_type):AssetManager.tiles.get("soil_low");
            if(main==null)return;
            var top=op>=10?AssetManager.top_tiles.get(p.top_tile_type):
                op==6?AssetManager.top_tiles.get("grass_high"):null;
            if(t.main_type!=main||t.top_type!=top)MapAction.terraformTile(t,main,top,TerraformLibrary.draw,false);
            t.Height=main.height_min>=0?Mathf.Clamp(main.height_min+1,0,255):elevation;
        }
    }
}
