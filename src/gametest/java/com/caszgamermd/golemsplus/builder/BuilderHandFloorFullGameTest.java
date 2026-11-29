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

/** Original HAND raw region layer 57, x fastest then z, 113 x 142.
 * All floor states preserved. Air omitted; no upper tower or basement
 * geometry included except one protected lower-layer scope probe.
 * Physical construction uses eight actual flying builders and a creative depot. */
public final class BuilderHandFloorFullGameTest {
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
    private record Expected(BlockPos pos,BlockState state){}
    @GameTest(structure="golems_plus_gametest:matrix_arena",maxTicks=1000000000,skyAccess=true)
    public void buildsOriginalHandFarmlandFloor(GameTestHelper h){
        var level=h.getLevel();
        BlockPos origin=new BlockPos(2048,-48,2048);
        BlockPos depot=origin.offset(-5,0,71), station=depot.west();
        var cells=new ArrayList<LitematicFileReader.Block>();
        var expected=new ArrayList<Expected>();
        var unsupported=new java.util.TreeMap<String,Integer>();
        var site=BuilderPlacementSnapshot.worldSpaceSite();
        try{
            byte[] layer;
            try(var in=new GZIPInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(DATA)))){
                layer=in.readAllBytes();
            }
            if(layer.length!=W*D)throw new IllegalStateException("Invalid HAND floor dimensions");
            int farmland=0,flow=0;
            for(int i=0;i<layer.length;i++){
                int k=layer[i]&255;if(k==0)continue;
                BlockPos at=origin.offset(i%W,0,i/W);
                String raw=PALETTE[k];
                cells.add(new LitematicFileReader.Block(at.getX(),at.getY(),at.getZ(),raw));
                if(k==5)farmland++; // keep original farmland for scoped verification
                if(k==14){flow++;continue;}
                var want=BuilderBlockResolver.expectedState(raw,site.rotation(),site.mirror());
                if(want==null)unsupported.merge(raw,1,Integer::sum);
                else expected.add(new Expected(at,want));
            }
            if(cells.size()!=10286||farmland!=5064||flow!=70||!unsupported.isEmpty())
                throw new IllegalStateException("Floor count or unsupported states: "+cells.size()+" farmland="+farmland+" flow="+flow+" unsupported="+unsupported);
            System.out.println("[HAND FLOOR IMPORT] source="+cells.size()+" farmlandAsDirt="+farmland
                    +" optionalFlow="+flow+" target="+expected.size());
            // Empty flat arena and existing support under selected starting Y.
            // Nothing in the scored floor is prebuilt.
            level.getChunkSource().addTicketWithRadius(TicketType.FORCED,
                    new ChunkPos((origin.getX()+W/2)>>4,(origin.getZ()+D/2)>>4),7);
            for(int cx=(origin.getX()-12)>>4;cx<=(origin.getX()+W+12)>>4;cx++)
                for(int cz=(origin.getZ()-12)>>4;cz<=(origin.getZ()+D+12)>>4;cz++)
                    level.getChunk(cx,cz);
            for(int x=-12;x<W+12;x++)for(int z=-10;z<D+10;z++){
                level.setBlock(origin.offset(x,-1,z),Blocks.STONE.defaultBlockState(),2);
                for(int y=0;y<=4;y++){
                    BlockPos at=origin.offset(x,y,z);
                    if(!level.getBlockState(at).isAir())level.setBlock(at,Blocks.AIR.defaultBlockState(),2);
                }
            }
            BlockPos sentinel=origin.offset(49,0,8),lower=origin.offset(49,-1,8);
            if(layer[8*W+49]!=0)throw new IllegalStateException("Protected air probe overlaps floor");
            level.setBlock(sentinel,Blocks.GOLD_BLOCK.defaultBlockState(),3);
            level.setBlock(lower,Blocks.BEDROCK.defaultBlockState(),3);
            cells.add(new LitematicFileReader.Block(lower.getX(),lower.getY(),lower.getZ(),"minecraft:deepslate[axis=y]"));
            level.setBlock(station,WorksiteContent.BUILDER_TABLE.defaultBlockState(),3);
            level.setBlock(depot,WorksiteContent.CREATIVE_CRATE.defaultBlockState(),3);
            if(!(level.getBlockEntity(station) instanceof WorkerStationBlockEntity table)){
                h.fail("HAND floor Planner missing");return;
            }
            var owner=h.makeMockServerPlayerInLevel();
            owner.setPos(station.getX()+.5,station.getY(),station.getZ()+2.5);
            UUID id=owner.getUUID();
            var bytes=BuilderPlacementSnapshot.encode("HAND exact farmland floor",cells,List.of());
            var plan=BuilderConstructionPlan.create(BuilderPlacementSnapshot.decode(bytes),site);
            if(!plan.unsupported().isEmpty())throw new IllegalStateException("Unsupported floor plan: "+plan.unsupported());
            var folder=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("golems_plus").resolve("schematics");
            Files.createDirectories(folder);
            String file="placed-hand-full-floor-"+UUID.randomUUID()+".gpb";
            Files.write(folder.resolve(file),bytes);
            if(!table.claimIfUnowned(id)||!table.setCrewTarget(id,WORKERS)
                    ||!table.setPlacedBuilderPlan(id,file,"HAND exact farmland floor",origin,0,0,plan.steps().size(),0)
                    ||!table.setBuilderStartY(id,origin.getY())
                    ||!table.setBuilderHeightMode(id,BuilderMaterialRules.FROM_Y_UP)
                    ||!table.setBuilderMaterialStorage(id,depot)){
                h.fail("HAND floor job configuration refused");return;
            }
            table.setBuilderMaterialsForFile(file,plan.required());
            if(!BuilderSupplyInventory.creativeSupply(table)){h.fail("Creative depot missing");return;}
            var crew=new ArrayList<BuilderGolem>();
            for(int i=0;i<WORKERS;i++){
                BlockPos spawn=station.offset(-2+i%2,0,-4+i/2);
                var worker=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,level);
                worker.setPos(spawn.getX()+.5,spawn.getY(),spawn.getZ()+.5);
                worker.assign(station,id);level.addFreshEntity(worker);
                if(!table.registerBuilderWorker(worker.getUUID())){h.fail("Cannot register crew "+i);return;}
                crew.add(worker);
            }
            if(!table.startPlacedBuilder(id)){h.fail("HAND floor start refused");return;}
            UUID job=table.activeOrder();
            long started=System.nanoTime();
            int[] stage={0},best={0},pausedCount={0},pausedCursor={0};
            var pausedStates=new BlockState[expected.size()];
            var pausedCompleted=new java.util.BitSet(plan.steps().size());
            int[] pausedLedgerCount={0};
            long[] lastProgress={h.getTick()},parkedAt={-1},pauseAt={-1};
            System.out.println("[HAND FLOOR START] workers="+WORKERS+" y="+origin.getY()+" expected="+expected.size()+" steps="+plan.steps().size());
            h.startSequence().thenExecuteFor(100000000,()->{
                long tick=h.getTick();
                long elapsed=(System.nanoTime()-started)/1_000_000;
                if(tick%20!=0&&elapsed<1500000)return;
                int correct=0;
                for(var e:expected)if(BuilderPlacementState.matches(level.getBlockState(e.pos()),e.state()))correct++;
                if(correct>best[0]){best[0]=correct;lastProgress[0]=tick;}
                if(!level.getBlockState(sentinel).is(Blocks.GOLD_BLOCK)||!level.getBlockState(lower).is(Blocks.BEDROCK)){
                    h.fail("HAND floor changed protected air or basement");return;
                }
                if(stage[0]==0&&correct>=5000&&correct<expected.size()){
                    pausedCount[0]=correct;pausedCursor[0]=table.builderCursor();
                    for(int i=0;i<expected.size();i++)pausedStates[i]=level.getBlockState(expected.get(i).pos());
                    for(int i=0;i<plan.steps().size();i++)if(table.builderStepCompletedForMaterials(i))pausedCompleted.set(i);
                    pausedLedgerCount[0]=pausedCompleted.cardinality();
                    table.setPhase(WorkerPhase.PAUSED);stage[0]=1;pauseAt[0]=tick;
                    System.out.println("[HAND FLOOR PAUSE] correct="+correct+" tick="+tick+" completedIndices="+pausedLedgerCount[0]);
                }else if(stage[0]==1){
                    if(!job.equals(table.activeOrder())||table.builderCursor()!=pausedCursor[0]
                            ||table.phase()!=WorkerPhase.PAUSED){
                        h.fail("HAND floor pause lost job or construction progress");return;
                    }
                    for(int i=0;i<plan.steps().size();i++){
                        if(pausedCompleted.get(i)!=table.builderStepCompletedForMaterials(i)){
                            System.out.println("[HAND PAUSE LEDGER CHANGE] index="+i+" step="+plan.steps().get(i));
                            h.fail("Builder advanced or reopened a completion index while paused");return;
                        }
                    }
                    if(BuilderBuildService.canResumePausedBuild(level,table)){
                        if(parkedAt[0]<0)parkedAt[0]=tick;
                        if(tick-parkedAt[0]>=40){
                            if(correct!=pausedCount[0]){
                                // Compare actual before/after cell states, not just counts.
                                // Preserve strict physical validation until the cause is known.
                                var transitions=new java.util.TreeMap<String,Integer>();
                                int lost=0,gained=0,changed=0;
                                for(int i=0;i<expected.size();i++){
                                    var e=expected.get(i);
                                    var before=pausedStates[i];
                                    var after=level.getBlockState(e.pos());
                                    if(before.equals(after))continue;
                                    boolean was=BuilderPlacementState.matches(before,e.state());
                                    boolean is=BuilderPlacementState.matches(after,e.state());
                                    if(was&&!is)lost++;
                                    if(!was&&is)gained++;
                                    String key=e.state()+" | "+before+" -> "+after;
                                    transitions.merge(key,1,Integer::sum);
                                    if(changed++<32)System.out.println("[HAND PAUSE CELL CHANGE] pos="+e.pos()
                                            +" expected="+e.state()+" before="+before+" after="+after
                                            +" wasMatching="+was+" nowMatching="+is);
                                }
                                System.out.println("[HAND PAUSE DIAGNOSIS] before="+pausedCount[0]+" after="+correct
                                        +" lost="+lost+" gained="+gained+" changed="+changed
                                        +" ledgerUnchanged="+pausedLedgerCount[0]+" transitions="+transitions);
                                for(var worker:crew)System.out.println("[HAND PAUSE CREW] id="+worker.getUUID()
                                        +" pos="+worker.blockPosition()+" empty="+worker.isEmpty()
                                        +" box="+worker.hasSupplyBox()+" gravityFree="+worker.isNoGravity());
                                h.fail("Paused floor changed physical completion; see cell-level diagnostics");return;
                            }
                            table.setPhase(WorkerPhase.WORKING);stage[0]=2;lastProgress[0]=tick;
                            System.out.println("[HAND FLOOR RESUME] correct="+correct+" tick="+tick+" recallTicks="+(tick-pauseAt[0]));
                        }
                    }else parkedAt[0]=-1;
                }
                if(tick%400==0)System.out.println("[HAND FLOOR PROGRESS] tick="+tick+" ms="+elapsed+" correct="+correct
                        +" best="+best[0]+" stage="+stage[0]+" cursor="+table.builderCursor()+" clearing="+table.builderClearCursor()+" problem="+table.problem()
                        +(stage[0]==1?" recallBlocker="+BuilderBuildService.pausedCrewBlocker(level,table)
                                +" shipment="+(table.supplyRequest()!=null)+" cancel="+table.builderCancelShipment():""));
                if(table.phase()==WorkerPhase.COMPLETE){
                    System.out.println("[HAND FLOOR RESULT] outcome="+(correct==expected.size()&&stage[0]==2?"PASS":"MISMATCH")
                            +" correct="+correct+" expected="+expected.size()+" elapsedMs="+elapsed+" stage="+stage[0]);
                    if(correct!=expected.size()||stage[0]!=2){h.fail("Floor mismatch or missed recall checkpoint");return;}
                    h.succeed();return;
                }
                if(elapsed>=1500000||stage[0]==1&&tick-pauseAt[0]>=6000
                        ||stage[0]!=1&&tick-lastProgress[0]>=6000){
                    System.out.println("[HAND FLOOR RESULT] outcome=STOP correct="+correct+" expected="+expected.size()
                            +" best="+best[0]+" stage="+stage[0]+" elapsedMs="+elapsed+" problem="+table.problem());
                    for(var worker:crew)System.out.println("[HAND FLOOR WORKER] "+worker.blockPosition()+" "+BuilderBuildService.debugStatus(level,worker));
                    h.fail("HAND floor reached time or progress limit");return;
                }
            });
        }catch(Exception e){h.fail("HAND floor setup failed: "+e);}
    }
}
