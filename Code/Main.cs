using System;
using System.Collections.Generic;
using System.IO;
using System.Reflection;
using HarmonyLib;
using NeoModLoader.api;
using UnityEngine;

namespace WbMcBridge {
    public class Main:BasicMod<Main> {
        internal static LocalLink Link;
        public static bool Active {get{return Link!=null&&!Link.Closed;}}
        static int seed;
        static object units;
        static string info="";
        static float until;
        static string path;
        public static bool Shown {get{return show;}set{show=value;}}
        static bool show=true,book,background;
        static GUIStyle label;
        static readonly Dictionary<string,float> Timers=new Dictionary<string,float>();
        static readonly HashSet<string> Weapons=new HashSet<string>{
            "atomic_bomb","czar_bomba","antimatter_bomb","bomb","grenade","tnt","tnt_timed","napalm_bomb",
            "crab_bomb","water_bomb","santa_bomb","meteorite","acid","lava","heatray","lightning","tornado","earthquake","infinity_coin","force","grey_goo"
        };
        public static void Log(string msg){
            Debug.Log("[WbMcBridge] "+msg);
            try{if(path!=null)File.AppendAllText(path,DateTime.Now.ToString("HH:mm:ss")+" "+msg+Environment.NewLine);}catch{}
        }
        internal static void Notify(string msg){info=msg;until=Time.realtimeSinceStartup+5;Log(msg);}
        protected override void OnModLoad(){
            path=Path.Combine(GetDeclaration().FolderPath,"mod.log");
            Log("1.2.3-beta MC authority. F8 to connect.");
            var h=new Harmony("yg.worldbox.mcbridge.atlas");
            try{Atlas.Install(h);}catch(Exception e){Log("Tile renderer: "+e);}
            WbSpeedCap.Install();
            try{
                Survey.Install(h);
                h.Patch(AccessTools.Method(typeof(Actor),"dieAndDestroy"),prefix:new HarmonyMethod(typeof(Main),nameof(CheckDeath)));
                h.Patch(AccessTools.Method(typeof(Actor),"die"),prefix:new HarmonyMethod(typeof(Main),nameof(CheckDeath)));
                h.Patch(AccessTools.Method(typeof(ActionLibrary),"startCrabzillaNuke"),prefix:new HarmonyMethod(typeof(Main),nameof(CrabEnd)));
                h.Patch(AccessTools.Method(typeof(CrabArm),"damageWorld"),prefix:new HarmonyMethod(typeof(Main),nameof(Claw)));
            }catch(Exception e){Log("Input / claw hook: "+e);}
            foreach(string fn in new[]{"spawnDrops","heatrayFX","drawHeatray","spawnLightning","spawnTornado","spawnEarthquake","spawnMeteorite","spawnCloudAcid","spawnForce","spawnInfinityCoin","drawGreyGoo"}){
                try{
                    var m=AccessTools.Method(typeof(PowerLibrary),fn);
                    h.Patch(m,prefix:new HarmonyMethod(typeof(Main),fn=="spawnDrops"?nameof(Drops):nameof(Power)));
                }catch(Exception e){Log("Cannot intercept "+fn+" "+e.Message);}
            }
        }
        public static void AdoptWorld(){seed=MapBox.current_world_seed_id;units=MapBox.instance.units;}
        public static bool Toggle(){
            if(Link!=null){Disconnect();Notify("已断开 MC 联动");return false;}
            var world=MapBox.instance;
            if(world==null||Config.worldLoading||world.units==null||MapBox.width<32)return false;
            seed=MapBox.current_world_seed_id;units=world.units;
            Frontier.Reset();Atlas.Reset();Timers.Clear();Settlements.Set(false);book=false;
            show=true;background=Application.runInBackground;Application.runInBackground=true;
            Link=new LocalLink(MapBox.width,MapBox.height);Terrain.Start();
            Notify("正在连接 MC，地图将接收实际地表");return true;
        }
        static void Disconnect(){
            Terrain.Stop();
            if(units!=null&&MapBox.instance!=null&&units==MapBox.instance.units&&seed==MapBox.current_world_seed_id)try{Frontier.Store();}catch(Exception e){Log("save failed "+e);}
            Frontier.Reset();
            if(Link!=null){Link.Dispose();Application.runInBackground=background;}
            Link=null;
            var w=MapBox.instance;
            Inhabitants.Reset(!Config.worldLoading&&w!=null&&units==w.units&&seed==MapBox.current_world_seed_id);
            units=null;Survey.Reset();Atlas.Reset();
        }
        void OnApplicationQuit(){if(Link!=null)Disconnect();}
        static bool Relay(WorldTile t,string kind){
            if(!Active||t==null||kind==null||!Weapons.Contains(kind))return false;
            Chart r=Atlas.Find(t.x,t.y);if(r==null)return false;
            float now=Time.realtimeSinceStartup,due;
            if(Timers.TryGetValue(kind,out due)&&due>now)return true;
            Timers[kind]=now+(kind=="grey_goo"?2f:kind=="heatray"?.15f:kind=="acid"?.22f:.55f);
            int x=t.x-r.X,z=r.Y+r.H-1-t.y;
            Link.Send(10,b=>{b.Write((byte)r.D);b.Write(x);b.Write(z);LocalLink.Put(b,kind);});
            info=NamesAt(r,x,z)+"   "+kind;until=now+2;
            return true;
        }
        static string NamesAt(Chart r,int dx,int dz){return Atlas.Names[r.D]+"  X "+(r.West+dx)+"  Z "+(r.North+dz);}
        static readonly System.Reflection.FieldInfo Owner=AccessTools.Field(typeof(BaseActorComponent),"actor");
        static void CheckDeath(Actor __instance){
            var a=__instance;if(!Active||Frontier.Loading||a==null||a.asset==null||a.asset.id!="crabzilla")return;
            var p=a.current_position;CrabSignal(a,(int)p.x,(int)p.y,true);
        }
        static void CrabEnd(BaseSimObject __0,WorldTile __1){
            var a=__0 as Actor;
            if(a!=null&&Active&&__1!=null&&!Frontier.Loading)CrabSignal(a,__1.x,__1.y,true);
        }
        public static bool CrabSignal(Actor a,int x,int y,bool death){
            if(!Active||Frontier.Loading||a==null)return false;
            var r=Atlas.Maps[Atlas.Active];if(r==null)return false;
            var pos=a.current_position;long id=a.getData().id;
            if(death){
                string key="dead"+id;
                float due;if(Timers.TryGetValue(key,out due)&&due>Time.realtimeSinceStartup)return true;
                Timers[key]=Time.realtimeSinceStartup+2;
            }
            if(!death){
                float now=Time.realtimeSinceStartup,due;
                if(Timers.TryGetValue("claw"+id,out due)&&due>now)return true;
                Timers["claw"+id]=now+.075f;
            }
            Link.Send(50,b=>{b.Write(Frontier.Version);b.Write(id);b.Write(death);b.Write(pos.x);b.Write(r.H-pos.y);b.Write(x);b.Write(r.H-1-y);});
            if(death)Log("crabzilla detonate "+id);
            return true;
        }
        static bool Claw(Transform ___laserPoint,Crabzilla ___crabzilla){
            if(!Active||___laserPoint==null||___crabzilla==null)return true;
            var p=___laserPoint.position;
            return !CrabSignal(Owner.GetValue(___crabzilla) as Actor,(int)p.x,(int)p.y,false);
        }
        static bool Drops(WorldTile __0,GodPower __1,ref bool __result){
            if(__1==null||!Relay(__0,__1.drop_id??__1.id))return true;
            __result=true;return false;
        }
        static bool Power(MethodBase __originalMethod,WorldTile __0,ref bool __result){
            string id;
            switch(__originalMethod.Name){
                case "drawHeatray":case "heatrayFX":id="heatray";break;
                case "spawnInfinityCoin":id="infinity_coin";break;
                case "drawGreyGoo":id="grey_goo";break;
                case "spawnCloudAcid":id="acid";break;
                default:id=__originalMethod.Name.Substring(5).ToLowerInvariant();break;
            }
            if(!Relay(__0,id))return !(Active&&id=="grey_goo");
            if(id=="infinity_coin")return true;
            __result=true;return false;
        }
        static void Process(MapBox world,byte[] packet){
            using(var b=new BinaryReader(new MemoryStream(packet))){
                int op=b.ReadByte();switch(op){
                    case 40:Frontier.Open(b);break;
                    case 44:Frontier.Locate();break;
                    case 46:Frontier.Window(b);break;
                    case 31:case 32:case 33:Survey.Receive(op,b);break;
                    case 34:Inhabitants.Correct(world,b);break;
                    case 2:Atlas.Read(b);break;
                    case 3:Inhabitants.MirrorMob(world,b);break;
                    case 4:Inhabitants.Portrait(b);break;
                    case 5:Inhabitants.Hurt(b);break;
                    case 6:Atlas.Bind(b);if(!book){book=true;TraitBook.Publish();}break;
                    case 21:TraitBook.Edit(b);break;
                    case 7:Atlas.Active=b.ReadByte();Notify("当前维度  "+Atlas.Names[Atlas.Active]);break;
                    case 8:Inhabitants.Remove(b.ReadInt32());break;
                    case 9:Notify(LocalLink.Read(b));break;
                    case 16:Settlements.Set(b.ReadBoolean());break;
                    case 17:Settlements.Ruin(b.ReadInt64());break;
                    case 15:{
                        var r=Atlas.Maps[b.ReadByte()];if(r==null)break;
                        r.PlayerX=b.ReadInt32();r.PlayerZ=b.ReadInt32();r.PlayerY=b.ReadInt32();
                        r.Near=r.PlayerX>=0&&r.PlayerX<r.W&&r.PlayerZ>=0&&r.PlayerZ<r.H;break;
                    }
                }
            }
        }
        void Update(){
            try{
                if(Input.GetKeyDown(KeyCode.F8))Toggle();
                if(Input.GetKeyDown(KeyCode.F9)){Survey.Close();show=!show;}
                if(Link==null)return;
                if(Frontier.Await())return;
                var world=MapBox.instance;
                if(world==null||Config.worldLoading||seed!=MapBox.current_world_seed_id||world.units!=units){
                    Disconnect();return;
                }
                if(Link.Closed){string error=Link.Failure;Disconnect();Notify("联动已关闭，请先在 MC 单人世界按 F8  "+error);return;}
                byte[] packet;
                for(int i=0;i<340&&!Frontier.Loading&&Link.Incoming.TryDequeue(out packet);i++)Process(world,packet);
                if(Frontier.Loading)return;
                Terrain.Flush();Frontier.Tick();Atlas.Paint(world);
                Inhabitants.Tick(world);Settlements.Tick(world);
            }catch(Exception ex){Log("bridge exception "+ex);Disconnect();Notify("联动暂停，详见 mod.log");}
        }
        void OnGUI(){
            if(!show||(!Active&&Time.realtimeSinceStartup>until))return;
            if(label==null)label=new GUIStyle(GUI.skin.label){fontSize=14,alignment=TextAnchor.MiddleLeft};
            if(LocalizedTextManager.current_font!=null)label.font=LocalizedTextManager.current_font;
            var before=GUI.matrix;
            GUIUtility.ScaleAroundPivot(new Vector2(Survey.Scale,Survey.Scale),Vector2.zero);
            Chart r=Atlas.Maps[Atlas.Active];
            string where=r==null?"":NamesAt(r,r.PlayerX,r.PlayerZ)+"  Y "+r.PlayerY+(r.Near?"":"   F5 回到玩家");
            GUI.Box(new Rect(12,78,416,154),"");
            GUI.Label(new Rect(24,81,396,25),"MC 1.2.3-beta    "+(Time.realtimeSinceStartup<until?info:where),label);
            GUI.Label(new Rect(24,105,398,25),"" +Frontier.Title+"     F6 返回 MC   F9 隐藏",label);
            GUI.Label(new Rect(24,129,398,25),"MC 单位 "+Inhabitants.Count+"    居民 "+Inhabitants.Visitors+"    待更新 "+Atlas.Pending+"    F8 断开",label);
            if(Active)Survey.Draw(label);
            GUI.matrix=before;
        }
    }
}
