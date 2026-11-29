package com.caszgamermd.golemsplus.builder;

import java.util.AbstractList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BuilderPlanIdentityCacheTest {
    private static final class HugePlan extends AbstractList<Integer> {
        @Override public Integer get(int index){throw new AssertionError("plan scanned on lookup");}
        @Override public int size(){return 300_000;}
        @Override public int hashCode(){throw new AssertionError("plan hashed on lookup");}
        @Override public boolean equals(Object other){throw new AssertionError("plan compared structurally");}
    }
    @Test void hugePlanHitsNeverScanHashOrCompareContents(){
        var cache=new BuilderPlanIdentityCache<HugePlan,String,Object>();
        var plan=new HugePlan();
        var calls=new AtomicInteger();
        Object first=cache.get(plan,"none",()->{calls.incrementAndGet();return new Object();});
        for(int i=0;i<10_000;i++)
            assertSame(first,cache.get(plan,"none",()->{throw new AssertionError("cache miss");}));
        assertEquals(1,calls.get());
    }
    @Test void distinctPlansAndTransformsCannotShareGeometry(){
        var cache=new BuilderPlanIdentityCache<HugePlan,String,Object>();
        var a=new HugePlan();var b=new HugePlan();
        Object first=cache.get(a,"none",Object::new);
        assertNotSame(first,cache.get(b,"none",Object::new));
        assertNotSame(first,cache.get(a,"rotated",Object::new));
        assertSame(first,cache.get(a,"none",Object::new));
    }
    @Test void inactivePlansAreEvictedWithoutGrowingUnbounded(){
        var cache=new BuilderPlanIdentityCache<HugePlan,String,Object>();
        var oldest=new HugePlan();
        Object first=cache.get(oldest,"none",Object::new);
        var keepAlive=new java.util.ArrayList<HugePlan>();
        for(int i=0;i<16;i++){var key=new HugePlan();keepAlive.add(key);cache.get(key,"none",Object::new);}
        assertNotSame(first,cache.get(oldest,"none",Object::new));
        assertEquals(16,keepAlive.size());
    }
}
