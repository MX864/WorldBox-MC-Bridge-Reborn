package local.wbmc;

import java.util.*;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.screen.v1.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.client.*;
import net.minecraft.client.gui.screen.GameModeSelectionScreen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.*;
import net.minecraft.world.GameMode;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWNativeWin32;
import com.sun.jna.*;
import com.sun.jna.win32.StdCallLibrary;

// A local overlay on spectator mode. Never register a non-vanilla mode in the save.
final class GodMode {
    record Return(ServerPlayerEntity p,ServerWorld w,Vec3d position,float yaw,float pitch,GameMode mode){}
    static volatile Return home;
    static Powers standalone;
    static Atlas.Region focus;
    static volatile int rising;
    static float pitch;
    static int selected;
    static final String[] keys={"bomb","atomic_bomb","heatray","force","earthquake","lightning","acid","tornado","meteorite","grey_goo","infinity_coin","czar_bomba"};
    static final String[] names={"炸弹","核弹","热射线","原力","地震","闪电","酸液","龙卷风","陨石","灰色粘滞","弹指","沙皇炸弹"};
    interface Windows extends StdCallLibrary {
        Windows OS=Native.load("user32",Windows.class);
        boolean IsWindow(Pointer h);
        boolean IsIconic(Pointer h);
        boolean ShowWindowAsync(Pointer h,int mode);
        boolean SetForegroundWindow(Pointer h);
    }
    static volatile long wb;
    static volatile long guard;
    static void window(long h){
        wb=h;
        MinecraftClient.getInstance().execute(()->announce(false));
    }
    static void announce(boolean enter){
        var mc=MinecraftClient.getInstance();var s=BridgeView.session;
        if(s==null)return;
        long h=GLFWNativeWin32.glfwGetWin32Window(mc.getWindow().getHandle());
        s.link.send(new Link.Msg(46,12).l(h).u(enter?1:0));
    }
    static void returned(){
        guard=System.nanoTime()+650000000;
        MinecraftClient.getInstance().execute(()->{
            var mc=MinecraftClient.getInstance();
            GLFW.glfwFocusWindow(mc.getWindow().getHandle());
            if(mc.currentScreen==null)mc.mouse.lockCursor();
        });
    }
    static void switchWorld(MinecraftClient mc){
        if(System.nanoTime()<guard)return;
        if(BridgeView.session==null||wb==0){BridgeView.message("请先打开世界盒子，并在两端用 F8 连接。");return;}
        try{
            Pointer h=Pointer.createConstant(wb);Windows api=Windows.OS;
            if(!api.IsWindow(h)){BridgeView.message("未找到世界盒子窗口，请重新连接。");return;}
            announce(true);
            if(api.IsIconic(h))api.ShowWindowAsync(h,9);
            boolean ok=api.SetForegroundWindow(h);
            System.out.println("[WBMC] WorldBox foreground="+ok);
            if(!ok)BridgeView.message("窗口切换被系统阻止，请将游戏设为窗口化或无边框。");
        }catch(Throwable ex){System.err.println("[WBMC] foreground "+ex);}
    }
    static void init(){
        var toggle=key("god",GLFW.GLFW_KEY_F6);
        var flight=key("flight",GLFW.GLFW_KEY_F10);
        var cycle=key("cycle",GLFW.GLFW_KEY_G);
        var click=key("strike",GLFW.GLFW_KEY_H);
        ScreenEvents.AFTER_INIT.register((mc,screen,width,height)->{
            if(!(screen instanceof GameModeSelectionScreen)||mc.getServer()==null)return;
            int x=width/2-69,y=height/2+37;
            ScreenEvents.afterRender(screen).register((scr,c,mx,my,delta)->{
                boolean over=mx>=x&&mx<x+138&&my>=y&&my<y+22;
                c.fill(x-1,y-1,x+139,y+23,0xff72e6c6);
                c.fill(x,y,x+138,y+22,over?0xff22745e:0xff112739);
                c.drawCenteredTextWithShadow(mc.textRenderer,"上帝模式 · 世界盒子  F6",width/2,y+7,0xfff4fffe);
            });
            ScreenMouseEvents.allowMouseClick(screen).register((scr,mx,my,button)->{
                if(button!=0||mx<x||mx>=x+138||my<y||my>=y+22)return true;
                mc.setScreen(null);switchWorld(mc);return false;
            });
            ScreenKeyboardEvents.allowKeyPress(screen).register((scr,k,scan,mods)->{
                if(!toggle.matchesKey(k,scan))return true;
                mc.setScreen(null);switchWorld(mc);return false;
            });
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc->{
            while(toggle.wasPressed())switchWorld(mc);
            while(flight.wasPressed())request(mc);
            while(cycle.wasPressed())if(home!=null)selected=(selected+(mc.player!=null&&mc.player.isSneaking()?keys.length-1:1))%keys.length;
            while(click.wasPressed())if(home!=null&&mc.player!=null&&mc.getServer()!=null){
                var hit=mc.player.raycast(256,1,true);
                if(hit.getType()==HitResult.Type.MISS){BridgeView.message("请瞄准已加载的地面");continue;}
                var pos=BlockPos.ofFloored(hit.getPos().add(mc.player.getRotationVec(1).multiply(.04)));
                String power=keys[selected];
                mc.getServer().execute(()->cast(pos,power));
            }
            if(home!=null&&mc.player!=null&&mc.player.isSpectator()&&rising>0){
                float t=1-rising/54f;
                float smooth=t*t*(3-2*t);
                var p=mc.player;
                p.setPitch(pitch+(79-pitch)*smooth);
                p.setVelocity(0,1.45*Math.sin(t*Math.PI),0);
                if(--rising==0)p.setVelocity(Vec3d.ZERO);
            }
        });
        HudRenderCallback.EVENT.register((c,time)->{
            if(home==null)return;
            int mid=c.getScaledWindowWidth()/2,y=c.getScaledWindowHeight()-39;
            c.fill(mid-146,y-2,mid+146,y+29,0xd5122132);c.fill(mid-146,y-2,mid+146,y,0xff5ae5bf);
            var font=MinecraftClient.getInstance().textRenderer;
            c.drawCenteredTextWithShadow(font,"§b空中施法     §f"+names[selected]+"   §7"+(selected+1)+" / "+keys.length,mid,y+4,0xffffffff);
            c.drawCenteredTextWithShadow(font,"G  切换力量      H  施放      F10  返回地面",mid,y+16,0xffdcf1ec);
            int h=c.getScaledWindowHeight()/2;c.fill(mid-4,h,mid+5,h+1,0xffffffff);c.fill(mid,h-4,mid+1,h+5,0xffffffff);
        });
        ServerTickEvents.END_SERVER_TICK.register(server->{
            if(standalone!=null&&BridgeView.session==null){
                standalone.tick();
                if(home==null&&standalone.casts.isEmpty()&&standalone.work.isEmpty()&&standalone.goo.front.isEmpty())standalone=null;
            }
            if(home==null)return;
            var p=home.p;
            if(p.interactionManager.getGameMode()!=GameMode.SPECTATOR){leave(false);return;}

        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->{if(home!=null&&home.p==handler.player)leave(true);});
        ServerLifecycleEvents.SERVER_STOPPING.register(server->{if(home!=null)leave(true);standalone=null;focus=null;Powers.models=List.of();});
    }
    static KeyBinding key(String id,int key){return KeyBindingHelper.registerKeyBinding(new KeyBinding("key.wbmc."+id,key,"category.wbmc"));}
    static void request(MinecraftClient mc){
        var server=mc.getServer();if(server==null||mc.player==null)return;
        var id=mc.player.getUuid();
        server.execute(()->{
            var player=server.getPlayerManager().getPlayer(id);
            if(player==null||!server.isHost(player.getGameProfile()))return;
            if(home!=null){leave(true);return;}
            if(!player.hasPermissionLevel(2)){BridgeView.message("上帝模式需要在本机单人世界允许作弊");return;}
            var back=new Return(player,player.getServerWorld(),player.getPos(),player.getYaw(),player.getPitch(),player.interactionManager.getGameMode());
            if(!player.isSpectator()&&!player.changeGameMode(GameMode.SPECTATOR))return;
            pitch=player.getPitch();selected=0;rising=54;
            if(standalone==null)standalone=new Powers(null);home=back;
            BridgeView.message("空中施法已开启。G 切换，H 会永久改变世界，F10 返回。");
        });
    }
    static void cast(BlockPos target,String kind){
        if(home==null)return;
        var p=home.p;var w=p.getServerWorld();int d=Atlas.dimension(w);
        if(d<0||!p.hasPermissionLevel(2)||!target.isWithinDistance(p.getBlockPos(),260))return;
        var s=BridgeView.session;
        Atlas.Region region=s==null?null:s.atlas.maps[d];
        if(region==null){
            if(focus==null||focus.world!=w)focus=new Atlas.Region(w,0,0,1,1,target.getX(),target.getZ(),target.getY());
            region=focus;
        }
        if(!(s==null?standalone:s.powers).start(region,kind,target.getX(),target.getZ(),w.getTime()))
            BridgeView.message("施放未生效，请检查区块、冷却或灰色粘滞配额。");
    }
    static boolean safe(ServerWorld w,BlockPos pos){
        return w.isInBuildLimit(pos)&&w.getWorldBorder().contains(pos)&&w.isAir(pos)&&w.isAir(pos.up())
            &&w.getBlockState(pos.down()).isSolidBlock(w,pos.down())&&!w.getBlockState(pos.down()).isOf(net.minecraft.block.Blocks.MAGMA_BLOCK);
    }
    static void leave(boolean restore){
        Return saved=home;if(saved==null)return;
        home=null;rising=0;focus=null;
        if(BridgeView.session==null)Powers.models=List.of();
        var p=saved.p;
        p.setCameraEntity(p);
        Vec3d pos=saved.position;
        if(saved.mode==GameMode.SURVIVAL||saved.mode==GameMode.ADVENTURE){
            var anchor=BlockPos.ofFloored(pos);
            if(!safe(saved.w,anchor)){
                BlockPos landing=null;
                for(int radius=0;radius<=12&&landing==null;radius++)for(int x=-radius;x<=radius&&landing==null;x++)
                    for(int z=-radius;z<=radius&&landing==null;z++){
                        if(Math.max(Math.abs(x),Math.abs(z))!=radius)continue;
                        for(int dy=5;dy>=-42;dy--){
                            var test=anchor.add(x,dy,z);
                            if(safe(saved.w,test)){landing=test;break;}
                        }
                    }
                if(landing!=null)pos=Vec3d.ofBottomCenter(landing);
            }
        }
        p.teleport(saved.w,pos.x,pos.y,pos.z,saved.yaw,saved.pitch);
        p.setVelocity(Vec3d.ZERO);p.fallDistance=0;
        if(restore)p.changeGameMode(saved.mode);
    }
}
