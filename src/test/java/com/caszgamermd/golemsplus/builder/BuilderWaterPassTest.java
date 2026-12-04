package com.caszgamermd.golemsplus.builder;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BuilderWaterPassTest {
    @Test void convertsAnyWaterloggedPropertyOrderIntoDryBlockThenWater(){
        String wet="minecraft:oak_stairs[facing=west,waterlogged=true,half=top]";
        assertTrue(BuilderWaterPass.isWaterlogged(wet));
        assertEquals("minecraft:oak_stairs[facing=west,waterlogged=false,half=top]",
                BuilderWaterPass.dryState(wet));
        assertEquals(wet,BuilderWaterPass.originalState(BuilderWaterPass.waterlog(wet)));
        assertTrue(BuilderWaterPass.isWaterStep(BuilderWaterPass.waterlog(wet)));
        assertFalse(BuilderWaterPass.isWaterStep(BuilderWaterPass.dryState(wet)));
        assertFalse(BuilderWaterPass.samePhase(BuilderWaterPass.dryState(wet),
                BuilderWaterPass.waterlog(wet)));
    }
    @Test void stageReusableWaterForNearTermWorkBeforeClimbing(){
        var steps=java.util.List.of(
                new BuilderConstructionPlan.Step(0,20,0,"minecraft:mangrove_roots[waterlogged=false]",
                        "minecraft:mangrove_roots"),
                new BuilderConstructionPlan.Step(0,20,0,
                        BuilderWaterPass.waterlog("minecraft:mangrove_roots[waterlogged=true]"),
                        BuilderWaterPass.WATER_BUCKET),
                new BuilderConstructionPlan.Step(1,21,0,"minecraft:stone",
                        "minecraft:stone"),
                new BuilderConstructionPlan.Step(2,25,0,"minecraft:water[level=0]",
                        BuilderWaterPass.WATER_BUCKET));
        assertTrue(BuilderSupplyInventory.hasNearTermWaterWork(
                steps,java.util.List.of(0,1,2),20));
        assertTrue(BuilderSupplyInventory.hasNearTermWaterWork(
                steps,java.util.List.of(1),21));
        assertFalse(BuilderSupplyInventory.hasNearTermWaterWork(
                steps,java.util.List.of(0,2),20));
        assertFalse(BuilderSupplyInventory.hasNearTermWaterWork(
                steps,java.util.List.of(3),20),
                "Do not carry a bucket for a water job five levels away");
        assertTrue(BuilderSupplyInventory.hasNearTermWaterWork(
                steps,java.util.List.of(3),24));
        assertFalse(BuilderSupplyInventory.hasNearTermWaterWork(
                steps,java.util.List.of(-1,999),20));
    }
    @Test void sourceWaterIsFinishingPhaseButUnrelatedBlocksAreNot(){
        assertTrue(BuilderWaterPass.isWaterStep("minecraft:water[level=0]"));
        assertTrue(BuilderWaterPass.isWaterStep("minecraft:water"));
        assertTrue(BuilderWaterPass.isWaterStep("minecraft:bubble_column[drag=false]"));
        assertTrue(BuilderWaterPass.isBubbleColumn("minecraft:bubble_column[drag=true]"));
        assertTrue(BuilderWaterPass.isWaterStep("minecraft:lava[level=0]"));
        assertTrue(BuilderWaterPass.isWaterStep("minecraft:lava"));
        assertFalse(BuilderWaterPass.samePhase("minecraft:stone","minecraft:lava[level=0]"));
        assertTrue(BuilderWaterPass.samePhase("minecraft:water[level=0]","minecraft:lava[level=0]"));
        assertFalse(BuilderWaterPass.isWaterStep("minecraft:water_cauldron[level=3]"));
        assertFalse(BuilderWaterPass.isWaterlogged("minecraft:stone"));
        assertFalse(BuilderWaterPass.isWaterlogged(
                "minecraft:oak_stairs[waterlogged=false]"));
    }
    @Test void lavaSourceWaitsForAllFourPlannedWallsAndFloor(){
        var steps=java.util.List.of(
            new BuilderConstructionPlan.Step(0,10,0,"minecraft:lava[level=0]","golems_plus:infinite_lava_bucket"),
            new BuilderConstructionPlan.Step(1,10,0,"minecraft:stone","minecraft:stone"),
            new BuilderConstructionPlan.Step(-1,10,0,"minecraft:stone","minecraft:stone"),
            new BuilderConstructionPlan.Step(0,10,1,"minecraft:stone","minecraft:stone"),
            new BuilderConstructionPlan.Step(0,10,-1,"minecraft:stone","minecraft:stone"),
            new BuilderConstructionPlan.Step(0,9,0,"minecraft:stone","minecraft:stone"),
            new BuilderConstructionPlan.Step(0,11,0,"minecraft:stone","minecraft:stone"));
        var neighbors=new BuilderWaterNeighborhood(steps);
        assertTrue(BuilderWaterNeighborhood.releasesWater(steps.getFirst()));
        for(int missing=1;missing<=5;missing++){
            final int m=missing;
            assertFalse(neighbors.ready(0,i->i!=m));
        }
        assertTrue(neighbors.ready(0,i->i>=1&&i<=5));
        assertFalse(BuilderWaterNeighborhood.releasesWater(new BuilderConstructionPlan.Step(
            2,10,0,BuilderDeferredState.flowStep("minecraft:lava[level=6]"),null)));
    }
    @Test void sourceWaitsForDownstreamGateAndFloorButNotUnrelatedLayerWork(){
        var steps=java.util.List.of(
            new BuilderConstructionPlan.Step(0,10,0,"minecraft:water[level=0]",BuilderWaterPass.WATER_BUCKET),
            new BuilderConstructionPlan.Step(1,10,0,BuilderDeferredState.flowStep("minecraft:water[level=1]"),null),
            new BuilderConstructionPlan.Step(2,10,0,BuilderDeferredState.flowStep("minecraft:water[level=2]"),null),
            new BuilderConstructionPlan.Step(3,10,0,BuilderDeferredState.flowStep("minecraft:water[level=3]"),null),
            new BuilderConstructionPlan.Step(3,9,0,"minecraft:stone","minecraft:stone"),
            new BuilderConstructionPlan.Step(3,10,1,"minecraft:oak_fence_gate[open=false]","minecraft:oak_fence_gate"),
            new BuilderConstructionPlan.Step(20,10,0,"minecraft:stone","minecraft:stone"),
            new BuilderConstructionPlan.Step(3,11,0,"minecraft:stone","minecraft:stone"),
            new BuilderConstructionPlan.Step(5,10,0,"minecraft:stone","minecraft:stone"));
        var neighbors=new BuilderWaterNeighborhood(steps);
        assertFalse(neighbors.ready(0,i->i==5),"Downstream floor must exist");
        assertFalse(neighbors.ready(0,i->i==4),"Downstream gate must exist");
        assertTrue(neighbors.ready(0,i->i==4||i==5),
                "No wait for natural flow, overhead, distant work or disconnected dry cells");
        assertTrue(neighbors.ready(steps.getFirst(),i->i==4||i==5));
    }
    @Test void plannedDownwardFlowWaitsForLowerContainment(){
        var steps=java.util.List.of(
            new BuilderConstructionPlan.Step(0,10,0,"minecraft:water[level=0]",BuilderWaterPass.WATER_BUCKET),
            new BuilderConstructionPlan.Step(1,10,0,BuilderDeferredState.flowStep("minecraft:water[level=1]"),null),
            new BuilderConstructionPlan.Step(1,9,0,BuilderDeferredState.flowStep("minecraft:water[level=8]"),null),
            new BuilderConstructionPlan.Step(1,8,0,"minecraft:stone","minecraft:stone"));
        var neighbors=new BuilderWaterNeighborhood(steps);
        assertFalse(neighbors.ready(0,i->false));
        assertTrue(neighbors.ready(0,i->i==3));
    }
}
