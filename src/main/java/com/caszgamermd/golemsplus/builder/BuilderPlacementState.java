package com.caszgamermd.golemsplus.builder;

import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Blocks;

/** World block states may change their neighbour-derived connection/shape
 * after an otherwise correct schematic placement. Treating those mutations
 * as wrong blocks caused Builders to mine their OWN correctly placed walls
 * and stairs, then wait forever for a supporting block.
 *
 * Preserve orientation and functional properties. This is NOT a generic
 * "same block type is good enough" check: stairs keep facing/half and
 * walls/panes/fences can differ ONLY by auto-connectivity.
 */
public final class BuilderPlacementState {
    private BuilderPlacementState(){}

    /** Ordinary rail junctions switch between flat curves and straights.
     * A different ascending slope or two perpendicular straight rails are
     * not a switch-state exception. Waterlogging is checked separately. */
    private static boolean switchedFlatRail(BlockState actual,BlockState schematic){
        String live=actual.getValues().filter(v->v.property().getName().equals("shape"))
                .map(v->v.valueName()).findFirst().orElse("");
        String saved=schematic.getValues().filter(v->v.property().getName().equals("shape"))
                .map(v->v.valueName()).findFirst().orElse("");
        if(live.isEmpty()||saved.isEmpty()||live.startsWith("ascending_")||saved.startsWith("ascending_"))return false;
        return corner(live)||corner(saved);
    }
    private static boolean corner(String shape){
        return shape.equals("north_east")||shape.equals("north_west")
                ||shape.equals("south_east")||shape.equals("south_west");
    }

    /** Saved non-source water or lava is incidental physics, not a placement. */
    public static boolean optionalWaterFlow(BlockState schematic){
        return (schematic.is(Blocks.WATER)||schematic.is(Blocks.LAVA))&&!schematic.getFluidState().isSource();
    }
    /** Preserve the source farmland intent even when the placement resolver
     * returns a dirt block. Ordinary dirt also permits natural grass growth. */
    public static boolean matches(BlockState actual,BlockState schematic,String encoded){
        if("minecraft:farmland".equals(BuilderMultiblock.blockId(encoded)))
            return farmSoil(actual);
        return matches(actual,schematic);
    }
    private static boolean farmSoil(BlockState actual){
        return actual.is(Blocks.DIRT)||actual.is(Blocks.GRASS_BLOCK)||actual.is(Blocks.FARMLAND);
    }
    /** Soil targets with explicitly allowed construction substitutions. */
    public static boolean flexibleSoil(BlockState schematic){
        return schematic.is(Blocks.DIRT)||schematic.is(Blocks.FARMLAND)
                ||schematic.is(Blocks.MYCELIUM)||schematic.is(Blocks.PODZOL);
    }
    public static boolean matches(BlockState actual,BlockState schematic){
        if(schematic.is(Blocks.FARMLAND))return farmSoil(actual);
        // Dirt can grow grass while a large job is running or paused.
        // This is directional: explicit grass still requires grass, and
        // coarse dirt and rooted dirt remain distinct. Mycelium and podzol
        // may instead be ordinary dirt or grass, not each other.
        if(schematic.is(Blocks.DIRT)&&actual.is(Blocks.GRASS_BLOCK))return true;
        if((schematic.is(Blocks.MYCELIUM)||schematic.is(Blocks.PODZOL))
                &&(actual.is(Blocks.DIRT)||actual.is(Blocks.GRASS_BLOCK)))return true;
        // A schematic flow cell has no required block: its presence, level
        // and absence must never invalidate the construction audit.
        if(optionalWaterFlow(schematic))return true;
        if(actual.equals(schematic))return true;
        // Bubble activity and drag direction are transient. Construction
        // requires a full source at each planned column cell; flowing
        // water, air, lava and waterlogged solid hosts never qualify.
        if(schematic.is(Blocks.BUBBLE_COLUMN))
            return (actual.is(Blocks.WATER)||actual.is(Blocks.BUBBLE_COLUMN))
                    &&actual.getFluidState().isSource();
        if(actual.getBlock()!=schematic.getBlock())return false;

        if(actual.getBlock() instanceof StairBlock)
            return actual.getValue(StairBlock.FACING)
                        ==schematic.getValue(StairBlock.FACING)
                    &&actual.getValue(StairBlock.HALF)
                        ==schematic.getValue(StairBlock.HALF)
                    &&actual.getValue(StairBlock.WATERLOGGED)
                        ==schematic.getValue(StairBlock.WATERLOGGED);

        if(actual.getBlock() instanceof WallBlock
                ||actual.getBlock() instanceof FenceBlock
                ||actual.getBlock() instanceof IronBarsBlock){
            // Those blocks have only neighbour-connection geometry plus
            // waterlogged. The resolver rejects waterlogged builds, and
            // connectivity is recomputed when neighbours are built.
            return actual.getFluidState().isSource()
                    ==schematic.getFluidState().isSource();
        }
        // Live circuit activity (including manually toggled levers and
        // gates) is not a construction requirement. Preserve durable
        // configuration such as repeater delay and comparator mode.
        // Derived neighbours/weather states are not a reason to mine an
        // otherwise already-placed block. Keep critical properties (facing,
        // axis, slab type, waterlogging) exact.
        String id=BuiltInRegistries.BLOCK.getKey(actual.getBlock()).getPath();
        for(var property:actual.getProperties()){
            if(actual.getValue(property).equals(schematic.getValue(property)))
                continue;
            String name=property.getName();
            boolean dynamic=name.equals("powered")||name.equals("power")
                    ||name.equals("open")
                    ||(id.endsWith("copper_bulb")&&name.equals("lit"))
                    ||(id.equals("crafter")&&(name.equals("triggered")||name.equals("crafting")))
                    // Inventory and live operation are not copied from
                    // schematic block entities. Facing/variant stay exact.
                    ||((id.equals("furnace")||id.equals("blast_furnace")||id.equals("smoker"))&&name.equals("lit"))
                    ||((id.equals("beehive")||id.equals("bee_nest"))&&name.equals("honey_level"))
                    ||(id.equals("brewing_stand")&&name.startsWith("has_bottle_"))
                    ||(id.equals("lectern")&&name.equals("has_book"))
                    ||((id.equals("campfire")||id.equals("soul_campfire"))&&name.equals("signal_fire"))
                    // Heart activity follows its pale-oak surroundings
                    // and time of day, not a paid item's configuration.
                    ||(id.equals("creaking_heart")&&name.equals("creaking_heart_state"))
                    // A crafted heart must not acquire natural provenance
                    // merely because the saved schematic was generated.
                    ||(id.equals("creaking_heart")&&name.equals("natural")
                        &&Boolean.FALSE.equals(actual.getValue(property))
                        &&Boolean.TRUE.equals(schematic.getValue(property)))
                    ||((actual.is(Blocks.PISTON)||actual.is(Blocks.STICKY_PISTON))
                        &&name.equals("extended"))
                    ||(id.endsWith("_leaves")&&name.equals("distance"))
                    // Item-placed leaves are persistent in vanilla. Accept
                    // that safer state for natural schematic leaves, but
                    // never accept decaying leaves for a persistent target.
                    ||(id.endsWith("_leaves")&&name.equals("persistent")
                        &&Boolean.TRUE.equals(actual.getValue(property))
                        &&Boolean.FALSE.equals(schematic.getValue(property)))
                    ||(name.equals("snowy")
                        &&(id.equals("grass_block")||id.equals("mycelium")
                            ||id.equals("podzol")))
                    ||(actual.getBlock() instanceof BaseRailBlock
                        &&name.equals("powered"))
                    ||(actual.is(Blocks.RAIL)&&name.equals("shape")
                        &&switchedFlatRail(actual,schematic))
                    ||(actual.is(Blocks.REDSTONE_WIRE)
                        &&(name.equals("power")||name.equals("north")
                            ||name.equals("south")||name.equals("east")
                            ||name.equals("west")))
                    ||(id.endsWith("_door")
                        &&(name.equals("powered")||name.equals("open")))
                    ||(id.endsWith("_bed")&&name.equals("occupied"))
                    ||((id.equals("repeater")||id.equals("comparator")
                        ||id.endsWith("_repeater")||id.endsWith("_comparator"))
                        &&(name.equals("powered")||name.equals("locked")))
                    ||(id.endsWith("_fence_gate")&&name.equals("in_wall"))
                    // Output/connection state is generated by the world,
                    // not by buying a different item or setting fake power.
                    // Note-block pitch is intentionally ignored; daylight inversion stays exact.
                    ||(id.equals("note_block")
                        &&(name.equals("instrument")||name.equals("note")||name.equals("powered")))
                    ||(id.equals("daylight_detector")&&name.equals("power"))
                    ||(id.equals("redstone_lamp")&&name.equals("lit"))
                    ||((id.equals("redstone_torch")
                        ||id.equals("redstone_wall_torch"))
                        &&name.equals("lit"))
                    ||(id.equals("observer")&&name.equals("powered"))
                    ||((id.equals("dispenser")||id.equals("dropper"))&&name.equals("triggered"))
                    ||(id.equals("hopper")&&name.equals("enabled"))
                    ||(id.equals("scaffolding")&&(name.equals("bottom")||name.equals("distance")))
                    ||((id.equals("tripwire")||id.equals("tripwire_hook"))
                        &&(name.equals("powered")||name.equals("attached")))
                    // String connections are derived from adjacent string/hooks.
                    // Preserve block identity and disarmed state; never mine
                    // a paid string merely because a neighbor connected.
                    ||(id.equals("tripwire")&&(name.equals("north")||name.equals("south")
                        ||name.equals("east")||name.equals("west")))
                    ||(id.equals("target")&&name.equals("power"))
                    ||(id.endsWith("_pressure_plate")
                        &&(name.equals("power")||name.equals("powered")));
            if(!dynamic)return false;
        }
        return true;
    }
}
