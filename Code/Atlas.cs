using System;
using System.Collections.Generic;
using System.IO;
using HarmonyLib;
using UnityEngine;
using UnityEngine.Tilemaps;

namespace WbMcBridge {
    // Rows are sent north-to-south. WB Y increases toward the north.
    sealed class Chart {
        public int D,X,Y,W,H,West,North,Base,Seen;
        public int[] Values;
        public int Index(int x,int y){
            int a=x-X,b=Y+H-1-y;
            return a<0||a>=W||b<0||b>=H?-1:b*W+a;
        }
        public bool Contains(int x,int y){int k=Index(x,y);return k>=0&&Values[k]!=0;}
        public Vector2 At(float a,float b){return new Vector2(X+a,Y+H-b);}
        public int PlayerX,PlayerZ,PlayerY;
        public bool Near;
        public Chart(BinaryReader r){
            D=r.ReadByte();X=r.ReadInt32();Y=r.ReadInt32();W=r.ReadInt32();H=r.ReadInt32();
            West=r.ReadInt32();North=r.ReadInt32();Base=r.ReadInt32();
            if(D>2||X<0||Y<0||W<1||W>2048||H<1||H>2048||X>MapBox.width-W||Y>MapBox.height-H)
                throw new InvalidDataException("map size");
            Values=new int[W*H];
        }
    }
    static class Atlas {
        public static readonly Chart[] Maps=new Chart[3];
        public static readonly string[] Names={"主世界","下界","末地"};
        public static int Active;
        static readonly Dictionary<int,Tile> Patterns=new Dictionary<int,Tile>();
        static int seed;
        public static bool Visible;
        static readonly Queue<Change> Dirty=new Queue<Change>();
        struct Change {public Chart R;public int K,Previous;}
        public static int Pending{get{return Dirty.Count;}}
        public static Chart Find(int x,int y){
            foreach(var m in Maps)if(m!=null&&m.Contains(x,y))return m;
            return null;
        }
        public static void Reset(){
            Terrain.Clear();Visible=false;Dirty.Clear();Array.Clear(Maps,0,3);
        }
        public static void Install(Harmony h){
            h.Patch(AccessTools.Method(typeof(WorldTilemap),"getVariation"),postfix:new HarmonyMethod(typeof(Atlas),nameof(TileArt)));
            h.Patch(AccessTools.Method(typeof(WorldTile),"getColor"),postfix:new HarmonyMethod(typeof(Atlas),nameof(ColorArt)));
            h.Patch(AccessTools.Method(typeof(Building),"getColorForMinimap"),postfix:new HarmonyMethod(typeof(Atlas),nameof(PlantMapIcon)));
            h.Patch(AccessTools.Method(typeof(BuildingManager),"fillVisibleObjects"),postfix:new HarmonyMethod(typeof(Atlas),nameof(FilterPlants)));
        }
        static bool IsDecor(Building b){
            var asset=WbAccess.BuildingOf(b);
            if(asset==null||asset.city_building||Settlements.Special(asset.id))return false;
            switch(asset.building_type){
                case BuildingType.Building_Tree:case BuildingType.Building_Fruits:
                case BuildingType.Building_Plant:case BuildingType.Building_Poops:
                case BuildingType.Building_Mineral:case BuildingType.Building_Nature:return true;
                default:return false;
            }
        }
        static void PlantMapIcon(Building __instance,WorldTile __0,ref Color32 __result){
            if(Visible&&Pattern(__0)!=0&&IsDecor(__instance))__result=new Color32(0,0,0,0);
        }
        static void FilterPlants(Building[] ____array_visible_buildings,ref int ____visible_buildings_count){
            // Hide terrain decorations in this frame only. They still supply the WB economy.
            if(!Visible||seed!=MapBox.current_world_seed_id)return;
            int count=0;
            for(int i=0;i<____visible_buildings_count;i++){
                Building b=____array_visible_buildings[i];
                var tile=b.current_tile;
                if(tile!=null&&Find(tile.x,tile.y)!=null){
                    if(IsDecor(b))continue;
                }
                ____array_visible_buildings[count++]=b;
            }
            ____visible_buildings_count=count;
        }
        public static void Bind(BinaryReader reader){
            var map=new Chart(reader);Maps[map.D]=map;Visible=true;seed=MapBox.current_world_seed_id;
            Main.Log("atlas "+map.D+" "+map.W+"x"+map.H+" west="+map.West+" north="+map.North+" y="+map.Base);
        }
        public static void Read(BinaryReader reader){
            var r=Maps[reader.ReadByte()];
            if(r==null)return;
            while(reader.BaseStream.Position<reader.BaseStream.Length){
                int k=reader.ReadInt32(),v=reader.ReadInt32();
                if(k<0||k>=r.Values.Length||v<=0||v==r.Values[k])continue;
                if(Dirty.Count>=4350000)throw new InvalidDataException("too many changes");
                Dirty.Enqueue(new Change{R=r,K=k,Previous=r.Values[k]});
                if(r.Values[k]==0)r.Seen++;
                r.Values[k]=v;
            }
        }
        public static void Paint(MapBox world){
            long until=System.Diagnostics.Stopwatch.GetTimestamp()+System.Diagnostics.Stopwatch.Frequency/650;
            for(int n=0;n<620&&Dirty.Count>0;n++){
                if(n%24==0&&System.Diagnostics.Stopwatch.GetTimestamp()>until)return;
                var c=Dirty.Dequeue();Chart r=c.R;
                if(Maps[r.D]!=r)continue;
                int v=r.Values[c.K],kind=(v>>16)&15,alt=(v>>20)-128;
                int x=r.X+c.K%r.W,y=r.Y+r.H-1-c.K/r.W;
                var tile=world.GetTile(x,y);if(tile==null)continue;
                int elevation=Height(kind,alt,r);
                int mode=Terrain.Mode(v);
                if(mode!=0)Terrain.Apply(tile,mode,elevation);
                else ApplySurface(tile,kind,elevation,Terrain.Mode(c.Previous));
                Mark(world,tile);
                if(c.Previous!=0&&((c.Previous>>20)-(v>>20))>=4&&tile.building!=null&&!tile.building.isOnRemove()){
                    var building=tile.building;
                    if(building.current_tile==tile)WbAccess.Ruin(building);
                }
            }
        }
        static void ApplySurface(WorldTile tile,int kind,int elevation,int previous){
                tile.Height=elevation;
                if(previous>=10&&tile.top_type!=null&&tile.top_type.wall)MapAction.terraformTop(tile,null,false);
                var main=kind==3?AssetManager.tiles.get("lava0"):AssetManager.tiles.getTypeByDepth(tile);
                if(main!=null&&tile.main_type!=main)MapAction.terraformMain(tile,main,false);
                if(kind>=5&&kind!=7&&kind!=11&&kind!=12&&elevation<199&&tile.top_type==null){
                    var top=AssetManager.top_tiles.get(elevation>=128?"grass_high":"grass_low");
                    if(top!=null)MapAction.terraformTop(tile,top,false);
                }
                tile.Height=elevation;
        }
        static void Mark(MapBox world,WorldTile tile){
            tile.last_rendered_tile_type=null;
            MapAction.makeTileChanged(tile);world.setTileDirty(tile);
        }
        public static int Height(int kind,int y,Chart r){
            if(kind==1)return 3;
            if(kind==2)return 72;
            if(kind==3||kind==11)return 102;
            if(kind==4)return 100;
            int rel=y-(r.D==0?63:r.Base);
            return Mathf.Clamp(119+rel,108,238);
        }
        static int Pattern(WorldTile tile){
            if(!Visible||seed!=MapBox.current_world_seed_id||tile==null)return 0;
            Chart r=Find(tile.x,tile.y);if(r==null)return 0;
            int k=r.Index(tile.x,tile.y),v=Terrain.Visual(r.Values[k]),refV=k>=r.W?r.Values[k-r.W]:0;
            int diff=refV==0?0:(v>>20)-(refV>>20);
            int band=diff>0?2:diff<0?0:1;
            if(((v>>16)&15)==1)band=1;
            return (v&0xfffff)|(band<<20);
        }
        static Color32 Tint(int code,int noise=0){
            float f=.77f+((code>>20)&3)*.15f+noise*.01f;
            return new Color32((byte)Math.Min(255,((code>>11)&31)*8.22f*f),(byte)Math.Min(255,((code>>5)&63)*4.04f*f),
                (byte)Math.Min(255,(code&31)*8.22f*f),255);
        }
        static void ColorArt(WorldTile __instance,ref Color32 __result){
            int c=Pattern(__instance);if(c!=0)__result=Tint(c);
        }
        static void TileArt(WorldTile __0,ref Tile __result){
            int key=Pattern(__0);if(key==0||!__result||!__result.sprite)return;
            Tile tile;
            if(!Patterns.TryGetValue(key,out tile)){
                if(Patterns.Count>=1024)return;
                // Reuse the native tile's pivot, size, material and collider. No global assets modified.
                var original=__result.sprite;
                int kind=(key>>16)&15;
                var tex=new Texture2D(8,8,TextureFormat.RGBA32,false);
                tex.filterMode=FilterMode.Point;tex.wrapMode=TextureWrapMode.Clamp;
                for(int i=0;i<64;i++){
                    int n=(i*29^i*61^key*37)%15;
                    n=Math.Abs(n)-7;
                    if(kind==6&&(i/8==0||i/8==4))n=-27;
                    if((kind==2||kind==3||kind==11)&&(i==20||i==21||i==56))n=24;
                    if(kind==5)n*=2;
                    if(kind==1)n=0;
                    tex.SetPixel(i%8,i/8,Tint(key,n));
                }
                tex.Apply(false,false);
                Vector2 pivot=new Vector2(original.pivot.x/original.rect.width,original.pivot.y/original.rect.height);
                var sprite=Sprite.Create(tex,new Rect(0,0,8,8),pivot,original.pixelsPerUnit*8f/original.rect.width);
                tile=UnityEngine.Object.Instantiate(__result);tile.sprite=sprite;Patterns[key]=tile;
            }
            __result=tile;
        }
    }
}
