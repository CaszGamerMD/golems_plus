package com.caszgamermd.golemsplus.builder;

import com.caszgamermd.golemsplus.world.WorksiteContent;
import com.caszgamermd.golemsplus.world.WorkerStationBlockEntity;
import com.caszgamermd.golemsplus.worker.WorkerPhase;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.server.level.TicketType;

/** Reproduce the two exact missing HAND slab targets in their original
 * local schematic geometry. Surroundings are seeded, never the targets.
 * This is a focused reproduction, not proof of a complete 41-layer build. */
public final class BuilderHandSlabRecoveryGameTest {
    @GameTest(structure="golems_plus_gametest:matrix_arena",maxTicks=9000,skyAccess=true)
    public void buildsExactMissingHandSlabs(GameTestHelper h){
        var level=h.getLevel();
        BlockPos origin=new BlockPos(2048,-48,2048);
        BlockPos a=origin.offset(61,40,113),b=origin.offset(56,40,114);
        BlockPos depot=origin.offset(-5,0,71),station=depot.west();
        var site=BuilderPlacementSnapshot.worldSpaceSite();
        try{
            var source=LitematicFileReader.readSolids(Path.of(System.getenv("HAND_SCHEMATIC")));
            level.getChunkSource().addTicketWithRadius(TicketType.FORCED,new ChunkPos(a.getX()>>4,a.getZ()>>4),7);
            for(int x=40;x<=77;x++)for(int z=97;z<=130;z++)
                for(int y=26;y<=47;y++)level.setBlock(origin.offset(x,y,z),Blocks.AIR.defaultBlockState(),2);
            var targets=new ArrayList<LitematicFileReader.Block>();
            var expected=new HashMap<BlockPos,BlockState>();
            int seeded=0;
            var sorted=new ArrayList<>(source.blocks());
            sorted.sort(Comparator.comparingInt(LitematicFileReader.Block::y));
            for(var cell:sorted){
                int x=cell.x()-1,y=cell.y()+65,z=cell.z()+79;
                if(x<40||x>77||z<97||z>130||y<26||y>40)continue;
                BlockPos pos=origin.offset(x,y,z);
                var want=BuilderBlockResolver.expectedState(cell.state(),site.rotation(),site.mirror());
                if(pos.equals(a)||pos.equals(b)){
                    if(want==null)throw new IllegalStateException("Original slab state unresolved "+cell);
                    targets.add(new LitematicFileReader.Block(pos.getX(),pos.getY(),pos.getZ(),cell.state()));
                    expected.put(pos,want);continue;
                }
                if(want==null||BuilderNaturalTargets.skip(cell.state())||BuilderVegetation.ignoreSchematicState(cell.state())
                        ||BuilderPlacementState.optionalWaterFlow(want))continue;
                level.setBlock(pos,want,2);seeded++;
            }
            if(targets.size()!=2||!expected.get(a).is(Blocks.PALE_OAK_SLAB)||!expected.get(b).is(Blocks.STONE_SLAB))
                throw new IllegalStateException("Original HAND slab coordinates mismatch");
            for(BlockPos pos:expected.keySet())level.setBlock(pos,Blocks.AIR.defaultBlockState(),2);
            level.setBlock(station,WorksiteContent.BUILDER_TABLE.defaultBlockState(),3);
            level.setBlock(depot,WorksiteContent.CREATIVE_CRATE.defaultBlockState(),3);
            if(!(level.getBlockEntity(station) instanceof WorkerStationBlockEntity table)){h.fail("Missing planner");return;}
            var owner=h.makeMockServerPlayerInLevel();owner.setPos(station.getX()+.5,station.getY(),station.getZ()+2.5);
            UUID id=owner.getUUID();
            byte[] bytes=BuilderPlacementSnapshot.encode("HAND two missing slabs",targets,List.of());
            var plan=BuilderConstructionPlan.create(BuilderPlacementSnapshot.decode(bytes),site,true);
            var folder=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("golems_plus").resolve("schematics");
            Files.createDirectories(folder);
            String file="placed-hand-slabs-"+UUID.randomUUID()+".gpb";Files.write(folder.resolve(file),bytes);
            if(!table.claimIfUnowned(id)||!table.setCrewTarget(id,2)
                    ||!table.setPlacedBuilderPlan(id,file,"HAND slab reproduction",origin,0,0,plan.steps().size(),plan.unsupported().size())
                    ||!table.setBuilderMaterialStorage(id,depot)){h.fail("Configuration refused");return;}
            table.setBuilderMaterialsForFile(file,plan.required());
            var crew=new ArrayList<BuilderGolem>();
            for(int i=0;i<2;i++){
                var spawn=station.offset(-2+i,0,-4);
                var worker=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,level);
                worker.setPos(spawn.getX()+.5,spawn.getY(),spawn.getZ()+.5);
                worker.assign(station,id);level.addFreshEntity(worker);
                if(!table.registerBuilderWorker(worker.getUUID())){h.fail("Crew refused");return;}
                crew.add(worker);
            }
            if(!table.startPlacedBuilder(id)){h.fail("Start refused");return;}
            System.out.println("[HAND SLAB START] seeded="+seeded+" targets="+expected+" belowA="+level.getBlockState(a.below())+" belowB="+level.getBlockState(b.below()));
            h.onEachTick(()->{
                boolean first=BuilderPlacementState.matches(level.getBlockState(a),expected.get(a));
                boolean second=BuilderPlacementState.matches(level.getBlockState(b),expected.get(b));
                if(first&&second&&table.phase()==WorkerPhase.COMPLETE){
                    System.out.println("[HAND SLAB PASS] both exact states physically placed tick="+h.getTick());h.succeed();return;
                }
                if(h.getTick()%400==0){
                    System.out.println("[HAND SLAB PROGRESS] tick="+h.getTick()+" first="+first+" second="+second+" problem="+table.problem());
                    for(var w:crew)System.out.println("[HAND SLAB WORKER] "+w.position()+" "+BuilderFlight.traceStatus(w)+" "+BuilderBuildService.debugStatus(level,w));
                }
                if(h.getTick()>=8800){
                    BuilderTrace.dump(level,table,"HAND slab reproduction stall");
                    h.fail("HAND slab reproduction incomplete first="+first+" second="+second+" problem="+table.problem());
                }
            });
        }catch(Exception e){h.fail("HAND slab setup "+e);}
    }
    @GameTest(maxTicks=100,skyAccess=true)
    public void hopperCannotExtractConstructionPouch(GameTestHelper h){
        var level=h.getLevel();
        h.setBlock(2,2,2,Blocks.HOPPER);
        var at=h.absolutePos(new BlockPos(2,2,2));
        var worker=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,level);
        worker.setNoAi(true);
        worker.setPos(at.getX()+.5,at.getY()+1,at.getZ()+.5);
        worker.setItem(0,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE_SLAB,16));
        level.addFreshEntity(worker);
        h.onEachTick(()->{
            if(h.getTick()<40)return;
            if(worker.carriedCount(net.minecraft.world.item.Items.STONE_SLAB)!=16
                    ||!(level.getBlockEntity(at) instanceof net.minecraft.world.Container hopper)
                    ||!hopper.isEmpty()){
                h.fail("Hopper extracted a construction material from a flying hat");return;
            }
            System.out.println("[HAND HOPPER POUCH PASS] all 16 slabs protected from real hopper ticks");
            worker.discard();h.succeed();
        });
    }
}
