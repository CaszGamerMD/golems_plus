package com.caszgamermd.golemsplus.builder;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class BuilderMovementMetricsTest {
    @Test void consecutiveEntityTicksMeasureTravelWithoutCountingGaps(){
        var a=new BuilderBuildService.WorkerAction();
        var job=UUID.randomUUID();
        a.sampleMovement(job,10,0,0,0,true);
        a.sampleMovement(job,11,3,4,0,true);
        a.sampleMovement(job,11,3,4,0,true);
        a.sampleMovement(job,12,3,4,2,false);
        a.sampleMovement(job,20,100,100,100,true);
        assertEquals(7.0,a.metricDistance,0.0001);
        assertEquals(2,a.metricTicks);
        assertEquals(1,a.metricUnclaimedTicks);
        a.notePhysicalPlacement();
        assertEquals(1,a.metricPlacements);
        a.sampleMovement(UUID.randomUUID(),21,100,100,101,true);
        assertEquals(0.0,a.metricDistance,0.0001);
        assertEquals(0,a.metricPlacements);
    }
}
