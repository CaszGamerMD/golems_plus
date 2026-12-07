package com.caszgamermd.golemsplus.builder;

import com.caszgamermd.golemsplus.world.WorksiteContent;
import com.caszgamermd.golemsplus.world.WorkerStationBlockEntity;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

/** Tests REAL planner state and collision/pathfinding preflight, not a
 * mocked array sorter. Builders cannot fly, teleport, ignore support,
 * or start a later Y layer to escape a blocked earlier one.
 */
public final class BuilderConstructionFrontierGameTest {
    private static void floor(GameTestHelper h){
        for(int x=0;x<8;x++)for(int z=0;z<8;z++)
            h.setBlock(x,1,z,Blocks.STONE);
        h.setBlock(0,2,0,WorksiteContent.BUILDER_TABLE);
        h.setBlock(1,2,0,Blocks.CHEST);
    }
    private static BuilderGolem worker(GameTestHelper h,BlockPos at){
        var w=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,h.getLevel());
        // This suite asserts grounded A* stances and walking clearance.
        // Production construction hats default to unrestricted 3D flight.
        w.setPropellerEnabled(false);
        w.setPos(at.getX()+.5,at.getY(),at.getZ()+.5);
        h.getLevel().addFreshEntity(w);
        return w;
    }
    private static WorkerStationBlockEntity planner(GameTestHelper h,
            BuilderGolem worker,int taskCount){
        var level=h.getLevel();
        BlockPos at=h.absolutePos(new BlockPos(0,2,0));
        BlockPos depot=h.absolutePos(new BlockPos(1,2,0));
        var table=(WorkerStationBlockEntity)level.getBlockEntity(at);
        var owner=h.makeMockServerPlayerInLevel();
        if(!table.claimIfUnowned(owner.getUUID())
                ||!table.setCrewTarget(owner.getUUID(),1)
                ||!table.setPlacedBuilderPlan(owner.getUUID(),
                    "placed-frontier-fixture.litematic","Frontier",at,0,0,
                    taskCount,0)
                ||!table.setBuilderMaterialStorage(owner.getUUID(),depot)
                ||!table.registerBuilderWorker(worker.getUUID())
                ||!table.startPlacedBuilder(owner.getUUID())){
            h.fail("Could not initialize real persistent Builder planner");
        }
        return table;
    }

    @GameTest(maxTicks=100,skyAccess=true)
    public void picksSupportedFrontierBeforeUnsupportedEarlierCell(
            GameTestHelper h){
        floor(h);
        ServerLevel world=h.getLevel();
        var mob=worker(h,h.absolutePos(new BlockPos(4,2,5)));
        var table=planner(h,mob,3);
        BlockPos unsupported=h.absolutePos(new BlockPos(3,2,3));
        BlockPos supported=h.absolutePos(new BlockPos(5,2,3));
        BlockPos upper=supported.above();
        var steps=List.of(
                new BuilderConstructionPlan.Step(
                        unsupported.getX(),unsupported.getY(),unsupported.getZ(),
                        "minecraft:ladder[facing=north]","minecraft:ladder"),
                new BuilderConstructionPlan.Step(
                        supported.getX(),supported.getY(),supported.getZ(),
                        "minecraft:stone","minecraft:stone"),
                new BuilderConstructionPlan.Step(
                        upper.getX(),upper.getY(),upper.getZ(),
                        "minecraft:stone","minecraft:stone"));
        var zone=List.of(0,1,2);
        // A real Builder must finish its first grounded entity tick
        // before exact A* probes can be trusted.
        h.onEachTick(()->{
        if(h.getTick()!=16)return;
        var choice=BuilderConstructionPlanner.choose(world,mob,table,steps,zone);
        if(choice==null||choice.index()!=1||choice.stance()==null){
            h.fail("Planner should choose REAL reachable stone, not unsupported "
                    +"ladder or upper Y: "+choice);return;
        }
        if(table.claimPreferredBuilderZoneStep(mob.getUUID(),
                zone,steps,choice.index())!=1){
            h.fail("Persistent Planner rejected safe frontier index 1");return;
        }
        world.setBlock(supported,Blocks.STONE.defaultBlockState(),3);
        if(!table.completeBuilderStep(mob.getUUID(),1)
                ||table.builderCursor()!=0||table.builderActiveLayer(steps)
                    !=unsupported.getY()){
            h.fail("Completing one same-Y cell incorrectly advanced Y");return;
        }
        if(BuilderConstructionPlanner.choose(world,mob,table,steps,zone)!=null){
            h.fail("Unsupported lower task must NOT unlock upper Y");return;
        }
        // This support turns the previously inaccessible first layer
        // cell into a physically placeable ladder.
        world.setBlock(unsupported.south(),Blocks.STONE.defaultBlockState(),3);
        choice=BuilderConstructionPlanner.choose(world,mob,table,steps,zone);
        if(choice==null||choice.index()!=0){
            h.fail("Missing support did not cause previously blocked cell "
                    +"to be retried: "+choice);return;
        }
        if(table.claimPreferredBuilderZoneStep(mob.getUUID(),
                zone,steps,0)!=0){
            h.fail("Failed to reclaim lower Y after support appeared");return;
        }
        world.setBlock(unsupported,Blocks.LADDER.defaultBlockState(),3);
        if(!table.completeBuilderStep(mob.getUUID(),0)
                ||table.builderCursor()!=2||table.builderActiveLayer(steps)
                    !=upper.getY()){
            h.fail("All ground work did not unlock next shared Y");return;
        }
        System.out.println("[FRONTIER] PASS skipped unsupported same-Y first "
                +"cell, built reachable second, held Y, retried first after "
                +"support appeared, then unlocked Y+1");
        h.succeed();
        });
    }

    /** A less-convenient roof placement touching a completed real block
     * outranks an isolated closer placement on the SAME active build Y.
     * Terrain supporting both candidates is not counted as completed.
     */
    @GameTest(maxTicks=150,skyAccess=true)
    public void prefersConnectedRoofPlacementToIsolatedIsland(
            GameTestHelper h){
        floor(h);
        ServerLevel world=h.getLevel();
        var mob=worker(h,h.absolutePos(new BlockPos(3,2,3)));
        var table=planner(h,mob,3);
        BlockPos finished=h.absolutePos(new BlockPos(5,1,4));
        BlockPos isolated=h.absolutePos(new BlockPos(3,2,5));
        BlockPos attached=h.absolutePos(new BlockPos(5,2,4));
        var steps=List.of(
                new BuilderConstructionPlan.Step(
                        finished.getX(),finished.getY(),finished.getZ(),
                        "minecraft:stone","minecraft:stone"),
                new BuilderConstructionPlan.Step(
                        isolated.getX(),isolated.getY(),isolated.getZ(),
                        "minecraft:stone","minecraft:stone"),
                new BuilderConstructionPlan.Step(
                        attached.getX(),attached.getY(),attached.getZ(),
                        "minecraft:stone","minecraft:stone"));
        h.onEachTick(()->{
            if(h.getTick()!=16)return;
            // The lower block is already physically present as part of
            // the base. Commit the corresponding schematic step first.
            if(table.claimBuilderZoneStep(mob.getUUID(),List.of(0,1,2),steps)!=0
                    ||!table.completeBuilderStep(mob.getUUID(),0)){
                h.fail("Could not record actual previously built support");
                return;
            }
            var expected=java.util.Map.of(finished,Blocks.STONE.defaultBlockState());
            if(BuilderConstructionPlanner.connectedPlacementBonus(
                    world,attached,expected)<70
                    ||BuilderConstructionPlanner.connectedPlacementBonus(
                    world,isolated,expected)!=0){
                h.fail("Actual schematic-contact score was incorrect");return;
            }
            var choice=BuilderConstructionPlanner.choose(world,mob,table,
                    steps,List.of(0,1,2));
            if(choice==null||choice.index()!=2||choice.stance()==null){
                h.fail("Builder ignored reachable built support "
                        +"for isolated roof cell: "+choice);return;
            }
            if(table.builderActiveLayer(steps)!=isolated.getY()){
                h.fail("Contact preference skipped mandatory Y gate");return;
            }
            System.out.println("[CONTACT FRONTIER] PASS prefers built "
                    +"roof support while retaining same-Y placement");
            h.succeed();
        });
    }

    /** A crew member finishes one horizontal run before starting the
     * isolated nearer island. After the next confirmed placement, the
     * work-front anchor moves with that same Builder.
     */
    @GameTest(maxTicks=140,skyAccess=true)
    public void followsConnectedStripBeforeCloserDisconnectedIsland(
            GameTestHelper h){
        floor(h);
        ServerLevel world=h.getLevel();
        var mob=worker(h,h.absolutePos(new BlockPos(3,2,3)));
        var table=planner(h,mob,4);
        BlockPos seed=h.absolutePos(new BlockPos(5,2,4));
        BlockPos island=h.absolutePos(new BlockPos(3,2,5));
        BlockPos next=h.absolutePos(new BlockPos(5,2,5));
        BlockPos end=h.absolutePos(new BlockPos(5,2,6));
        var steps=List.of(
                new BuilderConstructionPlan.Step(
                        seed.getX(),seed.getY(),seed.getZ(),
                        "minecraft:stone","minecraft:stone"),
                new BuilderConstructionPlan.Step(
                        island.getX(),island.getY(),island.getZ(),
                        "minecraft:stone","minecraft:stone"),
                new BuilderConstructionPlan.Step(
                        next.getX(),next.getY(),next.getZ(),
                        "minecraft:stone","minecraft:stone"),
                new BuilderConstructionPlan.Step(
                        end.getX(),end.getY(),end.getZ(),
                        "minecraft:stone","minecraft:stone"));
        var zone=List.of(0,1,2,3);
        h.onEachTick(()->{
            if(h.getTick()!=16)return;
            world.setBlock(seed,Blocks.STONE.defaultBlockState(),3);
            if(table.claimBuilderZoneStep(mob.getUUID(),zone,steps)!=0
                    ||!table.completeBuilderStep(mob.getUUID(),0)){
                h.fail("Could not seed the connected run");return;
            }
            BuilderConstructionPlanner.noteCompleted(mob,seed);
            var choice=BuilderConstructionPlanner.choose(world,mob,table,
                    steps,zone);
            if(choice==null||choice.index()!=2||choice.stance()==null){
                h.fail("Jumped to isolated strip instead of next adjacent block: "
                        +choice);return;
            }
            if(table.claimPreferredBuilderZoneStep(mob.getUUID(),
                    zone,steps,2)!=2){
                h.fail("Could not claim first connected extension");return;
            }
            world.setBlock(next,Blocks.STONE.defaultBlockState(),3);
            if(!table.completeBuilderStep(mob.getUUID(),2)){
                h.fail("Could not complete first extension");return;
            }
            BuilderConstructionPlanner.noteCompleted(mob,next);
            choice=BuilderConstructionPlanner.choose(world,mob,table,
                    steps,zone);
            if(choice==null||choice.index()!=3||choice.stance()==null){
                h.fail("Did not continue same connected run: "+choice);return;
            }
            if(table.builderActiveLayer(steps)!=seed.getY()){
                h.fail("Connected ordering broke shared Y gate");return;
            }
            System.out.println("[COHERENT FRONTIER] PASS finished connected "
                    +"same-Y run before nearer isolated island");
            h.succeed();
        });
    }

    /** Completing a third side around an unfilled same-Y gap should
     * be a lower-priority task than filling the gap itself.
     * This protects the last work access to dome roof pockets.
     */
    @GameTest(maxTicks=260,skyAccess=true)
    public void endRodPocketHoldIsLocalAndExpires(GameTestHelper h){
        floor(h);
        BlockPos rod=h.absolutePos(new BlockPos(4,2,4));
        var mob=worker(h,h.absolutePos(new BlockPos(2,2,2)));
        // Keep the new enclosure regression on the production hat mode.
        mob.setPropellerEnabled(true);
        var table=planner(h,mob,5);
        var steps=List.of(
            new BuilderConstructionPlan.Step(rod.getX(),rod.getY(),rod.getZ(),
                "minecraft:end_rod[facing=north]","minecraft:end_rod"),
            new BuilderConstructionPlan.Step(rod.getX(),rod.getY(),rod.getZ()+1,"minecraft:stone","minecraft:stone"),
            new BuilderConstructionPlan.Step(rod.getX()+1,rod.getY(),rod.getZ(),"minecraft:stone","minecraft:stone"),
            new BuilderConstructionPlan.Step(rod.getX()-1,rod.getY(),rod.getZ(),"minecraft:stone","minecraft:stone"),
            new BuilderConstructionPlan.Step(rod.getX()-2,rod.getY(),rod.getZ()-2,"minecraft:stone","minecraft:stone"));
        h.onEachTick(()->{
            if(h.getTick()==5){
                if(!table.builderStepInActivePhase(steps,0)
                        ||!table.builderStepInActivePhase(steps,1)
                        ||table.builderStepInActivePhase(steps,2)
                        ||table.builderStepInActivePhase(steps,3)
                        ||!table.builderStepInActivePhase(steps,4)){
                    h.fail("Enclosure reservation did not isolate the local closing blocks");return;
                }
            }
            if(h.getTick()==100&&table.builderStepInActivePhase(steps,2)){
                h.fail("Enclosure reservation released before its bounded window");return;
            }
            if(h.getTick()==210){
                if(!table.builderStepInActivePhase(steps,2)
                        ||!table.builderStepInActivePhase(steps,3)
                        ||table.builderStepFinished(0)){
                    h.fail("Enclosure timeout did not release local work or falsely completed rod");return;
                }
                System.out.println("[END ROD ENCLOSURE PASS] local hold expires without skipping attachment");
                h.succeed();
            }
        });
    }
    @GameTest(maxTicks=260,skyAccess=true)
    public void tripwirePocketHoldKeepsLocalAccess(GameTestHelper h){
        floor(h);
        BlockPos at=h.absolutePos(new BlockPos(4,2,4));
        var mob=worker(h,h.absolutePos(new BlockPos(2,2,2)));
        mob.setPropellerEnabled(true);
        var table=planner(h,mob,5);
        var steps=List.of(
            new BuilderConstructionPlan.Step(at.getX(),at.getY(),at.getZ(),
                "minecraft:tripwire[attached=false,disarmed=false,east=false,north=false,powered=false,south=false,west=false]","minecraft:string"),
            new BuilderConstructionPlan.Step(at.getX(),at.getY(),at.getZ()+1,"minecraft:stone","minecraft:stone"),
            new BuilderConstructionPlan.Step(at.getX()+1,at.getY(),at.getZ(),"minecraft:stone","minecraft:stone"),
            new BuilderConstructionPlan.Step(at.getX()-1,at.getY(),at.getZ(),"minecraft:stone","minecraft:stone"),
            new BuilderConstructionPlan.Step(at.getX()-2,at.getY(),at.getZ()-2,"minecraft:stone","minecraft:stone"));
        h.onEachTick(()->{
            if(h.getTick()==5){
                if(!table.builderStepInActivePhase(steps,0)||table.builderStepInActivePhase(steps,1)
                        ||table.builderStepInActivePhase(steps,2)||table.builderStepInActivePhase(steps,3)
                        ||!table.builderStepInActivePhase(steps,4)){
                    h.fail("Tripwire pocket must reserve only local closing blocks");return;
                }
            }
            if(h.getTick()==210){
                if(!table.builderStepInActivePhase(steps,2)||table.builderStepFinished(0)){
                    h.fail("Tripwire hold must expire without skipping");return;
                }
                h.succeed();
            }
        });
    }

    @GameTest(maxTicks=650,skyAccess=true)
    public void assignedAttachmentKeepsAccessForBoundedGrace(GameTestHelper h){
        floor(h);
        BlockPos at=h.absolutePos(new BlockPos(4,2,4));
        var mob=worker(h,h.absolutePos(new BlockPos(2,2,2)));
        mob.setPropellerEnabled(true);
        var table=planner(h,mob,4);
        var steps=List.of(
            new BuilderConstructionPlan.Step(at.getX(),at.getY(),at.getZ(),
                "minecraft:tripwire[attached=false,disarmed=false,east=false,north=false,powered=false,south=false,west=false]","minecraft:string"),
            new BuilderConstructionPlan.Step(at.getX(),at.getY(),at.getZ()+1,"minecraft:stone","minecraft:stone"),
            new BuilderConstructionPlan.Step(at.getX()+1,at.getY(),at.getZ(),"minecraft:stone","minecraft:stone"),
            new BuilderConstructionPlan.Step(at.getX()-1,at.getY(),at.getZ(),"minecraft:stone","minecraft:stone"));
        var zone=List.of(0,1,2,3);
        h.onEachTick(()->{
            if(h.getTick()==5&&table.builderStepInActivePhase(steps,1)){
                h.fail("Expected initial local reservation");return;
            }
            if(h.getTick()==210||h.getTick()==610){
                if(table.claimPreferredBuilderZoneStep(mob.getUUID(),zone,steps,0)!=0){
                    h.fail("Attachment claim unavailable");return;
                }
                boolean released=table.builderStepInActivePhase(steps,1);
                if(released!=(h.getTick()==610)||table.builderStepFinished(0)){
                    h.fail("Claimed attachment hold must protect travel but still expire without a skip");return;
                }
                if(h.getTick()==610)h.succeed();
            }
        });
    }

    @GameTest(maxTicks=100,skyAccess=true)
    public void bubbleRepairFindsLowestSourceGapWithoutOverwritingSolid(GameTestHelper h){
        floor(h);
        var world=h.getLevel();
        BlockPos low=h.absolutePos(new BlockPos(4,2,4));
        BlockPos solid=low.above(), upper=solid.above(), top=upper.above();
        world.setBlock(low,Blocks.AIR.defaultBlockState(),2);
        world.setBlock(solid,Blocks.STONE.defaultBlockState(),2);
        world.setBlock(upper,Blocks.AIR.defaultBlockState(),2);
        var bubble=Blocks.BUBBLE_COLUMN.defaultBlockState();
        var schematic=java.util.Map.of(low,bubble,solid,bubble,upper,bubble,top,bubble);
        var claim=new BuilderConstructionPlan.Step(top.getX(),top.getY(),top.getZ(),
                "minecraft:bubble_column[drag=false]",BuilderWaterPass.WATER_BUCKET);
        var repair=BuilderWaterPass.bubbleAction(world,top,claim,schematic);
        if(repair.y()!=low.getY()||!BuilderWaterPass.WATER_BUCKET.equals(repair.requiredItem())){
            h.fail("Bubble repair must prioritize the lowest missing source");return;
        }
        world.setBlock(low,Blocks.WATER.defaultBlockState(),2);
        repair=BuilderWaterPass.bubbleAction(world,top,claim,schematic);
        if(repair.y()!=upper.getY()||!world.getBlockState(solid).is(Blocks.STONE)){
            h.fail("Bubble repair must preserve a source and leave unrelated solids alone");return;
        }
        world.setBlock(upper,Blocks.WATER.defaultBlockState(),2);
        if(BuilderWaterPass.bubbleAction(world,top,claim,schematic)!=claim){
            h.fail("No eligible lower gap should preserve the original claim");return;
        }
        h.succeed();
    }

    @GameTest(maxTicks=100,skyAccess=true)
    public void deadCoralRepairRequiresRealAdjacentWaterAndExactVariant(GameTestHelper h){
        floor(h);
        var world=h.getLevel();
        BlockPos at=h.absolutePos(new BlockPos(4,2,4));
        var dead=Blocks.DEAD_TUBE_CORAL_BLOCK.defaultBlockState();
        var living=Blocks.TUBE_CORAL_BLOCK.defaultBlockState();
        world.setBlock(at,dead,2);
        if(BuilderWaterPass.canRestoreLivingCoralBlock(world,at,dead,living)){
            h.fail("Dry dead coral must not be scheduled for recovery");return;
        }
        world.setBlock(at.east(),Blocks.WATER.defaultBlockState(),2);
        if(!BuilderWaterPass.canRestoreLivingCoralBlock(world,at,dead,living)
                ||BuilderWaterPass.canRestoreLivingCoralBlock(world,at,dead,Blocks.BRAIN_CORAL_BLOCK.defaultBlockState())
                ||!world.getBlockState(at).is(Blocks.DEAD_TUBE_CORAL_BLOCK)){
            h.fail("Wet coral repair eligibility must be exact and read-only");return;
        }
        h.succeed();
    }

    @GameTest(maxTicks=100,skyAccess=true)
    public void frontierPruningPreservesLexicographicPriority(GameTestHelper h){
        // Dry first, then local work, attachments, stock, and frontier tier.
        // A tied rank must still receive its physical route/score probe.
        int[][] ranks={{0,0,0,0,0},{0,0,0,0,1},{0,0,0,1,0},
                {0,0,1,0,0},{0,1,0,0,0},{1,0,0,0,0}};
        for(int i=0;i<ranks.length;i++)for(int j=0;j<ranks.length;j++){
            int[] a=ranks[i],b=ranks[j];
            int c=BuilderConstructionPlanner.compareFixedRank(a[0],a[1],a[2],a[3],a[4],
                    b[0],b[1],b[2],b[3],b[4]);
            if(Integer.signum(c)!=Integer.compare(i,j)){
                h.fail("Frontier pruning changed priority or discarded a tied rank");return;
            }
        }
        h.succeed();
    }

    @GameTest(maxTicks=400,skyAccess=true)
    public void enclosureHoldTracksRealSameLayerProgressNotPolling(GameTestHelper h){
        floor(h);
        BlockPos at=h.absolutePos(new BlockPos(4,2,4));
        BlockPos independent=at.offset(-2,0,-2);
        var mob=worker(h,h.absolutePos(new BlockPos(2,2,2)));
        mob.setPropellerEnabled(true);
        var table=planner(h,mob,5);
        var steps=List.of(
            new BuilderConstructionPlan.Step(at.getX(),at.getY(),at.getZ(),
                "minecraft:tripwire[attached=false,disarmed=false,east=false,north=false,powered=false,south=false,west=false]","minecraft:string"),
            new BuilderConstructionPlan.Step(at.getX(),at.getY(),at.getZ()+1,"minecraft:stone","minecraft:stone"),
            new BuilderConstructionPlan.Step(at.getX()+1,at.getY(),at.getZ(),"minecraft:stone","minecraft:stone"),
            new BuilderConstructionPlan.Step(at.getX()-1,at.getY(),at.getZ(),"minecraft:stone","minecraft:stone"),
            new BuilderConstructionPlan.Step(independent.getX(),independent.getY(),independent.getZ(),"minecraft:stone","minecraft:stone"));
        var zone=List.of(0,1,2,3,4);
        h.onEachTick(()->{
            boolean released=table.builderStepInActivePhase(steps,1);
            if(h.getTick()==5&&released){
                h.fail("Expected local enclosure reservation");return;
            }
            if(h.getTick()==150){
                if(table.claimPreferredBuilderZoneStep(mob.getUUID(),zone,steps,4)!=4){
                    h.fail("Independent same-layer construction must remain available");return;
                }
                h.getLevel().setBlock(independent,Blocks.STONE.defaultBlockState(),3);
                if(!table.completeBuilderStep(mob.getUUID(),4)){
                    h.fail("Expected completed independent placement");return;
                }
            }
            if(h.getTick()==210&&released){
                h.fail("Real same-layer progress must preserve attachment access");return;
            }
            if(h.getTick()==360){
                if(!released||table.builderStepFinished(0)){
                    h.fail("Polling cannot keep enclosure reservations alive or skip the attachment");return;
                }
                h.succeed();
            }
        });
    }

    /** Reproduce a paid repeater lost after the ordinary build pass.
     * The audit must not strand already-deferred independent work. */
    @GameTest(maxTicks=100,skyAccess=true)
    public void paidRepeaterDoesNotStarveLateRepair(GameTestHelper h){
        floor(h);
        var world=h.getLevel();
        var mob=worker(h,h.absolutePos(new BlockPos(2,2,2)));
        var table=planner(h,mob,3);
        BlockPos repeater=h.absolutePos(new BlockPos(3,2,3));
        BlockPos rod=h.absolutePos(new BlockPos(5,3,4));
        BlockPos stone=h.absolutePos(new BlockPos(2,4,5));
        var steps=List.of(
            new BuilderConstructionPlan.Step(repeater.getX(),repeater.getY(),repeater.getZ(),
                "minecraft:repeater[delay=1,facing=north,locked=false,powered=false]","minecraft:repeater"),
            new BuilderConstructionPlan.Step(rod.getX(),rod.getY(),rod.getZ(),
                "minecraft:end_rod[facing=up]","minecraft:end_rod"),
            new BuilderConstructionPlan.Step(stone.getX(),stone.getY(),stone.getZ(),
                "minecraft:stone","minecraft:stone"));
        var zone=List.of(0,1,2);
        if(table.claimPreferredBuilderZoneStep(mob.getUUID(),zone,steps,0)!=0){
            h.fail("Could not claim initial repeater");return;
        }
        world.setBlock(repeater,Blocks.REPEATER.defaultBlockState(),3);
        if(!table.completeBuilderStep(mob.getUUID(),0)
                ||!table.deferStalledBuilderGroup(steps)
                ||table.claimPreferredBuilderZoneStep(mob.getUUID(),zone,steps,2)!=2){
            h.fail("Could not defer rod and finish independent structure");return;
        }
        world.setBlock(stone,Blocks.STONE.defaultBlockState(),3);
        if(!table.completeBuilderStep(mob.getUUID(),2)){
            h.fail("Could not complete independent structure");return;
        }
        world.setBlock(repeater,Blocks.AIR.defaultBlockState(),3);
        if(!table.repairCompletedBuilderCells(steps)
                ||!table.builderRepairingPaidStep(0)
                ||table.builderStepFinished(0)
                ||!table.deferStalledBuilderGroup(steps)
                ||table.builderStepFinished(0)
                ||!table.builderStepInActivePhase(steps,1)){
            h.fail("Paid repeater repair starved independent late rod");return;
        }
        System.out.println("[PAID REDSTONE DEFER PASS] independent late work unlocked without skipping repeater");
        h.succeed();
    }

    /** A blocked decoration must not strand independent physical repairs.
     * Deferral is not a valid skip: the original rod must be retried. */
    @GameTest(maxTicks=100,skyAccess=true)
    public void stalledEndRodDoesNotBlockIndependentRepair(GameTestHelper h){
        floor(h);
        var world=h.getLevel();
        BlockPos rod=h.absolutePos(new BlockPos(4,2,4));
        BlockPos independent=h.absolutePos(new BlockPos(2,3,5));
        var mob=worker(h,h.absolutePos(new BlockPos(2,2,2)));
        mob.setPropellerEnabled(true);
        var table=planner(h,mob,2);
        var steps=List.of(
            new BuilderConstructionPlan.Step(rod.getX(),rod.getY(),rod.getZ(),
                "minecraft:end_rod[facing=up]","minecraft:end_rod"),
            new BuilderConstructionPlan.Step(independent.getX(),independent.getY(),independent.getZ(),
                "minecraft:stone","minecraft:stone"));
        if(table.builderActiveLayer(steps)!=rod.getY()
                ||!table.deferStalledBuilderGroup(steps)
                ||table.builderStepFinished(0)
                ||table.builderStepInActivePhase(steps,0)
                ||!table.builderStepInActivePhase(steps,1)){
            h.fail("Blocked rod did not defer without marking it finished");return;
        }
        if(table.claimPreferredBuilderZoneStep(mob.getUUID(),List.of(0,1),steps,1)!=1){
            h.fail("Independent repair did not become claimable");return;
        }
        world.setBlock(independent,Blocks.STONE.defaultBlockState(),3);
        if(!table.completeBuilderStep(mob.getUUID(),1)
                ||table.builderStepFinished(0)
                ||!table.builderStepInActivePhase(steps,0)){
            h.fail("Deferred rod was not returned to the physical work frontier");return;
        }
        System.out.println("[END ROD DEFER PASS] independent work continues, rod still required");
        h.succeed();
    }
    @GameTest(maxTicks=100,skyAccess=true)
    public void stalledTripwireDoesNotBlockIndependentRepair(GameTestHelper h){
        floor(h);
        var world=h.getLevel();
        BlockPos wire=h.absolutePos(new BlockPos(4,2,4));
        BlockPos independent=h.absolutePos(new BlockPos(2,3,5));
        var mob=worker(h,h.absolutePos(new BlockPos(2,2,2)));
        mob.setPropellerEnabled(true);
        var table=planner(h,mob,2);
        var steps=List.of(
            new BuilderConstructionPlan.Step(wire.getX(),wire.getY(),wire.getZ(),
                "minecraft:tripwire[attached=false,disarmed=false,east=false,north=false,powered=false,south=false,west=false]","minecraft:string"),
            new BuilderConstructionPlan.Step(independent.getX(),independent.getY(),independent.getZ(),
                "minecraft:stone","minecraft:stone"));
        if(table.builderActiveLayer(steps)!=wire.getY()
                ||!table.deferStalledBuilderGroup(steps)
                ||table.builderStepFinished(0)
                ||table.builderStepInActivePhase(steps,0)
                ||!table.builderStepInActivePhase(steps,1)){
            h.fail("Blocked wire did not defer without marking it finished");return;
        }
        if(table.claimPreferredBuilderZoneStep(mob.getUUID(),List.of(0,1),steps,1)!=1){
            h.fail("Independent repair did not become claimable");return;
        }
        world.setBlock(independent,Blocks.STONE.defaultBlockState(),3);
        if(!table.completeBuilderStep(mob.getUUID(),1)
                ||table.builderStepFinished(0)
                ||!table.builderStepInActivePhase(steps,0)){
            h.fail("Deferred wire was not returned to the physical work frontier");return;
        }
        System.out.println("[TRIPWIRE DEFER PASS] independent work continues, wire still required");
        h.succeed();
    }
    @GameTest(maxTicks=100,skyAccess=true)
    public void lastOrdinaryAttachmentCannotStarveEarlierDeferredWork(GameTestHelper h){
        floor(h);
        var mob=worker(h,h.absolutePos(new BlockPos(2,2,2)));
        var table=planner(h,mob,2);
        BlockPos a=h.absolutePos(new BlockPos(3,2,3));
        BlockPos b=h.absolutePos(new BlockPos(5,3,5));
        var steps=List.of(
            new BuilderConstructionPlan.Step(a.getX(),a.getY(),a.getZ(),
                "minecraft:end_rod[facing=up]","minecraft:end_rod"),
            new BuilderConstructionPlan.Step(b.getX(),b.getY(),b.getZ(),
                "minecraft:tripwire[attached=false,disarmed=false,east=false,north=false,powered=false,south=false,west=false]","minecraft:string"));
        if(table.builderActiveStepIndex(steps)!=0||!table.deferStalledBuilderGroup(steps)
                ||table.builderActiveStepIndex(steps)!=1||!table.deferStalledBuilderGroup(steps)
                ||table.builderActiveStepIndex(steps)!=0){
            h.fail("Last ordinary attachment starved an independent deferred attachment");return;
        }
        if(table.builderStepFinished(0)||table.builderStepFinished(1)){
            h.fail("Deferral must not complete either attachment");return;
        }
        int rotations=0;
        while(rotations<10&&table.deferStalledBuilderGroup(steps))rotations++;
        if(rotations!=4||table.builderStepFinished(0)||table.builderStepFinished(1)){
            h.fail("Final repair budget must stop after two bounded retries per group: "+rotations);return;
        }
        System.out.println("[FINAL REPAIR FAIRNESS PASS] both attachments remain required");
        h.succeed();
    }

    @GameTest(maxTicks=100,skyAccess=true)
    public void roofFrontAvoidsSealingUnfinishedPocket(GameTestHelper h){
        floor(h);
        var world=h.getLevel();
        BlockPos gap=h.absolutePos(new BlockPos(4,2,4));
        BlockPos third=gap.east();
        BlockPos north=gap.north(),south=gap.south();
        // All four cells are genuine schematic members, not unrelated
        // terrain. Two adjacent blocks are already correctly placed.
        world.setBlock(north,Blocks.STONE.defaultBlockState(),3);
        world.setBlock(south,Blocks.STONE.defaultBlockState(),3);
        var expected=java.util.Map.of(
                north,Blocks.STONE.defaultBlockState(),
                south,Blocks.STONE.defaultBlockState(),
                third,Blocks.STONE.defaultBlockState(),
                gap,Blocks.STONE.defaultBlockState());
        int risk=BuilderConstructionPlanner.pocketClosureRisk(
                world,third,expected);
        if(risk!=1){
            h.fail("Expected risk of creating a three-sided unfilled gap, got "
                    +risk);return;
        }
        if(BuilderConstructionPlanner.frontierTier(1,risk)
                <=BuilderConstructionPlanner.frontierTier(2,0)){
            h.fail("Connected safe pocket must outrank closing its approach");
            return;
        }
        System.out.println("[COHERENT FRONTIER] PASS recognizes third-side "
                +"closure risk before a roof pocket becomes inaccessible");
        h.succeed();
    }

    /** Lookahead is a read-only next-task prediction, not an early
     * claim or a second movement command. The real Planner still
     * authorizes the handoff only after the first step completes.
     */
    @GameTest(maxTicks=130,skyAccess=true)
    public void lookaheadPreparesNextCellWithoutStealingCurrentClaim(
            GameTestHelper h){
        floor(h);
        var world=h.getLevel();
        var mob=worker(h,h.absolutePos(new BlockPos(3,2,3)));
        var table=planner(h,mob,3);
        BlockPos seed=h.absolutePos(new BlockPos(5,2,4));
        BlockPos island=h.absolutePos(new BlockPos(3,2,5));
        BlockPos next=h.absolutePos(new BlockPos(5,2,5));
        var steps=List.of(
                new BuilderConstructionPlan.Step(
                        seed.getX(),seed.getY(),seed.getZ(),
                        "minecraft:stone","minecraft:stone"),
                new BuilderConstructionPlan.Step(
                        island.getX(),island.getY(),island.getZ(),
                        "minecraft:stone","minecraft:stone"),
                new BuilderConstructionPlan.Step(
                        next.getX(),next.getY(),next.getZ(),
                        "minecraft:stone","minecraft:stone"));
        h.onEachTick(()->{
            if(h.getTick()!=16)return;
            world.setBlock(seed,Blocks.STONE.defaultBlockState(),3);
            if(table.claimBuilderZoneStep(mob.getUUID(),List.of(0,1,2),steps)!=0){
                h.fail("Could not claim current work");return;
            }
            var predicted=BuilderConstructionPlanner.chooseLookahead(
                    world,mob,table,steps,List.of(1,2));
            if(predicted==null||predicted.index()!=2
                    ||table.claimedStep(mob.getUUID())!=0){
                h.fail("Lookahead stole current claim or missed connected work: "
                        +predicted);return;
            }
            if(!table.completeBuilderStep(mob.getUUID(),0)
                    ||table.claimPreferredBuilderZoneStep(mob.getUUID(),
                            List.of(0,1,2),steps,predicted.index())!=2){
                h.fail("Cannot claim prefetched step after physical completion");
                return;
            }
            System.out.println("[BUILDER LOOKAHEAD] PASS predicted next "
                    +"connected cell without changing active claim");
            h.succeed();
        });
    }

    @GameTest(maxTicks=130,skyAccess=true)
    public void rejectsThroughWallWorkStanceRatherThanPlaceThroughWall(
            GameTestHelper h){
        floor(h);
        ServerLevel world=h.getLevel();
        var mob=worker(h,h.absolutePos(new BlockPos(6,2,6)));
        var table=planner(h,mob,2);
        // Seal the first target in a TWO-high 3x3 ring. It has no
        // reachable position with a clear sightline, regardless of
        // whether the GameTest world has ground beyond its arena.
        for(int x=2;x<=4;x++)for(int z=2;z<=4;z++){
            if(x==3&&z==3)continue;
            h.setBlock(x,2,z,Blocks.STONE);
            h.setBlock(x,3,z,Blocks.STONE);
        }
        h.setBlock(3,4,3,Blocks.STONE); // closed ceiling above the two-high ring
        BlockPos sealed=h.absolutePos(new BlockPos(3,2,3));
        BlockPos open=h.absolutePos(new BlockPos(5,2,6));
        var steps=List.of(
                new BuilderConstructionPlan.Step(
                        sealed.getX(),sealed.getY(),sealed.getZ(),
                        "minecraft:stone","minecraft:stone"),
                new BuilderConstructionPlan.Step(
                        open.getX(),open.getY(),open.getZ(),
                        "minecraft:stone","minecraft:stone"));
        var zone=List.of(0,1);
        h.onEachTick(()->{
        if(h.getTick()!=16)return;
        var chosen=BuilderConstructionPlanner.choose(world,mob,table,steps,zone);
        if(chosen==null||chosen.index()!=1
                ||chosen.stance()==null){
            h.fail("Planner chose through-wall task or no safe frontier "
                    +chosen);return;
        }
        if(table.claimPreferredBuilderZoneStep(mob.getUUID(),
                    zone,steps,chosen.index())!=1){
            h.fail("Chosen reachable task was not claimable");return;
        }
        world.setBlock(open,Blocks.STONE.defaultBlockState(),3);
        table.completeBuilderStep(mob.getUUID(),1);
        var blocked=BuilderConstructionPlanner.choose(world,mob,table,steps,zone);
        if(blocked!=null){
            h.fail("Planner must report no feasible task behind wall, not "
                    +"fabricate route "+blocked);return;
        }
        if(table.builderActiveLayer(steps)!=sealed.getY()){
            h.fail("Inaccessible lower Y wrongly unlocked higher Y");return;
        }
        String diagnosis=BuilderConstructionPlanner.blockedSummary(
                world,table,steps,zone);
        if(!diagnosis.contains("relativeXYZ=3, 0, 3")
                ||!diagnosis.contains("no confirmed reachable work stance")){
            h.fail("Missing schematic-local blocked target diagnostics: "
                    +diagnosis);return;
        }
        System.out.println("[FRONTIER] PASS blocked line of sight rejected; "
                +"safe same-Y block claimed; no fake route through wall");
        h.succeed();
        });
    }

    @GameTest(maxTicks=80,skyAccess=true)
    public void futurePlacementCannotSealOnlyExit(
            GameTestHelper h){
        floor(h);
        var world=h.getLevel();
        var mob=worker(h,h.absolutePos(new BlockPos(3,2,3)));
        BlockPos current=mob.blockPosition();
        BlockPos target=current.east(2);
        // This fixture must physically block ALL four exit directions.
        // Being less than 0.8m away is insufficient reason to reject an
        // exit AFTER placing the block; actual swept collision decides.
        h.setBlock(2,2,3,Blocks.STONE);
        h.setBlock(3,2,2,Blocks.STONE);
        h.setBlock(3,2,4,Blocks.STONE);
        // Block jumping ON TOP of the three walls. Without the upper
        // halves a real 1-block jump is an entirely legal alternate exit.
        h.setBlock(2,3,3,Blocks.STONE);
        h.setBlock(3,3,2,Blocks.STONE);
        h.setBlock(3,3,4,Blocks.STONE);
        h.setBlock(4,2,3,Blocks.STONE);
        h.setBlock(4,3,3,Blocks.STONE);
        if(BuilderConstructionPlanner.exitAfterPlacement(
                world,mob,current,target)){
            h.fail("Planner sealed the last physical escape corridor");return;
        }
        h.setBlock(3,2,2,Blocks.AIR);
        h.setBlock(3,3,2,Blocks.AIR);
        if(!BuilderConstructionPlanner.exitAfterPlacement(
                world,mob,current,target)){
            h.fail("Opening a real exit did not make pose usable");return;
        }
        System.out.println("[FRONTIER] PASS last available exit is protected "
                +"before target placement");
        h.succeed();
    }

    @GameTest(maxTicks=120,skyAccess=true)
    public void blockedNearStripCannotStarveDistantSameLayerWork(
            GameTestHelper h){
        floor(h);
        var world=h.getLevel();
        var mob=worker(h,h.absolutePos(new BlockPos(3,2,3)));
        BlockPos realStone=h.absolutePos(new BlockPos(7,2,7));
        var tasks=new java.util.ArrayList<BuilderConstructionPlan.Step>();
        // 35 genuinely separate interior ladder cells, none adjacent
        // to the arena's edge walls or the OnSite station/chest. This
        // prevents incidental test-world support from making a ladder
        // legal when the planner should skip it.
        for(int x=1;x<=6;x++)for(int z=1;z<=6;z++){
            if(x==1&&z==1)continue; // nearest station/chest
            BlockPos p=h.absolutePos(new BlockPos(x,2,z));
            // Every ladder lacks the needed WALL on its back: these
            // nearer cells must be held, but they cannot prevent the
            // one distant supported stone from eventually being found.
            tasks.add(new BuilderConstructionPlan.Step(
                    p.getX(),p.getY(),p.getZ(),
                    "minecraft:ladder[facing=north]","minecraft:ladder"));
        }
        tasks.add(new BuilderConstructionPlan.Step(
                realStone.getX(),realStone.getY(),realStone.getZ(),
                "minecraft:stone","minecraft:stone"));
        var table=planner(h,mob,tasks.size());
        var zone=new java.util.ArrayList<Integer>();
        for(int i=0;i<tasks.size();i++)zone.add(i);
        h.onEachTick(()->{
        if(h.getTick()!=16)return;
        BuilderConstructionPlanner.Choice found=null;
        int trials=0;
        for(;trials<4;trials++){
            var choice=BuilderConstructionPlanner.choose(world,mob,table,
                    tasks,zone);
            if(choice!=null){found=choice;break;}
        }
        if(found==null||found.index()!=tasks.size()-1){
            h.fail("Repeated nearest blocked candidates starved supported "
                    +"frontier after "+trials+" passes: "+found);return;
        }
        if(table.claimPreferredBuilderZoneStep(
                mob.getUUID(),zone,tasks,found.index())!=tasks.size()-1){
            h.fail("Planned distant frontier was not claimable");return;
        }
        System.out.println("[FRONTIER] PASS rotated physically impossible "
                +"nearest 32 and found reachable distant same-Y block "
                +"after "+(trials+1)+" scans");
        h.succeed();
        });
    }

    @GameTest(maxTicks=90,skyAccess=true)
    public void ignoredAzaleaNeverRequiresSupportOrWorkPosition(GameTestHelper h){
        floor(h);
        ServerLevel world=h.getLevel();
        var mob=worker(h,h.absolutePos(new BlockPos(5,2,5)));
        var table=planner(h,mob,37);
        var blocked=h.absolutePos(new BlockPos(3,2,3));
        var azalea=h.absolutePos(new BlockPos(4,2,4));
        var grass=h.absolutePos(new BlockPos(4,2,5));
        var steps=new java.util.ArrayList<BuilderConstructionPlan.Step>();
        for(int i=0;i<35;i++)
            steps.add(new BuilderConstructionPlan.Step(
                    blocked.getX(),blocked.getY(),blocked.getZ(),
                    "minecraft:ladder[facing=north]","minecraft:ladder"));
        steps.add(new BuilderConstructionPlan.Step(
                azalea.getX(),azalea.getY(),azalea.getZ(),
                "minecraft:azalea",null,true));
        steps.add(new BuilderConstructionPlan.Step(
                grass.getX(),grass.getY(),grass.getZ(),
                "minecraft:short_grass",null,true));
        var zone=new java.util.ArrayList<Integer>();
        for(int i=0;i<steps.size();i++)zone.add(i);
        // Remove a plant's footing explicitly: no hidden physical support.
        world.setBlock(azalea.below(),Blocks.AIR.defaultBlockState(),3);
        world.setBlock(grass.below(),Blocks.AIR.defaultBlockState(),3);
        h.onEachTick(()->{
        if(h.getTick()!=16)return;
        for(int index:new int[]{35,36}){
            var choice=BuilderConstructionPlanner.choose(world,mob,table,steps,zone);
            if(choice==null||choice.index()!=index||!choice.alreadyBuilt()){
                h.fail("Ignored vegetation should be unconditional no-op: "+choice);
                return;
            }
            if(table.claimPreferredBuilderZoneStep(mob.getUUID(),
                    zone,steps,index)!=index
                    ||!table.completeBuilderStep(mob.getUUID(),index)){
                h.fail("Unable to finish ignored vegetation step "+index);
                return;
            }
        }
        if(BuilderConstructionPlanner.blockedSummary(world,table,steps,zone)
                .contains("azalea reason=missing physical support")){
            h.fail("Ignored azalea still diagnosed as missing support");
            return;
        }
        if(!world.getBlockState(azalea).isAir()
                ||!world.getBlockState(grass).isAir()){
            h.fail("Ignored vegetation must not create blocks");
            return;
        }
        System.out.println("[FRONTIER] PASS 35 blocked cells cannot starve "
                +"unsupported ignored azalea/grass; no item used");
        h.succeed();
        });
    }

    @GameTest(maxTicks=90,skyAccess=true)
    public void exitCanUseCollisionSafeAdjacentTileWithoutPlacementMargin(
            GameTestHelper h){
        floor(h);
        var world=h.getLevel();
        var mob=worker(h,h.absolutePos(new BlockPos(3,2,3)));
        var stance=h.absolutePos(new BlockPos(3,2,3));
        var target=h.absolutePos(new BlockPos(3,2,5));
        for(int x=2;x<=4;x++)for(int z=2;z<=4;z++){
            if(x==3&&(z==3||z==4))continue;
            h.setBlock(x,2,z,Blocks.STONE);
            h.setBlock(x,3,z,Blocks.STONE);
        }
        h.onEachTick(()->{
        if(h.getTick()!=16)return;
        if(!BuilderConstructionPlanner.exitAfterPlacement(
                world,mob,stance,target)){
            h.fail("Safe adjacent exit incorrectly required 0.8m "
                    +"placement margin AFTER block exists");return;
        }
        h.setBlock(3,2,4,Blocks.STONE);
        h.setBlock(3,3,4,Blocks.STONE);
        if(BuilderConstructionPlanner.exitAfterPlacement(
                world,mob,stance,target)){
            h.fail("Physically walled-off exit was accepted");return;
        }
        System.out.println("[FRONTIER] PASS real swept adjacent exit "
                +"without misapplying placement arm clearance");
        h.succeed();
        });
    }
    @GameTest(maxTicks=80,skyAccess=true)
    public void roofWorkerKeepsGroundedLaunchTwoBelowFutureLayer(
            GameTestHelper h){
        floor(h);
        var world=h.getLevel();
        var mob=worker(h,h.absolutePos(new BlockPos(2,2,3)));
        var beneath=worker(h,h.absolutePos(new BlockPos(5,2,3)));
        var table=planner(h,mob,2);
        BlockPos current=h.absolutePos(new BlockPos(5,4,3));
        BlockPos future=h.absolutePos(new BlockPos(5,5,3));
        var steps=List.of(
                new BuilderConstructionPlan.Step(current.getX(),
                        current.getY(),current.getZ(),"minecraft:stone",
                        "minecraft:stone"),
                new BuilderConstructionPlan.Step(future.getX(),
                        future.getY(),future.getZ(),"minecraft:stone",
                        "minecraft:stone"));
        h.onEachTick(()->{
            if(h.getTick()!=16)return;
            if(!mob.onGround()||!BuilderBuildService.canWaitNearFrontier(
                    world,mob,table,steps,List.of(0,1),current.getY())){
                h.fail("Y-2 roof staging cannot hold while higher work waits");
                return;
            }
            if(!beneath.onGround()||!BuilderBuildService.canWaitNearFrontier(
                    world,beneath,table,steps,List.of(0,1),current.getY())){
                h.fail("Below-roof waiting falsely used same-Y arm clearance");
                return;
            }
            if(table.claimPreferredBuilderZoneStep(
                    mob.getUUID(),List.of(0,1),steps,0)!=0
                    ||!table.completeBuilderStep(mob.getUUID(),0)){
                h.fail("Could not finish the lower roof zone task");return;
            }
            if(!BuilderBuildService.canWaitNearFrontier(
                    world,mob,table,steps,List.of(0,1),current.getY())){
                h.fail("Lost safe roof staging when only upper work remained");
                return;
            }
            System.out.println("[FRONTIER] PASS kept Y-2 grounded roof "
                    +"staging until upper layer unlocks");
            h.succeed();
        });
    }
    @GameTest(maxTicks=80,skyAccess=true)
    public void elevatedRetryWaitsClearOfEveryCrewsPendingTargets(GameTestHelper h){
        floor(h);
        for(int x=1;x<=6;x++)for(int z=1;z<=6;z++)
            h.setBlock(x,3,z,Blocks.STONE);
        var world=h.getLevel();
        var mob=worker(h,h.absolutePos(new BlockPos(2,4,3)));
        var table=planner(h,mob,2);
        BlockPos target=h.absolutePos(new BlockPos(5,4,3));
        BlockPos other=h.absolutePos(new BlockPos(5,4,5));
        var own=new BuilderConstructionPlan.Step(target.getX(),target.getY(),
                target.getZ(),"minecraft:stone","minecraft:stone");
        var peer=new BuilderConstructionPlan.Step(other.getX(),other.getY(),
                other.getZ(),"minecraft:stone","minecraft:stone");
        var steps=List.of(own,peer);
        h.onEachTick(()->{
            if(h.getTick()!=16)return;
            if(!BuilderBuildService.canWaitNearFrontier(world,mob,table,
                    steps,List.of(0),target.getY())){
                h.fail("Safe grounded worker should keep its elevated access");return;
            }
            BlockPos occupied=mob.blockPosition();
            var blocked=List.of(own,new BuilderConstructionPlan.Step(
                    occupied.getX(),occupied.getY(),occupied.getZ(),
                    "minecraft:stone","minecraft:stone"));
            if(BuilderBuildService.canWaitNearFrontier(world,mob,table,
                    blocked,List.of(0),target.getY())){
                h.fail("Worker must not wait in another zone's future block");return;
            }
            if(table.claimPreferredBuilderZoneStep(mob.getUUID(),List.of(0),steps,0)!=0
                    ||!table.completeBuilderStep(mob.getUUID(),0)){
                h.fail("Could not complete worker's own test assignment");return;
            }
            if(BuilderBuildService.canWaitNearFrontier(world,mob,table,
                    steps,List.of(0),target.getY())){
                h.fail("Finished worker must return rather than camp on structure");return;
            }
            h.succeed();
        });
    }
}
