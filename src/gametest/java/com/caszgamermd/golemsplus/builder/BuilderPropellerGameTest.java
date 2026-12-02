package com.caszgamermd.golemsplus.builder;

import com.caszgamermd.golemsplus.world.WorksiteContent;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Real entity physics exercises flight beyond the old 20-block grapple range. */
public final class BuilderPropellerGameTest {
    @GameTest(structure="golems_plus_gametest:dome_arena",maxTicks=400,skyAccess=true)
    public void constructionHatFliesAroundWallAndHovers(GameTestHelper h){
        var world=h.getLevel();
        BlockPos start=h.absolutePos(new BlockPos(5,7,5));
        BlockPos end=h.absolutePos(new BlockPos(20,9,5));
        world.getChunkSource().addTicketWithRadius(TicketType.FORCED,new ChunkPos(start.getX()>>4,start.getZ()>>4),3);
        for(int x=4;x<=21;x++)for(int y=6;y<=16;y++)for(int z=3;z<=7;z++)h.setBlock(x,y,z,Blocks.AIR);
        for(int y=6;y<=11;y++)for(int z=3;z<=7;z++)h.setBlock(12,y,z,Blocks.STONE);
        var worker=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,world);
        worker.setPos(start.getX()+.5,start.getY(),start.getZ()+.5);
        world.addFreshEntity(worker);
        Vec3[] last={worker.position()};
        h.onEachTick(()->{
            if(worker.position().distanceTo(last[0])>.85){h.fail("Flight teleported");return;}
            last[0]=worker.position();
            if(h.getTick()==5&&!BuilderFlight.request(world,worker,end)){h.fail("No 3D wall detour");return;}
            if(h.getTick()>5&&!BuilderFlight.moving(worker)&&worker.position().distanceToSqr(Vec3.atBottomCenterOf(end))<.04){
                if(!worker.isNoGravity()||!worker.propellerSpinning()){h.fail("Hat did not hover");return;}
                h.succeed();
            }
        });
    }

    @GameTest(structure="golems_plus_gametest:dome_arena",maxTicks=1400,skyAccess=true)
    public void propellerClimbsHundredBlocksAndReturnsWithoutAnAnchor(GameTestHelper h) {
        var world=h.getLevel();
        BlockPos start=h.absolutePos(new BlockPos(12,3,12));
        BlockPos top=start.above(100);
        world.getChunkSource().addTicketWithRadius(TicketType.FORCED,new ChunkPos(start.getX()>>4,start.getZ()>>4),3);
        h.setBlock(12,2,12,Blocks.STONE);
        var worker=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,world);
        worker.setCreativeFlightEnabled(false);
        worker.setPos(start.getX()+.5,start.getY(),start.getZ()+.5);
        world.addFreshEntity(worker);
        boolean[] descending={false};
        Vec3[] previous={worker.position()};
        h.onEachTick(()->{
            if(!worker.isAlive()||worker.position().distanceTo(previous[0])>.45){
                h.fail("Propeller flight lost the builder or moved discontinuously");return;
            }
            previous[0]=worker.position();
            if(h.getTick()==5&&!BuilderFlight.request(world,worker,top)){
                h.fail("Could not plan anchor-free 100-block ascent");return;
            }
            if(h.getTick()<6)return;
            if(!descending[0]&&!BuilderFlight.moving(worker)
                    &&worker.position().distanceToSqr(Vec3.atBottomCenterOf(top))<.025){
                if(!worker.propellerSpinning()||!worker.isNoGravity()){
                    h.fail("Arrived without powered hover");return;
                }
                descending[0]=true;
                if(!BuilderFlight.request(world,worker,start))h.fail("Could not plan descent");
            }
            if(descending[0]&&!BuilderFlight.moving(worker)&&worker.onGround()
                    &&worker.position().distanceToSqr(Vec3.atBottomCenterOf(start))<.025){
                System.out.println("[PROPELLER PASS] 100-block ascent and descent tick="+h.getTick());
                h.succeed();
            }
        });
    }

    @GameTest(structure="golems_plus_gametest:dome_arena",maxTicks=300,skyAccess=true)
    public void propellerRejectsLongHorizontalFlightAndChainedHops(GameTestHelper h) {
        var world=h.getLevel();
        BlockPos start=h.absolutePos(new BlockPos(10,4,10));
        BlockPos near=start.east(2).above(4);
        BlockPos far=start.east(8).above(4);
        world.getChunkSource().addTicketWithRadius(TicketType.FORCED,new ChunkPos(start.getX()>>4,start.getZ()>>4),3);
        var worker=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,world);
        worker.setCreativeFlightEnabled(false);
        h.setBlock(10,3,10,Blocks.STONE);
        worker.setPos(start.getX()+.5,start.getY(),start.getZ()+.5);
        world.addFreshEntity(worker);
        h.onEachTick(()->{
            if(h.getTick()==5){
                if(BuilderFlight.request(world,worker,far)){
                    h.fail("Long horizontal flight was accepted");return;
                }
                if(!BuilderFlight.request(world,worker,near)){
                    h.fail("Short sideways adjustment with vertical lift rejected");return;
                }
            }
            if(h.getTick()>5&&!BuilderFlight.moving(worker)
                    &&worker.position().distanceToSqr(Vec3.atBottomCenterOf(near))<.025){
                if(BuilderFlight.request(world,worker,near.east(1))){
                    h.fail("Chained hops escaped the original takeoff envelope");return;
                }
                h.succeed();
            }
        });
    }
    @GameTest(structure="golems_plus_gametest:dome_arena",maxTicks=1100,skyAccess=true)
    public void propellerChainsVerticalLegsFromFractionalHover(GameTestHelper h) {
        var world=h.getLevel();
        BlockPos start=h.absolutePos(new BlockPos(10,4,10));
        world.getChunkSource().addTicketWithRadius(TicketType.FORCED,
                new ChunkPos(start.getX()>>4,start.getZ()>>4),3);
        h.setBlock(10,3,10,Blocks.STONE);
        for(int x=9;x<=11;x++)for(int z=9;z<=11;z++)
            for(int y=4;y<=20;y++)h.setBlock(x,y,z,Blocks.AIR);
        h.setBlock(10,18,10,Blocks.STONE);
        var worker=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,world);
        worker.setCreativeFlightEnabled(false);
        worker.setPos(start.getX()+.475,start.getY(),start.getZ()+.6);
        world.addFreshEntity(worker);
        int[] stage={0};
        Vec3[] anchor={null};
        double[] heights=new double[20];
        for(int i=0;i<heights.length;i++)heights[i]=start.getY()+(i%2==0?8:3);
        h.onEachTick(()->{
            if(h.getTick()<5)return;
            if(stage[0]==0){
                anchor[0]=worker.position();
                if(!BuilderFlight.requestVertical(world,worker,heights[0])){
                    BuilderTrace.dumpWorker(worker,"initial vertical lift rejected");
                    h.fail("Initial vertical lift rejected feet="+worker.position()+" onGround="+worker.onGround()
                            +" flight="+BuilderFlight.traceStatus(worker));return;
                }
                stage[0]=1;return;
            }
            if(Math.abs(worker.getX()-anchor[0].x)>.015
                    ||Math.abs(worker.getZ()-anchor[0].z)>.015){
                h.fail("Vertical flight recentered the airborne builder");return;
            }
            if(!worker.propellerSpinning()||!worker.isNoGravity()
                    ||!BuilderFlight.active(worker)){
                h.fail("Lost powered hover between legs");return;
            }
            if(BuilderFlight.moving(worker)
                    ||Math.abs(worker.getY()-heights[stage[0]-1])>.04)return;
            if(stage[0]==1){
                if(BuilderFlight.requestVertical(world,worker,start.getY()+16)){
                    h.fail("Accepted vertical travel through a ceiling");return;
                }
                if(BuilderFlight.request(world,worker,start.east(4).above(8))){
                    h.fail("Hover reset the horizontal flight envelope");return;
                }
            }
            if(stage[0]==heights.length){
                System.out.println("[PROPELLER HOVER PASS] 20 consecutive exact vertical legs");
                h.succeed();return;
            }
            if(!BuilderFlight.requestVertical(world,worker,heights[stage[0]])){
                h.fail("Could not continue vertically from unsupported hover");return;
            }
            stage[0]++;
        });
    }

    /** Full Planner -> claim -> material -> walk -> lift -> place pipeline.
     * No hook, scaffolding, or existing platform is supplied. */
    @GameTest(structure="golems_plus_gametest:dome_arena",maxTicks=1600,skyAccess=true)
    public void plannerClaimsDistantFloatingBlockViaWalkThenPropeller(GameTestHelper h) {
        var world=h.getLevel();
        for(int x=3;x<=24;x++)for(int z=3;z<=20;z++)h.setBlock(x,1,z,Blocks.STONE);
        h.setBlock(4,2,4,WorksiteContent.BUILDER_TABLE);
        h.setBlock(5,2,4,Blocks.CHEST);
        BlockPos station=h.absolutePos(new BlockPos(4,2,4));
        BlockPos chest=h.absolutePos(new BlockPos(5,2,4));
        BlockPos start=h.absolutePos(new BlockPos(7,2,4));
        BlockPos target=h.absolutePos(new BlockPos(19,14,12));
        world.getChunkSource().addTicketWithRadius(TicketType.FORCED,new ChunkPos(start.getX()>>4,start.getZ()>>4),3);
        if(!(world.getBlockEntity(station) instanceof com.caszgamermd.golemsplus.world.WorkerStationBlockEntity table)
                ||!(world.getBlockEntity(chest) instanceof net.minecraft.world.Container stock)){
            h.fail("Missing Planner or storage");return;
        }
        stock.setItem(0,new net.minecraft.world.item.ItemStack(Blocks.STONE,8));
        var owner=h.makeMockServerPlayerInLevel();
        var id=owner.getUUID();
        try{
            var snapshot=BuilderPlacementSnapshot.encode("Propeller access",java.util.List.of(
                    new LitematicFileReader.Block(target.getX(),target.getY(),target.getZ(),"minecraft:stone")),
                    java.util.List.of());
            var plan=BuilderConstructionPlan.create(BuilderPlacementSnapshot.decode(snapshot),
                    BuilderPlacementSnapshot.worldSpaceSite());
            var folder=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir()
                    .resolve("golems_plus").resolve("schematics");
            java.nio.file.Files.createDirectories(folder);
            String filename="placed-gametest-propeller-access.gpb";
            java.nio.file.Files.write(folder.resolve(filename),snapshot);
            if(!table.claimIfUnowned(id)||!table.setCrewTarget(id,1)
                    ||!table.setPlacedBuilderPlan(id,filename,"Propeller access",station,0,0,
                        plan.steps().size(),plan.unsupported().size())
                    ||!table.setBuilderMaterialStorage(id,chest)){
                h.fail("Planner refused propeller test job");return;
            }
            table.setBuilderMaterialsForFile(filename,plan.required());
            var worker=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,world);
        worker.setCreativeFlightEnabled(false);
            worker.setPos(start.getX()+.5,start.getY(),start.getZ()+.5);
            worker.assign(station,id);
            world.addFreshEntity(worker);
            if(!table.registerBuilderWorker(worker.getUUID())||!table.startPlacedBuilder(id)){
                h.fail("Could not start propeller construction");return;
            }
            boolean[] walked={false},flew={false};
            h.onEachTick(()->{
                if(!worker.isAlive()){h.fail("Builder lost");return;}
                if(!worker.propellerSpinning()&&worker.position().distanceToSqr(Vec3.atBottomCenterOf(start))>9)
                    walked[0]=true;
                if(worker.propellerSpinning()&&worker.getY()>start.getY()+5)flew[0]=true;
                if(world.getBlockState(target).is(Blocks.STONE)){
                    if(!walked[0]||!flew[0]){
                        h.fail("Construction did not demonstrate walk plus powered lift");return;
                    }
                    System.out.println("[PROPELLER BUILD PASS] distant floating block tick="+h.getTick());
                    h.succeed();
                }
                if(h.getTick()==1400)h.fail("Propeller construction stalled feet="+worker.position()
                        +" claim="+table.claimedStep(worker.getUUID())+" problem="+table.problem());
            });
        }catch(Exception ex){h.fail("Propeller test setup failed "+ex);}
    }

    @GameTest(structure="golems_plus_gametest:dome_arena",maxTicks=250,skyAccess=true)
    public void propellerCanLiftOverLocalLedgeWithoutLongHorizontalFlight(GameTestHelper h){
        var world=h.getLevel();
        BlockPos start=h.absolutePos(new BlockPos(10,4,10));
        BlockPos goal=start.east(2);
        h.setBlock(10,3,10,Blocks.STONE);
        h.setBlock(12,3,10,Blocks.STONE);
        h.setBlock(11,4,10,Blocks.STONE);
        world.getChunkSource().addTicketWithRadius(TicketType.FORCED,new ChunkPos(start.getX()>>4,start.getZ()>>4),3);
        var worker=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,world);
        worker.setCreativeFlightEnabled(false);
        worker.setPos(start.getX()+.5,start.getY(),start.getZ()+.5);
        world.addFreshEntity(worker);
        boolean[] climbed={false};
        h.onEachTick(()->{
            if(h.getTick()==5&&!BuilderFlight.request(world,worker,goal)){
                h.fail("No local ledge detour");return;
            }
            if(worker.getY()>start.getY()+.8)climbed[0]=true;
            if(h.getTick()>5&&!BuilderFlight.active(worker)&&worker.onGround()
                    &&worker.position().distanceToSqr(Vec3.atBottomCenterOf(goal))<.04){
                if(!climbed[0]){h.fail("Did not lift above ledge");return;}
                h.succeed();
            }
        });
    }

    @GameTest(structure="golems_plus_gametest:dome_arena",maxTicks=400,skyAccess=true)
    public void propellerWalksToRoofEdgeBeforeDescending(GameTestHelper h){
        var world=h.getLevel();
        for(int x=3;x<=20;x++)for(int z=3;z<=20;z++){
            h.setBlock(x,1,z,Blocks.STONE);
            for(int y=2;y<=10;y++)h.setBlock(x,y,z,Blocks.AIR);
        }
        for(int x=7;x<=13;x++)for(int z=7;z<=13;z++)h.setBlock(x,6,z,Blocks.STONE);
        BlockPos start=h.absolutePos(new BlockPos(10,7,10));
        BlockPos depot=h.absolutePos(new BlockPos(5,2,5));
        world.getChunkSource().addTicketWithRadius(TicketType.FORCED,new ChunkPos(start.getX()>>4,start.getZ()>>4),3);
        var worker=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,world);
        worker.setCreativeFlightEnabled(false);
        worker.setPos(start.getX()+.5,start.getY(),start.getZ()+.5);
        world.addFreshEntity(worker);
        boolean[] walked={false},flew={false};
        h.onEachTick(()->{
            if(h.getTick()<5)return;
            if(!BuilderFlight.active(worker)&&worker.onGround()
                    &&worker.getY()>start.getY()-.1
                    &&worker.position().distanceToSqr(Vec3.atBottomCenterOf(start))>4)walked[0]=true;
            if(BuilderFlight.active(worker))flew[0]=true;
            if(worker.getY()<start.getY()-3&&worker.onGround()&&!BuilderFlight.active(worker)){
                if(!walked[0]||!flew[0]){h.fail("Did not walk to launch and descend");return;}
                h.succeed();return;
            }
            if(h.getTick()%5==0&&!BuilderFlight.active(worker))
                BuilderFlight.approachDescentLaunch(world,worker,depot);
        });
    }
    @GameTest(structure="golems_plus_gametest:dome_arena",maxTicks=800,skyAccess=true)
    public void propellerReturnsToDepotFromWideRoofWithoutGrapple(GameTestHelper h){
        var world=h.getLevel();
        for(int x=2;x<=36;x++)for(int z=2;z<=36;z++){
            h.setBlock(x,1,z,Blocks.STONE);
            for(int y=2;y<=12;y++)h.setBlock(x,y,z,Blocks.AIR);
        }
        for(int x=5;x<=31;x++)for(int z=5;z<=31;z++)h.setBlock(x,7,z,Blocks.STONE);
        h.setBlock(3,2,18,Blocks.CHEST);
        BlockPos start=h.absolutePos(new BlockPos(18,8,18));
        BlockPos depot=h.absolutePos(new BlockPos(3,2,18));
        world.getChunkSource().addTicketWithRadius(TicketType.FORCED,new ChunkPos(start.getX()>>4,start.getZ()>>4),3);
        var worker=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,world);
        worker.setCreativeFlightEnabled(false);
        worker.setPos(start.getX()+.5,start.getY(),start.getZ()+.5);
        world.addFreshEntity(worker);
        boolean[] flew={false};
        h.onEachTick(()->{
            if(h.getTick()<5)return;
            if(h.getTick()==790){h.fail("Wide roof return stalled feet="+worker.position()+" grounded="+worker.onGround()+" flight="+BuilderFlight.active(worker)+" flew="+flew[0]);return;}
            if(BuilderGrappleAccess.active(worker)){
                h.fail("Propeller return started a competing grapple");return;
            }
            if(BuilderFlight.active(worker))flew[0]=true;
            if(h.getTick()%5==0&&!BuilderReturnService.approach(world,worker,depot,.8)){
                if(!flew[0]||!worker.onGround()||worker.getY()>depot.getY()+.1){
                    h.fail("Depot return did not descend and physically arrive");return;
                }
                System.out.println("[PROPELLER DEPOT PASS] wide roof to real storage tick="+h.getTick());
                h.succeed();
            }
        });
    }    @GameTest(structure="golems_plus_gametest:dome_arena",maxTicks=300,skyAccess=true)
    public void propellerEscapesOpenRailPocketToRealUpperFloor(GameTestHelper h){
        var world=h.getLevel();
        for(int x=8;x<=14;x++)for(int z=8;z<=14;z++){
            h.setBlock(x,2,z,Blocks.STONE);
            // Empty structure templates do not explicitly clear air.
            // Guarantee the open shaft and landing headroom exist.
            for(int y=3;y<=9;y++)h.setBlock(x,y,z,Blocks.AIR);
            if(x!=11||z!=11){
                h.setBlock(x,3,z,Blocks.STONE);
                h.setBlock(x,4,z,Blocks.STONE);
                h.setBlock(x,5,z,Blocks.STONE);
            }
        }
        BlockPos start=h.absolutePos(new BlockPos(11,3,11));
        world.getChunkSource().addTicketWithRadius(TicketType.FORCED,new ChunkPos(start.getX()>>4,start.getZ()>>4),3);
        var worker=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,world);
        worker.setCreativeFlightEnabled(false);
        worker.setPos(start.getX()+.5,start.getY(),start.getZ()+.5);
        world.addFreshEntity(worker);
        boolean[] launched={false};
        h.onEachTick(()->{
            if(!launched[0]&&h.getTick()>=5&&worker.onGround())
                launched[0]=BuilderFlight.escapePocket(world,worker,start.east(6));
            if(!launched[0]&&h.getTick()==45){
                BlockPos landing=start.east().above(3);
                h.fail("No collision-safe lift from the open pocket feet="+worker.position()
                        +" grounded="+worker.onGround()+" landing="+landing
                        +" stand="+com.caszgamermd.golemsplus.worker.WorkerNavigation.canStandOn(world,worker,landing)
                        +" shaftClear="+BuilderFlight.clear(world,worker,Vec3.atBottomCenterOf(start.above(3)))
                        +" landingClear="+BuilderFlight.clear(world,worker,Vec3.atBottomCenterOf(landing)));return;
            }
            if(launched[0]&&!BuilderFlight.active(worker)&&worker.onGround()
                    &&worker.getY()>=start.getY()+2.9){
                if(BuilderGrappleAccess.active(worker)){
                    h.fail("Pocket escape used a grapple");return;
                }
                System.out.println("[PROPELLER POCKET PASS] real upper floor tick="+h.getTick());
                h.succeed();
            }
        });
    }
}
