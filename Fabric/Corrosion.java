package local.wbmc;

import net.minecraft.block.*;
import net.minecraft.entity.*;
import net.minecraft.entity.effect.*;
import net.minecraft.fluid.*;
import net.minecraft.item.*;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.*;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.StateManager;
import net.minecraft.util.math.*;
import net.minecraft.world.*;
import net.fabricmc.fabric.api.client.render.fluid.v1.*;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.minecraft.client.render.RenderLayer;

// A finite spill. Only the original source can bore through blocks. Flowing cells
// never replicate sources and cannot keep eating after a world is disconnected.
final class Corrosion extends FlowableFluid {
    static final Corrosion STILL=Registry.register(Registries.FLUID,BridgeView.id("acid"),new Corrosion(true));
    static final Corrosion FLOW=Registry.register(Registries.FLUID,BridgeView.id("flowing_acid"),new Corrosion(false));
    static final Block ACID=Registry.register(Registries.BLOCK,BridgeView.id("acid"),new Pool());
    static void init(){
        FluidRenderHandlerRegistry.INSTANCE.register(STILL,FLOW,new SimpleFluidRenderHandler(BridgeView.id("block/acid_still"),BridgeView.id("block/acid_flow")));
        BlockRenderLayerMap.INSTANCE.putFluids(RenderLayer.getTranslucent(),STILL,FLOW);
    }
    private final boolean source;
    private Corrosion(boolean source){this.source=source;}
    protected void appendProperties(StateManager.Builder<Fluid,FluidState> b){super.appendProperties(b);b.add(LEVEL);}
    public Fluid getStill(){return STILL;}
    public Fluid getFlowing(){return FLOW;}
    public boolean matchesType(Fluid f){return f==STILL||f==FLOW;}
    public boolean isStill(FluidState s){return source;}
    public int getLevel(FluidState s){return source?8:s.get(LEVEL);}
    public Item getBucketItem(){return Items.AIR;}
    public int getTickRate(WorldView w){return 6;}
    protected boolean isInfinite(World w){return false;}
    protected int getLevelDecreasePerBlock(WorldView w){return 3;}
    protected int getMaxFlowDistance(WorldView w){return 3;}
    protected float getBlastResistance(){return 3;}
    protected BlockState toBlockState(FluidState s){return ACID.getDefaultState().with(FluidBlock.LEVEL,getBlockStateLevel(s));}
    protected boolean canBeReplacedWith(FluidState s,BlockView w,BlockPos p,Fluid f,Direction d){return !matchesType(f);}
    protected void beforeBreakingBlock(WorldAccess w,BlockPos p,BlockState s){}
    static final class Pool extends FluidBlock {
        Pool(){super(STILL,AbstractBlock.Settings.create().mapColor(MapColor.LIME).liquid().noCollision().strength(100).dropsNothing().luminance(s->8));}
        protected void onBlockAdded(BlockState s,World w,BlockPos p,BlockState old,boolean notify){
            super.onBlockAdded(s,w,p,old,notify);
            w.scheduleBlockTick(p,this,s.get(LEVEL)==0?90:120);
        }
        protected void scheduledTick(BlockState s,ServerWorld w,BlockPos p,net.minecraft.util.math.random.Random r){
            if(w.getBlockState(p).isOf(this))w.setBlockState(p,Blocks.AIR.getDefaultState(),Block.NOTIFY_ALL);
        }
        protected void onEntityCollision(BlockState s,World w,BlockPos p,Entity e){
            if(w.isClient||!(e instanceof LivingEntity l)||e.age%10!=0||Traits.has(e,"acid_proof"))return;
            e.damage(w.getDamageSources().magic(),3);
            l.addStatusEffect(new StatusEffectInstance(StatusEffects.POISON,65,0));
        }
    }
}
