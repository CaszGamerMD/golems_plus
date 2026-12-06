package com.caszgamermd.golemsplus.builder;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class BuilderValidSkipGameTest {
    @GameTest(maxTicks=20,skyAccess=true)
    public void flowingWaterCanBeUpgradedWithoutClearing(GameTestHelper h){
        var level=h.getLevel();
        var pos=h.absolutePos(new net.minecraft.core.BlockPos(3,3,3));
        var source=Blocks.WATER.defaultBlockState();
        var flow=source.setValue(BlockStateProperties.LEVEL,8);
        level.setBlock(pos,flow,3);
        if(!BuilderFluidObstruction.displaceable(level.getBlockState(pos),source)
                ||BuilderValidSkips.physics(level.getBlockState(pos),source)
                ||!BuilderMultiblock.place(level,pos,source,null,null,false,false).complete()
                ||!BuilderPlacementState.matches(level.getBlockState(pos),source)
                ||!level.getBlockState(pos).getFluidState().isSource()){
            h.fail("Required water source must replace flowing water in place");return;
        }
        h.succeed();
    }

    /** Model the exact final geometry of a sticky-piston short pulse.
     * This tests the audit classifier, not the timing of vanilla pistons. */
    @GameTest(maxTicks=20,skyAccess=true)
    public void shortPulseRequiresExactUnplannedLoad(GameTestHelper h){
        var level=h.getLevel();
        var base=h.absolutePos(new net.minecraft.core.BlockPos(2,2,2));
        var direction=net.minecraft.core.Direction.EAST;
        var source=base.relative(direction);
        var destination=source.relative(direction);
        var piston=Blocks.STICKY_PISTON.defaultBlockState()
                .setValue(BlockStateProperties.FACING,direction);
        var load=Blocks.SOUL_SAND.defaultBlockState();
        var plan=new java.util.HashMap<net.minecraft.core.BlockPos,net.minecraft.world.level.block.state.BlockState>();
        plan.put(base,piston);
        plan.put(source,load);
        level.setBlock(base,piston,3);
        level.setBlock(source,Blocks.AIR.defaultBlockState(),3);
        level.setBlock(destination,load,3);
        if(!BuilderPistonWork.displacementMatches(level,source,load,plan)){
            h.fail("Exact short-pulse sticky-piston load must satisfy paid audit");return;
        }
        plan.put(destination,load);
        if(BuilderPistonWork.displacementMatches(level,source,load,plan)){
            h.fail("A separately planned neighboring copy is not displacement evidence");return;
        }
        plan.remove(destination);
        level.setBlock(destination,Blocks.STONE.defaultBlockState(),3);
        if(BuilderPistonWork.displacementMatches(level,source,load,plan)){
            h.fail("A wrong block must not satisfy a missing paid load");return;
        }
        level.setBlock(destination,load,3);
        level.setBlock(base,piston.setValue(BlockStateProperties.FACING,direction.getOpposite()),3);
        if(BuilderPistonWork.displacementMatches(level,source,load,plan)){
            h.fail("A mismatched piston orientation must not authorize displacement");return;
        }
        System.out.println("[STICKY SHORT PULSE AUDIT PASS]");
        h.succeed();
    }

    @GameTest(maxTicks=20,skyAccess=true)
    public void placedLeavesPreserveDecoration(GameTestHelper h){
        var natural=Blocks.JUNGLE_LEAVES.defaultBlockState()
                .setValue(BlockStateProperties.PERSISTENT,false)
                .setValue(BlockStateProperties.WATERLOGGED,false);
        var placed=BuilderBlockInteractions.placementState(natural);
        if(!placed.getValue(BlockStateProperties.PERSISTENT)
                ||!BuilderPlacementState.matches(placed,natural)
                ||BuilderPlacementState.matches(natural,placed)
                ||BuilderPlacementState.matches(Blocks.AIR.defaultBlockState(),natural)
                ||BuilderPlacementState.matches(Blocks.OAK_LEAVES.defaultBlockState(),natural)){
            h.fail("Leaf placement must preserve species and prevent decay without accepting missing blocks");return;
        }
        var wet=natural.setValue(BlockStateProperties.WATERLOGGED,true);
        var wetPlaced=BuilderBlockInteractions.placementState(wet);
        if(!wetPlaced.getValue(BlockStateProperties.PERSISTENT)
                ||!wetPlaced.getValue(BlockStateProperties.WATERLOGGED)
                ||!BuilderPlacementState.matches(wetPlaced,wet)
                ||BuilderPlacementState.matches(placed,wet)){
            h.fail("Persistent leaf placement must preserve waterlogging");return;
        }
        var at=h.absolutePos(new net.minecraft.core.BlockPos(2,3,2));
        var level=h.getLevel();
        level.setBlock(at,placed,3);
        if(!level.getBlockState(at).getValue(BlockStateProperties.PERSISTENT)){
            h.fail("World placement lost leaf persistence");return;
        }
        System.out.println("[PERSISTENT LEAF PLACEMENT PASS]");
        h.succeed();
    }

    @GameTest(maxTicks=100)
    public void validExceptionsAreNarrow(GameTestHelper h){
        var air=Blocks.AIR.defaultBlockState();
        var water=Blocks.WATER.defaultBlockState();
        var flow=water.setValue(BlockStateProperties.LEVEL,1);
        var piston=Blocks.MOVING_PISTON.defaultBlockState().setValue(BlockStateProperties.PISTON_TYPE,
                net.minecraft.world.level.block.state.properties.PistonType.STICKY);
        if(!BuilderValidSkips.stalled(air,Blocks.HOPPER.defaultBlockState(),false)
                ||BuilderValidSkips.stalled(air,Blocks.POLISHED_BLACKSTONE_BUTTON.defaultBlockState(),false)
                ||BuilderValidSkips.stalled(air,Blocks.DAMAGED_ANVIL.defaultBlockState(),false)
                ||BuilderValidSkips.stalled(air,Blocks.MOSS_BLOCK.defaultBlockState(),false)
                ||BuilderValidSkips.stalled(air,Blocks.HOPPER.defaultBlockState(),true)
                ||BuilderValidSkips.physics(flow,water)
                ||BuilderValidSkips.stalled(flow,water,false)
                ||BuilderPlacementState.matches(flow,water)
                ||!BuilderPlacementState.matches(air,flow)
                ||!BuilderFluidObstruction.displaceable(flow,water)
                ||!BuilderFluidObstruction.recheck(flow,water)
                ||BuilderFluidObstruction.displaceable(water,water)
                ||BuilderFluidObstruction.displaceable(Blocks.LAVA.defaultBlockState(),water)
                ||!BuilderValidSkips.physics(piston,Blocks.REDSTONE_BLOCK.defaultBlockState())
                ||BuilderValidSkips.physics(flow,Blocks.BUBBLE_COLUMN.defaultBlockState())
                ||BuilderValidSkips.stalled(air,water,false)
                ||BuilderValidSkips.stalled(air,Blocks.STONE_SLAB.defaultBlockState(),false)
                ||BuilderValidSkips.stalled(air,Blocks.PALE_OAK_SLAB.defaultBlockState(),false)
                ||BuilderValidSkips.physics(piston,Blocks.STONE_SLAB.defaultBlockState())){
            h.fail("Invalid exception policy");return;
        }
        System.out.println("[VALID SKIP PASS] hopper and piston motion; water sources, buttons, anvils, moss and slabs remain mandatory");
        h.succeed();
    }
}
