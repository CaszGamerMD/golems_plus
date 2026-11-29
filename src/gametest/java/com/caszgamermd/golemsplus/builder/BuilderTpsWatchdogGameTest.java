package com.caszgamermd.golemsplus.builder;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/** Synthetic clock tests exercise five minutes without actually waiting. */
public final class BuilderTpsWatchdogGameTest {
    @GameTest(maxTicks=100)
    public void stopsOnlyAfterContinuousLowThroughput(GameTestHelper h){
        long second=1_000_000_000L;
        var w=new BuilderTpsWatchdog(0,0);
        for(int i=1;i<30;i++)if(w.update(i*140L,i*10L*second)){
            h.fail("Stopped before five minutes");return;
        }
        if(!w.update(4200,300*second)){h.fail("Did not stop at five minutes");return;}
        var r=new BuilderTpsWatchdog(0,0);
        long ticks=0;
        for(int i=1;i<=29;i++){ticks+=140;if(r.update(ticks,i*10L*second)){h.fail("Premature stop");return;}}
        ticks+=150;
        if(r.update(ticks,300*second)||r.lowMillis(300*second)!=0){h.fail("15 TPS did not reset grace");return;}
        for(int i=31;i<60;i++){ticks+=140;if(r.update(ticks,i*10L*second)){h.fail("Old timer carried across recovery");return;}}
        ticks+=140;
        if(!r.update(ticks,600*second)){h.fail("Second low interval failed");return;}
        System.out.println("[TPS WATCHDOG PASS] five-minute limit, recovery, threshold and reset");
        h.succeed();
    }
}
