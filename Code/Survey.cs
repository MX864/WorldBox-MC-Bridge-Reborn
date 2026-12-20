using System;
using System.IO;
using System.Collections.Generic;
using HarmonyLib;
using UnityEngine;

namespace WbMcBridge {
    // Dynamic atlas independent of the finite native kingdom map. Never resize MapBox in place.
    static class Survey {
        struct Dot {public int X,Z,Y,Type;}
        static readonly List<Dot> dots=new List<Dot>();
        static readonly Dictionary<Vector2Int,Texture2D> chunks=new Dictionary<Vector2Int,Texture2D>();
        static readonly string[] layers={"地表","地下切片","矿洞"};
        static int dim,layer,depth=32,epoch,total;
        static float cx,cz,zoom=2;
        static bool fit;
        static Texture2D cached;
        static Chart previous;
        public static float Scale {get{return Mathf.Clamp(Mathf.Min(Screen.width/1170f,Screen.height/745f),1,2.5f);}}
        static bool follow=true,open,dragging;
        static Vector2 mouse;
        static GUIStyle btn,text;
        static float hold;
        static Color bg=new Color(.035f,.066f,.108f,.99f),accent=new Color(.16f,.69f,.57f);
        public static void Install(Harmony h){
            h.Patch(AccessTools.Method(typeof(PlayerControl),"updateControls"),prefix:new HarmonyMethod(typeof(Survey),nameof(Controls)));
        }
        static bool Controls(){
            if(!Main.Active)return true;
            var pos=Input.mousePosition;
            return !open&&Time.realtimeSinceStartup>=hold&&(!Main.Shown||!new Rect(12,78,430,170).Contains(new Vector2(pos.x,Screen.height-pos.y)/Scale));
        }
        static void Clear(){
            foreach(var t in chunks.Values)UnityEngine.Object.Destroy(t);
            chunks.Clear();dots.Clear();total=0;epoch++;
            if(cached!=null)UnityEngine.Object.Destroy(cached);
            cached=null;previous=null;
        }
        public static void Reset(){Clear();open=false;dragging=false;follow=true;}
        public static void Choose(int d,int l,int h){
            fit=!open||dim!=d;Clear();dim=d;layer=l;depth=Mathf.Clamp(h,-64,319);open=true;follow=true;
            Chart chart=Atlas.Maps[dim];
            if(chart!=null){cx=chart.West+chart.W*.5f;cz=chart.North+chart.H*.5f;}
            if(fit)zoom=Mathf.Clamp((Screen.height/Scale-174)/310f,.4f,5);
            Main.Link.Send(30,b=>{b.Write(epoch);b.Write((byte)d);b.Write((byte)l);b.Write(depth);});
            Main.Log("survey "+dim+"/"+layer+" Y="+depth);
        }
        public static void Close(){
            if(!open)return;
            Reset();hold=Time.realtimeSinceStartup+.25f;
            if(Main.Active)Main.Link.Send(30,b=>{b.Write(epoch);b.Write((byte)255);b.Write((byte)0);b.Write(0);});
        }
        public static void Receive(int op,BinaryReader b){
            if(b.ReadInt32()!=epoch||!open)return;
            if(op==32){
                total=b.ReadInt32();int x=b.ReadInt32(),z=b.ReadInt32();dots.Clear();
                while(b.BaseStream.Position<b.BaseStream.Length){
                    Dot pt=new Dot{Type=b.ReadByte(),X=b.ReadInt32(),Z=b.ReadInt32(),Y=b.ReadInt32()};dots.Add(pt);
                    if(pt.Type==1){x=pt.X;z=pt.Z;}
                }
                Chart r=Atlas.Maps[dim];
                if(fit&&total>=36){
                    zoom=Mathf.Clamp((Screen.height/Scale-183)/(16*Mathf.Sqrt(total)),.125f,8);fit=false;
                }
                if(r!=null&&dim==Atlas.Active){x=r.West+r.PlayerX;z=r.North+r.PlayerZ;}
                if(follow){cx=x+.5f;cz=z+.5f;}
                return;
            }
            var k=new Vector2Int(b.ReadInt32(),b.ReadInt32());
            Texture2D t;chunks.TryGetValue(k,out t);
            if(op==33){if(t!=null)UnityEngine.Object.Destroy(t);chunks.Remove(k);return;}
            if(t==null){
                t=new Texture2D(16,16,TextureFormat.RGBA32,false);
                t.filterMode=FilterMode.Point;t.wrapMode=TextureWrapMode.Clamp;chunks[k]=t;
            }
            var pixels=new Color32[256];int prev=0;
            for(int i=0;i<256;i++){
                int v=Terrain.Visual(b.ReadInt32()),kind=(v>>16)&15,alt=v>>20;
                float f=layer==1?1f:i%16==0||prev==0?.92f:Mathf.Clamp(.92f+(alt-prev)*.07f,.58f,1.16f);
                Color32 c=v==0||kind==1?new Color32(18,24,36,255):
                    new Color32((byte)Mathf.Min(255,(v>>11&31)*8.22f*f),(byte)Mathf.Min(255,(v>>5&63)*4.04f*f),(byte)Mathf.Min(255,(v&31)*8.22f*f),255);
                pixels[(15-i/16)*16+i%16]=c;prev=alt;
            }
            t.SetPixels32(pixels);t.Apply(false,false);
        }
        static void Background(float ox,float oy){
            Chart r=Atlas.Maps[dim];
            if(layer!=0||r==null||dim==Atlas.Active||r.Seen==0)return;
            if(previous!=r||cached==null){
                if(cached!=null)UnityEngine.Object.Destroy(cached);
                previous=r;
                cached=new Texture2D(r.W,r.H,TextureFormat.RGBA32,false);
                cached.filterMode=FilterMode.Point;cached.wrapMode=TextureWrapMode.Clamp;
                var pixels=new Color32[r.Values.Length];
                for(int i=0;i<r.Values.Length;i++){
                    int v=Terrain.Visual(r.Values[i]);
                    if(v!=0)pixels[(r.H-1-i/r.W)*r.W+i%r.W]=new Color32((byte)((v>>11&31)*7),(byte)((v>>5&63)*3.45f),(byte)((v&31)*7),255);
                }
                cached.SetPixels32(pixels);cached.Apply(false,true);
            }
            GUI.DrawTexture(new Rect(ox+r.West*zoom,oy+r.North*zoom,r.W*zoom,r.H*zoom),cached);
        }
        static void Fill(Rect r,Color c){
            Color old=GUI.color;GUI.color=c;GUI.DrawTexture(r,Texture2D.whiteTexture);GUI.color=old;
        }
        static bool Button(float x,float y,float w,string title,bool active=false){
            Rect r=new Rect(x,y,w,28);
            var hover=r.Contains(Event.current.mousePosition);
            Fill(r,active?accent:hover?new Color(.25f,.36f,.45f):new Color(.14f,.21f,.29f));
            return GUI.Button(r,title,btn);
        }
        public static void Draw(GUIStyle label){
            if(btn==null){btn=new GUIStyle(label){alignment=TextAnchor.MiddleCenter,fontSize=14};text=new GUIStyle(label){fontSize=14};}
            if(!open){
                Frontier.Pin(btn);
                for(int i=0;i<3;i++)if(Button(19+103*i,161,99,Atlas.Names[i]))Choose(i,0,depth);
                if(Button(328,161,90,"矿洞"))Choose(Atlas.Active,2,Atlas.Maps[Atlas.Active]==null?32:Atlas.Maps[Atlas.Active].PlayerY);
                if(Button(19,195,54,"西"))Frontier.Travel(-1,0);
                if(Button(77,195,54,"北"))Frontier.Travel(0,-1);
                if(Button(135,195,54,"南"))Frontier.Travel(0,1);
                if(Button(193,195,54,"东"))Frontier.Travel(1,0);
                if(Button(251,195,42,"F5",true))Frontier.Travel(0,0);
                if(Button(297,195,62,"撤地形"))Terrain.Undo();
                if(Button(363,195,55,"回MC"))Frontier.Return();
                return;
            }
            float w=Screen.width/Scale-32,h=Screen.height/Scale-32;
            GUI.BeginGroup(new Rect(16,16,w,h));
            Fill(new Rect(0,0,w,h),bg);
            for(int i=0;i<3;i++)if(Button(14+i*82,12,77,Atlas.Names[i],dim==i))Choose(i,layer,depth);
            for(int i=0;i<3;i++)if(Button(14+i*82,47,77,layers[i],layer==i))Choose(dim,i,depth);
            if(Button(w-113,12,99,"返回文明"))Close();
            if(Button(272,12,40,"−"))zoom=Mathf.Max(.125f,zoom*.5f);
            if(Button(316,12,40,"+"))zoom=Mathf.Min(32f,zoom*2);
            if(Button(361,12,83,"跟随玩家",follow))follow=true;
            if(layer!=0){
                if(Button(272,47,42,"− 8"))Choose(dim,layer,depth-8);
                if(Button(319,47,37,"− 1"))Choose(dim,layer,depth-1);
                GUI.Label(new Rect(368,47,68,28),"Y "+depth,text);
                if(Button(433,47,37,"+ 1"))Choose(dim,layer,depth+1);
                if(Button(475,47,42,"+ 8"))Choose(dim,layer,depth+8);
                if(Button(522,47,86,"玩家高度"))Choose(dim,layer,Atlas.Maps[dim]==null?depth:Atlas.Maps[dim].PlayerY);
            }else GUI.Label(new Rect(272,47,410,28),"滚轮缩放    拖动平移    已绘制 "+chunks.Count+" / "+total+" 区块",text);
            var area=new Rect(12,84,w-24,h-125);
            var ev=Event.current;
            if(ev.type==EventType.MouseUp)dragging=false;
            if(area.Contains(ev.mousePosition)){
                if(ev.type==EventType.ScrollWheel){
                    fit=false;float old=zoom;zoom=Mathf.Clamp(zoom*(ev.delta.y<0?1.25f:.8f),.125f,32f);
                    var delta=(ev.mousePosition-area.center)*(1/old-1/zoom);cx+=delta.x;cz+=delta.y;follow=false;ev.Use();
                }else if(ev.type==EventType.MouseDown){dragging=true;mouse=ev.mousePosition;ev.Use();}
                else if(dragging&&ev.type==EventType.MouseDrag){
                    var delta=ev.mousePosition-mouse;fit=false;cx-=delta.x/zoom;cz-=delta.y/zoom;mouse=ev.mousePosition;follow=false;ev.Use();
                }
            }
            Vector2 hovered=(ev.mousePosition-area.center)/zoom;
            GUI.BeginGroup(area);
            Fill(new Rect(0,0,area.width,area.height),new Color(.014f,.027f,.047f));
            float ox=area.width/2-cx*zoom,oy=area.height/2-cz*zoom;
            if(ev.type==EventType.Repaint){
                Background(ox,oy);
                foreach(var pair in chunks){
                    var rect=new Rect(ox+pair.Key.x*16*zoom,oy+pair.Key.y*16*zoom,16*zoom+.2f,16*zoom+.2f);
                    if(rect.xMax>=0&&rect.yMax>=0&&rect.x<area.width&&rect.y<area.height)GUI.DrawTexture(rect,pair.Value);
                }
                foreach(var p in dots){
                    float size=p.Type==1?14:Mathf.Clamp(zoom,3,8);
                    float x=ox+(p.X+.5f)*zoom-size*.5f,y=oy+(p.Z+.5f)*zoom-size*.5f;
                    if(x<0||y<0||x>area.width||y>area.height)continue;
                    if(p.Type==1){Fill(new Rect(x-28,y-24,70,22),bg);GUI.Label(new Rect(x-28,y-24,70,22),"MC 玩家",btn);}
                    Fill(new Rect(x-1,y-1,size+2,size+2),Color.black);
                    Fill(new Rect(x,y,size,size),p.Type==1?Color.yellow:p.Type==2?Color.cyan:p.Type==3?new Color(1,.24f,.25f):Color.white);
                }
            }
            if(layer==0&&dim!=Atlas.Active&&Atlas.Maps[dim]!=null)GUI.Label(new Rect(14,10,470,26),"缓存地表    已加载的区块会实时刷新",text);
            else if(chunks.Count==0)GUI.Label(new Rect(0,area.height*.5f-20,area.width,40),Atlas.Maps[dim]==null?"请先在 MC 进入这个维度":"请在 MC 进入这个维度，等待加载区块",btn);
            GUI.EndGroup();
            GUI.Label(new Rect(16,h-38,w-30,32),"X "+Mathf.FloorToInt(cx+hovered.x)+"    Z "+Mathf.FloorToInt(cz+hovered.y)+"       黄 · 玩家     青 · 居民     红 · 敌对     白 · 其他      "+(layer==0?"":chunks.Count+" / "+total+" 区块"),text);
            GUI.EndGroup();
        }
    }
}
