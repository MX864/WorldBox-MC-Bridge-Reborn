using System;
using System.Collections.Generic;
using System.Linq;
using System.IO;
using UnityEngine;

namespace WbMcBridge {
    static class Inhabitants {
        sealed class Mirror {
            public Actor Unit;
            public long Id;
            public string Traits,Type;
            public Vector2 Aim,Now;public Chart Region;
            public bool Valid {get{return Unit!=null&&!Unit.isRekt()&&Unit.isAlive()&&Unit.asset!=null&&Unit.getData().id==Id&&Unit.asset.id.StartsWith("wbmc_",StringComparison.Ordinal);}}
        }
        sealed class Visitor {public Actor Unit;public byte[] Sent;public int Cycle;public double Attack=double.NaN;public bool Enlarged;}
        static readonly System.Reflection.FieldInfo AttackTime=HarmonyLib.AccessTools.Field(typeof(Actor),"last_attack_timestamp");
        static readonly System.Reflection.FieldInfo Flying=HarmonyLib.AccessTools.Field(typeof(Actor),"_flying");
        static readonly System.Reflection.FieldInfo Sleeping=HarmonyLib.AccessTools.Field(typeof(Actor),"_has_status_sleeping");
        static void Restore(long id,Visitor visitor){
            var a=visitor.Unit;
            if(!visitor.Enlarged||a==null||a.isRekt()||a.getData().id!=id||!Mathf.Approximately(a.current_scale.x,.45f))return;
            float scale=.1f*a.getScaleMod();
            a.current_scale=new Vector3(scale,scale,1);
        }
        static readonly Dictionary<string,Sprite> Images=new Dictionary<string,Sprite>();
        static readonly Dictionary<int,Mirror> Mirrors=new Dictionary<int,Mirror>();
        static readonly Dictionary<long,Visitor> Natives=new Dictionary<long,Visitor>();
        static readonly HashSet<string> Hostile=new HashSet<string>{
            "zombie","skeleton","demon","bandit","evil_mage","necromancer","dragon","cold_one","fire_skull","alien",
            "fire_elemental","fire_elemental_blob","ghost","mush_animal","jumpy_skull","greg","UFO","tumor_monster",
            "undead","aliens","mush","tumor","assimilators","biomass","super_pumpkin"
        };
        static float next;
        static int cycle;
        static Actor avatar;
        public static int Count {get{return Mirrors.Count;}}
        public static int Visitors {get{return Natives.Count;}}
        static string Asset(string type){return "wbmc_"+type.Replace("minecraft:","").Replace(':','_').Replace('/','_');}
        static void Ensure(string type){
            var lib=AssetManager.actor_library;
            string id=Asset(type);if(lib.get(id)!=null)return;
            if(Images.Count>500)return;
            var a=lib.clone(id,"$mob_no_genes$");
            a.base_asset_id=id;a.units=new HashSet<Actor>();
            a.has_advanced_textures=a.need_colored_sprite=a.use_phenotypes=false;
            a.has_baby_form=a.can_have_subspecies=a.can_turn_into_zombie=false;
            a.skip_save=a.skip_fight_logic=a.has_override_sprite=true;
            a.can_attack_buildings=false;a.shadow=false;a.die_in_lava=false;a.can_be_killed_by_stuff=false;
            a.can_be_inspected=true;
            a.texture_asset=new ActorTextureSubAsset(id,false);
            a.check_flip=(unit,tile)=>false;
            a.get_override_sprite=u=>Icon(type);
            a.kingdom_id_wild=type=="player"?"neutral":"neutral_animals";
            a.name_locale=type;
            a.base_stats["health"]=100;a.base_stats["damage"]=0;a.base_stats["speed"]=0;
            a.base_stats["lifespan"]=10000;a.base_stats["scale"]=type=="minecraft:ender_dragon"?.2f:.1f;
            a.base_stats["mass"]=a.base_stats["size"]=1;
        }
        static Sprite marker;
        static Sprite Icon(string type){
            Sprite s;
            if(Images.TryGetValue(type,out s))return s;
            if(!marker){
                var pix=new Color32[64];
                for(int i=0;i<64;i++)if(Math.Abs(i%8-3)+Math.Abs(i/8-3)<3)pix[i]=new Color32(60,234,207,255);
                marker=MakeSprite(pix,8);
            }
            return marker;
        }
        public static void Portrait(BinaryReader b){
            string type=LocalLink.Read(b);byte[] raw=b.ReadBytes(4096);if(raw.Length!=4096||Images.Count>=500)return;
            var pixels=new Color32[1024];int visible=0;
            for(int i=0;i<pixels.Length;i++){
                int j=i*4;pixels[i]=new Color32(raw[j],raw[j+1],raw[j+2],raw[j+3]);if(raw[j+3]>15)visible++;
            }
            if(visible==0)return;
            int side=type=="minecraft:ender_dragon"?32:10;
            var icon=Resize(pixels,32,side);
            Sprite old;if(Images.TryGetValue(type,out old)){old.texture.SetPixels32(icon);old.texture.Apply(false,false);}
            else Images[type]=MakeSprite(icon,side);
            if(type=="player")Main.Log("player pixels="+visible);
        }
        static string TraitNames(Actor actor){
            var ts=actor.getTraits();
            if(ts==null||ts.Count==0)return "";
            return string.Join(",",ts.Where(t=>t!=null).Select(t=>t.id).OrderBy(t=>t,StringComparer.Ordinal));
        }
        public static void MirrorMob(MapBox world,BinaryReader b){
            var r=Atlas.Maps[b.ReadByte()];int eid=b.ReadInt32();float dx=b.ReadSingle(),dz=b.ReadSingle();
            float health=b.ReadSingle(),max=b.ReadSingle();
            string type=LocalLink.Read(b),label=LocalLink.Read(b),saved=LocalLink.Read(b);
            if(r==null||type.Length>144||!(dx>=0&&dx<r.W&&dz>=0&&dz<r.H))return;
            Vector2 pos=r.At(dx,dz);
            WorldTile tile=world.GetTile(r.X+(int)dx,r.Y+r.H-1-(int)dz);
            if(tile==null)return;
            Mirror m;
            if(!Mirrors.TryGetValue(eid,out m)||!m.Valid||m.Type!=type){
                Remove(eid);Ensure(type);
                var made=world.units.spawnNewUnit(Asset(type),tile,false,false,0f,null,false,true);
                if(made==null)return;
                WbAccess.SetName(made,label);
                if(type=="player")avatar=made;
                foreach(string t in saved.Split(','))if(!string.IsNullOrEmpty(t)&&AssetManager.traits.get(t)!=null)made.addTrait(t,false);
                m=new Mirror{Unit=made,Aim=pos,Now=pos,Region=r,Type=type,Id=made.getData().id,Traits=TraitNames(made)};
                Mirrors[eid]=m;
            }
            var u=m.Unit;u.stopSleeping();
            if(m.Region!=r||(m.Aim-pos).sqrMagnitude>24*24){m.Now=pos;m.Region=r;}
            m.Aim=pos;
            int h=Math.Max(1,Mathf.RoundToInt(health/Math.Max(max,1)*u.getMaxHealth()));
            if(u.getHealth()!=h)u.setHealth(h,false);
            string traits=TraitNames(u);
            if(traits!=m.Traits){
                m.Traits=traits;
                Main.Link.Send(13,p=>{p.Write(eid);LocalLink.Put(p,traits);});
            }
        }
        public static Actor Resolve(bool native,long key){
            Visitor v;Mirror m;
            if(native)return Natives.TryGetValue(key,out v)&&v.Unit!=null&&v.Unit.getData().id==key?v.Unit:null;
            return Mirrors.TryGetValue((int)key,out m)&&m.Valid?m.Unit:null;
        }
        public static void Remove(int eid){
            Mirror m;
            if(!Mirrors.TryGetValue(eid,out m))return;
            Mirrors.Remove(eid);
            if(m.Valid)m.Unit.dieAndDestroy(AttackType.None);
            if(avatar==m.Unit)avatar=null;
        }
        public static void Hurt(BinaryReader b){
            long key=b.ReadInt64();float loss=b.ReadSingle();bool fatal=b.ReadByte()!=0;
            Visitor m;
            if(Natives.TryGetValue(key,out m)&&m.Unit!=null&&m.Unit.isAlive()&&m.Unit.getData().id==key&&loss>0)
                WbAccess.Hurt(m.Unit,loss,avatar,fatal);
        }
        public static void Reset(bool clean){
            if(clean)foreach(int k in Mirrors.Keys.ToArray())Remove(k);
            foreach(var pair in Natives)Restore(pair.Key,pair.Value);
            Mirrors.Clear();Natives.Clear();avatar=null;
        }
        public static void Correct(MapBox w,BinaryReader b){
            long id=b.ReadInt64();int dim=b.ReadByte();float x=b.ReadSingle(),z=b.ReadSingle();
            var r=Atlas.Maps[dim];Visitor visitor;
            if(r==null||!Natives.TryGetValue(id,out visitor))return;
            Actor a=visitor.Unit;
            if(a==null||!a.isAlive()||a.getData().id!=id||a.asset.id=="crabzilla")return;
            Vector2 goal=r.At(x,z),now=a.current_position;
            if((goal-now).sqrMagnitude<.4f)return;
            var pos=Vector2.MoveTowards(now,goal,.53f);
            var tile=w.GetTile((int)pos.x,(int)pos.y);
            if(tile!=null&&r.Contains(tile.x,tile.y))WbAccess.Position(a,tile,pos);
        }
        public static void Tick(MapBox world){
            foreach(var m in Mirrors.Values){
                if(!m.Valid)continue;
                float dt=Mathf.Min(Time.unscaledDeltaTime,.12f);
                m.Now=Vector2.Lerp(m.Now,m.Aim,1f-Mathf.Exp(-16f*dt));
                var tile=world.GetTile(Mathf.FloorToInt(m.Now.x),Mathf.FloorToInt(m.Now.y));
                if(tile!=null)WbAccess.Position(m.Unit,tile,m.Now);
            }
            if(Time.realtimeSinceStartup<next)return;
            next=Time.realtimeSinceStartup+.078f;
            var r=Atlas.Maps[Atlas.Active];if(r==null)return;
            var here=r.At(r.PlayerX+.5f,r.PlayerZ+.5f);var center=r.At(Frontier.ViewX+.5f,Frontier.ViewZ+.5f);cycle++;
            LiveView.Refresh();
            var units=world.units.getSimpleList();
            int count=0;
            foreach(Actor a in units){
                if(a==null||a.current_tile==null||a.asset==null||!a.isAlive()||a.asset.id.StartsWith("wbmc_",StringComparison.Ordinal))continue;
                Vector2 pos=a.current_position;
                if(((pos-center).sqrMagnitude>72*72&&(pos-here).sqrMagnitude>72*72&&a.asset.id!="crabzilla")||!r.Contains((int)pos.x,(int)pos.y))continue;
                if(count++>=112&&a.asset.id!="crabzilla")continue;
                var id=a.getData().id;
                Visitor ent;if(!Natives.TryGetValue(id,out ent))Natives[id]=ent=new Visitor{Unit=a};
                ent.Cycle=cycle;
                bool flip;float ratio;
                flip=false;var image=a.asset.id=="crabzilla"?null:LiveView.Capture(a,out flip,out ratio);
                bool send=image!=null&&(image!=ent.Sent||cycle%25==0);
                bool civ=a.isKingdomCiv();
                bool enemy=!civ&&(Hostile.Contains(a.asset.id)||(a.kingdom!=null&&a.kingdom.asset!=null&&Hostile.Contains(a.kingdom.asset.id)));
                var kingdom=civ?a.kingdom:null;
                var alliance=kingdom==null?null:kingdom.getAlliance();
                int flags=(enemy?1:0)|(civ?2:0)|(a.isKing()?4:0)|(flip?8:0);
                if(a.isBaby())flags|=16;
                if(a.position_height>.5f||(Flying!=null&&(bool)Flying.GetValue(a)))flags|=32;
                if(AttackTime!=null){
                    double now=(double)AttackTime.GetValue(a);
                    if(!double.IsNaN(ent.Attack)&&now>ent.Attack)flags|=64;
                    ent.Attack=now;
                }
                if(Sleeping!=null&&(bool)Sleeping.GetValue(a))flags|=128;
                if((a.asset.id=="dragon"||a.asset.id=="zombie_dragon")&&a.current_scale.x>0&&a.current_scale.x<.45f){
                    ent.Enlarged=true;
                    a.current_scale=new Vector3(.45f,.45f,1);
                }
                Main.Link.Send(11,b=>{
                    b.Write((byte)r.D);b.Write(id);b.Write(pos.x-r.X);b.Write(r.Y+r.H-pos.y);
                    b.Write(a.getHealth());b.Write(a.getMaxHealth());b.Write(WbAccess.Stat(a,"damage"));b.Write(WbAccess.Stat(a,"armor"));
                    b.Write((byte)flags);
                    LocalLink.Put(b,a.asset.id);LocalLink.Put(b,a.getName());
                    LocalLink.Put(b,kingdom==null?"":kingdom.data.name);
                    LocalLink.Put(b,alliance==null?"":alliance.data.name);
                    LocalLink.Put(b,TraitNames(a));if(send)b.Write(image);
                });
                if(send)ent.Sent=image;
            }
            foreach(var key in Natives.Keys.Where(k=>Natives[k].Cycle!=cycle).ToArray()){
                Restore(key,Natives[key]);Natives.Remove(key);Main.Link.Send(14,b=>b.Write(key));
            }
        }
        static Sprite MakeSprite(Color32[] colors, int size)
        {
            var t = new Texture2D(size, size, TextureFormat.RGBA32, false);
            t.filterMode = FilterMode.Point;
            t.SetPixels32(colors);
            t.Apply(false, false);
            return Sprite.Create(t, new Rect(0, 0, size, size), new Vector2(0.5f, 0.05f), 1f);
        }

        // WorldBox uses the sprite rectangle in pixels even when Unity PPU changes.
        // Average covered pixels in premultiplied alpha space to retain thin features.
        static Color32[] Resize(Color32[] src,int side,int size)
        {
            var dst=new Color32[size*size];
            for(int y=0;y<size;y++)for(int x=0;x<size;x++)
            {
                int r=0,g=0,b=0,a=0,n=0;
                for(int v=y*side/size;v<(y+1)*side/size;v++)
                    for(int u=x*side/size;u<(x+1)*side/size;u++)
                    {
                        Color32 p=src[v*side+u];
                        r+=p.r*p.a; g+=p.g*p.a; b+=p.b*p.a; a+=p.a; n++;
                    }
                if(a>0) dst[y*size+x]=new Color32((byte)(r/a),(byte)(g/a),(byte)(b/a),(byte)Math.Min(255,2*a/n));
            }
            return dst;
        }



    }
}
