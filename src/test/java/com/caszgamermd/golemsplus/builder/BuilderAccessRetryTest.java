package com.caszgamermd.golemsplus.builder;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BuilderAccessRetryTest {
    @Test void retryDeadlineDoesNotExtendOnRepeatedCrewQueries(){
        var retry=new BuilderAccessRetry<String>(4,100);
        assertFalse(retry.waiting("same target and feet",0));
        retry.failed("same target and feet",0);
        for(int tick=1;tick<100;tick++){
            assertTrue(retry.waiting("same target and feet",tick));
            retry.failed("same target and feet",tick);
        }
        assertFalse(retry.waiting("same target and feet",100));
        retry.failed("same target and feet",100);
        assertTrue(retry.waiting("same target and feet",199));
        assertFalse(retry.waiting("same target and feet",200));
    }
    @Test void failedIntegerSearchDoesNotSuppressOtherAccessModes(){
        var retry=new BuilderAccessRetry<String>(2048,100);
        retry.failed("same feet:INTEGER",0);
        assertTrue(retry.waiting("same feet:INTEGER",1));
        assertFalse(retry.waiting("same feet:FRACTIONAL",1));
        assertFalse(retry.waiting("same feet:CONFINED",1));
        assertFalse(retry.waiting("same feet:INTEGER",100));
        assertEquals("hits=1 misses=3 evictions=0 entries=0",retry.stats());
    }
    @Test void independentPosesAndBoundedEntries(){
        var retry=new BuilderAccessRetry<String>(2,100);
        retry.failed("target from A",0);
        assertFalse(retry.waiting("target from B",1));
        retry.failed("target from B",1);
        retry.failed("other target",2);
        assertFalse(retry.waiting("target from A",3));
        assertTrue(retry.waiting("target from B",3));
        assertTrue(retry.waiting("other target",3));
    }
}
