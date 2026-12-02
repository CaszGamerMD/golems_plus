package com.caszgamermd.golemsplus.builder;

import com.caszgamermd.golemsplus.world.WorkerStationBlockEntity;
import com.caszgamermd.golemsplus.world.WorkerStationMenu;
import com.caszgamermd.golemsplus.world.WorksiteContent;
import com.caszgamermd.golemsplus.world.StationSettingsNetworking;
import com.caszgamermd.golemsplus.worker.WorkerPhase;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Mock the PLAYER, not the planner. The real upload, server action,
 * container link, validation, material ledger and world ticks are used.
 * This does not render the Minecraft client or simulate raw mouse input.
 */
public final class BuilderPlayerWorkflowGameTest {
    private static void click(ServerPlayer player,BlockPos table,String action,int amount){
        StationSettingsNetworking.apply(player,
                new StationSettingsNetworking.Change(table,action,"",amount,0,0,0));
    }
    private static void upload(ServerPlayer player,BlockPos table,BlockPos origin,
            String name,byte[] bytes){
        UUID token=UUID.randomUUID();
        int count=(bytes.length+BuilderUploadNetworking.PART_SIZE-1)/BuilderUploadNetworking.PART_SIZE;
        for(int i=0;i<count;i++){
            int start=i*BuilderUploadNetworking.PART_SIZE;
            BuilderUploadNetworking.accept(player,new BuilderUploadNetworking.Piece(
                    table,token,i,count,bytes.length,origin,0,0,name,true,
                    java.util.Arrays.copyOfRange(bytes,start,Math.min(bytes.length,
                            start+BuilderUploadNetworking.PART_SIZE))));
        }
    }
    @GameTest(structure="golems_plus_gametest:dome_arena",maxTicks=1600,skyAccess=true)
    public void importConfigureStartFromWorldYThroughPlayerActions(GameTestHelper h){
        var world=h.getLevel();
        for(int x=2;x<=20;x++)for(int z=2;z<=20;z++){
            h.setBlock(x,1,z,Blocks.STONE);
            for(int y=2;y<=5;y++)h.setBlock(x,y,z,Blocks.AIR);
        }
        h.setBlock(4,2,4,WorksiteContent.BUILDER_TABLE);
        h.setBlock(5,2,4,WorksiteContent.CREATIVE_CRATE);
        BlockPos station=h.absolutePos(new BlockPos(4,2,4));
        BlockPos depot=h.absolutePos(new BlockPos(5,2,4));
        BlockPos origin=h.absolutePos(new BlockPos(10,2,10));
        BlockPos excluded=origin.below();
        var table=(WorkerStationBlockEntity)world.getBlockEntity(station);
        var player=h.makeMockServerPlayerInLevel();
        player.setPos(station.getX()+.5,station.getY(),station.getZ()+2.5);
        if(table==null||!table.claimIfUnowned(player.getUUID())){
            h.fail("Cannot open owned Planner");return;
        }
        player.containerMenu=new WorkerStationMenu(1,player.getInventory(),table);
        try{
            var blocks=new ArrayList<LitematicFileReader.Block>();
            blocks.add(new LitematicFileReader.Block(excluded.getX(),excluded.getY(),excluded.getZ(),"minecraft:gold_block"));
            var wet=origin.offset(0,0,1);
            blocks.add(new LitematicFileReader.Block(wet.getX(),wet.getY(),wet.getZ(),
                    "minecraft:glow_lichen[waterlogged=true,north=true]"));
            var targets=new ArrayList<BlockPos>();
            for(int x=1;x<=3;x++)for(int z=0;z<2;z++){
                BlockPos p=origin.offset(x,0,z);targets.add(p);
                blocks.add(new LitematicFileReader.Block(p.getX(),p.getY(),p.getZ(),"minecraft:smooth_stone"));
            }
            byte[] snapshot=BuilderPlacementSnapshot.encode("Player workflow",blocks,List.of());
            upload(player,station,origin,"Player workflow",snapshot);
            if(table.builderJobs().size()!=1||!table.hasPlacedSchematic()){
                h.fail("Player import did not create one saved job");return;
            }
            String file=table.builderFile();
            // Attempt a duplicate, including after settings have changed.
            click(player,station,"builder_height_y",origin.getY());
            click(player,station,"builder_height_mode",1);
            click(player,station,"builder_height_delta",1);
            click(player,station,"builder_height_delta",-1);
            click(player,station,"builder_ignore_plants",1);
            upload(player,station,origin,"Player workflow duplicate",snapshot);
            if(table.builderJobs().size()!=1||!file.equals(table.builderFile())
                    ||table.builderHeightMode()!=1||table.builderStartY()!=origin.getY()
                    ||!table.builderIgnorePlants()){
                h.fail("Reimport duplicated job or lost height/crop settings");return;
            }
            click(player,station,"builder_preview",0);
            if(!table.builderRequired().equals(java.util.Map.of("minecraft:smooth_stone",6L))){
                h.fail("Preview/filtered materials include excluded blocks: "+table.builderRequired());return;
            }
            click(player,station,"builder_storage",0);
            UseBlockCallback.EVENT.invoker().interact(player,world,InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(depot),Direction.UP,depot,false));
            if(!depot.equals(table.builderMaterialStorage())){
                h.fail("Player storage selection did not link crate");return;
            }
            click(player,station,"crew",1);
            var worker=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,world);
            worker.setPos(station.getX()+3.5,station.getY(),station.getZ()+.5);
            worker.assign(station,player.getUUID());world.addFreshEntity(worker);
            if(!table.registerBuilderWorker(worker.getUUID())){
                h.fail("Cannot register physical Builder");return;
            }
            click(player,station,"builder_start",0);
            UUID job=table.activeOrder();
            if(job==null||table.phase()!=WorkerPhase.WORKING){
                h.fail("Start button rejected configured job: "+table.problem());return;
            }
            // An additional Start click must not restart/reset the job.
            click(player,station,"builder_start",0);
            click(player,station,"builder_height_mode",2);
            if(!job.equals(table.activeOrder())||table.builderHeightMode()!=1){
                h.fail("Active job was replaced or its scope mutated");return;
            }
            System.out.println("[PLAYER WORKFLOW CONFIG PASS] upload, deduplication, scope, preview, storage click and Start");
            h.onEachTick(()->{
                if(!world.getBlockState(excluded).is(Blocks.STONE)){
                    h.fail("Excluded basement block was changed");return;
                }
                if(table.phase()==WorkerPhase.COMPLETE){
                    if(!targets.stream().allMatch(p->world.getBlockState(p).is(Blocks.SMOOTH_STONE))){
                        h.fail("Planner reported completion without all six physical blocks");return;
                    }
                    System.out.println("[PLAYER WORKFLOW PHYSICAL PASS] six real blocks; basement preserved");
                    h.succeed();return;
                }
                if(h.getTick()>=1500)h.fail("Player workflow stalled: "+BuilderBuildService.debugStatus(world,worker));
            });
        }catch(Exception ex){h.fail("Player workflow failed: "+ex);}
    }
}
