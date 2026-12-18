package local.wbmc;

import java.util.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.entity.LivingEntity;
import net.minecraft.server.network.ServerPlayerEntity;

final class TraitBook extends Screen {
    record Entry(String id,String label,String description,Map<String,Float> stats){}
    record Selection(int eid,String name,boolean edit,Set<String> active){}
    static void receive(BridgeView.Session s,Link.Msg m){
        while(m.left()>0&&s.catalog.size()<2048){
            String id=m.str(),label=m.str(),description=m.str();int n=m.n();
            if(n<0||n>128)throw new IllegalArgumentException("stats");
            Map<String,Float> values=new LinkedHashMap<>();
            for(int j=0;j<n;j++)values.put(m.str(),m.f());
            s.catalog.put(id,new Entry(id,label,description,values));
        }
    }
    static void select(int eid,String edit,boolean add){
        var mc=MinecraftClient.getInstance();var server=mc.getServer();
        var s=BridgeView.session;if(server==null||s==null)return;
        server.execute(()->{
            if(s!=BridgeView.session)return;
            for(var p:server.getPlayerManager().getPlayerList()){
                if(!server.isHost(p.getGameProfile()))continue;
                var e=p.getServerWorld().getEntityById(eid);
                if(!(e instanceof LivingEntity target)||!e.isAlive()||p.squaredDistanceTo(e)>24*24)continue;
                boolean allowed=p.hasPermissionLevel(2);
                String raw=e instanceof WbUnit u?u.traits:Traits.saved(target);
                if(edit!=null){
                    if(!allowed||!s.catalog.containsKey(edit))return;
                    s.link.send(new Link.Msg(21,480).u(e instanceof WbUnit?1:0).l(e instanceof WbUnit u?u.key:eid)
                      .u(add?1:0).str(edit));
                }
                var sel=new Selection(eid,e.getName().getString(),allowed,new HashSet<>(Arrays.asList(raw.split(","))));
                mc.execute(()->{
                    if(mc.currentScreen instanceof TraitBook b&&b.s==s&&b.eid==eid)b.selection=sel;
                });
            }
        });
    }
    final int eid;
    final BridgeView.Session s;
    Selection selection;
    int page,frames;
    int left,top,cols,rows,panel;
    List<Entry> entries=List.of();
    TraitBook(BridgeView.Session s,int target){
        super(Text.literal("世界盒子 · 特质"));this.s=s;this.eid=target;
    }
    public boolean shouldPause(){return false;}
    protected void init(){
        panel=Math.min(540,width-24);left=(width-panel)/2;top=50;
        cols=panel>=425?4:panel>=320?3:2;
        rows=Math.max(1,(height-top-48)/22);select(eid,null,false);
        entries=s.catalog.values().stream().sorted(Comparator.comparing(Entry::id)).toList();
    }
    int pages(){return Math.max(1,(entries.size()+cols*rows-1)/(cols*rows));}
    int index(double x,double y){
        if(x<left||x>=left+panel||y<top||y>=top+rows*22)return -1;
        int index=page*cols*rows+(int)((y-top)/22)*cols+(int)((x-left)*cols/panel);
        return index<entries.size()?index:-1;
    }
    @Override public void tick(){
        if(BridgeView.session!=s||client.world==null||client.world.getEntityById(eid)==null){close();return;}
        if(++frames%6==0)select(eid,null,false);
        if(entries.size()!=s.catalog.size())init();
    }
    public boolean mouseScrolled(double x,double y,double horizontal,double vertical){
        page=Math.max(0,Math.min(pages()-1,page+(vertical<0?1:-1)));return true;
    }
    public boolean mouseClicked(double x,double y,int button){
        int i=index(x,y);
        if(button==0&&i>=0&&selection!=null&&selection.edit){
            String id=entries.get(i).id;select(eid,id,!selection.active.contains(id));return true;
        }
        int foot=top+rows*22+8;
        if(button==0&&y>=foot&&y<=foot+22){
            if(x>=left&&x<=left+65)page=Math.max(0,page-1);
            if(x>=left+panel-65&&x<=left+panel)page=Math.min(pages()-1,page+1);
            return true;
        }
        return super.mouseClicked(x,y,button);
    }
    public void render(DrawContext c,int mx,int my,float delta){
        c.fill(0,0,width,height,0xc30a131c);
        int foot=top+rows*22+8;
        c.fill(left-7,9,left+panel+7,foot+25,0xee101c28);
        c.fill(left-7,9,left+panel+7,11,0xff83e7af);
        c.drawText(textRenderer,"世界盒子  /  特质     "+entries.size(),left,18,0xff94ebba,false);
        String info=selection==null?"正在读取目标":selection.name+(selection.edit?"   点击增删":"   只读，修改需开启作弊");
        c.drawText(textRenderer,textRenderer.trimToWidth(info,panel),left,33,0xffeef6fb,false);
        int hovered=index(mx,my);
        for(int j=0;j<cols*rows;j++){
            int idx=page*cols*rows+j;if(idx>=entries.size())break;
            var entry=entries.get(idx);int x=left+j%cols*panel/cols,y=top+j/cols*22;
            boolean held=selection!=null&&selection.active.contains(entry.id);
            c.fill(x,y,x+panel/cols-2,y+20,idx==hovered?0xff3e5e72:held?0xff19664f:0xff203141);
            c.drawText(textRenderer,textRenderer.trimToWidth((held?"+  ":"")+entry.label,panel/cols-11),x+5,y+6,held?0xffbafae0:0xfff4f7fb,false);
        }
        c.drawText(textRenderer,"<  上一页",left,foot+5,0xffc5d7df,false);
        c.drawCenteredTextWithShadow(textRenderer,(page+1)+" / "+pages()+"   滚轮翻页",width/2,foot+5,0xff92edb4);
        c.drawText(textRenderer,"下一页  >",left+panel-47,foot+5,0xffc5d7df,false);
        if(hovered>=0){
            var t=entries.get(hovered);List<Text> lines=new ArrayList<>();
            lines.add(Text.literal("§a"+t.label+"   §7"+t.id));
            String desc=t.description;
            for(int j=0;j<5&&!desc.isEmpty();j++){
                String part=textRenderer.trimToWidth(desc,Math.min(width-60,246));
                lines.add(Text.literal(part));desc=desc.substring(part.length());
            }
            int n=0;
            for(var a:t.stats.entrySet())if(n++<8)lines.add(Text.literal("§b"+a.getKey()+"  "+a.getValue()));
            c.drawTooltip(textRenderer,lines,mx,my);
        }
    }
}
