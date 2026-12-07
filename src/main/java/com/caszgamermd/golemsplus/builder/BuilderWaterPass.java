package com.caszgamermd.golemsplus.builder;

import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Internal, second construction action at an already-built waterloggable cell.
 * These markers are never written into the source schematic. */
public final class BuilderWaterPass {
    private static final String PREFIX="golems_plus:waterlog|";
    public static final String WATER_BUCKET="golems_plus:infinite_water_bucket";
    private BuilderWaterPass(){}

    /** Only the exact dead variant of a full living coral block qualifies.
     * Fans and plants have different support/fluid semantics. */
    public static boolean deadCoralBlockMatches(BlockState actual,BlockState desired){
        return (desired.is(Blocks.TUBE_CORAL_BLOCK)&&actual.is(Blocks.DEAD_TUBE_CORAL_BLOCK))
                ||(desired.is(Blocks.BRAIN_CORAL_BLOCK)&&actual.is(Blocks.DEAD_BRAIN_CORAL_BLOCK))
                ||(desired.is(Blocks.BUBBLE_CORAL_BLOCK)&&actual.is(Blocks.DEAD_BUBBLE_CORAL_BLOCK))
                ||(desired.is(Blocks.FIRE_CORAL_BLOCK)&&actual.is(Blocks.DEAD_FIRE_CORAL_BLOCK))
                ||(desired.is(Blocks.HORN_CORAL_BLOCK)&&actual.is(Blocks.DEAD_HORN_CORAL_BLOCK));
    }
    /** Restore a previously paid full coral block only with real adjacent water. */
    public static boolean canRestoreLivingCoralBlock(Level level,BlockPos pos,BlockState actual,BlockState desired){
        if(!deadCoralBlockMatches(actual,desired))return false;
        for(var side:net.minecraft.core.Direction.values()){
            BlockPos adjacent=pos.relative(side);
            if(level.hasChunkAt(adjacent)&&level.getFluidState(adjacent).is(net.minecraft.tags.FluidTags.WATER))
                return true;
        }
        return false;
    }

    public static boolean isWaterlogged(String encoded){
        if(encoded==null)return false;
        // Canonical palette strings contain a comma-delimited property list.
        // Avoid compiling a regex on every candidate/neighbor readiness check.
        final String token="waterlogged=true";
        for(int i=encoded.indexOf(token);i>=0;i=encoded.indexOf(token,i+token.length())){
            int end=i+token.length();
            if(i>0&&end<encoded.length()
                    &&(encoded.charAt(i-1)=='['||encoded.charAt(i-1)==',')
                    &&(encoded.charAt(end)==']'||encoded.charAt(end)==','))return true;
        }
        return false;
    }
    /** Living coral plants and fans must never be installed dry. Their
     * original paid claim retains its index and the later bucket claim
     * remains as a verification pass, not a second physical placement. */
    public static boolean livingWetCoral(String encoded){
        if(encoded==null||!isWaterlogged(encoded)||isWaterlogPass(encoded))return false;
        int properties=encoded.indexOf('[');
        String id=properties<0?encoded:encoded.substring(0,properties);
        return id.startsWith("minecraft:")&&!id.startsWith("minecraft:dead_")
                &&(id.endsWith("_coral")||id.endsWith("_coral_fan")||id.endsWith("_coral_wall_fan"));
    }
    public static boolean livingWetCoral(BlockState state){
        var key=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock());
        String id=key.toString();
        return id.startsWith("minecraft:")&&!id.startsWith("minecraft:dead_")
            &&(id.endsWith("_coral")||id.endsWith("_coral_fan")||id.endsWith("_coral_wall_fan"))
            &&state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED)
            &&state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED);
    }
    /** A finishing claim can outlive its original paid coral host.
     * Rebuild only in air or plain water and consume a fresh coral item.
     * Keep the original scheduler/ledger index; no free host creation. */
    static BuilderConstructionPlan.Step coralAction(Level world,BlockPos pos,
            BuilderConstructionPlan.Step step,BuildSite.Rotation rotation,BuildSite.Mirror mirror){
        if(!isWaterlogPass(step.encodedState()))return step;
        String wet=originalState(step.encodedState());
        if(!livingWetCoral(wet)||!world.hasChunkAt(pos))return step;
        BlockState actual=world.getBlockState(pos);
        if(!actual.isAir()&&!actual.is(Blocks.WATER))return step;
        var resolved=BuilderBlockResolver.resolve(wet,rotation,mirror);
        if(resolved==null)return step;
        String item=net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(resolved.item()).toString();
        return new BuilderConstructionPlan.Step(step.x(),step.y(),step.z(),wet,item);
    }
    public static String dryState(String wet){
        return isWaterlogged(wet)?wet.replace("waterlogged=true","waterlogged=false"):wet;
    }
    public static String waterlog(String wet){return PREFIX+wet;}
    public static boolean isWaterlogPass(String encoded){
        return encoded!=null&&encoded.startsWith(PREFIX);
    }
    public static String originalState(String encoded){
        return isWaterlogPass(encoded)?encoded.substring(PREFIX.length()):encoded;
    }
    public static boolean isWaterStep(String encoded){
        return BuilderDeferredState.flowVerification(encoded)||isWaterlogPass(encoded)||"minecraft:water".equals(encoded)
                ||encoded!=null&&encoded.startsWith("minecraft:water[")
                ||"minecraft:lava".equals(encoded)
                ||encoded!=null&&encoded.startsWith("minecraft:lava[")
                ||isBubbleColumn(encoded);
    }
    public static boolean isBubbleColumn(String encoded){
        return "minecraft:bubble_column".equals(encoded)
                ||encoded!=null&&encoded.startsWith("minecraft:bubble_column[");
    }
    /** A water pass checks the actual paid host, not its transient open
     * or powered state. Orientation/half/type and real fluid still matter. */
    public static boolean hostMatches(BlockState actual,BlockState dry){
        if(actual.getBlock()!=dry.getBlock()||!actual.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED))return false;
        BlockState host=actual.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED,false);
        if(host.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN)){
            var open=net.minecraft.world.level.block.state.properties.BlockStateProperties.OPEN;
            host=host.setValue(open,dry.getValue(open));
        }
        return BuilderPlacementState.matches(host,dry);
    }
    static BlockState wetHost(BlockState actual){
        return actual.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED,true);
    }
    /** The effective action keeps the original column's saved claim index. */
    static BuilderConstructionPlan.Step bubbleAction(
            Level world, BlockPos column, BuilderConstructionPlan.Step step,
            Map<BlockPos,BlockState> schematic) {
        if(!isBubbleColumn(step.encodedState()))return step;
        // A column is a source-water requirement, not an instruction
        // to invent or replace its generator. A planned base has its own
        // paid claim and support dependency. Preserve lowest-source repair.
        BlockPos lowestMissing=null;
        BlockPos at=column.below();
        while(at.getY()>=world.getMinY()&&world.hasChunkAt(at)){
            BlockState want=schematic.get(at);
            if(want==null||!want.is(Blocks.BUBBLE_COLUMN))break;
            BlockState live=world.getBlockState(at);
            // Descending through the contiguous planned column selects
            // the lowest eligible gap without building a temporary list
            // or looking up the schematic twice per lower cell.
            if(!BuilderPlacementState.matches(live,want)
                    &&(live.isAir()||live.is(Blocks.WATER)||live.is(Blocks.BUBBLE_COLUMN)))
                lowestMissing=at;
            at=at.below();
        }
        return lowestMissing==null?step:new BuilderConstructionPlan.Step(
                lowestMissing.getX(),lowestMissing.getY(),lowestMissing.getZ(),
                step.encodedState(),WATER_BUCKET);
    }

    /** A paid source can exist without a live bubble generator. The
     * actual placement still requires reach, permissions and a clear cell. */
    static boolean sourceReady(Level level,BlockPos pos,BlockState desired){
        return desired.is(Blocks.BUBBLE_COLUMN)&&level.hasChunkAt(pos);
    }
    /** Wake the genuine generator at the bottom of a contiguous source
     * column, rather than scheduling a no-op tick on an ordinary water block. */
    static boolean refreshBubble(net.minecraft.server.level.ServerLevel level,BlockPos pos,BlockState desired){
        if(!desired.is(Blocks.BUBBLE_COLUMN))return false;
        boolean down=desired.getValue(BubbleColumnBlock.DRAG_DOWN);
        var generator=down?Blocks.MAGMA_BLOCK:Blocks.SOUL_SAND;
        BlockPos at=pos.below();
        BlockPos liveBubble=null;
        while(at.getY()>=level.getMinY()&&level.hasChunkAt(at)){
            BlockState actual=level.getBlockState(at);
            if(actual.is(generator)){
                // Vanilla can propagate from both the real base and an
                // existing lower bubble. Wake the nearest bubble as well
                // as the generator; do not manufacture a block state.
                level.scheduleTick(at,generator,1);
                if(liveBubble!=null)level.scheduleTick(liveBubble,Blocks.BUBBLE_COLUMN,1);
                return true;
            }
            if(actual.is(Blocks.BUBBLE_COLUMN)){
                if(actual.getValue(BubbleColumnBlock.DRAG_DOWN)!=down)return false;
                if(liveBubble==null)liveBubble=at.immutable();
            }else if(!(actual.is(Blocks.WATER)&&actual.getFluidState().isSource()))return false;
            at=at.below();
        }
        return false;
    }
    public static boolean samePhase(String a,String b){
        return BuilderDeferredState.verification(a)==BuilderDeferredState.verification(b)
                &&isWaterStep(a)==isWaterStep(b);
    }
}
