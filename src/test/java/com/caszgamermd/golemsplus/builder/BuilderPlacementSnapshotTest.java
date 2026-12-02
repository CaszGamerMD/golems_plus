package com.caszgamermd.golemsplus.builder;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** The clicked hologram coordinates, NOT the file's region coordinates,
 * are the single source of truth. No origin, signed extents, or placement
 * rotation may be applied after the client captures a snapshot.
 */
final class BuilderPlacementSnapshotTest {
    @Test void duplicateGeometryIgnoresNamesAndOrderButNotChangedPlacement()throws Exception{
        var stone=new LitematicFileReader.Block(1,64,2,"minecraft:stone");
        var glass=new LitematicFileReader.Block(2,64,2,"minecraft:glass");
        var air=new LitematicFileReader.Block(1,65,2,"minecraft:air");
        var a=BuilderPlacementSnapshot.decode(BuilderPlacementSnapshot.encode("Original",List.of(stone,glass),List.of(air)));
        var reordered=BuilderPlacementSnapshot.decode(BuilderPlacementSnapshot.encode("Reimport",List.of(glass,stone),List.of(air)));
        var moved=BuilderPlacementSnapshot.decode(BuilderPlacementSnapshot.encode("Moved",List.of(
                new LitematicFileReader.Block(3,64,2,"minecraft:stone"),glass),List.of(air)));
        var noAir=BuilderPlacementSnapshot.decode(BuilderPlacementSnapshot.encode("No excavation",List.of(stone,glass),List.of()));
        var changed=BuilderPlacementSnapshot.decode(BuilderPlacementSnapshot.encode("Changed",List.of(
                new LitematicFileReader.Block(1,64,2,"minecraft:dirt"),glass),List.of(air)));
        assertTrue(BuilderPlacementSnapshot.sameGeometry(a,reordered));
        assertFalse(BuilderPlacementSnapshot.sameGeometry(a,moved));
        assertFalse(BuilderPlacementSnapshot.sameGeometry(a,noAir));
        assertFalse(BuilderPlacementSnapshot.sameGeometry(a,changed));
    }
    @Test void worldPositionsRoundTripWithoutDoubleTransform()throws Exception{
        var blocks=List.of(
                new LitematicFileReader.Block(-15,72,-24,
                        "minecraft:dark_oak_sign[rotation=12,waterlogged=false]"),
                new LitematicFileReader.Block(30,54,8,"minecraft:smooth_stone_slab[type=bottom,waterlogged=false]"),
                new LitematicFileReader.Block(30,55,8,"minecraft:stone"));
        var air=List.of(new LitematicFileReader.Block(29,54,8,"minecraft:air"));
        var data=BuilderPlacementSnapshot.encode("Matrix in world",blocks,air);
        var restored=BuilderPlacementSnapshot.decode(data);
        assertEquals("Matrix in world",restored.name());
        assertEquals(blocks,restored.blocks());
        assertEquals(air,restored.airBlocks());
        var site=BuilderPlacementSnapshot.worldSpaceSite();
        var first=restored.blocks().get(0);
        var last=restored.blocks().get(2);
        var firstWorld=site.locate(new BuilderMaterialPlan.Placement(
                first.x(),first.y(),first.z(),first.state(),null));
        var lastWorld=site.locate(new BuilderMaterialPlan.Placement(
                last.x(),last.y(),last.z(),last.state(),null));
        assertEquals(-15,firstWorld.x());
        assertEquals(72,firstWorld.y());
        assertEquals(30,lastWorld.x());
        assertEquals(55,lastWorld.y());
    }
    @Test void handScaleSolidOnlySnapshotRoundTrips()throws Exception{
        var solids=new java.util.ArrayList<LitematicFileReader.Block>(327_441);
        for(int i=0;i<327_441;i++)
            solids.add(new LitematicFileReader.Block(i%113,64+i/(113*142),(i/113)%142,"minecraft:stone"));
        var restored=BuilderPlacementSnapshot.decode(BuilderPlacementSnapshot.encode("HAND-scale",solids,List.of()));
        assertEquals(solids,restored.blocks());
        assertTrue(restored.airBlocks().isEmpty());
        assertEquals(327_441L,restored.stateCounts().get("minecraft:stone"));
        assertEquals(327_441,BuilderSiteClearance.targets(restored,BuilderPlacementSnapshot.worldSpaceSite()).size());
    }
    @Test void rejectsBadFormatAndDuplicateCoordinates()throws Exception{
        assertThrows(IOException.class,()->BuilderPlacementSnapshot.decode(
                new byte[]{1,2,3}));
        var same=List.of(new LitematicFileReader.Block(0,70,0,"minecraft:stone"),
                new LitematicFileReader.Block(0,70,0,"minecraft:glass"));
        assertThrows(IOException.class,()->BuilderPlacementSnapshot.decode(
                BuilderPlacementSnapshot.encode("bad",same,List.of())));
    }
    @Test void reconstructsAirCellsAtFinalWorldCoordinates()throws Exception{
        var block=List.of(new LitematicFileReader.Block(7,90,3,"minecraft:stone"));
        var air=List.of(new LitematicFileReader.Block(6,90,3,"minecraft:air"),
                new LitematicFileReader.Block(6,89,3,"minecraft:air"));
        var restored=BuilderPlacementSnapshot.decode(
                BuilderPlacementSnapshot.encode("floating",block,air));
        var clearing=BuilderSiteClearance.targets(restored,
                BuilderPlacementSnapshot.worldSpaceSite());
        assertEquals(3,clearing.size());
        assertEquals(6,clearing.get(0).pos().getX());
        assertEquals(89,clearing.get(0).pos().getY());
        assertEquals(7,clearing.get(2).pos().getX());
    }
}
