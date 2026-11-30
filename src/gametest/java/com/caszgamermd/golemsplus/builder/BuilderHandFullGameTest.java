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
            // Unsupported obtainable targets are explicitly retained in the
            // report. Run the buildable remainder, but never mark the full
            // HAND complete if any were omitted by this test-only policy.
            var omitted=new java.util.TreeMap<String,Integer>();
            var plan=BuilderConstructionPlan.create(BuilderPlacementSnapshot.decode(
                    BuilderPlacementSnapshot.encode("Full HAND",cells,List.of())),site,true);
            for(int pass=0;pass<8&&!plan.unsupported().isEmpty();pass++){
                var unsupported=plan.unsupported();
                int before=cells.size();
                cells.removeIf(b->{if(!unsupported.contains(b.state()))return false;
                    omitted.merge(b.state(),1,Integer::sum);return true;});
                if(cells.size()==before)break;
                plan=BuilderConstructionPlan.create(BuilderPlacementSnapshot.decode(
                        BuilderPlacementSnapshot.encode("Full HAND",cells,List.of())),site,true);
            }
            if(!plan.unsupported().isEmpty())throw new IllegalStateException("Unresolved unsupported states "+plan.unsupported());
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
            if(!table.startPlacedBuilder(id)){h.fail("Start refused");return;}
            // Request faster ticks in the isolated test server; actual TPS is measured below.
            level.getServer().tickRateManager().setTickRate(1000.0F);
            var profile=HandTickProfile.start();
            long started=System.nanoTime();
            var watchdog=new BuilderTpsWatchdog(h.getTick(),started);
            int[] best={0},bestLedger={0},lastClear={0};
            long[] lastProgress={started},lastConstructionTick={h.getTick()};
            final long stallNanos=300_000_000_000L;
            System.out.println("[HAND FULL START] workers="+WORKERS+" expected="+expected.size()
                    +" sourceLayers=57..272 steps="+finalPlan.steps().size());
            h.startSequence().thenExecuteFor(100000000,()->{
                long tick=h.getTick(),now=System.nanoTime(),elapsed=(now-started)/1_000_000;
                boolean slow=watchdog.update(tick,now);
                // Cheap ledger/clear checks every tick; expensive world audit stays sampled.
                int ledger=table.builderWorkDone(),clearing=table.builderClearCursor();
                if(ledger>bestLedger[0]||clearing>lastClear[0]){
                    lastProgress[0]=now;lastConstructionTick[0]=tick;
                }
                bestLedger[0]=Math.max(bestLedger[0],ledger);lastClear[0]=Math.max(lastClear[0],clearing);
                if(tick-lastConstructionTick[0]<BuilderCrewRecovery.FLIGHT_GRACE_TICKS
                        &&BuilderCrewRecovery.hasProductiveFlight(level,table))lastProgress[0]=now;
                if(!slow&&tick%1000!=0&&elapsed<LIMIT_MS&&now-lastProgress[0]<stallNanos&&table.phase()!=WorkerPhase.COMPLETE)return;
                int correct=0,accepted=0,physical=0;
                var validSkips=table.builderValidSkipPositions();
                int[] layerCorrect=new int[HEIGHT];
                for(var e:expected){
                    var live=level.getBlockState(e.pos());
                    boolean matched=BuilderPlacementState.matches(live,e.state());
                    if(matched)physical++;
                    else if(validSkips.contains(e.pos())||BuilderValidSkips.physics(live,e.state()))accepted++;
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
                    String outcome=complete?(correct==expected.size()?(omittedCount==0?"PASS":"UNSUPPORTED_REMAINDER"):"MISMATCH"):
                            slow?"LOW_TPS":elapsed>=LIMIT_MS?"TIME_LIMIT":"STALL";
                    System.out.println("[HAND FULL RESULT] outcome="+outcome+" correct="+correct
                            +" physical="+physical+" validSkips="+accepted+" total="+expected.size()+" unsupportedExcluded="+omittedCount+" best="+best[0]+" tick="+tick+" elapsedMs="+elapsed
                            +" completedThroughSourceLayer="+(57+highestComplete)+" highestTouchedSourceLayer="+(57+highestTouched)
                            +" layers="+java.util.Arrays.toString(layerCorrect)+" targets="+java.util.Arrays.toString(perLayer)
                            +" effectiveTPS="+(elapsed>0?tick*1000.0/elapsed:0)+" recentTPS="+watchdog.recentTps()+" lowTpsMs="+watchdog.lowMillis(now)+" ledger="+ledger+" idleMs="+((now-lastProgress[0])/1_000_000)+" problem="+table.problem());
                    var missing=new java.util.TreeMap<String,Integer>();int samples=0;
                    for(var e:expected){
                        var actual=level.getBlockState(e.pos());
                        if(BuilderPlacementState.matches(actual,e.state())||validSkips.contains(e.pos())||BuilderValidSkips.physics(actual,e.state()))continue;
                        missing.merge("layer="+(57+e.pos().getY()-origin.getY())+" "+e.state()+" <- "+actual,1,Integer::sum);
                        if(samples++<24)System.out.println("[HAND FULL MISSING CELL] "+e.pos()+" expected="+e.state()+" actual="+actual);
                    }
                    System.out.println("[HAND FULL MISSING SUMMARY] "+missing);
                    for(var worker:crew)System.out.println("[HAND FULL WORKER] "+worker.blockPosition()+" "+BuilderBuildService.debugStatus(level,worker));
                    if(outcome.equals("PASS"))h.succeed();else h.fail("Full HAND "+outcome+" "+correct+"/"+expected.size());
                }
            });
        }catch(Exception e){h.fail("Full HAND setup: "+e);}
    }
}
