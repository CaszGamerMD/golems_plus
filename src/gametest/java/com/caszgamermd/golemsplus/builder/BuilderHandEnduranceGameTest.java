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

/** Actual normalized HAND layers 57 through 69; eight flying builders, no scheduled pause. */
public final class BuilderHandEnduranceGameTest {
    private static final int W=113,D=142,WORKERS=8;
    private static final String[] PALETTE={
        "minecraft:air","minecraft:deepslate[axis=y]","minecraft:stone",
        "minecraft:deepslate[axis=z]","minecraft:deepslate[axis=x]",
        "minecraft:farmland[moisture=7]","minecraft:grass_block[snowy=false]",
        "minecraft:oxidized_copper_grate[waterlogged=true]",
        "minecraft:verdant_froglight[axis=z]","minecraft:verdant_froglight[axis=x]",
        "minecraft:verdant_froglight[axis=y]","minecraft:dirt",
        "minecraft:waxed_copper_grate[waterlogged=true]","minecraft:moss_block",
        "minecraft:water[level=8]","minecraft:iron_block","minecraft:dripstone_block",
        "minecraft:red_wool","minecraft:orange_wool","minecraft:yellow_wool",
        "minecraft:brown_wool","minecraft:light_gray_terracotta"
    };
    private static final String DATA="H4sIAAAAAAAC/+2aDZPiIAyGTe4WKllvrXr//69eP2zLR4C0ArfjbHbmWh3luZcYQklOpx/7sTczRITNhlf4fkD/jfrAP85fcyC0nlJ4Q4U/U/p2U3pprRDeDeiPXxs4jN9W4f8Atp7SNfMuWbgNcMiD2BY4RkhL4GzNgVgf+AtoNv28VgVOnA/XJnIlmM+yqKWhoTAGqqmctg+ZFdEppi3MprhXkQdwLyGP4SbkUXl6GWHvzQGRx+UdEqlf5e0U+TpumtrGPPm0luJJieV4MmJJnoRYlpcn0pEwT96Qbqkvp1HfKwDv8V0P3S7liffLg+LzWZ448KKzOjpQQHTO90S8CHD+waSJnwNNKQVfo8F4hxqyPJ64/ECjRJxhygEO+yYVV7rwWOIaETwR0MywbgTOpjZjkRuPAVr5/bZGxxbCz8GN9e9oZ7X+LyAI/Lt+WHuAVMT7GgHOyrcueEchxvQxGt0lxiE6U5c2G+nxPKC/pFlEOW7yZYznEYM1dCWC7SfHb8Z7v7OJIc8BMmv2TIR9+tbfK8NziFySGIlaHTHgeRaQT0q3C6pj9snyLGIkC8LmL99vJoxD+zWmMyNpNmWDOm7A7gE+kwJf4akOUhIrANV+IETj7czGn/8+xIFUXt9o1yiRA6JSVYhVgbQDCCYSdybjR+d65YFUxYOJOSVmi67KGDMy8TNaCMjPKcU8uMtf/OeuQqBS1SRSVR633lBd4FUK9POg1I/e9Xz9jgpL8hjiAPTCUxcFaj/1Mwq7iP98P4ryJLSe0jywLE+pvzkgFgaCDCj1Y359hW+nsDBR8CstCByLb4LAj/nPZPJg4F8akGHgn+o5kVSokEvAWG5GGRdWBSoZEOLPfVE/Rq5GDKwXFaeqRJBt9cGUAv4WPlsA6xeTed0FzyHIP8w03eqfUhKz+5WMofyRW+TFr3HQbhm9C687gGvwd5Hnw06gEBMHNceegNM8wl0nUfgyEHcefYHMh2YZ37shTJ7uaY54zu07d+rLHV9CJIeTaEozQLaKFyGKfIjM4Z7OlvGAz3ECH2K+rMceQuswDolMPg515gCaB94uPaORsmEx7mN6hkiZ2ujIYw7Z8z6cDtn7dBGBLZX0rCOzPnzm3D5ZJuGKQX3wvGieCk0qDtdR+mQhyCdavLGMJ/Lh3OS2fc0hUrrE7fDmymHeh+SX9CxipLK+lfP6IFNjyPN8uOGWb/X6kamsE6vPmlizrGwmVPgRLsh9oiBrl537eEnWWUuf3YmEAFf+K32i5LwQo7wZqmd3Tq2XNN1oTHx+JKa7MSjJW5UinudL7sP9hb5Zt0n7fpr2HUPte6LYzf+xm8Z9Zrs66Rp37rXvTXxV5LEW08b9pSe7LLWvCbJt027jtuQyjdckjPdy/eyS3vLi3fNNe/UtKDGsKjCXutnu7/8DgYv7O64+AAA=";
    private static final int HEIGHT=23;
    private record Expected(BlockPos pos,BlockState state){}
    private static boolean excluded(String state){
        String id=BuilderMultiblock.blockId(state);
        return id.equals("minecraft:air")||id.equals("minecraft:cave_air")||id.equals("minecraft:void_air");
    }
    private static void loadLayer(List<LitematicFileReader.Block> cells,BlockPos origin,
            String[] palette,byte[] indexes,int start){
        for(int i=0;i<indexes.length;i++){
            String raw=palette[indexes[i]&255];
            if(excluded(raw))continue;
            BlockPos at=origin.offset(i%W,start+i/(W*D),(i/W)%D);
            cells.add(new LitematicFileReader.Block(at.getX(),at.getY(),at.getZ(),raw));
        }
    }
    @GameTest(structure="golems_plus_gametest:matrix_arena",maxTicks=1000000000,skyAccess=true)
    public void buildsHandUntilStalled(GameTestHelper h){
        var level=h.getLevel();
        BlockPos origin=new BlockPos(2048,-48,2048);
        BlockPos depot=origin.offset(-5,0,71),station=depot.west();
        var cells=new ArrayList<LitematicFileReader.Block>();
        var site=BuilderPlacementSnapshot.worldSpaceSite();
        try{
            byte[] floor;
            try(var in=new GZIPInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(DATA)))){
                floor=in.readAllBytes();
            }
            loadLayer(cells,origin,PALETTE,floor,0);
            if(cells.size()!=10286)throw new IllegalStateException("Wrong source floor count");
            byte[] payload;
            try(var resource=BuilderHandEnduranceGameTest.class.getResourceAsStream("/golems_plus_hand/upper-58-69.b64")){
                if(resource==null)throw new IllegalStateException("Missing original upper fixture");
                try(var in=new GZIPInputStream(new ByteArrayInputStream(Base64.getMimeDecoder().decode(resource.readAllBytes())))){
                    payload=in.readAllBytes();
                }
            }
            String hash=java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(payload));
            if(!hash.equals("9ed42b762b2ca4b71f38970bab35039e47e3414b2da7a5d900ec174b7d47bf5e"))
                throw new IllegalStateException("Original upper fixture digest mismatch: "+hash);
            int sep=0;while(sep+1<payload.length&&(payload[sep]!=10||payload[sep+1]!=10))sep++;
            String[] palette=new String(payload,0,sep,java.nio.charset.StandardCharsets.UTF_8).split("\n");
            byte[] upper=java.util.Arrays.copyOfRange(payload,sep+2,payload.length);
            if(upper.length!=W*D*12||palette.length!=160)throw new IllegalStateException("Incorrect upper dimensions");
            for(int i=W*D;i<upper.length;i++)upper[i]^=upper[i-W*D];
            loadLayer(cells,origin,palette,upper,1);
            if(cells.size()!=36720)throw new IllegalStateException("Wrong occupied count "+cells.size());
            // Original unmodified layers 70..79, with absent mod cells left
            // in the snapshot so the production skip policy handles them.
            byte[] extension;
            try(var resource=BuilderHandEnduranceGameTest.class.getResourceAsStream("/golems_plus_hand/upper-70-79.b64")){
                if(resource==null)throw new IllegalStateException("Missing extension fixture");
                try(var in=new GZIPInputStream(new ByteArrayInputStream(Base64.getMimeDecoder().decode(resource.readAllBytes())))){
                    extension=in.readAllBytes();
                }
            }
            String extensionHash=java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(extension));
            if(!extensionHash.equals("5213508b8f67418ead0fa285e18f83eeed213504e577fafeca93d04a0c458dbc"))
                throw new IllegalStateException("Extension digest mismatch");
            int end=0;while(end+1<extension.length&&(extension[end]!=10||extension[end+1]!=10))end++;
            String[] extPalette=new String(extension,0,end,java.nio.charset.StandardCharsets.UTF_8).split("\n");
            byte[] ext=java.util.Arrays.copyOfRange(extension,end+2,extension.length);
            if(ext.length!=W*D*10||extPalette.length!=36)throw new IllegalStateException("Extension dimensions");
            for(int i=W*D;i<ext.length;i++)ext[i]^=ext[i-W*D];
            loadLayer(cells,origin,extPalette,ext,13);
            if(cells.size()!=56645)throw new IllegalStateException("Wrong expanded occupied count "+cells.size());
            // Use production planning rules for every naturally skipped cell.
            // Do not silently remove obtainable unsupported blocks.
            var omitted=new java.util.TreeMap<String,Integer>();
            var sourceCells=new ArrayList<>(cells);
            var plan=BuilderConstructionPlan.create(BuilderPlacementSnapshot.decode(
                    BuilderPlacementSnapshot.encode("HAND endurance",cells,List.of())),site,true);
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
            for(var b:BuilderHopperMarkers.replace(cells)){
                BlockPos at=new BlockPos(b.x(),b.y(),b.z());
                if(ignoredPositions.contains(at)){ignored++;ignoredTypes.merge(BuilderMultiblock.blockId(b.state()),1,Integer::sum);continue;}
                var want=BuilderBlockResolver.expectedState(b.state(),site.rotation(),site.mirror());
                if(want==null)throw new IllegalStateException("Cannot score supported cell "+b.state());
                if(BuilderPlacementState.optionalWaterFlow(want)){flow++;continue;}
                expected.add(new Expected(at,want));
                perLayer[at.getY()-origin.getY()]++;
            }
            System.out.println("[HAND ENDURANCE IMPORT] originalOccupied=61743 deferredFieldCrops=5059 absentOreGrowth=39"
                    +" imported="+sourceCells.size()+" unsupportedExcluded="+omitted+" optionalFlow="+flow+" ignored="+ignored
                    +" scored="+expected.size()+" layerTargets="+java.util.Arrays.toString(perLayer)
                    +" ignorePlants=true ignoredTypes="+ignoredTypes);
            level.getChunkSource().addTicketWithRadius(TicketType.FORCED,
                    new ChunkPos((origin.getX()+W/2)>>4,(origin.getZ()+D/2)>>4),7);
            for(int cx=(origin.getX()-12)>>4;cx<=(origin.getX()+W+12)>>4;cx++)
                for(int cz=(origin.getZ()-12)>>4;cz<=(origin.getZ()+D+12)>>4;cz++)level.getChunk(cx,cz);
            for(int x=-12;x<W+12;x++)for(int z=-10;z<D+10;z++){
                level.setBlock(origin.offset(x,-1,z),Blocks.STONE.defaultBlockState(),2);
                for(int y=0;y<=HEIGHT+3;y++){
                    BlockPos at=origin.offset(x,y,z);
                    if(!level.getBlockState(at).isAir())level.setBlock(at,Blocks.AIR.defaultBlockState(),2);
                }
            }
            BlockPos sentinel=origin.offset(49,0,8),lower=sentinel.below();
            if(floor[8*W+49]!=0)throw new IllegalStateException("Protected air overlaps floor");
            level.setBlock(sentinel,Blocks.GOLD_BLOCK.defaultBlockState(),3);
            level.setBlock(lower,Blocks.BEDROCK.defaultBlockState(),3);
            cells.add(new LitematicFileReader.Block(lower.getX(),lower.getY(),lower.getZ(),"minecraft:deepslate[axis=y]"));
            byte[] bytes=BuilderPlacementSnapshot.encode("HAND endurance",cells,List.of());
            var finalPlan=BuilderConstructionPlan.create(BuilderPlacementSnapshot.decode(bytes),site,true);
            level.setBlock(station,WorksiteContent.BUILDER_TABLE.defaultBlockState(),3);
            level.setBlock(depot,WorksiteContent.CREATIVE_CRATE.defaultBlockState(),3);
            if(!(level.getBlockEntity(station) instanceof WorkerStationBlockEntity table)){h.fail("Missing planner");return;}
            var owner=h.makeMockServerPlayerInLevel();owner.setPos(station.getX()+.5,station.getY(),station.getZ()+2.5);
            UUID id=owner.getUUID();
            var folder=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("golems_plus").resolve("schematics");
            Files.createDirectories(folder);
            String file="placed-hand-endurance-"+UUID.randomUUID()+".gpb";Files.write(folder.resolve(file),bytes);
            if(!table.claimIfUnowned(id)||!table.setCrewTarget(id,WORKERS)
                    ||!table.setPlacedBuilderPlan(id,file,"HAND endurance",origin,0,0,finalPlan.steps().size(),0)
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
            long started=System.nanoTime();
            var watchdog=new BuilderTpsWatchdog(h.getTick(),started);
            int[] best={0},bestLedger={0},lastClear={0};
            long[] lastProgress={started},lastConstructionTick={h.getTick()};
            final long stallNanos=300_000_000_000L;
            System.out.println("[HAND ENDURANCE START] workers="+WORKERS+" expected="+expected.size()
                    +" sourceLayers=57..79 steps="+finalPlan.steps().size());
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
                if(!slow&&tick%400!=0&&elapsed<1500000&&now-lastProgress[0]<stallNanos&&table.phase()!=WorkerPhase.COMPLETE)return;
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
                    h.fail("HAND protection violation");return;
                }
                if(tick%2000==0)System.out.println("[HAND ENDURANCE PROGRESS] tick="+tick+" ms="+elapsed
                        +" effectiveTPS="+(elapsed>0?tick*1000.0/elapsed:0)+" correct="+correct+" physical="+physical+" validSkips="+accepted+" best="+best[0]+" ledger="+ledger+" cursor="+table.builderCursor()
                        +" completedThroughOffset="+highestComplete+" highestTouchedOffset="+highestTouched
                        +" layers="+java.util.Arrays.toString(layerCorrect)+" problem="+table.problem());
                boolean complete=table.phase()==WorkerPhase.COMPLETE;
                if(complete||slow||elapsed>=1500000||now-lastProgress[0]>=stallNanos){
                    String outcome=complete?(correct==expected.size()?"PASS":"MISMATCH"):
                            slow?"LOW_TPS":elapsed>=1500000?"TIME_LIMIT":"STALL";
                    System.out.println("[HAND ENDURANCE RESULT] outcome="+outcome+" correct="+correct
                            +" physical="+physical+" validSkips="+accepted+" total="+expected.size()+" best="+best[0]+" tick="+tick+" elapsedMs="+elapsed
                            +" completedThroughSourceLayer="+(57+highestComplete)+" highestTouchedSourceLayer="+(57+highestTouched)
                            +" layers="+java.util.Arrays.toString(layerCorrect)+" targets="+java.util.Arrays.toString(perLayer)
                            +" effectiveTPS="+(elapsed>0?tick*1000.0/elapsed:0)+" recentTPS="+watchdog.recentTps()+" lowTpsMs="+watchdog.lowMillis(now)+" ledger="+ledger+" idleMs="+((now-lastProgress[0])/1_000_000)+" problem="+table.problem());
                    var missing=new java.util.TreeMap<String,Integer>();int samples=0;
                    for(var e:expected){
                        var actual=level.getBlockState(e.pos());
                        if(BuilderPlacementState.matches(actual,e.state())||validSkips.contains(e.pos())||BuilderValidSkips.physics(actual,e.state()))continue;
                        missing.merge("layer="+(57+e.pos().getY()-origin.getY())+" "+e.state()+" <- "+actual,1,Integer::sum);
                        if(samples++<24)System.out.println("[HAND ENDURANCE MISSING CELL] "+e.pos()+" expected="+e.state()+" actual="+actual);
                    }
                    System.out.println("[HAND ENDURANCE MISSING SUMMARY] "+missing);
                    for(var worker:crew)System.out.println("[HAND ENDURANCE WORKER] "+worker.blockPosition()+" "+BuilderBuildService.debugStatus(level,worker));
                    if(outcome.equals("PASS"))h.succeed();else h.fail("HAND endurance "+outcome+" "+correct+"/"+expected.size());
                }
            });
        }catch(Exception e){h.fail("HAND endurance setup: "+e);}
    }
}
