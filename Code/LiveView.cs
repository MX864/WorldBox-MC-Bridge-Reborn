using System;
using System.Reflection;
using System.Collections.Generic;
using UnityEngine;
namespace WbMcBridge {
    static class LiveView {
        public const int Side=32,Size=4096;
        static readonly Dictionary<Sprite,byte[]> Frames = new Dictionary<Sprite,byte[]>();
        static readonly MethodInfo Render = typeof(Actor).GetMethod("getSpriteToRender", (BindingFlags)52);
        static readonly MethodInfo CheckHead=typeof(Actor).GetMethod("checkSpriteHead",(BindingFlags)52);
        static readonly FieldInfo Head=typeof(Actor).GetField("cached_sprite_head",(BindingFlags)52);
        static readonly FieldInfo Offset=typeof(AnimationFrameData).GetField("pos_head",(BindingFlags)52);
        static readonly Dictionary<Tuple<Sprite,Sprite,int,int>,byte[]> Composed=
            new Dictionary<Tuple<Sprite,Sprite,int,int>,byte[]>();
        static readonly FieldInfo Flip = typeof(Actor).GetField("flip", (BindingFlags)52);

        static Texture2D _read;
        static int _remaining;
        static bool _warned, _logged;

        public static void Refresh(){_remaining=8;}
        public static byte[] Capture(Actor a, out bool flip, out float aspect)
        {
            flip=false;
            aspect=1;
            if (a.asset == null ||
                a.asset.id.StartsWith("wbmc_") || SystemInfo.graphicsDeviceType==UnityEngine.Rendering.GraphicsDeviceType.Null)
                return null;
            try
            {
                flip = Flip!=null && (bool)Flip.GetValue(a);
                Sprite sprite = (Sprite)Render.Invoke(a,null);
                if (!sprite || !sprite.texture) return null;
                aspect=Mathf.Clamp(sprite.rect.width/Mathf.Max(1,sprite.rect.height),0.35f,3);
                byte[] pixels=ReadFrame(sprite);
                if (pixels==null || CheckHead==null || Head==null || Offset==null) return pixels;
                var anim=a.getAnimationFrameData();
                if(anim==null || !anim.show_head)return pixels;
                try
                {
                    CheckHead.Invoke(a,null);
                    var top=Head.GetValue(a) as Sprite;
                    if(!top || top==sprite || !top.texture)return pixels;
                    var pos=sprite.pivot+(Vector2)Offset.GetValue(anim)-top.pivot;
                    int left=Mathf.RoundToInt(Side*pos.x/sprite.rect.width);
                    int bottom=Mathf.RoundToInt(Side*pos.y/sprite.rect.height);
                    var key=Tuple.Create(sprite,top,left,bottom);
                    byte[] result;
                    if(Composed.TryGetValue(key,out result))return result;
                    var layer=ReadFrame(top);
                    if(layer==null)return pixels;
                    int w=Mathf.Max(1,Mathf.RoundToInt(Side*top.rect.width/sprite.rect.width));
                    int h=Mathf.Max(1,Mathf.RoundToInt(Side*top.rect.height/sprite.rect.height));
                    result=(byte[])pixels.Clone();
                    for(int y=Math.Max(0,bottom);y<Math.Min(Side,bottom+h);y++)
                    for(int x=Math.Max(0,left);x<Math.Min(Side,left+w);x++)
                    {
                        int src=4*(((y-bottom)*Side/h)*Side+(x-left)*Side/w);
                        if(layer[src+3]>100)Buffer.BlockCopy(layer,src,result,4*(y*Side+x),4);
                    }
                    if(Composed.Count>=512)Composed.Clear();
                    Composed[key]=result;
                    return result;
                }
                catch(Exception ex){if(!_warned)Main.Log("[view] head: "+ex.Message);_warned=true;return pixels;}
            }
            catch (Exception e) { if (!_warned) Main.Log("[view] " + e); _warned=true; return null; }
        }

        static byte[] ReadFrame(Sprite sprite)
        {
            byte[] cached;
            if (Frames.TryGetValue(sprite,out cached)) return cached;
            if (_remaining-- <= 0) return null;
            Rect rect=sprite.textureRect;
            var t=sprite.texture;
            if (!_read) _read=new Texture2D(Side,Side,TextureFormat.RGBA32,false);
            var prev=RenderTexture.active;
            var rt=RenderTexture.GetTemporary(Side,Side,0,RenderTextureFormat.ARGB32);
            try
            {
                Graphics.Blit(t,rt,new Vector2(rect.width/t.width,rect.height/t.height),
                    new Vector2(rect.x/t.width,rect.y/t.height));
                RenderTexture.active=rt;
                _read.ReadPixels(new Rect(0,0,Side,Side),0,0,false);
                var pixels=_read.GetPixels32();
                byte[] data=new byte[Size];
                int visible=0;
                for (int i=0,j=0;i<pixels.Length;i++,j+=4)
                {
                    Color32 c=pixels[i];
                    data[j]=c.r; data[j+1]=c.g; data[j+2]=c.b; data[j+3]=c.a;
                    if (c.a>10) visible++;
                }
                if (visible==0 || (visible==pixels.Length && data[0]==205 && data[3]==205)) return null;
                if (!_logged) { Main.Log("[view] WB frame"+" pixels="+visible); _logged=true; }
                if (Frames.Count>=512) Frames.Clear();
                Frames[sprite]=data;
                return data;
            }
            finally { RenderTexture.active=prev; RenderTexture.ReleaseTemporary(rt); }
        }
    }
}
