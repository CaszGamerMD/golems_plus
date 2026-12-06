package com.caszgamermd.golemsplus.builder;

import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/** Exact original fixture, no excavation, no mobs, no omitted cells. */
public final class BuilderHandPaletteAuditGameTest {
    @GameTest(maxTicks=100,skyAccess=true)
    public void auditEveryHandState(GameTestHelper h){
        try{
            var path=Path.of(System.getenv("HAND_SCHEMATIC"));
            var source=LitematicFileReader.readSolids(path);
            if(source.blocks().size()!=327441)throw new IllegalStateException("Wrong HAND fixture");
            var site=new BuildSite(-7,132,-7,BuildSite.Rotation.NONE,BuildSite.Mirror.NONE);
            var plan=BuilderConstructionPlan.create(source,site,true);
            var scoped=BuilderMaterialRules.apply(plan.steps(),Map.of(),66,
                    BuilderMaterialRules.FROM_Y_UP,site.rotation(),site.mirror());
            var raw=new TreeMap<String,Integer>();
            for(var cell:source.blocks())raw.merge(cell.state(),1,Integer::sum);
            for(var row:raw.entrySet())System.out.println("[HAND RAW PALETTE] "+row.getValue()+" "+row.getKey());
            var categories=new TreeMap<String,Integer>();
            var unsupported=new TreeMap<String,Integer>();
            var unsupportedOutsideScope=new TreeMap<String,Integer>();
            for(int i=0;i<scoped.size();i++){
                var s=scoped.get(i);
                String category=s.ignorePlant()?"IGNORED":BuilderDeferredState.verification(s.encodedState())?"PHYSICS":
                    s.requiredItem()==null?"UNSUPPORTED":"PAID";
                categories.merge(category+" "+s.encodedState(),1,Integer::sum);
                if(category.equals("UNSUPPORTED"))unsupported.merge(s.encodedState(),1,Integer::sum);
                if(s.ignorePlant()&&!plan.steps().get(i).ignorePlant()
                        &&plan.steps().get(i).requiredItem()==null
                        &&!BuilderDeferredState.verification(plan.steps().get(i).encodedState()))
                    unsupportedOutsideScope.merge(s.encodedState(),1,Integer::sum);
            }
            for(var row:categories.entrySet())System.out.println("[HAND SCOPED PALETTE] "+row.getValue()+" "+row.getKey());
            System.out.println("[HAND PALETTE SUMMARY] occupied="+source.blocks().size()+" uniqueStates="+raw.size()
                    +" steps="+plan.steps().size()+" activeUnsupported="+unsupported
                    +" outsideScopeUnsupported="+unsupportedOutsideScope);
            if(!unsupported.isEmpty()){h.fail("Unsupported required HAND states: "+unsupported);return;}
            System.out.println("[HAND PALETTE PASS]");
            h.succeed();
        }catch(Exception e){h.fail("HAND palette audit: "+e);}
    }
}
