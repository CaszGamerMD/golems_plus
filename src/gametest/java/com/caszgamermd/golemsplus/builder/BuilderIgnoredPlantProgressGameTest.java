package com.caszgamermd.golemsplus.builder;

import com.caszgamermd.golemsplus.world.WorkerStationBlockEntity;
import com.caszgamermd.golemsplus.world.WorksiteContent;
import com.caszgamermd.golemsplus.worker.WorkerPhase;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;

/** Ignored crops are not building assignments and never delay completion. */
public final class BuilderIgnoredPlantProgressGameTest {
    private record Fixture(WorkerStationBlockEntity table,
            java.util.UUID owner,java.util.UUID worker,BlockPos at){}

    private static Fixture setup(GameTestHelper h,int count){
        h.setBlock(0,2,0,WorksiteContent.BUILDER_TABLE);
        h.setBlock(1,2,0,Blocks.CHEST);
        BlockPos at=h.absolutePos(new BlockPos(0,2,0));
        if(!(h.getLevel().getBlockEntity(at)
                instanceof WorkerStationBlockEntity table)){
            h.fail("No Builder Planner");
            return null;
        }
        var owner=h.makeMockServerPlayerInLevel();
        var worker=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,h.getLevel());
        worker.setPos(at.getX()+2.5,at.getY(),at.getZ()+2.5);
        h.getLevel().addFreshEntity(worker);
        if(!table.claimIfUnowned(owner.getUUID())
                ||!table.setPlacedBuilderPlan(owner.getUUID(),
                        "placed-crop-accounting.litematic","Crop accounting",
                        at,0,0,count,0)
                ||!table.setBuilderMaterialStorage(owner.getUUID(),
                        h.absolutePos(new BlockPos(1,2,0)))
                ||!table.registerBuilderWorker(worker.getUUID())
                ||!table.setBuilderIgnorePlants(owner.getUUID(),true)
                ||!table.startPlacedBuilder(owner.getUUID())){
            h.fail("Could not start crop accounting test");
            return null;
        }
        return new Fixture(table,owner.getUUID(),worker.getUUID(),at);
    }
    private static BuilderConstructionPlan.Step block(BlockPos at,int x,boolean ignored){
        return new BuilderConstructionPlan.Step(at.getX()+x,at.getY(),
                at.getZ()+3,ignored?"minecraft:wheat":"minecraft:stone",
                ignored?null:"minecraft:stone",ignored);
    }
    // These are ledger tests, not autonomous navigation tests. Simulate
    // the actual paid world placement before recording its completion,
    // so the final physical audit can distinguish real stone from air.
    private static boolean completeStone(GameTestHelper h,Fixture f,int index,
            List<BuilderConstructionPlan.Step> steps){
        var step=steps.get(index);
        var at=new BlockPos(step.x(),step.y(),step.z());
        h.getLevel().setBlock(at,Blocks.STONE.defaultBlockState(),3);
        return h.getLevel().getBlockState(at).is(Blocks.STONE)
                &&f.table.completeBuilderStep(f.worker,index);
    }
    @GameTest(maxTicks=100,skyAccess=true)
    public void handCropsAndVinesAreOptionalButStructureIsNot(GameTestHelper h){
        for(String raw:List.of("minecraft:carrots[age=7]","minecraft:wheat[age=7]",
                "minecraft:potatoes[age=7]","minecraft:beetroots[age=3]",
                "minecraft:attached_pumpkin_stem[facing=east]","minecraft:attached_melon_stem[facing=west]",
                "minecraft:pumpkin_stem[age=7]","minecraft:melon_stem[age=7]",
                "minecraft:vine","minecraft:cave_vines","minecraft:cave_vines_plant","minecraft:cocoa[age=2,facing=north]")){
            if(!BuilderVegetation.ignoreSchematicState(raw)){h.fail("Crop filter missed "+raw);return;}
        }
        for(String raw:List.of("minecraft:farmland[moisture=7]","minecraft:dirt","minecraft:grass_block",
                "minecraft:pumpkin","minecraft:melon","minecraft:hay_block","minecraft:moss_block",
                "minecraft:bamboo_block","minecraft:jungle_log","minecraft:hopper",
                "minecraft:mangrove_roots[waterlogged=false]","minecraft:mangrove_roots[waterlogged=true]",
                "minecraft:muddy_mangrove_roots[axis=y]")){
            if(BuilderVegetation.ignoreSchematicState(raw)){h.fail("Crop filter removed structure "+raw);return;}
        }
        h.succeed();
    }
    @GameTest(maxTicks=100,skyAccess=true)
    public void naturalTargetsAreSkippedEvenWithCropFilterOff(GameTestHelper h){
        try{
            var cells=new java.util.ArrayList<LitematicFileReader.Block>();
            var site=BuilderPlacementSnapshot.worldSpaceSite();
            String[] skip={"minecraft:small_amethyst_bud[facing=up,waterlogged=false]",
                "minecraft:medium_amethyst_bud[facing=down,waterlogged=true]",
                "minecraft:large_amethyst_bud","minecraft:amethyst_cluster",
                "minecraft:budding_amethyst","minecraft:pointed_dripstone","minecraft:bedrock",
                "minecraft:barrier","minecraft:spawner","minecraft:end_portal_frame","missing_test_mod:ore_growth"};
            String[] keep={"minecraft:amethyst_block","minecraft:dripstone_block","minecraft:stone",
                "minecraft:barrel[facing=east,open=false]","minecraft:polished_blackstone_button[face=wall,facing=west,powered=false]"};
            int x=0;
            for(String raw:skip)cells.add(new LitematicFileReader.Block(x++,64,0,raw));
            for(String raw:keep)cells.add(new LitematicFileReader.Block(x++,64,0,raw));
            var schematic=BuilderPlacementSnapshot.decode(BuilderPlacementSnapshot.encode("Natural targets",cells,List.of()));
            var plan=BuilderConstructionPlan.create(schematic,site,false);
            if(!plan.unsupported().isEmpty()||plan.steps().size()!=cells.size()
                    ||plan.steps().stream().filter(BuilderConstructionPlan.Step::ignorePlant).count()!=skip.length
                    ||plan.required().values().stream().mapToLong(Long::longValue).sum()!=keep.length
                    ||BuilderSiteClearance.targets(schematic,site).stream().filter(t->t.state().equals("golems_plus:skip")).count()!=skip.length){
                h.fail("Natural target planning/clearance mismatch: "+plan);return;
            }
            System.out.println("[NATURAL TARGETS PASS] skipped="+skip.length+" required="+keep.length);
            h.succeed();
        }catch(Exception e){h.fail("Natural target planning failed: "+e);}
    }
    @GameTest(maxTicks=100,skyAccess=true)
    public void bulkClearanceSkipsStopAtUnverifiedPhysicalCell(GameTestHelper h){
        var f=setup(h,1);
        if(f==null)return;
        BlockPos untouched=f.at.offset(3,0,3);
        h.getLevel().setBlock(untouched,Blocks.STONE.defaultBlockState(),3);
        var plan=new java.util.ArrayList<BuilderSiteClearance.Target>();
        for(int i=0;i<20000;i++)plan.add(new BuilderSiteClearance.Target(untouched,"golems_plus:skip"));
        plan.add(new BuilderSiteClearance.Target(untouched,"minecraft:air"));
        plan.add(new BuilderSiteClearance.Target(untouched,"golems_plus:skip"));
        if(f.table.claimBuilderClear(f.worker,plan.size())!=0
                ||f.table.skipBuilderClearancePrefix(plan)!=16384
                ||f.table.builderClearClaim(f.worker)!=-1
                ||f.table.skipBuilderClearancePrefix(plan)!=3616
                ||f.table.builderClearCursor()!=20000
                ||f.table.skipBuilderClearancePrefix(plan)!=0
                ||!h.getLevel().getBlockState(untouched).is(Blocks.STONE)
                ||f.table.claimBuilderClear(f.worker,plan.size())!=20000){
            h.fail("Virtual clearance did not batch safely or passed an unverified physical obstruction");return;
        }
        System.out.println("[BULK CLEARANCE PASS] 20000 excluded entries in two batches, real obstruction remains required");
        h.succeed();
    }
    @GameTest(maxTicks=100,skyAccess=true)
    public void wetVegetationFilterPreservesAllSavedIndices(GameTestHelper h){
        try{
            var cells=new java.util.ArrayList<LitematicFileReader.Block>();
            // Reproduce a 47-index discrepancy using a small fixture:
            // each wet plant has a host and a waterlogging pass.
            for(int i=0;i<47;i++)cells.add(new LitematicFileReader.Block(i,64,0,
                    "minecraft:glow_lichen[waterlogged=true,north=true]"));
            cells.add(new LitematicFileReader.Block(0,65,0,"minecraft:stone"));
            var schematic=BuilderPlacementSnapshot.decode(
                    BuilderPlacementSnapshot.encode("Wet plants",cells,List.of()));
            var site=BuilderPlacementSnapshot.worldSpaceSite();
            var original=BuilderConstructionPlan.create(schematic,site,false);
            var filtered=BuilderConstructionPlan.create(schematic,site,true);
            if(original.steps().size()!=95||filtered.steps().size()!=95
                    ||filtered.steps().stream().filter(BuilderConstructionPlan.Step::ignorePlant).count()!=94
                    ||!filtered.required().equals(java.util.Map.of("minecraft:stone",1L))){
                h.fail("Optional wet vegetation changed claim count or demanded materials: "
                        +original.steps().size()+"/"+filtered.steps().size()
                        +" required="+filtered.required());return;
            }
            for(int i=0;i<original.steps().size();i++){
                var x=original.steps().get(i);var y=filtered.steps().get(i);
                if(x.x()!=y.x()||x.y()!=y.y()||x.z()!=y.z()
                        ||!x.encodedState().equals(y.encodedState())){
                    h.fail("Optional vegetation moved saved claim index "+i);return;
                }
            }
            var f=setup(h,original.steps().size());
            if(f==null)return;
            f.table.reconcileBuilderWork(filtered.steps());
            if(f.table.builderCursor()!=94||f.table.builderWorkTotal()!=1
                    ||f.table.builderWorkDone()!=0
                    ||f.table.claimBuilderZoneStep(f.worker,List.of(94),filtered.steps())!=94){
                h.fail("Ignored wet vegetation still blocks the first real construction step");return;
            }
            System.out.println("[WET VEGETATION INDEX PASS] 47 water passes retained; 94 virtual skips, one real stone");
            h.succeed();
        }catch(Exception e){h.fail("Wet vegetation filter regression: "+e);}
    }
    @GameTest(maxTicks=100,skyAccess=true)
    public void excludedBasementDoesNotBecomePhysicalFrontier(GameTestHelper h){
        var f=setup(h,3);
        if(f==null)return;
        int y=f.at.getY();
        var original=List.of(
                new BuilderConstructionPlan.Step(f.at.getX()+3,y-2,f.at.getZ()+3,
                        "minecraft:stone","minecraft:stone"),
                new BuilderConstructionPlan.Step(f.at.getX()+3,y-1,f.at.getZ()+3,
                        "minecraft:stone","minecraft:stone"),
                new BuilderConstructionPlan.Step(f.at.getX()+3,y,f.at.getZ()+3,
                        "minecraft:stone","minecraft:stone"));
        var filtered=BuilderMaterialRules.apply(original,java.util.Map.of(),y,
                BuilderMaterialRules.FROM_Y_UP,BuildSite.Rotation.values()[0],BuildSite.Mirror.values()[0]);
        f.table.reconcileBuilderWork(filtered);
        if(filtered.size()!=original.size()||f.table.builderCursor()!=2
                ||f.table.builderActiveLayer(filtered)!=y||f.table.builderWorkTotal()!=1
                ||f.table.builderWorkDone()!=0||!f.table.builderZoneDone(List.of(0,1))
                ||f.table.claimBuilderZoneStep(f.worker,List.of(0,1,2),filtered)!=2){
            h.fail("Excluded basement did not advance to the selected physical floor");return;
        }
        System.out.println("[BASEMENT SCOPE PASS] skipped indices retained; first physical layer="+y);
        h.succeed();
    }
    @GameTest(maxTicks=100,skyAccess=true)
    public void ignoredCropsDoNotCountOrBlockCompletion(GameTestHelper h){
        var f=setup(h,4);
        if(f==null)return;
        var steps=List.of(block(f.at,3,false),block(f.at,4,true),
                block(f.at,5,false),block(f.at,6,true));
        f.table.previewBuilderWork(steps);
        if(f.table.builderWorkTotal()!=2||f.table.builderWorkDone()!=0
                ||f.table.builderCursor()!=0
                ||f.table.phase()==WorkerPhase.COMPLETE){
            h.fail("Preview counting skipped plants before site clearance");return;
        }
        f.table.reconcileBuilderWork(steps);
        if(f.table.builderWorkTotal()!=2||f.table.builderWorkDone()!=0
                ||f.table.builderCursor()!=0
                ||!f.table.builderZoneDone(List.of(1,3))){
            h.fail("Ignored plants entered initial progress/work queue");return;
        }
        if(f.table.claimBuilderZoneStep(f.worker,List.of(0,1,2,3),steps)!=0
                ||!completeStone(h,f,0,steps)){
            h.fail("Could not complete first REAL block");return;
        }
        f.table.reconcileBuilderWork(steps);
        if(f.table.builderWorkDone()!=1||f.table.builderWorkTotal()!=2
                ||f.table.builderCursor()!=2
                ||f.table.phase()==WorkerPhase.COMPLETE){
            h.fail("Crop incorrectly inflated required count or ended early");return;
        }
        if(f.table.claimBuilderZoneStep(f.worker,List.of(0,1,2,3),steps)!=2
                ||!completeStone(h,f,2,steps)
                ||f.table.phase()!=WorkerPhase.COMPLETE
                ||f.table.builderWorkDone()!=2
                ||f.table.builderCursor()!=4){
            h.fail("Crop-only tail prevented 2/2 real-work completion");return;
        }
        h.succeed();
    }
    @GameTest(maxTicks=100,skyAccess=true)
    public void oldWarehouseLedgerDropsCropsWhenFilterEnabled(GameTestHelper h){
        var f=setup(h,3);
        if(f==null)return;
        var steps=List.of(
                new BuilderConstructionPlan.Step(f.at.getX()+3,
                        f.at.getY(),f.at.getZ()+3,
                        "minecraft:wheat","minecraft:wheat",true),
                new BuilderConstructionPlan.Step(f.at.getX()+4,
                        f.at.getY(),f.at.getZ()+3,
                        "minecraft:stone","minecraft:stone"),
                new BuilderConstructionPlan.Step(f.at.getX()+5,
                        f.at.getY(),f.at.getZ()+3,
                        "minecraft:carrots","minecraft:carrot",true));
        // Simulate the stale pre-filter material list from a saved job.
        f.table.setBuilderMaterials(java.util.Map.of(
                "minecraft:wheat",1L,"minecraft:stone",1L,
                "minecraft:carrot",1L));
        var filtered=BuilderMaterialDemand.requiredMaterials(steps);
        f.table.reconcileBuilderMaterials(filtered);
        var order=BuilderMaterialDemand.outstandingRemaining(
                f.table.builderRemaining(),java.util.Map.of(),java.util.Map.of());
        if(!order.equals(java.util.Map.of("minecraft:stone",1))
                ||f.table.builderRequired().containsKey("minecraft:wheat")
                ||f.table.builderRemaining().containsKey("minecraft:carrot")){
            h.fail("Old warehouse ledger still orders ignored crops: "+order);
            return;
        }
        h.succeed();
    }
    @GameTest(maxTicks=100,skyAccess=true)
    public void allIgnoredCropsFinishWithZeroRequiredPlacements(GameTestHelper h){
        var f=setup(h,3);
        if(f==null)return;
        var steps=List.of(block(f.at,3,true),block(f.at,4,true),
                block(f.at,5,true));
        f.table.reconcileBuilderWork(steps);
        if(f.table.builderWorkTotal()!=0||f.table.builderWorkDone()!=0
                ||f.table.builderCursor()!=3||f.table.activeOrder()!=null
                ||f.table.phase()!=WorkerPhase.COMPLETE){
            h.fail("Three ignored crops should end 0/0 without building");return;
        }
        h.succeed();
    }
    @GameTest(maxTicks=100,skyAccess=true)
    public void disablingIgnoreAfterCompleteDoesNotReportFalseDone(GameTestHelper h){
        var f=setup(h,2);
        if(f==null)return;
        var filtered=List.of(block(f.at,3,false),block(f.at,4,true));
        f.table.reconcileBuilderWork(filtered);
        if(f.table.claimBuilderZoneStep(f.worker,List.of(0,1),filtered)!=0
                ||!completeStone(h,f,0,filtered)
                ||f.table.phase()!=WorkerPhase.COMPLETE
                ||f.table.builderWorkDone()!=1
                ||f.table.builderWorkTotal()!=1){
            h.fail("Could not complete the crop-filtered job");return;
        }
        if(!f.table.setBuilderIgnorePlants(f.owner,false)){
            h.fail("Could not unfilter finished job");return;
        }
        var expanded=List.of(block(f.at,3,false),block(f.at,4,false));
        f.table.reconcileBuilderWork(expanded);
        if(f.table.phase()!=WorkerPhase.READY
                ||f.table.builderCursor()!=1
                ||f.table.builderWorkTotal()!=2
                ||f.table.builderWorkDone()!=1){
            h.fail("Unfiltering COMPLETE job reported crops already built");return;
        }
        h.succeed();
    }
    @GameTest(maxTicks=100,skyAccess=true)
    public void disablingIgnoreReopensOnlyUnbuiltCrops(GameTestHelper h){
        var f=setup(h,4);
        if(f==null)return;
        var steps=List.of(block(f.at,3,false),block(f.at,4,true),
                block(f.at,5,false),block(f.at,6,true));
        f.table.reconcileBuilderWork(steps);
        if(f.table.claimBuilderZoneStep(f.worker,List.of(0,1,2,3),steps)!=0
                ||!completeStone(h,f,0,steps)){
            h.fail("Could not preserve previously finished stone");return;
        }
        if(!f.table.setBuilderIgnorePlants(f.owner,false)){
            h.fail("Could not disable ignore flag mid-build");return;
        }
        var expanded=List.of(block(f.at,3,false),block(f.at,4,false),
                block(f.at,5,false),block(f.at,6,false));
        f.table.reconcileBuilderWork(expanded);
        if(f.table.builderCursor()!=1
                ||f.table.builderWorkTotal()!=4
                ||f.table.builderWorkDone()!=1
                ||f.table.builderZoneDone(List.of(1,2,3))){
            h.fail("Toggling off did not reopen crops/preserve real stone");return;
        }
        h.succeed();
    }
}
