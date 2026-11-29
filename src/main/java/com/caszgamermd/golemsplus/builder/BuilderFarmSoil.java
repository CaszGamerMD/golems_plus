package com.caszgamermd.golemsplus.builder;

/** Schematic farmland is built as ordinary dirt; planting is deferred
 * only for the four field crops whose schematic support is farmland. */
final class BuilderFarmSoil {
    private BuilderFarmSoil(){}
    static boolean farmland(LitematicFileReader.Block block){
        return block!=null&&BuilderMultiblock.blockId(block.state()).equals("minecraft:farmland");
    }
    static boolean fieldCrop(String encoded){
        return switch(BuilderMultiblock.blockId(encoded)){
            case "minecraft:wheat","minecraft:carrots","minecraft:potatoes","minecraft:beetroots" -> true;
            default -> false;
        };
    }
}
