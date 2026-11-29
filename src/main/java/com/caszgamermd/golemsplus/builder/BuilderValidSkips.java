package com.caszgamermd.golemsplus.builder;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Explicitly accepted exceptions, not a blanket unsupported-block filter.
 * Air attachments are accepted only after the planner's stalled recovery.
 * Transient piston movement never authorizes replacing a slab or other
 * unrelated structure. Ordinary water may remain flowing; bubble columns
 * and waterlogged hosts retain their original requirements. */
public final class BuilderValidSkips {
    private BuilderValidSkips(){}
    public static boolean physics(BlockState actual,BlockState expected){
        if(expected.is(Blocks.WATER)&&expected.getFluidState().isSource())
            return actual.is(Blocks.WATER)&&!actual.getFluidState().isSource();
        if(!actual.is(Blocks.MOVING_PISTON))return false;
        if(expected.is(Blocks.REDSTONE_BLOCK))return true;
        if(!expected.is(Blocks.PISTON)&&!expected.is(Blocks.STICKY_PISTON))return false;
        return actual.getValue(BlockStateProperties.FACING)==expected.getValue(BlockStateProperties.FACING)
                &&actual.getValue(BlockStateProperties.PISTON_TYPE)==(expected.is(Blocks.STICKY_PISTON)
                    ?net.minecraft.world.level.block.state.properties.PistonType.STICKY
                    :net.minecraft.world.level.block.state.properties.PistonType.DEFAULT);
    }
    public static boolean stalled(BlockState actual,BlockState expected,boolean hasDependents){
        if(physics(actual,expected))return true;
        return !hasDependents&&actual.isAir()
                &&(expected.is(Blocks.HOPPER)||expected.getBlock() instanceof net.minecraft.world.level.block.ButtonBlock);
    }
}
