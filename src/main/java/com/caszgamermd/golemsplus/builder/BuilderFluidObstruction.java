package com.caszgamermd.golemsplus.builder;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Place a paid schematic block directly into water or lava, including
 * naturally formed source blocks. Never drain fluid independently, clear
 * a neighboring cell, remove a bubble column, or overwrite a waterlogged
 * host. Ordinary placement, survival, inventory and permission checks remain. */
public final class BuilderFluidObstruction {
    private BuilderFluidObstruction(){}
    public static boolean displaceable(BlockState actual,BlockState desired){
        // Wet coral replaces water atomically without a dry intermediate.
        // It may not replace lava or an unrelated waterlogged solid.
        if(BuilderWaterPass.livingWetCoral(desired))return actual.is(Blocks.WATER);
        // Upgrade an exact planned water cell atomically using the real
        // reusable bucket. Never clear it to air and let it refill as flow.
        if(missingWaterSource(actual,desired))return true;
        return (actual.is(Blocks.WATER)||actual.is(Blocks.LAVA))
                &&!desired.isAir()&&desired.getFluidState().isEmpty();
    }
    /** A source occupying an exact planned generator, rail or attachment cell is not
     * an intended water cell. Allow physical replacement only when the
     * caller confirms the original schematic target and normal protection,
     * inventory and reach checks. Never remove waterlogged foreign hosts. */
    public static boolean plannedWaterRepair(BlockState actual,BlockState desired){
        return actual.is(Blocks.WATER)
                &&!desired.isAir()&&desired.getFluidState().isEmpty()
                &&(desired.is(Blocks.SOUL_SAND)||desired.is(Blocks.MAGMA_BLOCK)
                    ||desired.getBlock() instanceof net.minecraft.world.level.block.BaseRailBlock
                    ||deferable(desired));
    }
    /** Only non-load-bearing attachments can safely wait for the entire
     * surrounding structure to be completed. Never postpone a support,
     * rail, container, water source, or fluid-dependent structural cell. */
    public static boolean deferable(BlockState desired){
        return desired.getFluidState().isEmpty()
                &&(desired.is(Blocks.GLOW_LICHEN)||desired.is(Blocks.REDSTONE_WALL_TORCH)
                    ||desired.is(Blocks.REDSTONE_TORCH)||desired.is(Blocks.REDSTONE_WIRE));
    }
    public static boolean missingWaterSource(BlockState actual,BlockState desired){
        return desired.is(Blocks.WATER)&&desired.getFluidState().isSource()
                &&actual.is(Blocks.WATER)&&!actual.getFluidState().isSource();
    }
    public static boolean waterObstruction(BlockState actual,BlockState desired){
        return !desired.isAir()&&desired.getFluidState().isEmpty()
                &&(actual.is(Blocks.WATER)||actual.is(Blocks.BUBBLE_COLUMN)
                    ||actual.getBlock()==desired.getBlock()&&!actual.getFluidState().isEmpty());
    }
    public static boolean recheck(BlockState actual,BlockState desired){
        return waterObstruction(actual,desired)||missingWaterSource(actual,desired)
                ||deferable(desired)&&actual.isAir();
    }
}
