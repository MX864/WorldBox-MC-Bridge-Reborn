package local.wbmc;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.client.*;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.entity.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.*;
import net.minecraft.server.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.*;
import java.util.*;
import java.util.concurrent.*;
import org.lwjgl.glfw.GLFW;
import static net.minecraft.server.command.CommandManager.*;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;

public final class BridgeView implements ClientModInitializer {
    static Identifier id(String name){return Identifier.of("wbmc",name);}
    static EntityType<WbUnit> unit;
    static volatile Link live;
    static volatile Session session;
    static boolean recenter;
    private Boolean previousPause;
    static void message(String msg){
        MinecraftClient mc=MinecraftClient.getInstance();
        mc.execute(()->{if(mc.player!=null)mc.player.sendMessage(Text.literal("§a[WBMC] §f"+msg),false);});
    }
    @Override public void onInitializeClient(){
        unit=Registry.register(Registries.ENTITY_TYPE,id("visitor"),EntityType.Builder.create(WbUnit::new,SpawnGroup.MISC)
            .dimensions(.68f,1.78f).disableSaving().disableSummon().trackingTickInterval(1).maxTrackingRange(6).build("wbmc:visitor"));
        FabricDefaultAttributeRegistry.register(unit,WbUnit.attributes());
        EntityRendererRegistry.register(unit,Visuals.ActorRenderer::new);
        GodMode.init();Survey.init();Corrosion.init();Traits.init();Visuals.init();
        KeyBinding book=KeyBindingHelper.registerKeyBinding(new KeyBinding("key.wbmc.traits",GLFW.GLFW_KEY_F7,"category.wbmc"));
        KeyBinding toggle=KeyBindingHelper.registerKeyBinding(new KeyBinding("key.wbmc.toggle",GLFW.GLFW_KEY_F8,"category.wbmc"));
        KeyBinding focus=KeyBindingHelper.registerKeyBinding(new KeyBinding("key.wbmc.center",GLFW.GLFW_KEY_F9,"category.wbmc"));
        ClientTickEvents.END_CLIENT_TICK.register(mc->{
            while(book.wasPressed()){
                var s=session;
                if(s==null||mc.player==null){message("请先在两端按 F8 连接。");continue;}
                var t=mc.targetedEntity instanceof LivingEntity?mc.targetedEntity:mc.player;
                mc.setScreen(new TraitBook(s,t.getId()));
            }
            while(toggle.wasPressed()){
                var server=mc.getServer();
                if(server==null||mc.player==null){message("仅支持本机单人世界。");continue;}
                server.execute(()->toggle(server));
            }
            while(focus.wasPressed())if(mc.getServer()!=null&&live!=null)
                mc.getServer().execute(()->{recenter=true;message("同步当前玩家所在区域。");});
            if(live!=null&&previousPause==null){previousPause=mc.options.pauseOnLostFocus;mc.options.pauseOnLostFocus=false;}
            if(live==null&&previousPause!=null){mc.options.pauseOnLostFocus=previousPause;previousPause=null;}
        });
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING.register(mc->{
            if(previousPause!=null){mc.options.pauseOnLostFocus=previousPause;previousPause=null;}
        });
        ServerTickEvents.END_SERVER_TICK.register(BridgeView::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(s->stop());
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment)->{
            var root=literal("wb").requires(src->src.getEntity() instanceof ServerPlayerEntity p&&src.getServer().isHost(p.getGameProfile()));
            root.then(literal("link").executes(ctx->{toggle(ctx.getSource().getServer());return 1;}));
            root.then(literal("here").executes(ctx->{recenter=true;return 1;}));
            root.then(literal("traits").executes(ctx->{
                var p=ctx.getSource().getPlayerOrThrow();
                message("玩家特质 "+Traits.saved(p));
                for(var u:p.getWorld().getEntitiesByClass(WbUnit.class,p.getBoundingBox().expand(12),v->true))
                    message(u.getName().getString()+" ["+u.species+"] "+u.alliance+" "+u.traits);
                return 1;
            }));
            root.then(literal("towns").requires(src->src.hasPermissionLevel(2))
                .then(literal("on").executes(ctx->{if(session==null)return 0;session.towns.enable(true);return 1;}))
                .then(literal("off").executes(ctx->{if(session==null)return 0;session.towns.enable(false);return 1;})));
            root.then(literal("cast").requires(src->src.hasPermissionLevel(2)).then(argument("type",StringArgumentType.word())
             .suggests((ctx,b)->{for(var k:Powers.Kind.values())b.suggest(k.name());return b.buildFuture();})
             .then(argument("x",IntegerArgumentType.integer()).then(argument("z",IntegerArgumentType.integer()).executes(ctx->{
                int d=Atlas.dimension(ctx.getSource().getWorld());
                var s=session;
                boolean ok=d>=0&&s!=null&&s.powers.start(s.atlas.maps[d],StringArgumentType.getString(ctx,"type"),
                  IntegerArgumentType.getInteger(ctx,"x"),IntegerArgumentType.getInteger(ctx,"z"),s.ticks);
                if(!ok)message("未投影、超出已加载区域或仍在冷却。");return ok?1:0;
            })))));
            dispatcher.register(root);
        });
        System.out.println("[WBMC] 1.2.3-beta integrated bridge ready. F8 to opt in.");
    }
    static void toggle(MinecraftServer server){
        if(live!=null){stop();message("已断开。");return;}
        if(!server.isSingleplayer())return;
        live=new Link();
        message("已开启联动，请在世界盒子的新地图按 F8。灾难会永久改变本存档，请先备份。");
    }
    static void clear(){
        if(session!=null){session.close();session=null;}
        Powers.models=List.of();Traits.reset();recenter=false;
    }
    static void stop(){
        Link link=live;live=null;if(link!=null)link.close();clear();
    }
    static void tick(MinecraftServer server){
        var l=live;if(l==null)return;
        if(l.closed){stop();return;}
        if(!l.connected){if(session!=null){clear();message("WorldBox 已断开，F8 可关闭监听。");}return;}
        try{
            if(session==null||session.epoch!=l.generation){
                if(GodMode.standalone!=null&&(!GodMode.standalone.casts.isEmpty()||!GodMode.standalone.work.isEmpty()||!GodMode.standalone.goo.front.isEmpty()))return;
                clear();session=new Session(server,l);
                message("已连接。越界自动切区。F6 切入世界盒子，F9 回到当前玩家。");
            }
            for(var p:server.getPlayerManager().getPlayerList())if(server.isHost(p.getGameProfile())){
                session.step(p);return;
            }
        }catch(Exception err){err.printStackTrace();l.drop();clear();message("联动异常，已安全断开。");}
    }
    static void injured(WbUnit u,float loss){
        var s=session;
        if(s!=null)s.link.send(new Link.Msg(5,20).l(u.key).f(loss*5).u(u.isAlive()?0:1));
    }
    static void atDeath(LivingEntity e,String power){
        var s=session;
        int d=Atlas.dimension(e.getWorld());
        if(s!=null&&d>=0)s.powers.start(s.atlas.maps[d],power,e.getBlockX(),e.getBlockZ(),s.ticks);
    }
    record Picture(byte[] pixels,boolean flip){}
    record Portrait(int eid,String type){}
    static final class Session {
        final int epoch;
        final Link link;
        final Atlas atlas;
        final Survey survey;
        final Powers powers;
        final Titans titans=new Titans();
        final Terrain terrain=new Terrain();
        final Towns towns;
        final ConcurrentMap<String,TraitBook.Entry> catalog=new ConcurrentHashMap<>();
        final Map<Long,WbUnit> units=new HashMap<>();
        final Map<Long,Integer> fallen=new HashMap<>();
        final Map<Integer,LivingEntity> mirrors=new HashMap<>();
        final Set<Integer> crabs=ConcurrentHashMap.newKeySet();
        final ConcurrentMap<Integer,Picture> images=new ConcurrentHashMap<>();
        final Queue<Portrait> capture=new ConcurrentLinkedQueue<>();
        final Set<String> drawn=ConcurrentHashMap.newKeySet();
        int ticks;
        Session(MinecraftServer server,Link link){
            this.link=link;epoch=link.generation;atlas=new Atlas(server,link);powers=new Powers(link);towns=new Towns(atlas);survey=new Survey(atlas);towns.enable(true);
            System.out.println("[WBMC] linked "+link.width+"x"+link.height);
        }
        void close(){
            atlas.release();atlas.flush();for(var u:units.values())u.discard();units.clear();images.clear();crabs.clear();mirrors.clear();
        }
        static String shortText(String t){return t.length()>72?t.substring(0,72):t;}
        static String type(LivingEntity e){
            return e instanceof PlayerEntity?"player":Registries.ENTITY_TYPE.getId(e.getType()).toString();
        }
        void mobs(ServerPlayerEntity p,Atlas.Region r){
            var list=r.world.getEntitiesByClass(LivingEntity.class,new Box(atlas.focusX-70,r.world.getBottomY(),atlas.focusZ-70,atlas.focusX+70,r.world.getTopY(),atlas.focusZ+70),
                e->!(e instanceof WbUnit)&&e.isAlive()&&!e.isSpectator()&&Survey.onSurface(e,r)&&r.known(e.getBlockX(),e.getBlockZ()));
            if(r.known(p.getBlockX(),p.getBlockZ())&&!p.isSpectator()&&!list.contains(p)&&Survey.onSurface(p,r))list.add(p);
            list.sort(Comparator.comparingDouble(e->e.squaredDistanceTo(p)));
            Set<Integer> ids=new HashSet<>();
            for(int i=0;i<Math.min(160,list.size());i++){
                var e=list.get(i);int eid=e.getId();String type=type(e);
                if(type.length()>144)continue;
                ids.add(eid);
                if(mirrors.put(eid,e)!=e)Traits.apply(e,Traits.saved(e),false);
                if(capture.size()<96&&drawn.add(type))capture.add(new Portrait(eid,type));
                link.send(new Link.Msg(3,512+Traits.saved(e).length()*3).u(r.d).n(eid).f((float)(e.getX()-r.west)).f((float)(e.getZ()-r.north))
                    .f(e.getHealth()).f(e.getMaxHealth()).str(type).str(shortText(e.getName().getString())).str(Traits.saved(e)));
            }
            mirrors.entrySet().removeIf(en->{
                if(ids.contains(en.getKey()))return false;
                LivingEntity e=en.getValue();link.send(new Link.Msg(8,8).n(en.getKey()));
                if(Traits.cache.containsKey(e.getUuid()))Traits.clear(e);
                return true;
            });
        }
        void nativeActor(Link.Msg m,Atlas.Region r,ServerPlayerEntity p){
            long key=m.l();float dx=m.f(),dz=m.f();double x=r.west+(double)dx,z=r.north+(double)dz;
            int hp=m.n(),max=m.n();float atk=m.f(),armor=m.f();int flags=m.u();
            String race=m.str(),name=m.str(),kingdom=m.str(),alliance=m.str(),traits=m.str();
            if(hp<=0||max<=0||fallen.containsKey(key)||r.world!=p.getWorld()||titans.destroyed.contains(key)||!r.loaded(MathHelper.floor(x),MathHelper.floor(z))||
                !r.known(MathHelper.floor(x),MathHelper.floor(z))||(!race.equals("crabzilla")&&Math.hypot(x-p.getX(),z-p.getZ())>91&&Math.hypot(x-atlas.focusX,z-atlas.focusZ)>106))return;
            int ground=r.topForMob(MathHelper.floor(x),MathHelper.floor(z));
            if(ground<r.world.getBottomY()||ground>=r.world.getTopY()-1)return;
            WbUnit u=units.get(key);
            boolean fresh=u==null;
            if(fresh){
                if(units.size()>=192)return;
                u=unit.create(r.world);if(u==null)return;
                u.key=key;u.refreshPositionAndAngles(x,ground+1,z,0,0);
                if(!r.world.spawnEntity(u))return;
                units.put(key,u);
            }
            if(!u.isAlive()||u.getWorld()!=r.world)return;
            u.validUntil=ticks+55;u.targetX=x;u.targetZ=z;
            u.hostile=(flags&1)!=0;u.civil=(flags&2)!=0;u.king=(flags&4)!=0;
            u.society=shortText(kingdom);u.alliance=shortText(alliance);u.species=shortText(race);u.syncModel(flags);
            if(race.equals("crabzilla"))crabs.add(u.getId());
            u.state(hp,max,atk,armor,traits,shortText(name));
            if(m.left()==4096)images.put(u.getId(),new Picture(m.read(4096),(flags&8)!=0));
            if(fresh)System.out.println("[WBMC] visitor "+key+" "+race+" hp="+hp+" traits="+traits);
        }
        void consume(ServerPlayerEntity p){
            for(int i=0;i<220;i++){
                Link.Msg m=link.in.poll();if(m==null)break;
                int op=m.u();
                if(op==41){atlas.ack(m.n());towns.enable(towns.enabled);continue;}
                if(op==46){GodMode.window(m.l());continue;}
                if(op==47){GodMode.returned();continue;}
                if(atlas.waiting||!atlas.ready)continue;
                if(op==52){terrain.undo(atlas,m);continue;}
                if(op==51){terrain.receive(atlas,m);continue;}
                if(op==50){titans.control(this,m);continue;}
                if(op==42){atlas.request(m.n(),m.n());continue;}
                if(op==43){if(m.n()==atlas.serial){var a=atlas.maps[atlas.dim];atlas.observe(a.west+m.n(),a.north+m.n());}continue;}
                if(op==30){survey.select(m);continue;}
                if(op==20){TraitBook.receive(this,m);continue;}
                if(op==13){
                    var e=mirrors.get(m.n());String csv=m.str();
                    if(e!=null&&e.isAlive()&&csv.length()<3500)Traits.apply(e,csv,true);
                    continue;
                }
                if(op==14){
                    long key=m.l();WbUnit removed=units.remove(key);
                    if(removed!=null){crabs.remove(removed.getId());images.remove(removed.getId());removed.discard();Traits.clear(removed);}
                    continue;
                }
                int d=m.u();if(d>=3||atlas.maps[d]==null)continue;
                var r=atlas.maps[d];
                if(op==16){towns.offer(r,m);}else if(op==10){
                    int x=r.west+m.n(),z=r.north+m.n();String power=m.str();
                    if(!r.known(x,z)||!powers.start(r,power,x,z,ticks))link.send(new Link.Msg(9,200).str("目标未加载、超出地图或武器冷却中"));
                }else if(op==11)nativeActor(m,r,p);
            }
        }
        void step(ServerPlayerEntity p){
            ticks++;
            consume(p);
            int before=atlas.serial;
            var r=atlas.tick(p,recenter,ticks);recenter=false;
            if(before!=atlas.serial){
                for(var u:units.values()){Traits.clear(u);u.discard();}
                for(var e:mirrors.values())Traits.clear(e);
                units.clear();images.clear();crabs.clear();titans.reset();fallen.clear();mirrors.clear();
                terrain.clear();towns.queue.clear();towns.watch.clear();survey.d=-1;survey.todo.clear();survey.last.clear();
            }
            if(r==null){powers.tick();return;}
            terrain.tick(r,link,ticks);
            survey.scan(p,ticks);
            if(ticks%2==1)mobs(p,r);
            if(ticks%10==0)Traits.tick();
            if(ticks%4==1)link.send(new Link.Msg(15,24).u(r.d).n(p.getBlockX()-r.west).n(p.getBlockZ()-r.north).n(p.getBlockY()));
            fallen.values().removeIf(t->t<ticks);
            units.entrySet().removeIf(en->{
                var u=en.getValue();
                if(u.validUntil<ticks||!u.isAlive()||u.getWorld()!=p.getWorld()){
                    if(u.isDead()){fallen.put(u.key,ticks+100);if(u.species.equals("crabzilla"))titans.detonate(this,r,u.key,u.getX(),u.getY(),u.getZ());}
                    crabs.remove(u.getId());images.remove(u.getId());Traits.clear(u);u.discard();return true;
                }
                u.think(r,ticks);return false;
            });
            titans.tick(this,r);powers.tick();towns.tick(ticks);
        }
    }
}
