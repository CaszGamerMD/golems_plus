package com.caszgamermd.golemsplus.builder;

import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/** Verifies rollover without reindexing source progress or recompiling retained slices. */
public final class BuilderLayerWindowGameTest {
    @GameTest(maxTicks=100)
    public void rollsFiveLayerWindow(GameTestHelper h){
        var steps=new ArrayList<BuilderConstructionPlan.Step>();
        var index=new HashMap<Integer,List<Integer>>();
        for(int y=64;y<76;y++){
            var ids=new ArrayList<Integer>();
            for(int x=0;x<8;x++){
                ids.add(steps.size());
                steps.add(new BuilderConstructionPlan.Step(x,y,0,"minecraft:stone","minecraft:stone",false));
            }
            index.put(y,List.copyOf(ids));
        }
        var roster=List.of(UUID.randomUUID(),UUID.randomUUID());
        var w=new BuilderLayerWindow(steps,index,BuilderZones.footprint(steps),roster,false);
        w.advance(64);
        var retained=w.slice(65);
        if(w.loadedLayers().size()!=5||w.preparedCount()!=5||w.slice(64).materials().get("minecraft:stone")!=8L){
            h.fail("Initial preload failed");return;
        }
        w.advance(65);
        if(!w.loadedLayers().equals(Set.of(65,66,67,68,69))||w.preparedCount()!=6
                ||w.slice(65)!=retained||w.slice(64)!=null){
            h.fail("Rollover reloaded retained layers or retained old layer");return;
        }
        var combined=new HashSet<Integer>();
        for(UUID worker:roster)for(int i:w.activeZone(worker))if(!combined.add(i)){
            h.fail("Duplicate worker ownership");return;
        }
        if(!combined.equals(new HashSet<>(index.get(65)))){h.fail("Wrong active global IDs");return;}
        w.advance(70);w.advance(65);
        if(!w.loadedLayers().equals(Set.of(65,66,67,68,69))){h.fail("Rewind failed");return;}
        var d=new BuilderLayerWindow(steps,index,BuilderZones.footprint(steps),roster,true);
        d.advance(70);
        if(!d.loadedLayers().equals(Set.of(66,67,68,69,70))){h.fail("Descending preload failed");return;}
        System.out.println("[FIVE LAYER WINDOW PASS] stable IDs, retained slices, rewind and descending verified");
        h.succeed();
    }
}
