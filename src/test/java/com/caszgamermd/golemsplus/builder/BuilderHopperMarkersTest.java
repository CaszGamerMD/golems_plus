package com.caszgamermd.golemsplus.builder;

import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BuilderHopperMarkersTest {
    @BeforeAll static void bootstrap(){
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
    }
    private static LitematicFileReader.Block hopper(int x,int y,int z,String facing,boolean enabled){
        return new LitematicFileReader.Block(x,y,z,"minecraft:hopper[enabled="+enabled+",facing="+facing+"]");
    }
    @Test void marksOnlyDirectReciprocalPairsRegardlessOfPower(){
        var cells=List.of(
            hopper(0,0,0,"east",true),hopper(1,0,0,"west",false),
            hopper(5,0,0,"south",false),hopper(5,0,1,"north",true),
            hopper(9,0,0,"east",true),hopper(10,0,0,"east",false),
            hopper(11,0,0,"down",true),hopper(12,0,0,"west",true),
            hopper(20,0,0,"east",true),hopper(21,1,0,"west",true),
            hopper(30,0,0,"east",true),hopper(31,0,0,"south",true),
            hopper(31,0,1,"west",true),hopper(30,0,1,"north",true));
        var changed=BuilderHopperMarkers.replace(cells);
        assertEquals(cells.size(),changed.size());
        for(int i=0;i<cells.size();i++){
            var a=cells.get(i);var b=changed.get(i);
            assertEquals(a.x(),b.x());assertEquals(a.y(),b.y());assertEquals(a.z(),b.z());
            if(i<4)assertEquals("minecraft:sea_lantern",b.state());
            else assertSame(a,b);
        }
        assertTrue(cells.getFirst().state().startsWith("minecraft:hopper"));
    }
    @Test void actualPlanCountsTwoLanternsAndPreservesIndicesWithTransforms(){
        var cells=List.of(hopper(0,0,0,"east",false),
                hopper(1,0,0,"west",true),hopper(2,0,0,"down",true));
        var site=new BuildSite(100,70,200,BuildSite.Rotation.CLOCKWISE_90,BuildSite.Mirror.FLIP_X);
        var plan=BuilderConstructionPlan.create(
            new LitematicFileReader.Schematic("Hopper clock",cells,Map.of()),site);
        assertEquals(3,plan.steps().size());
        assertEquals(Map.of("minecraft:sea_lantern",2L,"minecraft:hopper",1L),plan.required());
        assertTrue(plan.unsupported().isEmpty());
        assertEquals("minecraft:sea_lantern",plan.steps().get(0).encodedState());
        assertEquals("minecraft:sea_lantern",plan.steps().get(1).encodedState());
        assertEquals(cells.size(),plan.steps().stream().map(s->new BuilderMultiblock.Cell(s.x(),s.y(),s.z())).distinct().count());
        assertEquals("minecraft:hopper",plan.steps().get(2).requiredItem());
    }
}
