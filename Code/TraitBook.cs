using System;
using System.IO;
using System.Collections.Generic;
using System.Text.RegularExpressions;
namespace WbMcBridge {
    static class TraitBook {
        static string Clean(string s,int max){
            string text=Regex.Replace(s??"","<[^>]*>","").Replace('\n',' ').Trim();
            return text.Length>max?text.Substring(0,max):text;
        }
        public static void Publish(){
            var source=AssetManager.traits.list;
            int count=0;
            for(int start=0;start<source.Count;start+=12){
                int end=Math.Min(start+12,source.Count);
                Main.Link.Send(20,b=>{
                    for(int i=start;i<end;i++){
                        var t=source[i];if(t==null||string.IsNullOrEmpty(t.id)||t.id.StartsWith("$"))continue;
                        string name=t.id,description="";
                        try{
                            name=Clean(t.getTranslatedName(),64);
                            description=Clean(t.getTranslatedDescription(),300);
                        }catch{}
                        if(string.IsNullOrWhiteSpace(name))name=t.id;
                        LocalLink.Put(b,t.id);LocalLink.Put(b,name);LocalLink.Put(b,description);
                        var stats=t.base_stats==null?null:t.base_stats.getList();
                        int n=stats==null?0:Math.Min(128,stats.Count);b.Write(n);
                        for(int j=0;j<n;j++){LocalLink.Put(b,stats[j].id);b.Write(stats[j].value);}
                        count++;
                    }
                });
            }
            Main.Log("trait catalog = "+count);
        }
        public static void Edit(BinaryReader b){
            bool native=b.ReadBoolean();long key=b.ReadInt64();bool add=b.ReadBoolean();string name=LocalLink.Read(b);
            var a=Inhabitants.Resolve(native,key);
            if(a==null||!a.isAlive()||AssetManager.traits.get(name)==null)return;
            if(add)a.addTrait(name,false);else a.removeTrait(name);
            Main.Log("trait "+name+" id="+key+" active="+a.hasTrait(name));
        }
    }
}
