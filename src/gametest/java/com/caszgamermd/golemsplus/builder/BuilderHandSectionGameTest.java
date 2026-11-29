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
import net.minecraft.world.level.block.state.BlockState;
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
    // Verified from the original HAND's packed region: Position.y=-122,
    // Size.y=273, 5,064 farmland cells at zero-based bottom layer 57.
    // For a rebased placement, start at the BOUNDING minimum Y + 57,
    // not at the crop layer or the Litematica placement anchor.
    private static final int HAND_FLOOR_OFFSET=57;
    @GameTest(structure="golems_plus_gametest:dome_arena",maxTicks=80,skyAccess=true)
    public void handStartsAtActualFarmlandFloor(GameTestHelper h){
        var level=h.getLevel();
        BlockPos station=h.absolutePos(new BlockPos(4,2,4));
        h.setBlock(4,2,4,WorksiteContent.BUILDER_TABLE);
        if(!(level.getBlockEntity(station) instanceof WorkerStationBlockEntity table)){
            h.fail("Missing HAND floor Planner");return;
        }
        // Rebase the original vertical coordinates to put the farm at
        // this test arena's buildable Y. The entire source bottom is 57 below.
        int floor=h.absolutePos(new BlockPos(12,3,12)).getY();
        int lowestY=floor-HAND_FLOOR_OFFSET;
        // Four verified original columns (raw x,z indices); each has
        // deepslate below, hydrated farmland at floor, mature crop above.
        int[][] sourceXZ={{12,51},{99,51},{49,30},{28,113}};
        String[] crops={"minecraft:carrots[age=7]","minecraft:potatoes[age=7]",
                "minecraft:wheat[age=7]","minecraft:beetroots[age=3]"};
        var cells=new ArrayList<LitematicFileReader.Block>();
        for(int i=0;i<crops.length;i++){
            int x=station.getX()+sourceXZ[i][0],z=station.getZ()+sourceXZ[i][1];
            cells.add(new LitematicFileReader.Block(x,floor-1,z,"minecraft:deepslate[axis=y]"));
            cells.add(new LitematicFileReader.Block(x,floor,z,"minecraft:farmland[moisture=7]"));
            cells.add(new LitematicFileReader.Block(x,floor+1,z,crops[i]));
        }
        try{
            var snapshot=BuilderPlacementSnapshot.decode(
                    BuilderPlacementSnapshot.encode("HAND farmland columns",cells,List.of()));
            var site=BuilderPlacementSnapshot.worldSpaceSite();
            var original=BuilderConstructionPlan.create(snapshot,site);
            var owner=h.makeMockServerPlayerInLevel().getUUID();
            if(!table.claimIfUnowned(owner)||!table.setPlacedBuilderPlan(owner,
                    "placed-hand-floor-fixture.gpb","HAND farmland columns",station,0,0,
                    original.steps().size(),original.unsupported().size())
                    ||!table.setBuilderStartY(owner,lowestY+HAND_FLOOR_OFFSET)
                    ||!table.setBuilderHeightMode(owner,BuilderMaterialRules.FROM_Y_UP)){
                h.fail("Planner refused inclusive farmland starting Y");return;
            }
            var filtered=BuilderMaterialRules.apply(original.steps(),table.builderMaterialRules(),
                    table.builderStartY(),table.builderHeightMode(),site.rotation(),site.mirror());
            int below=0,soil=0,plants=0;
            for(var step:filtered){
                if(step.y()<floor){
                    if(!step.ignorePlant()||step.requiredItem()!=null){
                        h.fail("Below-floor task retained material demand");return;
                    }
                    below++;
                }else if(step.y()==floor){
                    if(step.ignorePlant()||!step.encodedState().startsWith("minecraft:farmland")
                            ||!"minecraft:dirt".equals(step.requiredItem())){
                        h.fail("Farmland must be a paid dirt placement");return;
                    }
                    soil++;
                }else if(step.y()==floor+1){
                    if(!step.ignorePlant()||step.requiredItem()!=null){
                        h.fail("Crop over converted farmland still requires planting");return;
                    }
                    plants++;
                }
            }
            if(below!=4||soil!=4||plants!=4||table.builderStartY()!=floor
                    ||!table.builderIncludesY(floor)||table.builderIncludesY(floor-1)){
                h.fail("HAND farmland start did not preserve inclusive floor scope");return;
            }
            var clearing=BuilderSiteClearance.targets(snapshot,site);
            if(original.required().getOrDefault("minecraft:dirt",0L)!=4L
                    ||original.required().size()!=2||!original.unsupported().isEmpty()
                    ||clearing.stream().filter(t->t.state().startsWith("minecraft:farmland")).count()!=4
                    ||clearing.stream().filter(t->t.state().equals("golems_plus:skip")).count()!=4){
                h.fail("Dirt material or crop clearance plan incorrect");return;
            }
            var dirt=Blocks.DIRT.defaultBlockState();
            var grass=Blocks.GRASS_BLOCK.defaultBlockState();
            var tilled=Blocks.FARMLAND.defaultBlockState();
            var stone=Blocks.STONE.defaultBlockState();
            String raw="minecraft:farmland[moisture=7]";
            if(!BuilderPlacementState.matches(grass,dirt,raw)
                    ||!BuilderPlacementState.matches(tilled,dirt,raw)
                    ||!BuilderPlacementState.matches(dirt,tilled)
                    ||BuilderPlacementState.matches(stone,dirt,raw)
                    ||!BuilderPlacementState.matches(grass,dirt,"minecraft:dirt")
                    ||!BuilderPlacementState.matches(grass,dirt)
                    ||BuilderPlacementState.matches(dirt,grass)
                    ||BuilderPlacementState.matches(tilled,dirt)
                    ||BuilderPlacementState.matches(Blocks.COARSE_DIRT.defaultBlockState(),dirt)
                    ||BuilderPlacementState.matches(stone,dirt)
                    ||!BuilderPlacementState.matches(dirt,Blocks.MYCELIUM.defaultBlockState())
                    ||!BuilderPlacementState.matches(grass,Blocks.MYCELIUM.defaultBlockState())
                    ||!BuilderPlacementState.matches(dirt,Blocks.PODZOL.defaultBlockState())
                    ||!BuilderPlacementState.matches(grass,Blocks.PODZOL.defaultBlockState())
                    ||BuilderPlacementState.matches(stone,Blocks.MYCELIUM.defaultBlockState())
                    ||BuilderPlacementState.matches(Blocks.MYCELIUM.defaultBlockState(),Blocks.PODZOL.defaultBlockState())
                    ||BuilderPlacementState.matches(Blocks.PODZOL.defaultBlockState(),dirt)){
                h.fail("Soil equivalence failed directional dirt/grass or farmland checks");return;
            }
            System.out.println("[HAND FLOOR SCOPE PASS] bottomOffset="+HAND_FLOOR_OFFSET
                    +" worldY="+floor+" excluded="+below+" dirt="+soil+" deferredCrops="+plants
                    +" unsupported="+original.unsupported());
            h.succeed();
        }catch(Exception e){h.fail("HAND farmland scope test failed: "+e);}
    }

    @GameTest(structure="golems_plus_gametest:dome_arena",maxTicks=2000,skyAccess=true)
    public void physicallyBuildsFarmlandAsDirtWithoutPlanting(GameTestHelper h){
        var level=h.getLevel();
        for(int x=2;x<=20;x++)for(int z=2;z<=20;z++){
            h.setBlock(x,1,z,Blocks.STONE);
            for(int y=2;y<=5;y++)h.setBlock(x,y,z,Blocks.AIR);
        }
        h.setBlock(4,2,4,WorksiteContent.BUILDER_TABLE);
        h.setBlock(5,2,4,Blocks.CHEST);
        BlockPos station=h.absolutePos(new BlockPos(4,2,4));
        BlockPos depot=h.absolutePos(new BlockPos(5,2,4));
        BlockPos spawn=h.absolutePos(new BlockPos(7,2,4));
        level.getChunkSource().addTicketWithRadius(TicketType.FORCED,
                new ChunkPos(station.getX()>>4,station.getZ()>>4),3);
        if(!(level.getBlockEntity(station) instanceof WorkerStationBlockEntity table)
                ||!(level.getBlockEntity(depot) instanceof Container stock)){
            h.fail("Dirt fixture missing Planner or OnSite");return;
        }
        stock.setItem(0,new ItemStack(Items.DIRT,16));
        stock.setItem(1,new ItemStack(Items.SCAFFOLDING,64));
        stock.setItem(2,new ItemStack(WorksiteContent.GRAPPLE_HOOK));
        var cells=new ArrayList<LitematicFileReader.Block>();
        var floors=new ArrayList<BlockPos>();
        String[] crops={"minecraft:carrots[age=7]","minecraft:potatoes[age=7]",
                "minecraft:wheat[age=7]","minecraft:beetroots[age=3]"};
        for(int i=0;i<4;i++){
            BlockPos pos=h.absolutePos(new BlockPos(12+i,2,12));
            floors.add(pos);
            cells.add(new LitematicFileReader.Block(pos.getX(),pos.getY(),pos.getZ(),
                    "minecraft:farmland[moisture=7]"));
            cells.add(new LitematicFileReader.Block(pos.getX(),pos.getY()+1,pos.getZ(),crops[i]));
        }
        var owner=h.makeMockServerPlayerInLevel().getUUID();
        try{
            byte[] bytes=BuilderPlacementSnapshot.encode("Paid farmland dirt",cells,List.of());
            var plan=BuilderConstructionPlan.create(BuilderPlacementSnapshot.decode(bytes),BuilderPlacementSnapshot.worldSpaceSite());
            var folder=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("golems_plus").resolve("schematics");
            Files.createDirectories(folder);
            String file="placed-hand-dirt-"+UUID.randomUUID()+".gpb";
            Files.write(folder.resolve(file),bytes);
            if(!table.claimIfUnowned(owner)||!table.setCrewTarget(owner,1)
                    ||!table.setPlacedBuilderPlan(owner,file,"Paid farmland dirt",station,0,0,
                    plan.steps().size(),plan.unsupported().size())
                    ||!table.setBuilderMaterialStorage(owner,depot)){
                h.fail("Dirt fixture plan refused");return;
            }
            table.setBuilderMaterialsForFile(file,plan.required());
            var worker=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,level);
            worker.setPos(spawn.getX()+.5,spawn.getY(),spawn.getZ()+.5);
            worker.assign(station,owner);level.addFreshEntity(worker);
            if(!table.registerBuilderWorker(worker.getUUID())){
                h.fail("Dirt fixture worker registration refused");return;
            }
            var priorSoil=new BlockState[floors.size()];
            boolean[] started={false};
            // GameTest initialization removed the preexisting soil on tick 1
            // while clearance and construction were both at zero. Seed the
            // fixture after initialization, then let it survive ten ticks
            // BEFORE starting any builder work. Never replace it mid-build.
            h.onEachTick(()->{
                if(h.getTick()<10)return;
                if(h.getTick()==10){
                    level.setBlock(floors.get(0),Blocks.GRASS_BLOCK.defaultBlockState(),3);
                    level.setBlock(floors.get(1),Blocks.FARMLAND.defaultBlockState(),3);
                    for(int i=0;i<floors.size();i++){
                        priorSoil[i]=level.getBlockState(floors.get(i));
                        System.out.println("[HAND FARM INITIAL] pos="+floors.get(i)+" state="+priorSoil[i]);
                    }
                    return;
                }
                if(!started[0]){
                    if(h.getTick()<20)return;
                    if(!level.getBlockState(floors.get(0)).is(Blocks.GRASS_BLOCK)
                            ||!BuilderPlacementState.matches(level.getBlockState(floors.get(1)),Blocks.FARMLAND.defaultBlockState())
                            ||!level.getBlockState(floors.get(2)).isAir()
                            ||!level.getBlockState(floors.get(3)).isAir()){
                        h.fail("Farm fixture soil not preserved before starting construction");return;
                    }
                    if(!table.startPlacedBuilder(owner)){h.fail("Dirt fixture start refused");return;}
                    started[0]=true;
                }
                for(int i=0;i<floors.size();i++){
                    var now=level.getBlockState(floors.get(i));
                    if(!now.equals(priorSoil[i])){
                        System.out.println("[HAND FARM TRANSITION] tick="+h.getTick()+" pos="+floors.get(i)
                                +" before="+priorSoil[i]+" after="+now+" cursor="+table.builderCursor()
                                +" clearance="+table.builderClearCursor()+" cargo="+worker.carriedCount(Items.DIRT));
                        priorSoil[i]=now;
                    }
                }
                if(table.phase()==WorkerPhase.COMPLETE){
                    if(floors.stream().anyMatch(pos->!BuilderPlacementState.matches(
                            level.getBlockState(pos),Blocks.FARMLAND.defaultBlockState())
                            ||!level.getBlockState(pos.above()).isAir())){
                        for(var pos:floors)System.out.println("[HAND FARM CELL] pos="+pos+" soil="+level.getBlockState(pos)+" above="+level.getBlockState(pos.above()));
                        h.fail("Farm soil or deferred crop physically incorrect");return;
                    }
                    int remaining=worker.carriedCount(Items.DIRT);
                    for(int i=0;i<stock.getContainerSize();i++)
                        if(stock.getItem(i).is(Items.DIRT))remaining+=stock.getItem(i).getCount();
                    if(remaining!=14){h.fail("Expected exactly two paid dirt blocks, preserving existing soil; remaining="+remaining);return;}
                    System.out.println("[HAND FARM DIRT PASS] soil=4 paidDirt=2 deferredCrops=4 remaining=14");
                    h.succeed();return;
                }
                if(h.getTick()>=1900)h.fail("Farm dirt construction stalled: "+table.problem());
            });
        }catch(Exception e){h.fail("Farm dirt fixture setup failed: "+e);}
    }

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
