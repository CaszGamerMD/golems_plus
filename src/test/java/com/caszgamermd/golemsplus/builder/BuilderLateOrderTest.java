package com.caszgamermd.golemsplus.builder;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BuilderLateOrderTest {
    @Test void stablePartitionExactlyMatchesPreviousComparator(){
        var random=new Random(173);
        for(int trial=0;trial<30;trial++){
            int size=1+random.nextInt(512);
            var steps=new ArrayList<BuilderConstructionPlan.Step>();
            var indices=new ArrayList<Integer>();
            var late=new HashSet<Integer>();
            for(int i=0;i<size;i++){
                String state=random.nextInt(5)==0
                        ?BuilderDeferredState.flowStep("minecraft:water[level=1]")
                        :"minecraft:stone";
                steps.add(new BuilderConstructionPlan.Step(i,0,0,state,"minecraft:stone"));
                indices.add(i);
                if(random.nextBoolean())late.add(i);
            }
            Collections.shuffle(indices,random);
            int[] order=indices.stream().mapToInt(Integer::intValue).toArray();
            var graph=new BuilderAnchorSchedule.Plan(new int[size],order,new int[size][],new int[size]);
            int[] expected=late.isEmpty()?order:Arrays.stream(order).boxed()
                .sorted(Comparator.comparingInt(i->BuilderDeferredState.verification(steps.get(i).encodedState())?2:late.contains(i)?1:0))
                .mapToInt(Integer::intValue).toArray();
            assertArrayEquals(expected,BuilderAnchorSchedule.withLateOrder(graph,steps,late));
            assertArrayEquals(indices.stream().mapToInt(Integer::intValue).toArray(),graph.order());
            assertSame(order,BuilderAnchorSchedule.withLateOrder(graph,steps,Set.of()));
        }
    }
}
