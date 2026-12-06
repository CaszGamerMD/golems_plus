package com.caszgamermd.golemsplus.builder;

import com.caszgamermd.golemsplus.world.WorksiteContent;
import com.caszgamermd.golemsplus.world.WorkerStationBlockEntity;
import com.caszgamermd.golemsplus.worker.WorkerPhase;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import java.io.ByteArrayInputStream;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.server.level.TicketType;

/** Full original HAND, from source layer 57 through the top. No embedded private source. */
public final class BuilderHandFullGameTest {
    private static final int W=113,D=142,HEIGHT=216,WORKERS=8;
    private static final long LIMIT_MS=4L*60*60*1000;
    private record Expected(BlockPos pos,BlockState state){}
    private static final int PISTON_NEAR_RADIUS=3,PISTON_LINE_RANGE=13;
    private record PistonEvidence(int live,int planned,boolean verifiedShift,
            List<String> nearby,List<String> possibleDestinations){
        String classification(){
            return verifiedShift?"VERIFIED_LINEAR_SHIFT":live>0?"LIVE_PISTON_NEARBY":planned>0?"PLANNED_PISTON_ONLY":"NO_PISTON_NEARBY";
        }
    }
    private static boolean pistonBase(BlockState state){
        return state!=null&&(state.is(Blocks.PISTON)||state.is(Blocks.STICKY_PISTON));
    }
    private static boolean pistonPart(BlockState state){
        return pistonBase(state)||state!=null&&(state.is(Blocks.PISTON_HEAD)||state.is(Blocks.MOVING_PISTON));
    }
    private static boolean pointsAt(BlockState state,BlockPos base,BlockPos target){
        if(!pistonPart(state))return false;
        var direction=state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING);
        for(int d=1;d<=PISTON_LINE_RANGE;d++)if(base.relative(direction,d).equals(target))return true;
        return false;
    }
    // Diagnostics only: proximity cannot prove that a piston moved a block.
    // Look in a small neighborhood for slime/honey-linked lateral motion,
    // and along each piston axis for the full 12-block push plus head.
    private static PistonEvidence pistonEvidence(net.minecraft.server.level.ServerLevel level,
            BlockPos target,BlockState desired,java.util.Map<BlockPos,BlockState> planned){
        var probes=new java.util.LinkedHashSet<BlockPos>();
        for(int dx=-PISTON_NEAR_RADIUS;dx<=PISTON_NEAR_RADIUS;dx++)
            for(int dy=-PISTON_NEAR_RADIUS;dy<=PISTON_NEAR_RADIUS;dy++)
                for(int dz=-PISTON_NEAR_RADIUS;dz<=PISTON_NEAR_RADIUS;dz++)
                    if(Math.abs(dx)+Math.abs(dy)+Math.abs(dz)<=PISTON_NEAR_RADIUS)
                        probes.add(target.offset(dx,dy,dz));
        for(var direction:net.minecraft.core.Direction.values())
            for(int d=PISTON_NEAR_RADIUS+1;d<=PISTON_LINE_RANGE;d++)probes.add(target.relative(direction,d));
        int liveCount=0,plannedCount=0;
        var nearby=new ArrayList<String>();
        for(BlockPos pos:probes){
            if(!level.hasChunkAt(pos))continue;
            BlockState actual=level.getBlockState(pos),want=planned.get(pos);
            int distance=Math.abs(pos.getX()-target.getX())+Math.abs(pos.getY()-target.getY())+Math.abs(pos.getZ()-target.getZ());
            boolean live=pistonPart(actual)&&(distance<=PISTON_NEAR_RADIUS||pointsAt(actual,pos,target));
            boolean source=pistonPart(want)&&(distance<=PISTON_NEAR_RADIUS||pointsAt(want,pos,target));
            if(!live&&!source)continue;
            if(live)liveCount++;
            if(source)plannedCount++;
            if(nearby.size()<16)nearby.add(pos.toShortString()+" distance="+distance
                    +" live="+actual+" planned="+want+" facingTarget="+pointsAt(actual,pos,target));
        }
        var possible=new ArrayList<String>();
        if(liveCount>0)for(var direction:net.minecraft.core.Direction.values()){
            BlockPos next=target.relative(direction);
            if(!level.hasChunkAt(next)||!BuilderPlacementState.matches(level.getBlockState(next),desired))continue;
            BlockState source=planned.get(next);
            // Do not count a normally correct neighboring copy as evidence.
            if(source==null||!BuilderPlacementState.matches(source,desired))
                possible.add(direction+" "+next.toShortString()+" live="+level.getBlockState(next)+" planned="+source);
        }
        return new PistonEvidence(liveCount,plannedCount,
                liveCount>0&&BuilderPistonWork.displacementMatches(level,target,desired,planned),nearby,possible);
    }
    private static boolean liveAdhesiveMatch(net.minecraft.server.level.ServerLevel level,Expected e,BlockState actual,
            java.util.Map<BlockPos,BlockState> planned){
        return actual.isAir()&&(e.state().is(Blocks.SLIME_BLOCK)||e.state().is(Blocks.HONEY_BLOCK)
                ||e.state().getBlock() instanceof net.minecraft.world.level.block.SlabBlock)
                &&BuilderPistonWork.adhesiveDisplacementMatches(level,e.pos(),e.state(),planned);
    }
    @GameTest(structure="golems_plus_gametest:matrix_arena",maxTicks=160,skyAccess=true)
    public void flyingHatWorksInWaterButAvoidsLava(GameTestHelper h){
        var level=h.getLevel();
        BlockPos start=h.absolutePos(new BlockPos(5,4,5));
        level.getChunkSource().addTicketWithRadius(TicketType.FORCED,new ChunkPos(start.getX()>>4,start.getZ()>>4),3);
        for(int x=-2;x<=7;x++)for(int y=-1;y<=3;y++)for(int z=-2;z<=2;z++)
            level.setBlock(start.offset(x,y,z),Blocks.AIR.defaultBlockState(),2);
        for(int x=0;x<=4;x++)for(int y=0;y<=2;y++)for(int z=-1;z<=1;z++)
            level.setBlock(start.offset(x,y,z),Blocks.WATER.defaultBlockState(),2);
        var worker=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,level);
        worker.setPos(start.getX()+.5,start.getY(),start.getZ()+.5);
        level.addFreshEntity(worker);
        BlockPos target=start.east(3);
        var at=net.minecraft.world.phys.Vec3.atBottomCenterOf(target);
        var lava=start.east(6);
        level.setBlock(lava,Blocks.LAVA.defaultBlockState(),2);
        if(!BuilderFlight.clear(level,worker,at)
                ||BuilderFlight.clear(level,worker,net.minecraft.world.phys.Vec3.atBottomCenterOf(lava))
                ||BuilderPlacementSpace.stepNeedsVacating(level,target,Blocks.WATER.defaultBlockState(),false,worker)
                ||!BuilderPlacementSpace.stepNeedsVacating(level,target,Blocks.LAVA.defaultBlockState(),false,worker)){
            h.fail("Water must allow working while lava blocks body occupancy");return;
        }
        if(!BuilderFlight.request(level,worker,target)){
            h.fail("Could not start real underwater flight");return;
        }
        h.onEachTick(()->{
            if(worker.isInLava()){h.fail("Hat entered lava");return;}
            if(worker.position().distanceToSqr(at)<.04&&!BuilderFlight.moving(worker)){
                if(!level.getFluidState(worker.blockPosition()).is(net.minecraft.tags.FluidTags.WATER)){
                    h.fail("Underwater test destination drained");return;
                }
                System.out.println("[HAND UNDERWATER FLIGHT PASS] real submerged movement, lava denied");
                h.succeed();return;
            }
            if(h.getTick()>=130)h.fail("Underwater flight stalled at "+worker.position()
                    +" entityTicks="+worker.tickCount);
        });
    }
    @GameTest(structure="golems_plus_gametest:matrix_arena",maxTicks=200,skyAccess=true)
    public void livingCoralWallFanStartsWaterlogged(GameTestHelper h){
        var level=h.getLevel();
        var p=h.absolutePos(new BlockPos(5,4,5));
        level.getChunkSource().addTicketWithRadius(TicketType.FORCED,new ChunkPos(p.getX()>>4,p.getZ()>>4),3);
        String wet="minecraft:brain_coral_wall_fan[facing=north,waterlogged=true]";
        var rotation=BuildSite.Rotation.NONE;
        var mirror=BuildSite.Mirror.NONE;
        var resolved=BuilderBlockResolver.resolve(wet,rotation,mirror);
        var flow=BuilderBlockResolver.expectedState("minecraft:water[level=4]",rotation,mirror);
        if(resolved==null||flow==null||BuilderVegetation.ignoreSchematicState(wet)
                ||!BuilderWaterPass.livingWetCoral(wet)
                ||!BuilderFluidObstruction.displaceable(flow,resolved.state())
                ||BuilderFluidObstruction.displaceable(Blocks.LAVA.defaultBlockState(),resolved.state())){
            h.fail("Coral must be a paid, wet decoration replaceable in water, not lava");return;
        }
        try{
            var cells=java.util.List.of(new LitematicFileReader.Block(p.getX(),p.getY(),p.getZ(),wet),
                new LitematicFileReader.Block(p.getX(),p.getY(),p.getZ()+1,"minecraft:stone"));
            var plan=BuilderConstructionPlan.create(BuilderPlacementSnapshot.decode(
                BuilderPlacementSnapshot.encode("Wet coral fixture",cells,List.of())),
                BuilderPlacementSnapshot.worldSpaceSite(),true);
            var steps=plan.steps().stream().filter(st->st.x()==p.getX()&&st.y()==p.getY()&&st.z()==p.getZ()).toList();
            if(steps.size()!=2||!steps.getFirst().encodedState().equals(wet)
                    ||!BuilderWaterPass.isWaterlogPass(steps.getLast().encodedState())
                    ||steps.getFirst().requiredItem()==null
                    ||!BuilderWaterNeighborhood.releasesWater(steps.getFirst())){
                h.fail("Coral was split into a lethal dry step or skipped");return;
            }
        }catch(Exception e){h.fail("Coral plan creation failed: "+e);return;}
        level.setBlock(p.south(),Blocks.STONE.defaultBlockState(),3);
        level.setBlock(p,flow,2);
        var finishing=new BuilderConstructionPlan.Step(p.getX(),p.getY(),p.getZ(),
                BuilderWaterPass.waterlog(wet),BuilderWaterPass.WATER_BUCKET);
        var replacement=BuilderWaterPass.coralAction(level,p,finishing,rotation,mirror);
        if(replacement==finishing||!replacement.encodedState().equals(wet)
                ||replacement.requiredItem().equals(BuilderWaterPass.WATER_BUCKET)){
            h.fail("Missing wet coral must become a fresh paid coral placement");return;
        }
        if(!BuilderMultiblock.place(level,p,resolved.state(),null,null,false,true).complete()
                ||!level.getBlockState(p).equals(resolved.state())){
            h.fail("Paid wet coral could not replace flowing water");return;
        }
        h.onEachTick(()->{
            if(!level.getBlockState(p).equals(resolved.state())
                    ||!level.getFluidState(p).isSource()){
                h.fail("Coral died or lost source water at tick "+h.getTick());return;
            }
            if(h.getTick()>=120){
                System.out.println("[HAND WET CORAL PASS] paid fan starts wet and survives natural updates");
                h.succeed();
            }
        });
    }
    @GameTest(structure="golems_plus_gametest:matrix_arena",maxTicks=100,skyAccess=true)
    public void flowingLavaIsOptionalAndReplaceable(GameTestHelper h){
        var level=h.getLevel();
        var p=h.absolutePos(new BlockPos(5,4,5));
        var flow=BuilderBlockResolver.expectedState("minecraft:lava[level=6]",
            BuildSite.Rotation.values()[0],BuildSite.Mirror.values()[0]);
        var waterFlow=BuilderBlockResolver.expectedState("minecraft:water[level=6]",
            BuildSite.Rotation.values()[0],BuildSite.Mirror.values()[0]);
        var glass=BuilderBlockResolver.expectedState("minecraft:green_stained_glass",
            BuildSite.Rotation.values()[0],BuildSite.Mirror.values()[0]);
        var lavaSource=Blocks.LAVA.defaultBlockState();
        var waterSource=Blocks.WATER.defaultBlockState();
        var air=Blocks.AIR.defaultBlockState();
        if(flow==null||waterFlow==null||glass==null||flow.getFluidState().isSource()
                ||!BuilderPlacementState.matches(air,flow)
                ||BuilderPlacementState.matches(air,lavaSource)
                ||BuilderPlacementState.matches(air,waterSource)){
            h.fail("Natural flow must be optional but liquid sources must be verified");return;
        }
        for(var liquid:java.util.List.of(flow,waterFlow,lavaSource,waterSource)){
            if(!BuilderFluidObstruction.displaceable(liquid,glass)
                    ||BuilderFluidObstruction.displaceable(liquid,air)
                    ||BuilderFluidObstruction.displaceable(liquid,waterSource)
                        !=BuilderFluidObstruction.missingWaterSource(liquid,waterSource)
                    ||BuilderFluidObstruction.displaceable(liquid,lavaSource)){
                h.fail("Only exact paid dry block placement may displace "+liquid);return;
            }
            level.setBlock(p,liquid,2);
            var placed=BuilderMultiblock.place(level,p,glass,null,null,false,true);
            if(!placed.complete()||!level.getBlockState(p).equals(glass)){
                h.fail("Physical glass could not displace "+liquid);return;
            }
        }
        System.out.println("[HAND LIQUID PLACEMENT PASS] glass replaces source and flowing water/lava");
        h.succeed();
    }
    @GameTest(structure="golems_plus_gametest:matrix_arena",maxTicks=150,skyAccess=true)
    public void hatVacatesWallPlacementWithoutTouchingLava(GameTestHelper h){
        var level=h.getLevel();
        BlockPos target=h.absolutePos(new BlockPos(5,4,5));
        level.getChunkSource().addTicketWithRadius(TicketType.FORCED,
            new ChunkPos(target.getX()>>4,target.getZ()>>4),3);
        for(int dx=-4;dx<=4;dx++)for(int dy=-2;dy<=5;dy++)for(int dz=-4;dz<=4;dz++)
            level.setBlock(target.offset(dx,dy,dz),Blocks.AIR.defaultBlockState(),2);
        // Narrow wall cap, low slab and hazardous neighboring column.
        level.setBlock(target.below(),Blocks.END_STONE_BRICK_WALL.defaultBlockState(),2);
        level.setBlock(target.east(),Blocks.CRIMSON_SLAB.defaultBlockState(),2);
        level.setBlock(target.west(),Blocks.LAVA.defaultBlockState(),2);
        var worker=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,level);
        worker.setPos(target.getX()+.5,target.getY()+.5,target.getZ()+.5);
        level.addFreshEntity(worker);
        if(BuilderPlacementSpace.horizontalClear(target,worker)){
            h.fail("Test worker did not obstruct wall placement");return;
        }
        h.onEachTick(()->{
            if(!worker.isAlive()||worker.isInLava()){
                h.fail("Evacuation entered lava or lost the worker");return;
            }
            if(!BuilderFlight.moving(worker)&&BuilderPlacementSpace.horizontalClear(target,worker)){
                if(!level.setBlock(target,Blocks.END_STONE_BRICK_WALL.defaultBlockState(),3)){
                    h.fail("Could not place vacated wall");return;
                }
                System.out.println("[HAT WALL VACATE PASS] worker="+worker.position());
                h.succeed();return;
            }
            if(h.getTick()%20==1&&!BuilderFlight.moving(worker))
                BuilderFlight.requestVacate(level,worker,target);
            if(h.getTick()>=120)h.fail("Wall evacuation stalled feet="+worker.position()
                    +" flight="+BuilderFlight.traceStatus(worker));
        });
    }
    @GameTest(structure="golems_plus_gametest:matrix_arena",maxTicks=100,skyAccess=true)
    public void hatExitsPistonHeadWithoutChangingMachine(GameTestHelper h){
        var level=h.getLevel();
        BlockPos head=h.absolutePos(new BlockPos(5,4,5));
        level.getChunkSource().addTicketWithRadius(TicketType.FORCED,
            new ChunkPos(head.getX()>>4,head.getZ()>>4),3);
        for(int dx=-2;dx<=2;dx++)for(int dy=-1;dy<=5;dy++)for(int dz=-2;dz<=2;dz++)
            level.setBlock(head.offset(dx,dy,dz),Blocks.AIR.defaultBlockState(),2);
        var face=net.minecraft.core.Direction.EAST;
        var facing=net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING;
        var extended=net.minecraft.world.level.block.state.properties.BlockStateProperties.EXTENDED;
        var base=Blocks.PISTON.defaultBlockState().setValue(facing,face).setValue(extended,true);
        var tip=Blocks.PISTON_HEAD.defaultBlockState().setValue(facing,face);
        level.setBlock(head.west(2),Blocks.REDSTONE_BLOCK.defaultBlockState(),2);
        level.setBlock(head.west(),base,2);
        level.setBlock(head,tip,2);
        var worker=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,level);
        worker.setPos(head.getX()+.675,head.getY(),head.getZ()+.5);
        level.addFreshEntity(worker);
        if(!BuilderPistonEscape.inLane(level,worker,worker.position())){
            h.fail("Piston extension cell accepted as safe work pose");return;
        }
        h.onEachTick(()->{
            if(!level.getBlockState(head).equals(tip)||!level.getBlockState(head.west()).equals(base)){
                h.fail("Escape changed the piston machine");return;
            }
            if(!BuilderPistonEscape.inLane(level,worker,worker.position())
                    &&BuilderFlight.clear(level,worker,worker.position())
                    &&worker.position().distanceToSqr(net.minecraft.world.phys.Vec3.atBottomCenterOf(head))>.5){
                System.out.println("[HAT PISTON ESCAPE PASS] feet="+worker.position());h.succeed();return;
            }
            if(h.getTick()>=80)h.fail("Piston overlap escape stalled: feet="+worker.position()
                    +" entityTicks="+worker.tickCount);
        });
    }
    @GameTest(structure="golems_plus_gametest:matrix_arena",maxTicks=150,skyAccess=true)
    public void borrowsExactlyOneDryBlockAndRestoresIt(GameTestHelper h){
        var level=h.getLevel();
        BlockPos feet=h.absolutePos(new BlockPos(5,4,5)),roof=feet.above(2);
        level.getChunkSource().addTicketWithRadius(TicketType.FORCED,
                new ChunkPos(feet.getX()>>4,feet.getZ()>>4),3);
        for(int dx=-3;dx<=3;dx++)for(int dy=-1;dy<=7;dy++)for(int dz=-3;dz<=3;dz++)
            level.setBlock(feet.offset(dx,dy,dz),Blocks.AIR.defaultBlockState(),3);
        var stone=Blocks.STONE.defaultBlockState();
        level.setBlock(feet.below(),stone,3);
        for(var dir:net.minecraft.core.Direction.Plane.HORIZONTAL)
            for(int dy=0;dy<2;dy++)level.setBlock(feet.relative(dir).above(dy),stone,3);
        level.setBlock(roof,stone,3);
        var owner=h.makeMockServerPlayerInLevel();
        owner.setPos(feet.getX()+5.5,feet.getY(),feet.getZ()+.5);
        var worker=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,level);
        worker.setPos(feet.getX()+.5,feet.getY(),feet.getZ()+.5);
        worker.assign(feet.offset(4,0,0),owner.getUUID());
        level.addFreshEntity(worker);
        BlockPos hazard=roof.offset(2,0,0);
        level.setBlock(hazard,Blocks.WATER.defaultBlockState(),2);
        if(BuilderEmergencyEscape.safeToBorrow(level,roof)){h.fail("Borrow must reject nearby fluid");return;}
        level.setBlock(hazard,Blocks.REDSTONE_BLOCK.defaultBlockState(),2);
        if(BuilderEmergencyEscape.safeToBorrow(level,roof)){h.fail("Borrow must reject nearby redstone");return;}
        level.setBlock(hazard,Blocks.AIR.defaultBlockState(),2);
        if(!BuilderEmergencyEscape.tryBorrow(level,worker,owner,roof.getY(),roof::equals)
                ||!level.getBlockState(roof).isAir()){
            h.fail("Dry one-cell escape not started");return;
        }
        h.onEachTick(()->{
            if(BuilderEmergencyEscape.active(worker)||!level.getBlockState(roof).equals(stone)
                    ||worker.getY()<roof.getY()+1){
                if(h.getTick()>=120)h.fail("One-block escape did not restore exact cell or reach outside: feet="
                    +worker.position()+" entityTicks="+worker.tickCount+" debt="+BuilderEmergencyEscape.active(worker)
                    +" roof="+level.getBlockState(roof)+" flight="+BuilderFlight.traceStatus(worker));
                return;
            }
            for(var dir:net.minecraft.core.Direction.Plane.HORIZONTAL)
                for(int dy=0;dy<2;dy++)if(!level.getBlockState(feet.relative(dir).above(dy)).equals(stone)){
                    h.fail("Escape altered a second block");return;
                }
            System.out.println("[HAT ONE BLOCK ESCAPE PASS] fluid and redstone rejected, dry roof restored");
            h.succeed();
        });
    }
    @GameTest(structure="golems_plus_gametest:matrix_arena",maxTicks=100,skyAccess=true)
    public void pistonNeighborhoodIsDiagnosticOnly(GameTestHelper h){
        var level=h.getLevel();
        BlockPos target=h.absolutePos(new BlockPos(4,3,4));
        BlockPos base=target.west(2);
        BlockState piston=Blocks.STICKY_PISTON.defaultBlockState()
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING,net.minecraft.core.Direction.EAST);
        BlockState wanted=Blocks.SLIME_BLOCK.defaultBlockState();
        level.setBlock(base,piston,2);
        level.setBlock(target,Blocks.AIR.defaultBlockState(),2);
        var evidence=pistonEvidence(level,target,wanted,java.util.Map.of(base,piston,target,wanted));
        if(evidence.live()==0||evidence.planned()==0||evidence.verifiedShift()
                ||!evidence.classification().equals("LIVE_PISTON_NEARBY")){
            h.fail("Piston proximity must be reported without accepting the missing slime block: "+evidence);return;
        }
        // A retracted downward piston pushed a slime pad and attached top slab.
        BlockPos pad=h.absolutePos(new BlockPos(8,4,8)),slab=pad.east();
        BlockState down=piston.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING,net.minecraft.core.Direction.DOWN);
        BlockState top=Blocks.PALE_OAK_SLAB.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.SLAB_TYPE,net.minecraft.world.level.block.state.properties.SlabType.TOP);
        level.setBlock(pad.above(),down,2);level.setBlock(pad,Blocks.AIR.defaultBlockState(),2);
        level.setBlock(slab,Blocks.AIR.defaultBlockState(),2);
        level.setBlock(pad.below(),wanted,2);level.setBlock(slab.below(),top,2);
        var plan=java.util.Map.of(pad.above(),down,pad,wanted,slab,top);
        if(!BuilderPistonWork.displacementMatches(level,pad,wanted,plan)
                ||!BuilderPistonWork.displacementMatches(level,slab,top,plan)){
            h.fail("Exact adhesive piston displacement was not recognized");return;
        }
        level.setBlock(pad.below(),Blocks.AIR.defaultBlockState(),2);
        if(BuilderPistonWork.displacementMatches(level,slab,top,plan)){
            h.fail("Missing adhesive connection must not excuse a slab");return;
        }
        System.out.println("[HAND PISTON DIAGNOSTIC PASS] proximity rejected; exact adhesive shift recognized");
        h.succeed();
    }
    @GameTest(structure="golems_plus_gametest:matrix_arena",maxTicks=40,skyAccess=true)
    public void anvilStaysOnPaidEnderChest(GameTestHelper h){
        var level=h.getLevel();
        BlockPos base=h.absolutePos(new BlockPos(5,4,5)),top=base.above();
        var chest=BuilderBlockResolver.resolve("minecraft:ender_chest[facing=west,waterlogged=false]",
                BuildSite.Rotation.NONE,BuildSite.Mirror.NONE);
        var anvil=BuilderBlockResolver.resolve("minecraft:damaged_anvil[facing=east]",
                BuildSite.Rotation.NONE,BuildSite.Mirror.NONE);
        if(chest==null||chest.item()!=net.minecraft.world.item.Items.ENDER_CHEST||anvil==null
                ||anvil.item()!=net.minecraft.world.item.Items.DAMAGED_ANVIL){
            h.fail("Missing paid ender chest or damaged anvil resolver");return;
        }
        level.setBlock(top,Blocks.AIR.defaultBlockState(),3);
        level.setBlock(base,Blocks.AIR.defaultBlockState(),3);
        level.setBlock(base.below(),Blocks.MOSSY_STONE_BRICK_SLAB.defaultBlockState()
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.SLAB_TYPE,
                        net.minecraft.world.level.block.state.properties.SlabType.TOP),3);
        if(BuilderAnchorSchedule.supportReady(level,top,anvil.state())){
            h.fail("Anvil must not be placed over missing chest");return;
        }
        if(!BuilderMultiblock.place(level,base,chest.state(),null,null,false,true).complete()
                ||!BuilderAnchorSchedule.supportReady(level,top,anvil.state())
                ||!BuilderMultiblock.place(level,top,anvil.state(),null,null,false,true).complete()){
            h.fail("Direct supported chest/anvil placement failed");return;
        }
        h.onEachTick(()->{
            if(!BuilderPlacementState.matches(level.getBlockState(base),chest.state())
                    ||!BuilderPlacementState.matches(level.getBlockState(top),anvil.state())){
                h.fail("Anvil or chest was lost after ordinary block updates");return;
            }
            if(h.getTick()>=20){
                System.out.println("[HAND ANVIL SUPPORT PASS] ender chest and exact anvil survived normal gravity ticks");
                h.succeed();
            }
        });
    }
    @GameTest(structure="golems_plus_gametest:matrix_arena",maxTicks=1000000000,skyAccess=true)
    public void buildsEntireHandAboveFarmland(GameTestHelper h){
        var level=h.getLevel();
        BlockPos origin=new BlockPos(2048,-48,2048);
        BlockPos depot=origin.offset(-5,0,71),station=depot.west();
        var cells=new ArrayList<LitematicFileReader.Block>();
        var site=BuilderPlacementSnapshot.worldSpaceSite();
        try{
            String input=System.getenv("HAND_SCHEMATIC");
            if(input==null||input.isBlank())throw new IllegalStateException("Set HAND_SCHEMATIC to the absolute original .litematic path");
            var path=java.nio.file.Path.of(input);
            var md=java.security.MessageDigest.getInstance("SHA-256");
            try(var stream=Files.newInputStream(path)){byte[] buf=new byte[65536];int n;while((n=stream.read(buf))!=-1)md.update(buf,0,n);}
            String hash=java.util.HexFormat.of().formatHex(md.digest());
            if(!hash.equals("97638393d33ae4ba8c80ed3b59d2f9be2eabc8e79050ec01ad65771cabb54487"))
                throw new IllegalStateException("Original HAND digest mismatch "+hash);
            var source=LitematicFileReader.readSolids(path);
            if(source.blocks().size()!=327441)throw new IllegalStateException("Original occupied count mismatch");
            // Exact normalized bounds of the single original region:
            // x=1, y=-122, z=-79; floor is source Y=-65 (layer 57).
            int below=0,farmland=0;
            for(var b:source.blocks()){
                int x=b.x()-1,y=b.y()+65,z=b.z()+79;
                if(y<0){below++;continue;}
                if(x<0||x>=W||z<0||z>=D||y>=HEIGHT)throw new IllegalStateException("Out of source bounds "+b);
                if(y==0&&BuilderFarmSoil.farmland(b))farmland++;
                var at=origin.offset(x,y,z);
                cells.add(new LitematicFileReader.Block(at.getX(),at.getY(),at.getZ(),b.state()));
            }
            if(below!=70857||cells.size()!=256584||farmland!=5064)
                throw new IllegalStateException("Original floor scope mismatch below="+below+" retained="+cells.size()+" farmland="+farmland);
            if(origin.getY()+HEIGHT-1>=level.getMaxY())throw new IllegalStateException("World too short for full tower");
            // No test-only omissions: unsupported required blocks must
            // fail before the expensive physical build begins.
            var omitted=new java.util.TreeMap<String,Integer>();
            var plan=BuilderConstructionPlan.create(BuilderPlacementSnapshot.decode(
                    BuilderPlacementSnapshot.encode("Full HAND",cells,List.of())),site,true);
            if(!plan.unsupported().isEmpty()){
                for(var cell:cells)if(plan.unsupported().contains(cell.state()))
                    omitted.merge(cell.state(),1,Integer::sum);
                throw new IllegalStateException("HAND unsupported required states "+omitted);
            }
            var expected=new ArrayList<Expected>();
            var perLayer=new int[HEIGHT];
            int flow=0,ignored=0;
            var ignoredPositions=new java.util.HashSet<BlockPos>();
            for(var step:plan.steps())if(step.ignorePlant()){
                ignoredPositions.add(new BlockPos(step.x(),step.y(),step.z()));
                if(step.companion()!=null){var c=step.companion();ignoredPositions.add(new BlockPos(c.x(),c.y(),c.z()));}
            }
            var ignoredTypes=new java.util.TreeMap<String,Integer>();
            var markedCells=BuilderHopperMarkers.replace(cells);
            long markedHoppers=0;
            for(int i=0;i<cells.size();i++)if(cells.get(i)!=markedCells.get(i))markedHoppers++;
            System.out.println("[HAND HOPPER MARKERS] pairs="+(markedHoppers/2)+" lanterns="+markedHoppers);
            for(var b:markedCells){
                BlockPos at=new BlockPos(b.x(),b.y(),b.z());
                if(ignoredPositions.contains(at)){ignored++;ignoredTypes.merge(BuilderMultiblock.blockId(b.state()),1,Integer::sum);continue;}
                var want=BuilderBlockResolver.expectedState(b.state(),site.rotation(),site.mirror());
                if(want==null)throw new IllegalStateException("Cannot score supported cell "+b.state());
                if(BuilderPlacementState.optionalWaterFlow(want)){flow++;continue;}
                expected.add(new Expected(at,want));
                perLayer[at.getY()-origin.getY()]++;
            }
            var scoringPlan=new java.util.HashMap<BlockPos,BlockState>();
            for(var e:expected)scoringPlan.put(e.pos(),e.state());
            int omittedCount=omitted.values().stream().mapToInt(Integer::intValue).sum();
            System.out.println("[HAND FULL IMPORT] sourceOccupied=327441 basementExcluded="+below
                    +" aboveFloor=256584 unsupportedExcluded="+omittedCount+" unsupportedTypes="+omitted
                    +" optionalFlow="+flow+" ignored="+ignored+" scored="+expected.size()
                    +" ignorePlants=true ignoredTypes="+ignoredTypes);
            level.getChunkSource().addTicketWithRadius(TicketType.FORCED,
                    new ChunkPos((origin.getX()+W/2)>>4,(origin.getZ()+D/2)>>4),7);
            for(int cx=(origin.getX()-12)>>4;cx<=(origin.getX()+W+12)>>4;cx++)
                for(int cz=(origin.getZ()-12)>>4;cz<=(origin.getZ()+D+12)>>4;cz++)level.getChunk(cx,cz);
            // Keep the same flat support as prior tests. Clear the empty
            // test footprint before launch, not during construction.
            for(int x=-12;x<W+12;x++)for(int z=-10;z<D+10;z++){
                level.setBlock(origin.offset(x,-1,z),Blocks.STONE.defaultBlockState(),2);
                for(int y=0;y<=HEIGHT+3;y++){
                    BlockPos at=origin.offset(x,y,z);
                    if(!level.getBlockState(at).isAir())level.setBlock(at,Blocks.AIR.defaultBlockState(),2);
                }
            }
            BlockPos sentinel=origin.offset(49,0,8),lower=sentinel.below();
            if(cells.stream().anyMatch(b->b.x()==sentinel.getX()&&b.y()==sentinel.getY()&&b.z()==sentinel.getZ()))
                throw new IllegalStateException("Air probe overlaps original");
            level.setBlock(sentinel,Blocks.GOLD_BLOCK.defaultBlockState(),3);
            level.setBlock(lower,Blocks.BEDROCK.defaultBlockState(),3);
            cells.add(new LitematicFileReader.Block(lower.getX(),lower.getY(),lower.getZ(),"minecraft:deepslate[axis=y]"));
            byte[] bytes=BuilderPlacementSnapshot.encode("Full HAND",cells,List.of());
            var finalPlan=BuilderConstructionPlan.create(BuilderPlacementSnapshot.decode(bytes),site,true);
            level.setBlock(station,WorksiteContent.BUILDER_TABLE.defaultBlockState(),3);
            level.setBlock(depot,WorksiteContent.CREATIVE_CRATE.defaultBlockState(),3);
            if(!(level.getBlockEntity(station) instanceof WorkerStationBlockEntity table)){h.fail("Missing planner");return;}
            var owner=h.makeMockServerPlayerInLevel();owner.setPos(station.getX()+.5,station.getY(),station.getZ()+2.5);
            UUID id=owner.getUUID();
            var folder=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("golems_plus").resolve("schematics");
            Files.createDirectories(folder);
            String file="placed-hand-full-"+UUID.randomUUID()+".gpb";Files.write(folder.resolve(file),bytes);
            if(!table.claimIfUnowned(id)||!table.setCrewTarget(id,WORKERS)
                    ||!table.setPlacedBuilderPlan(id,file,"Full HAND",origin,0,0,finalPlan.steps().size(),0)
                    ||!table.setBuilderIgnorePlants(id,true)
                    ||!table.setBuilderStartY(id,origin.getY())
                    ||!table.setBuilderHeightMode(id,BuilderMaterialRules.FROM_Y_UP)
                    ||!table.setBuilderMaterialStorage(id,depot)){h.fail("Job configuration refused");return;}
            table.setBuilderMaterialsForFile(file,finalPlan.required());
            if(!BuilderSupplyInventory.creativeSupply(table)){h.fail("Creative depot missing");return;}
            var crew=new ArrayList<BuilderGolem>();
            for(int i=0;i<WORKERS;i++){
                var spawn=station.offset(-2+i%2,0,-4+i/2);
                var worker=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,level);
                worker.setPos(spawn.getX()+.5,spawn.getY(),spawn.getZ()+.5);
                worker.assign(station,id);level.addFreshEntity(worker);
                if(!table.registerBuilderWorker(worker.getUUID())){h.fail("Crew registration refused");return;}
                crew.add(worker);
            }
            if(Boolean.parseBoolean(System.getenv("HAND_ENDER_RELAY"))){
                if(EnderGolemItem.placeLinked(level,table,id,station.offset(0,1,-2))==null){
                    h.fail("Ender relay placement failed");return;
                }
                System.out.println("[HAND ENDER RELAY] enabled");
            }
            if(!table.startPlacedBuilder(id)){h.fail("Start refused");return;}
            // Keep the mock owner online (required by Builder AI), but outside
            // tracking distance of the forced HAND chunks. A mock connection
            // may retain packets rather than draining them like a real client.
            // Set HAND_OBSERVE_STATION=true to reproduce the original case.
            boolean observeStation=Boolean.parseBoolean(System.getenv("HAND_OBSERVE_STATION"));
            if(!observeStation){
                owner.setPos(station.getX()+512.5,station.getY(),station.getZ()+.5);
                level.getChunkSource().move(owner);
            }
            System.out.println("[HAND NETWORK MODE] observeStation="+observeStation
                    +" owner="+owner.blockPosition()+" station="+station
                    +" ownerOnline="+(level.getServer().getPlayerList().getPlayer(id)!=null));
            // Request faster ticks in the isolated test server; actual TPS is measured below.
            level.getServer().tickRateManager().setTickRate(1000.0F);
            var profile=HandTickProfile.start();
            // Optional diagnostic runs the unchanged original full plan, but
            // stops after the upper containment layers have been constructed.
            final boolean focus105=Boolean.parseBoolean(System.getenv("HAND_LAYER105_DIAGNOSTIC"));
            var watched=new java.util.LinkedHashMap<BlockPos,Integer>();
            if(focus105){
                for(int i=0;i<finalPlan.steps().size();i++){
                    var st=finalPlan.steps().get(i);
                    if(st.y()!=origin.getY()+48)continue;
                    int x=st.x()-origin.getX(),z=st.z()-origin.getZ();
                    if(st.encodedState().equals("minecraft:black_carpet")&&x>=64&&x<=66&&z>=70&&z<=72
                            ||st.encodedState().startsWith("minecraft:player_head[")&&x==71&&z==63)
                        watched.put(new BlockPos(st.x(),st.y(),st.z()),i);
                }
                if(watched.size()!=10){h.fail("Expected 9 carpet cells plus 1 player head, found "+watched);return;}
                System.out.println("[HAND 105 WATCH] targets="+watched);
                for(var b:cells){
                    if(b.y()<origin.getY()+43||b.y()>origin.getY()+55)continue;
                    var state=b.state();
                    if(!(state.startsWith("minecraft:water[")||state.equals("minecraft:water")
                            ||BuilderWaterPass.isWaterlogged(state)||BuilderWaterPass.isBubbleColumn(state)))continue;
                    var pos=new BlockPos(b.x(),b.y(),b.z());
                    if(watched.keySet().stream().anyMatch(at->Math.abs(at.getX()-pos.getX())
                            +Math.abs(at.getZ()-pos.getZ())<=9))
                        System.out.println("[HAND 105 PLANNED FLUID] pos="+pos+" sourceLayer="+(57+pos.getY()-origin.getY())
                                +" state="+state);
                }
            }
            var lastWatched=new java.util.HashMap<BlockPos,String>();
            var seenCorrect=new java.util.HashSet<BlockPos>();
            var seenLost=new java.util.HashSet<BlockPos>();
            var seenWet=new java.util.HashSet<BlockPos>();
            long started=System.nanoTime();
            var watchdog=new BuilderTpsWatchdog(h.getTick(),started);
            // Accelerated callback gaps expose individual ticks that cannot
            // fit a normal 20 TPS budget, even when average TPS is high.
            // Keep diagnostic/audit gaps separate from ordinary build gaps.
            long[] previousCallback={started},previousTick={h.getTick()};
            long[] ordinaryTicks={0},ordinaryOver50={0},ordinaryMaxNanos={0};
            long[] diagnosticTicks={0},diagnosticOver50={0},diagnosticMaxNanos={0};
            boolean[] previousDiagnostic={true};
            int[] best={0},bestLedger={0},lastClear={0};
            long[] lastProgress={started},lastConstructionTick={h.getTick()};
            final long stallNanos=300_000_000_000L;
            long[] lastHistogram={-120000},peakHeap={0};
            System.out.println("[HAND FULL START] workers="+WORKERS+" expected="+expected.size()
                    +" sourceLayers=57..272 steps="+finalPlan.steps().size());
            h.startSequence().thenExecuteFor(100000000,()->{
                long tick=h.getTick(),now=System.nanoTime(),elapsed=(now-started)/1_000_000;
                if(tick==previousTick[0]+1){
                    long gap=now-previousCallback[0];
                    if(previousDiagnostic[0]){
                        diagnosticTicks[0]++;
                        if(gap>50_000_000L)diagnosticOver50[0]++;
                        diagnosticMaxNanos[0]=Math.max(diagnosticMaxNanos[0],gap);
                    }else{
                        ordinaryTicks[0]++;
                        if(gap>50_000_000L)ordinaryOver50[0]++;
                        ordinaryMaxNanos[0]=Math.max(ordinaryMaxNanos[0],gap);
                    }
                }
                previousCallback[0]=now;previousTick[0]=tick;
                previousDiagnostic[0]=focus105||tick%5000==0;
                boolean slow=watchdog.update(tick,now);
                if(focus105){
                    for(var entry:watched.entrySet()){
                        var pos=entry.getKey();int index=entry.getValue();
                        var st=finalPlan.steps().get(index);
                        var actual=level.getBlockState(pos);
                        var want=BuilderBlockResolver.expectedState(st.encodedState(),site.rotation(),site.mirror());
                        boolean matched=want!=null&&BuilderPlacementState.matches(actual,want);
                        boolean wet=level.getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER);
                        if(matched)seenCorrect.add(pos);
                        else if(seenCorrect.contains(pos))seenLost.add(pos);
                        if(wet)seenWet.add(pos);
                        var fluid=new StringBuilder();
                        for(var side:net.minecraft.core.Direction.values()){
                            var near=level.getFluidState(pos.relative(side));
                            if(!near.isEmpty())fluid.append(side).append(':').append(near).append(';');
                        }
                        // Inspect the vertical feed from the exact gate layer.
                        var above2=level.getFluidState(pos.above(2));
                        if(!above2.isEmpty())fluid.append("UP2:").append(above2);
                        String current=actual+" ledger="+table.builderStepFinished(index)
                                +" waterAtCell="+wet+" adjacentFluid="+fluid;
                        if(!current.equals(lastWatched.put(pos,current)))
                            System.out.println("[HAND 105 CHANGE] tick="+tick+" index="+index+" pos="+pos
                                    +" "+current+" matched="+matched+" everMatched="+seenCorrect.contains(pos)
                                    +" everLost="+seenLost.contains(pos)+" everWet="+seenWet.contains(pos));
                    }
                }
                if(tick%5000==0){
                    var heap=java.lang.management.ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
                    long used=heap.getUsed()/1048576L;
                    long gcCount=0,gcMillis=0;
                    for(var gc:java.lang.management.ManagementFactory.getGarbageCollectorMXBeans()){
                        gcCount+=Math.max(0,gc.getCollectionCount());
                        gcMillis+=Math.max(0,gc.getCollectionTime());
                    }
                    var os=java.lang.management.ManagementFactory.getOperatingSystemMXBean();
                    long cpuMillis=-1,freeHostMiB=-1;
                    double cpuLoad=-1;
                    if(os instanceof com.sun.management.OperatingSystemMXBean extended){
                        cpuMillis=extended.getProcessCpuTime()/1_000_000L;
                        cpuLoad=extended.getProcessCpuLoad();
                        freeHostMiB=extended.getFreeMemorySize()/1048576L;
                    }
                    String rss="unavailable";
                    try(var status=Files.lines(java.nio.file.Path.of("/proc/self/status"))){
                        rss=status.filter(line->line.startsWith("VmRSS:")).findFirst()
                                .orElse("unavailable").replaceAll("\\s+"," ");
                    }catch(java.io.IOException rssUnavailable){}
                    System.out.println("[HAND RESOURCE] tick="+tick+" elapsedMs="+elapsed
                            +" ledger="+table.builderWorkDone()+" heapMiB="+used
                            +" nonHeapMiB="+java.lang.management.ManagementFactory.getMemoryMXBean()
                                .getNonHeapMemoryUsage().getUsed()/1048576L
                            +" gcCount="+gcCount+" gcMillis="+gcMillis
                            +" cpuMillis="+cpuMillis+" cpuLoad="+cpuLoad
                            +" freeHostMiB="+freeHostMiB+" rss="+rss
                            +" threads="+java.lang.management.ManagementFactory.getThreadMXBean().getThreadCount()
                            +" observeStation="+observeStation);
                    peakHeap[0]=Math.max(peakHeap[0],used);
                    System.out.println("[HAND HEAP] tick="+tick+" ledger="+table.builderWorkDone()
                            +" usedMiB="+used+" committedMiB="+heap.getCommitted()/1048576L
                            +" maxMiB="+heap.getMax()/1048576L+" sampledPeakMiB="+peakHeap[0]);
                    if(used>=2560&&elapsed-lastHistogram[0]>=120000){
                        lastHistogram[0]=elapsed;
                        try{
                            var mbs=java.lang.management.ManagementFactory.getPlatformMBeanServer();
                            var name=new javax.management.ObjectName("com.sun.management:type=DiagnosticCommand");
                            String histogram=(String)mbs.invoke(name,"gcClassHistogram",
                                    new Object[]{new String[0]},new String[]{"[Ljava.lang.String;"});
                            System.out.println("[HAND HEAP LIVE HISTOGRAM] "+histogram.lines().limit(32).collect(java.util.stream.Collectors.joining("\n")));
                            System.out.println("[HAND HEAP AFTER GC] usedMiB="+java.lang.management.ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed()/1048576L);
                        }catch(Exception ex){System.out.println("[HAND HEAP HISTOGRAM UNAVAILABLE] "+ex);}
                    }
                }
                // Cheap ledger/clear checks every tick; expensive world audit stays sampled.
                int ledger=table.builderWorkDone(),clearing=table.builderClearCursor();
                if(ledger>bestLedger[0]||clearing>lastClear[0]){
                    lastProgress[0]=now;lastConstructionTick[0]=tick;
                }
                bestLedger[0]=Math.max(bestLedger[0],ledger);lastClear[0]=Math.max(lastClear[0],clearing);
                if(tick-lastConstructionTick[0]<BuilderCrewRecovery.FLIGHT_GRACE_TICKS
                        &&BuilderCrewRecovery.hasProductiveFlight(level,table))lastProgress[0]=now;
                if(!slow&&tick%1000!=0&&elapsed<LIMIT_MS&&now-lastProgress[0]<stallNanos&&table.phase()!=WorkerPhase.COMPLETE)return;
                previousDiagnostic[0]=true; // this callback scans the full expected world
                int correct=0,accepted=0,physical=0;
                var validSkips=table.builderValidSkipPositions();
                int[] layerCorrect=new int[HEIGHT];
                for(var e:expected){
                    var live=level.getBlockState(e.pos());
                    boolean matched=BuilderPlacementState.matches(live,e.state());
                    if(matched)physical++;
                    else if(validSkips.contains(e.pos())||BuilderValidSkips.physics(live,e.state())
                            ||live.isAir()&&(e.state().is(Blocks.SLIME_BLOCK)||e.state().is(Blocks.HONEY_BLOCK)
                                ||e.state().getBlock() instanceof net.minecraft.world.level.block.SlabBlock)
                                &&BuilderPistonWork.adhesiveDisplacementMatches(level,e.pos(),e.state(),scoringPlan))accepted++;
                    else continue;
                    correct++;layerCorrect[e.pos().getY()-origin.getY()]++;
                }
                if(correct>best[0]){lastProgress[0]=now;lastConstructionTick[0]=tick;}
                best[0]=Math.max(best[0],correct);
                int highestComplete=-1,highestTouched=-1;
                for(int y=0;y<HEIGHT;y++){
                    if(layerCorrect[y]>0)highestTouched=y;
                    if(highestComplete==y-1&&layerCorrect[y]==perLayer[y])highestComplete=y;
                }
                if(focus105&&(highestTouched>=53||slow||elapsed>=600_000||now-lastProgress[0]>=stallNanos)){
                    profile.finish();
                    System.out.println("[HAND 105 DIAGNOSTIC] outcome=CAPTURED tick="+tick+" ms="+elapsed
                            +" highestSourceLayer="+(57+highestTouched)+" layer105="+layerCorrect[48]+"/"+perLayer[48]
                            +" everMatched="+seenCorrect+" everLost="+seenLost+" everWet="+seenWet
                            +" problem="+table.problem());
                    for(var entry:watched.entrySet())
                        System.out.println("[HAND 105 FINAL] pos="+entry.getKey()+" index="+entry.getValue()
                                +" "+lastWatched.get(entry.getKey()));
                    h.succeed();return;
                }
                if(!level.getBlockState(sentinel).is(Blocks.GOLD_BLOCK)||!level.getBlockState(lower).is(Blocks.BEDROCK)){
                    profile.finish();
                    h.fail("HAND protection violation");return;
                }
                if(tick%5000==0)System.out.println("[HAND FULL PROGRESS] tick="+tick+" ms="+elapsed
                        +" effectiveTPS="+(elapsed>0?tick*1000.0/elapsed:0)+" correct="+correct+" physical="+physical+" validSkips="+accepted+" best="+best[0]+" ledger="+ledger+" cursor="+table.builderCursor()
                        +" completedThroughOffset="+highestComplete+" highestTouchedOffset="+highestTouched
                        +" layers="+java.util.Arrays.toString(layerCorrect)+" problem="+table.problem());
                boolean complete=table.phase()==WorkerPhase.COMPLETE;
                if(complete||slow||elapsed>=LIMIT_MS||now-lastProgress[0]>=stallNanos){
                    profile.finish();
                    System.out.println("[HAND TICK BUDGET] ordinaryTicks="+ordinaryTicks[0]
                            +" ordinaryOver50ms="+ordinaryOver50[0]+" ordinaryMaxMs="+ordinaryMaxNanos[0]/1_000_000.0
                            +" diagnosticTicks="+diagnosticTicks[0]+" diagnosticOver50ms="+diagnosticOver50[0]
                            +" diagnosticMaxMs="+diagnosticMaxNanos[0]/1_000_000.0);
                    if(Boolean.parseBoolean(System.getenv("HAND_ENDER_RELAY")))
                        System.out.println("[HAND ENDER RESULT] "+EnderGolemRelay.metrics(table));
                    String outcome=complete?(correct==expected.size()?(omittedCount==0?"PASS":"UNSUPPORTED_REMAINDER"):"MISMATCH"):
                            slow?"LOW_TPS":elapsed>=LIMIT_MS?"TIME_LIMIT":"STALL";
                    System.out.println("[HAND FULL RESULT] outcome="+outcome+" correct="+correct
                            +" physical="+physical+" validSkips="+accepted+" total="+expected.size()+" unsupportedExcluded="+omittedCount+" best="+best[0]+" tick="+tick+" elapsedMs="+elapsed
                            +" completedThroughSourceLayer="+(57+highestComplete)+" highestTouchedSourceLayer="+(57+highestTouched)
                            +" layers="+java.util.Arrays.toString(layerCorrect)+" targets="+java.util.Arrays.toString(perLayer)
                            +" effectiveTPS="+(elapsed>0?tick*1000.0/elapsed:0)+" recentTPS="+watchdog.recentTps()+" lowTpsMs="+watchdog.lowMillis(now)+" ledger="+ledger+" idleMs="+((now-lastProgress[0])/1_000_000)+" problem="+table.problem());
                    // Report the exact persistent frontier rather than
                    // the last status message, which may be stale after
                    // all workers have returned to the depot.
                    int active=table.builderActiveStepIndex(finalPlan.steps());
                    int activeY=table.builderActiveLayer(finalPlan.steps());
                    System.out.println("[HAND ACTIVE FRONTIER] index="+active+" schedulingY="+activeY);
                    int frontierSamples=0;
                    for(int pending:table.builderLayerIndices(finalPlan.steps(),activeY)){
                        if(table.builderStepFinished(pending)||frontierSamples++>=40)continue;
                        var task=finalPlan.steps().get(pending);
                        var pos=new BlockPos(task.x(),task.y(),task.z());
                        var wanted=BuilderBlockResolver.resolve(task.encodedState(),site.rotation(),site.mirror());
                        System.out.println("[HAND ACTIVE PENDING] index="+pending+" pos="+pos
                                +" state="+task.encodedState()+" actual="+level.getBlockState(pos)
                                +" phaseReady="+table.builderStepInActivePhase(finalPlan.steps(),pending)
                                +" claimReady="+table.builderStepReadyForClaim(pending)
                                +" support="+(wanted!=null&&wanted.state().canSurvive(level,pos))
                                +" waterLedger="+table.builderWaterNeighborsReady(finalPlan.steps(),task)
                                +" waterPhysical="+table.builderWaterNeighborsPresent(finalPlan.steps(),task)
                                +" around="+java.util.Arrays.stream(net.minecraft.core.Direction.values())
                                    .map(dir->dir+":"+level.getBlockState(pos.relative(dir))).toList());
                    }
                    var missing=new java.util.TreeMap<String,Integer>();int samples=0;
                    // Index once, at the terminal audit only; no extra
                    // neighborhood scans during the normal build tick.
                    var planned=new java.util.HashMap<BlockPos,BlockState>();
                    for(var e:expected)planned.put(e.pos(),e.state());
                    var pistonSummary=new java.util.TreeMap<String,Integer>();
                    int pistonSamples=0,verifiedShiftCells=0;
                    for(var e:expected){
                        var actual=level.getBlockState(e.pos());
                        if(BuilderPlacementState.matches(actual,e.state())||validSkips.contains(e.pos())||BuilderValidSkips.physics(actual,e.state())
                                ||liveAdhesiveMatch(level,e,actual,scoringPlan))continue;
                        missing.merge("layer="+(57+e.pos().getY()-origin.getY())+" "+e.state()+" <- "+actual,1,Integer::sum);
                        if(samples++<24)System.out.println("[HAND FULL MISSING CELL] "+e.pos()+" expected="+e.state()+" actual="+actual);
                        int sourceLayer=57+e.pos().getY()-origin.getY();
                        if(e.pos().getY()-origin.getY()<=highestTouched){
                            var evidence=pistonEvidence(level,e.pos(),e.state(),planned);
                            pistonSummary.merge("layer="+sourceLayer+" "+e.state()+" "+evidence.classification(),1,Integer::sum);
                            if(evidence.verifiedShift())verifiedShiftCells++;
                            if(pistonSamples++<150)System.out.println("[HAND MISSING PISTON CHECK] layer="+sourceLayer
                                    +" pos="+e.pos()+" expected="+e.state()+" actual="+actual
                                    +" classification="+evidence.classification()+" livePistons="+evidence.live()
                                    +" plannedPistons="+evidence.planned()+" neighbors="+evidence.nearby()
                                    +" possibleShiftDestinations="+evidence.possibleDestinations());
                        }
                    }
                    System.out.println("[HAND FULL MISSING SUMMARY] "+missing);
                    // Distinguish strict coordinate fidelity from the
                    // planner's existing exact piston-shift proof. Keep the
                    // original PASS threshold and missing-state report intact.
                    System.out.println("[HAND VERIFIED SHIFT ACCOUNTING] verified="+verifiedShiftCells
                            +" unresolvedAfterShiftProof="+(expected.size()-correct-verifiedShiftCells)
                            +" strictCorrect="+correct+" total="+expected.size());
                    System.out.println("[HAND MISSING PISTON SUMMARY] reached-layer mismatches="+pistonSamples+" classifications="+pistonSummary);
                    // Sample only at the terminal audit, not during construction.
                    var waterAudit=new BuilderWaterNeighborhood(finalPlan.steps());
                    var waterReasons=new java.util.TreeMap<String,Integer>();
                    var waterBarrierTypes=new java.util.TreeMap<String,Integer>();
                    int waterSamples=0;
                    int toleratedOrdinaryFlow=0;
                    int bubbleSourceOnly=0;
                    var waterQueueStates=new java.util.TreeMap<String,Integer>();
                    for(int i=0;i<finalPlan.steps().size();i++){
                        var step=finalPlan.steps().get(i);
                        boolean bubble=BuilderWaterPass.isBubbleColumn(step.encodedState());
                        boolean sourceCell="minecraft:water".equals(step.encodedState())
                                ||step.encodedState().startsWith("minecraft:water[")&&step.encodedState().contains("level=0");
                        if(step.ignorePlant()||!bubble&&!sourceCell)continue;
                        var at=new BlockPos(step.x(),step.y(),step.z());
                        var live=level.getBlockState(at);
                        // Ordinary flowing water is an explicit accepted
                        // physics exception, but a bubble cell needs a source.
                        if(!bubble&&BuilderValidSkips.physics(live,Blocks.WATER.defaultBlockState())){
                            toleratedOrdinaryFlow++;continue;
                        }
                        if((live.is(Blocks.WATER)||bubble&&live.is(Blocks.BUBBLE_COLUMN))
                                &&live.getFluidState().isSource()){
                            if(bubble&&live.is(Blocks.WATER))bubbleSourceOnly++;
                            continue;
                        }
                        boolean ledgerReady=table.builderWaterNeighborsReady(finalPlan.steps(),step);
                        boolean physicalReady=table.builderWaterNeighborsPresent(finalPlan.steps(),step);
                        String key="layer="+(57+at.getY()-origin.getY())+" kind="+(bubble?"bubble":"source")+" ledgerReady="+ledgerReady
                                +" physicalReady="+physicalReady+" finished="+table.builderStepFinished(i);
                        waterReasons.merge(key,1,Integer::sum);
                        // Distinguish a ledger/physical discrepancy from work
                        // that is simply still queued. These are terminal-only
                        // observations, not permission to bypass a barrier.
                        String queueState=table.builderStepFinished(i)?"finished but physically missing":
                                !ledgerReady?"waiting for ledger dependency":
                                !physicalReady?"waiting for physical dependency":
                                "dependencies ready but unfinished";
                        waterQueueStates.merge((bubble?"bubble: ":"source: ")+queueState,1,Integer::sum);
                        String reason=waterAudit.describePhysicalBlocker(level,step,site.rotation(),site.mirror());
                        // Summarize ALL blocked sources by first failing barrier, not just the first 120 samples.
                        int detail=reason.indexOf(" expected=");
                        String classification=detail>=0?reason.substring(detail+1):
                                reason.startsWith("unloaded ")?"unloaded barrier":
                                reason.startsWith("unresolved ")?"unresolved barrier":reason;
                        waterBarrierTypes.merge((bubble?"bubble: ":"source: ")+classification,1,Integer::sum);
                        if(waterSamples++<120)System.out.println("[HAND WATER BLOCKER] index="+i+" pos="+at+" "+key
                                +" actual="+live+" reason="+reason);
                    }
                    System.out.println("[HAND WATER BLOCKER SUMMARY] "+waterReasons);
                    System.out.println("[HAND WATER TOLERATED FLOW] ordinary="+toleratedOrdinaryFlow
                            +" bubbleSourceOnly="+bubbleSourceOnly+" queueStates="+waterQueueStates);
                    System.out.println("[HAND WATER BARRIER TYPES] "+waterBarrierTypes);
                    System.out.println("[HAND FLIGHT CACHE] "+BuilderFlight.accessRetryStats(level));
                    for(var worker:crew)System.out.println("[HAND FULL WORKER] "+worker.blockPosition()+" "+BuilderBuildService.debugStatus(level,worker));
                    if(outcome.equals("PASS"))h.succeed();else h.fail("Full HAND "+outcome+" "+correct+"/"+expected.size());
                }
            });
        }catch(Exception e){h.fail("Full HAND setup: "+e);}
    }
}
