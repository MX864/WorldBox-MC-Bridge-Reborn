using System;
using System.IO;
using System.Linq;
using System.Reflection;
using System.Runtime.InteropServices;
using UnityEngine;

namespace WbMcBridge {
    // Each active page is a normal playable WorldBox map. Inactive pages are native .wbox files.
    static class Frontier {
        static readonly PropertyInfo Cam=typeof(MapBox).GetProperty("camera",(BindingFlags)60);
        static readonly PropertyInfo Move=typeof(MapBox).GetProperty("move_camera",(BindingFlags)60);
        static string file;
        static int generation,dx,dz,dimension,x,z;
        static float started,sendAfter,saveAfter;
        static bool paused,stepped;
        static int stable;
        static bool woken;
        public static bool Loading,Manual;
        public static int Version{get{return generation;}}
        public static int ViewX,ViewZ;
        public static string Title{get{return Atlas.Names[dimension]+"   区域 "+dx+" , "+dz;}}
        static Camera Camera {get{return (Camera)Cam.GetValue(MapBox.instance,null);}}
        public static void Reset(){
            mc=IntPtr.Zero;file=null;Loading=false;stable=0;Manual=false;generation=0;sendAfter=0;woken=false;
        }
        public static void Store(){
            if(file==null||Loading||Config.worldLoading||MapBox.instance==null)return;
            byte[] bytes=SaveManager.currentWorldToSavedMap().toZip();
            string tmp=file+".tmp";
            File.WriteAllBytes(tmp,bytes);
            if(File.Exists(file))File.Replace(tmp,file,null);
            else File.Move(tmp,file);
            saveAfter=Time.realtimeSinceStartup+120;
            Main.Log("stored "+Title+" bytes="+bytes.Length);
        }
        static byte[] Empty(){
            var source=SaveManager.currentWorldToSavedMap();
            var m=new SavedMap();
            m.width=source.width;m.height=source.height;m.saveVersion=source.saveVersion;
            m.hotkey_tabs_data=source.hotkey_tabs_data;m.worldLaws=source.worldLaws;
            m.mapStats=source.mapStats;
            m.camera_pos_x=x;m.camera_pos_y=MapBox.height-1-z;m.camera_zoom=source.camera_zoom;
            m.tileMap.Add("deep_ocean");
            m.tileArray=source.tileArray.Select(a=>new[]{0}).ToArray();
            m.tileAmounts=source.tileAmounts.Select(a=>new[]{a.Sum()}).ToArray();
            return m.toZip();
        }
        public static void Open(BinaryReader b){
            Store();
            bool first=file==null;
            generation=b.ReadInt32();
            Guid uid=Guid.Parse(LocalLink.Read(b));
            dimension=b.ReadByte();dx=b.ReadInt32();dz=b.ReadInt32();x=b.ReadInt32();z=b.ReadInt32();Manual=b.ReadBoolean();
            string folder=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                "WbMcAtlas","sectors",uid.ToString("N"),MapBox.width+"x"+MapBox.height);
            Directory.CreateDirectory(folder);
            string next=Path.Combine(folder,dimension+"_"+dx+"_"+dz+".wbox");
            bool saved=File.Exists(next);
            Main.Log("open "+Title+" cached="+saved);
            Survey.Reset();Inhabitants.Reset(true);Settlements.Set(false);Atlas.Reset();
            ViewX=x;ViewZ=z;Atlas.Active=dimension;
            if(first&&!saved){
                file=next;Store();Finish();return;
            }
            var bytes=saved?File.ReadAllBytes(next):Empty();
            paused=Config.paused;stable=0;started=Time.realtimeSinceStartup;
            Loading=true;file=next;
            SaveManager.loadMapFromBytes(bytes);
        }
        public static bool Await(){
            if(!Loading)return false;
            if(Time.realtimeSinceStartup-started>100)throw new IOException("page loading timeout");
            if(Config.worldLoading||MapBox.instance==null||MapBox.instance.units==null||Time.realtimeSinceStartup-started<.5f){stable=0;return true;}
            if(++stable<6)return true;
            Config.paused=paused;Loading=false;Finish();
            return true;
        }
        static void Finish(){
            Main.AdoptWorld();saveAfter=Time.realtimeSinceStartup+120;
            Main.Link.Send(41,b=>b.Write(generation));
            Center(x,z);sendAfter=Time.realtimeSinceStartup+.4f;
            Main.Log("ready "+Title+" map="+MapBox.width+"x"+MapBox.height);
        }
        static void Center(int a,int b){
            var cam=Camera;
            var ctrl=(MoveCamera)Move.GetValue(MapBox.instance,null);
            if(cam==null)return;
            cam.transform.position=new Vector3(a+.5f,MapBox.height-.5f-b,cam.transform.position.z);
            if(ctrl!=null)ctrl.forceZoom(Mathf.Clamp(cam.orthographicSize,13f,38f));
        }
        public static void Locate(){
            var r=Atlas.Maps[Atlas.Active];
            if(r!=null&&r.Near){Manual=false;Center(r.PlayerX,r.PlayerZ);}
        }
        public static void Travel(int a,int b){
            if(Loading||!Main.Active)return;
            Survey.Close();
            if(a==0&&b==0)Locate();
            Main.Link.Send(42,m=>{m.Write(a);m.Write(b);});
        }
        public static void Tick(){
            if(Time.realtimeSinceStartup>saveAfter&&file!=null)Store();
            if(Input.GetKeyDown(KeyCode.F6)&&Application.isFocused&&Time.realtimeSinceStartup>handoff)Return();
            if(Input.GetKeyDown(KeyCode.F5))Travel(0,0);
            if(Application.isFocused&&(Input.GetKey(KeyCode.LeftShift)||Input.GetKey(KeyCode.RightShift))){
                int a=Input.GetKey(KeyCode.RightArrow)?1:Input.GetKey(KeyCode.LeftArrow)?-1:0;
                int b=Input.GetKey(KeyCode.DownArrow)?1:Input.GetKey(KeyCode.UpArrow)?-1:0;
                if(!stepped&&Math.Abs(a)+Math.Abs(b)==1){Travel(a,b);stepped=true;}
                if(a==0&&b==0)stepped=false;
            }else stepped=false;
            var r=Atlas.Maps[Atlas.Active];
            if(r==null||Time.realtimeSinceStartup<sendAfter||Camera==null)return;
            sendAfter=Time.realtimeSinceStartup+.45f;
            var p=Camera.transform.position;
            ViewX=Mathf.Clamp((int)p.x,0,r.W-1);ViewZ=Mathf.Clamp(r.H-1-(int)p.y,0,r.H-1);
            Main.Link.Send(43,b=>{b.Write(generation);b.Write(ViewX);b.Write(ViewZ);});
            if(!woken||mc==IntPtr.Zero){
                IntPtr h=System.Diagnostics.Process.GetCurrentProcess().MainWindowHandle;
                if(h!=IntPtr.Zero){Main.Link.Send(46,b=>b.Write(h.ToInt64()));woken=true;}
            }
        }
        static IntPtr mc;
        static float handoff;
        [DllImport("user32.dll")]static extern bool SetForegroundWindow(IntPtr window);
        [DllImport("user32.dll")]static extern bool ShowWindowAsync(IntPtr window,int command);
        [DllImport("user32.dll")]static extern bool IsIconic(IntPtr window);
        public static void Window(BinaryReader reader){
            mc=new IntPtr(reader.ReadInt64());
            if(!reader.ReadBoolean())return;
            handoff=Time.realtimeSinceStartup+.65f;
            Main.Shown=true;Survey.Close();Travel(0,0);
        }
        public static void Return(){
            if(mc==IntPtr.Zero)return;
            if(IsIconic(mc))ShowWindowAsync(mc,9);
            bool ok=SetForegroundWindow(mc);
            Main.Log("return MC focus="+ok);
            Main.Link.Send(47,b=>{});
        }
        static void Fill(Rect r,Color c){
            Color old=GUI.color;GUI.color=c;GUI.DrawTexture(r,Texture2D.whiteTexture);GUI.color=old;
        }
        public static void Pin(GUIStyle style){
            var r=Atlas.Maps[Atlas.Active];
            if(r==null||!r.Near||Camera==null||Loading)return;
            var cam=Camera;
            var screen=cam.WorldToScreenPoint(new Vector3(r.PlayerX+.5f,r.H-r.PlayerZ-.5f,0));
            float w=Screen.width/Survey.Scale,h=Screen.height/Survey.Scale;
            float a=screen.x/Survey.Scale,b=(Screen.height-screen.y)/Survey.Scale;
            bool off=a<42||b<60||a>w-42||b>h-100;
            a=Mathf.Clamp(a,46,w-46);b=Mathf.Clamp(b,64,h-102);
            float y=b-43+Mathf.Sin(Time.realtimeSinceStartup*4)*2;
            Color col=new Color(1,.84f,.22f);
            Fill(new Rect(a-39,y-1,78,23),new Color(.05f,.09f,.13f,.95f));
            Fill(new Rect(a-39,y-1,78,2),col);
            GUI.Label(new Rect(a-38,y,76,22),off?"玩家 F5":"MC 玩家",style);
            for(int i=0;i<7;i++)Fill(new Rect(a-7+i,y+22+i,14-2*i,1),col);
            if(!off){
                for(int i=0;i<4;i++){
                    float ax=a+(i%2==0?-11:11),by=b+(i<2?-11:11);
                    Fill(new Rect(ax-(i%2==1?5:0),by,6,2),col);Fill(new Rect(ax,by-(i>=2?5:0),2,6),col);
                }
            }
        }
    }
}
