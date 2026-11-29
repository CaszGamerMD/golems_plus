package com.caszgamermd.golemsplus.builder;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BuilderFlightProgressTest {
    @Test void longFlightAndDetourRemainHealthy(){
        var w=new BuilderFlightProgress();
        w.start(0,600);
        assertFalse(w.recent(0));
        for(int tick=1;tick<=1200;tick++){
            w.sample(0,600-tick*.5,tick);
            assertTrue(w.recent(tick));
            assertEquals(0,w.stalledTicks());
        }
        w.sample(1,100,1201);
        assertTrue(w.recent(1201));
    }
    @Test void oscillationCannotRenewProgress(){
        var w=new BuilderFlightProgress();
        w.start(0,10);
        w.sample(0,9,1);
        for(int tick=2;tick<=100;tick++)w.sample(0,tick%2==0?9:10,tick);
        assertFalse(w.recent(100));
        assertEquals(99,w.stalledTicks());
    }
    @Test void replanAndHoverDoNotCountAsProgress(){
        var w=new BuilderFlightProgress();
        w.start(0,10);w.sample(0,9,1);
        w.start(0,15);
        assertFalse(w.recent(2));
        w.arrived(1,3);
        assertTrue(w.recent(3));
        for(int tick=4;tick<=30;tick++)w.arrived(1,tick);
        assertFalse(w.recent(30));
        w.clear();assertFalse(w.recent(30));
    }
    @Test void slowCumulativeProgressCounts(){
        var w=new BuilderFlightProgress();
        w.start(0,10);
        for(int tick=1;tick<=100;tick++){
            w.sample(0,10-tick*.005,tick);
            assertTrue(w.stalledTicks()<10);
        }
        assertTrue(w.recent(100));
    }
}
