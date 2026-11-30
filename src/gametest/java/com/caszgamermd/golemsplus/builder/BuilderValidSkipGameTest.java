package com.caszgamermd.golemsplus.builder;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class BuilderValidSkipGameTest {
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
                ||!BuilderValidSkips.physics(flow,water)
                ||!BuilderValidSkips.physics(piston,Blocks.REDSTONE_BLOCK.defaultBlockState())
                ||BuilderValidSkips.physics(flow,Blocks.BUBBLE_COLUMN.defaultBlockState())
                ||BuilderValidSkips.stalled(air,water,false)
                ||BuilderValidSkips.stalled(air,Blocks.STONE_SLAB.defaultBlockState(),false)
                ||BuilderValidSkips.stalled(air,Blocks.PALE_OAK_SLAB.defaultBlockState(),false)
                ||BuilderValidSkips.physics(piston,Blocks.STONE_SLAB.defaultBlockState())){
            h.fail("Invalid exception policy");return;
        }
        System.out.println("[VALID SKIP PASS] hopper, flowing water and piston motion; buttons, anvils, moss and slabs remain mandatory");
        h.succeed();
    }
}
