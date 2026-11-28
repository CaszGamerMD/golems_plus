package com.caszgamermd.golemsplus.builder;

import com.caszgamermd.golemsplus.world.WorksiteContent;
import com.caszgamermd.golemsplus.world.WorkerStationBlockEntity;
import com.caszgamermd.golemsplus.worker.WorkerPhase;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.server.level.TicketType;

/** Exact 8x4x8 tower excerpt from arm 4_a(1).litematic.
 * Raw region array indices x=40..47, y=159..162, z=24..31
 * (x fastest, then z, then y). This is not the entire HAND.
 * Rebase coordinates only; preserve the original stone/moss/air pattern.
 */
public final class BuilderHandSectionGameTest {
    private static final String LAYER="1111111111111111111111111111111111111111000000010000222222220000";
    private static final int EXPECTED=147, STOCK=320;
    private record Target(BlockPos pos,Block block){}
    private static int stockCount(Container stock){
        int count=0;
        for(int i=0;i<stock.getContainerSize();i++){
            var item=stock.getItem(i);
            if(item.is(Items.STONE)||item.is(Items.MOSS_BLOCK))count+=item.getCount();
        }
        return count;
    }
    private static int cargo(List<BuilderGolem> crew){
        int n=0;
        for(var worker:crew)n+=worker.carriedCount(Items.STONE)+worker.carriedCount(Items.MOSS_BLOCK);
        return n;
    }
    @GameTest(structure="golems_plus_gametest:dome_arena",maxTicks=6000,skyAccess=true)
    public void handTowerExcerptWithFourBuildersAndRecall(GameTestHelper h){
        var level=h.getLevel();
        for(int x=2;x<=27;x++)for(int z=2;z<=25;z++){
            h.setBlock(x,1,z,Blocks.STONE);
            for(int y=2;y<=8;y++)h.setBlock(x,y,z,Blocks.AIR);
        }
        h.setBlock(4,2,4,WorksiteContent.BUILDER_TABLE);
        h.setBlock(5,2,4,Blocks.CHEST);
        BlockPos station=h.absolutePos(new BlockPos(4,2,4));
        BlockPos depot=h.absolutePos(new BlockPos(5,2,4));
        level.getChunkSource().addTicketWithRadius(TicketType.FORCED,
                new ChunkPos(station.getX()>>4,station.getZ()>>4),3);
        if(!(level.getBlockEntity(station) instanceof WorkerStationBlockEntity table)
                ||!(level.getBlockEntity(depot) instanceof Container stock)){
            h.fail("Missing HAND fixture Planner or OnSite");return;
        }
        for(int i=0;i<4;i++)stock.setItem(i,new ItemStack(Items.STONE,64));
        stock.setItem(4,new ItemStack(Items.MOSS_BLOCK,64));
        stock.setItem(5,new ItemStack(Items.SCAFFOLDING,64));
        stock.setItem(6,new ItemStack(WorksiteContent.GRAPPLE_HOOK));
        stock.setItem(7,new ItemStack(Items.BUCKET));
        var cells=new ArrayList<LitematicFileReader.Block>();
        var excluded=new ArrayList<BlockPos>();
        var targets=new ArrayList<Target>();
        for(int y=0;y<4;y++)for(int i=0;i<64;i++){
            char c=LAYER.charAt(i);
            if(c=='0')continue; // exact source air omitted
            int x=12+i%8,z=12+i/8;
            BlockPos pos=h.absolutePos(new BlockPos(x,2+y,z));
            cells.add(new LitematicFileReader.Block(pos.getX(),pos.getY(),pos.getZ(),
                    c=='1'?"minecraft:stone":"minecraft:moss_block"));
            if(y==0){
                h.setBlock(x,2,z,Blocks.COBBLESTONE);
                excluded.add(pos);
            }else targets.add(new Target(pos,c=='1'?Blocks.STONE:Blocks.MOSS_BLOCK));
        }
        // Actual air cell in the source excerpt; foreign terrain must survive.
        if(LAYER.charAt(63)!='0'||cells.size()!=196||targets.size()!=EXPECTED){
            h.fail("HAND excerpt geometry invalid");return;
        }
        h.setBlock(19,4,19,Blocks.GOLD_BLOCK);
        BlockPos sentinel=h.absolutePos(new BlockPos(19,4,19));
        var owner=h.makeMockServerPlayerInLevel().getUUID();
        try{
            var snapshot=BuilderPlacementSnapshot.encode("HAND tower excerpt",cells,List.of());
            var plan=BuilderConstructionPlan.create(BuilderPlacementSnapshot.decode(snapshot),BuilderPlacementSnapshot.worldSpaceSite());
            var folder=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("golems_plus").resolve("schematics");
            Files.createDirectories(folder);
            String file="placed-hand-section-"+UUID.randomUUID()+".gpb";
            Files.write(folder.resolve(file),snapshot);
            int startY=h.absolutePos(new BlockPos(12,3,12)).getY();
            if(!plan.unsupported().isEmpty()||!table.claimIfUnowned(owner)||!table.setCrewTarget(owner,4)
                    ||!table.setPlacedBuilderPlan(owner,file,"HAND tower excerpt",station,0,0,plan.steps().size(),plan.unsupported().size())
                    ||!table.setBuilderStartY(owner,startY)
                    ||!table.setBuilderHeightMode(owner,BuilderMaterialRules.FROM_Y_UP)
                    ||!table.setBuilderMaterialStorage(owner,depot)){
                h.fail("HAND excerpt plan refused");return;
            }
            table.setBuilderMaterialsForFile(file,plan.required());
            var crew=new ArrayList<BuilderGolem>();
            for(int i=0;i<4;i++){
                BlockPos spawn=h.absolutePos(new BlockPos(7+i,2,4));
                var worker=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,level);
                worker.setPos(spawn.getX()+.5,spawn.getY(),spawn.getZ()+.5);
                worker.assign(station,owner);level.addFreshEntity(worker);
                if(!table.registerBuilderWorker(worker.getUUID())){
                    h.fail("HAND fixture crew refused");return;
                }
                crew.add(worker);
            }
            if(!table.startPlacedBuilder(owner)){h.fail("HAND job refused start");return;}
            UUID job=table.activeOrder();
            int[] stage={0},pausedBuilt={0},pausedCursor={0};
            long[] parkedAt={-1},lastProgress={0};
            int[] lastBuilt={0};
            h.onEachTick(()->{
                int built=(int)targets.stream().filter(t->level.getBlockState(t.pos()).is(t.block())).count();
                int carried=cargo(crew);
                if(built!=lastBuilt[0]){lastBuilt[0]=built;lastProgress[0]=h.getTick();}
                if(!level.getBlockState(sentinel).is(Blocks.GOLD_BLOCK)
                        ||excluded.stream().anyMatch(p->!level.getBlockState(p).is(Blocks.COBBLESTONE))){
                    h.fail("Builder modified ignored source air or below-start-Y terrain");return;
                }
                if(stage[0]==0&&built>=30&&built<EXPECTED&&carried>0){
                    pausedBuilt[0]=built;pausedCursor[0]=table.builderCursor();
                    table.setPhase(WorkerPhase.PAUSED);stage[0]=1;
                    if(BuilderBuildService.canResumePausedBuild(level,table)){
                        h.fail("Resume accepted crew with cargo");return;
                    }
                }else if(stage[0]==1){
                    if(!job.equals(table.activeOrder())||table.phase()!=WorkerPhase.PAUSED
                            ||table.builderCursor()!=pausedCursor[0]||built!=pausedBuilt[0]){
                        h.fail("Paused HAND job changed progress");return;
                    }
                    if(BuilderBuildService.canResumePausedBuild(level,table)){
                        if(carried!=0||stockCount(stock)+built!=STOCK){
                            h.fail("Pause lost or duplicated paid HAND materials");return;
                        }
                        if(parkedAt[0]<0)parkedAt[0]=h.getTick();
                        if(h.getTick()-parkedAt[0]>=40){
                            table.setPhase(WorkerPhase.WORKING);stage[0]=2;lastProgress[0]=h.getTick();
                            if(!job.equals(table.activeOrder())){h.fail("Resume replaced HAND job");return;}
                        }
                    }else parkedAt[0]=-1;
                }else if(stage[0]==2&&built==EXPECTED&&table.phase()==WorkerPhase.COMPLETE){
                    if(stockCount(stock)+carried+built!=STOCK){
                        h.fail("HAND job lost or duplicated paid materials");return;
                    }
                    System.out.println("[HAND SECTION PASS] imported=196 excluded=49 placed="+built
                            +" protectedAir=1 crew=4 pausedAt="+pausedBuilt[0]+" tick="+h.getTick());
                    h.succeed();return;
                }
                if(h.getTick()%200==0)System.out.println("[HAND SECTION PROGRESS] tick="+h.getTick()
                        +" stage="+stage[0]+" built="+built+" cargo="+carried+" cursor="+table.builderCursor());
                if(h.getTick()>=5900||stage[0]!=1&&h.getTick()-lastProgress[0]>=1200)
                    h.fail("HAND section stalled stage="+stage[0]+" built="+built+" cargo="+carried
                            +" cursor="+table.builderCursor()+" problem="+table.problem());
            });
        }catch(Exception e){h.fail("HAND section setup failed: "+e);}
    }
}
