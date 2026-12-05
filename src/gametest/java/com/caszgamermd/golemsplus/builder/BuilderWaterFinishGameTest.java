package com.caszgamermd.golemsplus.builder;

import com.caszgamermd.golemsplus.world.WorksiteContent;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;

/** A finishing water pass changes an already-paid root; it cannot be
 * mistaken for a new cube whose placement would close an exit. Real
 * footing, line-of-sight and hand reach still apply. */
public final class BuilderWaterFinishGameTest {
    @GameTest(maxTicks=90,skyAccess=true)
    public void alreadyPlacedRootsCanBeWaterloggedFromSafeSide(GameTestHelper h){
        var level=h.getLevel();
        BlockPos target=h.absolutePos(new BlockPos(4,2,4));
        BlockPos stance=h.absolutePos(new BlockPos(5,2,4));
        for(int x=2;x<=7;x++)for(int z=2;z<=6;z++)
            h.setBlock(x,1,z,Blocks.STONE);
        h.setBlock(4,2,4,Blocks.MANGROVE_ROOTS);
        var builder=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,level);
        builder.setPos(stance.getX()+.5,stance.getY(),stance.getZ()+.5);
        level.addFreshEntity(builder);
        String wet="minecraft:mangrove_roots[waterlogged=true]";
        String phase=BuilderWaterPass.waterlog(wet);
        var resolved=BuilderBlockResolver.resolve(phase,BuildSite.Rotation.NONE,
                BuildSite.Mirror.NONE);
        if(resolved==null||!BuilderConstructionPlanner.safeStandForStep(
                level,builder,target,stance,phase)){
            h.fail("Already placed roots cannot be waterlogged from grounded "
                    +"visible, three-block-reach position");return;
        }
        if(!level.setBlock(target,resolved.state(),3)
                ||!BuilderPlacementState.matches(level.getBlockState(target),
                        resolved.state())){
            h.fail("Water finish did not achieve wet roots");return;
        }
        // A waterlogged cell is now a NO-OP, not a second physical item.
        h.onEachTick(()->{
            if(h.getTick()!=20)return;
            if(!BuilderPlacementState.matches(level.getBlockState(target),
                    resolved.state())){
                h.fail("Water finish changed after world ticks");return;
            }
            System.out.println("[BUILDER WATER FINISH PASS] existing paid roots "
                    +"finished without requiring a fictional new-solid exit");
            h.succeed();
        });
    }

    @GameTest(maxTicks=60,skyAccess=true)
    public void deadFullCoralContainsWaterButRequiresWetPaidRepair(GameTestHelper h){
        var level=h.getLevel();
        var source=h.absolutePos(new BlockPos(4,3,4));
        var coral=source.east();
        var steps=java.util.List.of(
                new BuilderConstructionPlan.Step(coral.getX(),coral.getY(),coral.getZ(),
                    "minecraft:tube_coral_block","minecraft:tube_coral_block"),
                new BuilderConstructionPlan.Step(source.getX(),source.getY(),source.getZ(),
                    "minecraft:water[level=0]",BuilderWaterPass.WATER_BUCKET));
        var gate=new BuilderWaterNeighborhood(steps);
        var living=Blocks.TUBE_CORAL_BLOCK.defaultBlockState();
        var dead=Blocks.DEAD_TUBE_CORAL_BLOCK.defaultBlockState();
        level.setBlock(coral,Blocks.DEAD_BRAIN_CORAL_BLOCK.defaultBlockState(),3);
        if(gate.physicallyReady(level,steps.get(1),BuildSite.Rotation.NONE,BuildSite.Mirror.NONE)){
            h.fail("Wrong dead coral variant counted as a planned barrier");return;
        }
        level.setBlock(coral,dead,3);
        if(!gate.physicallyReady(level,steps.get(1),BuildSite.Rotation.NONE,BuildSite.Mirror.NONE)
                ||gate.ready(1,i->false)
                ||BuilderPlacementState.matches(dead,living)
                ||BuilderWaterPass.canRestoreLivingCoralBlock(level,coral,dead,living)){
            h.fail("Dead full coral must contain water without being complete or repairable while dry");return;
        }
        level.setBlock(source,Blocks.WATER.defaultBlockState(),3);
        if(!BuilderWaterPass.canRestoreLivingCoralBlock(level,coral,dead,living)){
            h.fail("Adjacent real water did not enable paid coral repair");return;
        }
        System.out.println("[CORAL REPAIR PASS] exact solid barrier, wet-only repair, no completion exception");
        h.succeed();
    }

    @GameTest(maxTicks=60,skyAccess=true)
    public void bubbleColumnPreservesSeparatePaidBaseAndNaturalFlow(GameTestHelper h){
        var level=h.getLevel();
        BlockPos column=h.absolutePos(new BlockPos(4,3,4));
        BlockPos base=column.below();
        var step=new BuilderConstructionPlan.Step(column.getX(),column.getY(),column.getZ(),
                "minecraft:bubble_column[drag=false]",BuilderWaterPass.WATER_BUCKET);
        var planned=java.util.Map.of(base,Blocks.SOUL_SAND.defaultBlockState());
        level.setBlock(base,Blocks.MAGMA_BLOCK.defaultBlockState(),3);
        // Current contract: the source-water claim must not repair or
        // invent the generator. Its separately paid schematic claim owns it.
        if(BuilderWaterPass.bubbleAction(level,column,step,planned)!=step
                ||!level.getBlockState(base).is(Blocks.MAGMA_BLOCK)){
            h.fail("Source claim attempted to change separately paid generator");return;
        }
        if(BuilderWaterPass.bubbleAction(level,column,step,java.util.Map.of(
                base,Blocks.STONE.defaultBlockState()))!=step
                ||!level.getBlockState(base).is(Blocks.MAGMA_BLOCK)){
            h.fail("Source claim attempted to replace conflicting base");return;
        }
        level.setBlock(base,Blocks.SOUL_SAND.defaultBlockState(),3);
        if(BuilderWaterPass.bubbleAction(level,column,step,planned)!=step){
            h.fail("Correct base did not release the source water action");return;
        }
        level.setBlock(column,Blocks.WATER.defaultBlockState(),3);
        level.scheduleTick(base,Blocks.SOUL_SAND,1);
        h.onEachTick(()->{
            var actual=level.getBlockState(column);
            if(actual.is(Blocks.BUBBLE_COLUMN)&&!actual.getValue(
                    net.minecraft.world.level.block.BubbleColumnBlock.DRAG_DOWN))h.succeed();
        });
    }
}
