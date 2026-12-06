package com.caszgamermd.golemsplus.builder;

import java.nio.file.Files;
import java.util.List;
import java.util.UUID;
import com.caszgamermd.golemsplus.world.WorksiteContent;
import com.caszgamermd.golemsplus.world.WorkerStationBlockEntity;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

public final class EnderGolemRelayGameTest {
    @GameTest(structure="golems_plus_gametest:dome_arena",maxTicks=800,skyAccess=true)
    public void linkedRelayFliesAndTransfersRealStock(GameTestHelper h){
        try{
            var level=h.getLevel();
            BlockPos station=h.absolutePos(new BlockPos(4,2,4)),depot=station.east();
            BlockPos work=station.offset(12,12,12);
            level.setBlock(station,WorksiteContent.BUILDER_TABLE.defaultBlockState(),3);
            level.setBlock(depot,Blocks.BARREL.defaultBlockState(),3);
            var table=(WorkerStationBlockEntity)level.getBlockEntity(station);
            var stock=(Container)level.getBlockEntity(depot);
            var actor=h.makeMockServerPlayerInLevel();
            UUID owner=actor.getUUID();
            actor.setPos(station.getX()+.5,station.getY(),station.getZ()+2.5);
            stock.setItem(0,new ItemStack(Items.STONE,32));
            var cells=List.of(new LitematicFileReader.Block(work.getX(),work.getY(),work.getZ(),"minecraft:stone"));
            var bytes=BuilderPlacementSnapshot.encode("Ender relay",cells,List.of());
            var plan=BuilderConstructionPlan.create(BuilderPlacementSnapshot.decode(bytes),
                    BuilderPlacementSnapshot.worldSpaceSite());
            var folder=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("golems_plus").resolve("schematics");
            Files.createDirectories(folder);
            String file="placed-ender-test-"+UUID.randomUUID()+".gpb";
            Files.write(folder.resolve(file),bytes);
            if(!table.claimIfUnowned(owner)
                    ||!table.setPlacedBuilderPlan(owner,file,"Ender relay",work,0,0,plan.steps().size(),0)
                    ||!table.setBuilderMaterialStorage(owner,depot)){
                h.fail("Could not configure linked storage");return;
            }
            table.setBuilderMaterialsForFile(file,plan.required());
            var builder=new BuilderGolem(WorksiteContent.BUILDER_GOLEM,level);
            builder.assign(station,owner);
            builder.setPos(work.getX()+.5,work.getY()+4,work.getZ()+.5);
            if(!table.registerBuilderWorker(builder.getUUID())){h.fail("Builder registration failed");return;}
            var relay=EnderGolemItem.placeLinked(level,table,owner,station.above());
            if(relay==null||!relay.isEnderRelay()||table.builderWorkerIds().size()!=1
                    ||EnderGolemItem.placeLinked(level,table,owner,station.above(3))!=null
                    ||!table.startPlacedBuilder(owner)){
                h.fail("Relay must be a separate uniquely linked placeable entity");return;
            }
            h.onEachTick(()->{
                if(relay.getY()<work.getY()+2||BuilderFlight.moving(relay))return;
                // Keep the artificial test builder out of the world until
                // the relay has actually flown to its airborne rendezvous.
                builder.setPos(relay.getX()+6,relay.getY(),relay.getZ());
                if(BuilderSupplyInventory.drawFromSources(table,builder,Items.STONE,10)!=0
                        ||stock.getItem(0).getCount()!=32){
                    h.fail("Remote access outside relay reach must be denied");return;
                }
                builder.setPos(relay.getX()+1,relay.getY(),relay.getZ());
                if(!EnderGolemRelay.refillTarget(level,builder,table).equals(relay.blockPosition())
                        ||!EnderGolemRelay.canTransfer(level,builder,table)
                        ||BuilderSupplyInventory.drawFromSources(table,builder,Items.STONE,10)!=10
                        ||builder.carriedCount(Items.STONE)!=10||stock.getItem(0).getCount()!=22
                        ||!BuilderSupplyInventory.pouchReturnPos(table).equals(depot)){
                    h.fail("Relay must debit the real barrel and preserve ground return");return;
                }
                System.out.println("[ENDER RELAY PASS] "+EnderGolemRelay.metrics(table));
                h.succeed();
            });
        }catch(Exception e){h.fail("Ender relay fixture: "+e);}
    }
}
