package com.caszgamermd.golemsplus.builder;

import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

/** Permanent no-work targets: natural growth and known non-survival
 * blocks are neither supply demands nor clearance instructions.
 * Do not infer unobtainability from a failed placement resolver:
 * an obtainable but unsupported block must still be reported.
 */
public final class BuilderNaturalTargets {
    private BuilderNaturalTargets(){}
    private static final Set<String> SKIP=Set.of(
            "minecraft:small_amethyst_bud","minecraft:medium_amethyst_bud",
            "minecraft:large_amethyst_bud","minecraft:amethyst_cluster",
            "minecraft:budding_amethyst","minecraft:pointed_dripstone",
            "minecraft:bedrock","minecraft:barrier","minecraft:spawner",
            "minecraft:trial_spawner","minecraft:vault",
            "minecraft:command_block","minecraft:chain_command_block",
            "minecraft:repeating_command_block","minecraft:structure_block",
            "minecraft:structure_void","minecraft:jigsaw","minecraft:light",
            "minecraft:end_portal","minecraft:end_portal_frame",
            "minecraft:end_gateway","minecraft:nether_portal",
            "minecraft:moving_piston","minecraft:reinforced_deepslate",
            "minecraft:infested_stone","minecraft:infested_cobblestone",
            "minecraft:infested_stone_bricks","minecraft:infested_mossy_stone_bricks",
            "minecraft:infested_cracked_stone_bricks","minecraft:infested_chiseled_stone_bricks",
            "minecraft:infested_deepslate","minecraft:frosted_ice",
            "minecraft:fire"
    );
    public static boolean skip(String state){
        String id=BuilderMultiblock.blockId(state);
        if(SKIP.contains(id))return true;
        // Installed mod materials remain usable; absent mod blocks cannot
        // be sourced on this server. Unknown vanilla states remain errors.
        Identifier key=Identifier.tryParse(id);
        return key!=null&&!key.getNamespace().equals("minecraft")
                &&!BuiltInRegistries.BLOCK.containsKey(key);
    }
}
