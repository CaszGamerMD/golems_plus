package com.caszgamermd.golemsplus.breakroom;

import com.caszgamermd.golemsplus.builder.BuilderGolem;
import com.caszgamermd.golemsplus.world.*;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import java.util.UUID;

public final class GolemBreakGameTest {
    @GameTest(maxTicks = 1000, skyAccess = true)
    public void idleBuilderPhysicallyVisitsArcadeAndRests(GameTestHelper h) {
        for (int x = 0; x < 8; x++)
            for (int z = 0; z < 8; z++)
                h.setBlock(x, 1, z, Blocks.STONE);
        h.setBlock(1, 2, 1, WorksiteContent.BUILDER_TABLE);
        h.setBlock(5, 2, 5, BreakRoomContent.ARCADE.defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH));

        BlockPos home = h.absolutePos(new BlockPos(1, 2, 1));
        WorkerStationBlockEntity station =
                (WorkerStationBlockEntity) h.getLevel().getBlockEntity(home);
        UUID owner = UUID.randomUUID();
        station.claimIfUnowned(owner);
        BuilderGolem worker = new BuilderGolem(WorksiteContent.BUILDER_GOLEM, h.getLevel());
        BlockPos spawn = h.absolutePos(new BlockPos(2, 2, 2));
        worker.setPos(spawn.getX() + .5, spawn.getY(), spawn.getZ() + .5);
        worker.assign(home, owner);
        station.registerBuilderWorker(worker.getUUID());
        h.getLevel().addFreshEntity(worker);

        BlockPos arcadeFront = h.absolutePos(new BlockPos(5, 2, 4));
        boolean[] playedAtArcade = {false};
        h.onEachTick(() -> {
            if (GolemBreakService.playingArcade(worker)) {
                if (!worker.blockPosition().equals(arcadeFront)) {
                    h.fail("Builder entered arcade activity without reaching the arcade front");
                    return;
                }
                playedAtArcade[0] = true;
            }
            if (GolemBreakService.rested(worker)) {
                if (!playedAtArcade[0]) {
                    h.fail("Builder rested without playing at the arcade");
                    return;
                }
                h.succeed();
            }
        });
    }

    @GameTest(structure = "golems_plus_gametest:dome_arena", maxTicks = 1800, skyAccess = true)
    public void idleBuilderGetsSnackAndEatsSeatedAtChairAndTable(GameTestHelper h) {
        // Cover the complete 12-block furniture search and 10-block
        // idle roam radius so a random walk cannot leave the test floor.
        for (int x = 4; x <= 32; x++)
            for (int z = 4; z <= 32; z++){
                h.setBlock(x, 1, z, Blocks.STONE);
                for(int y=2;y<=5;y++)h.setBlock(x,y,z,Blocks.AIR);
            }
        h.setBlock(17, 2, 17, WorksiteContent.BUILDER_TABLE);
        h.setBlock(18, 2, 21, BreakRoomContent.SNACK_MACHINE.defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, Direction.EAST));
        h.setBlock(21, 2, 21, BreakRoomContent.CHAIR.defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH));
        h.setBlock(21, 2, 20, BreakRoomContent.TABLE);

        BlockPos home = h.absolutePos(new BlockPos(17, 2, 17));
        BlockPos chair = h.absolutePos(new BlockPos(21, 2, 21));
        WorkerStationBlockEntity station =
                (WorkerStationBlockEntity) h.getLevel().getBlockEntity(home);
        UUID owner = UUID.randomUUID();
        station.claimIfUnowned(owner);
        BuilderGolem worker = new BuilderGolem(WorksiteContent.BUILDER_GOLEM, h.getLevel());
        BlockPos spawn = h.absolutePos(new BlockPos(18, 2, 18));
        worker.setPos(spawn.getX() + .5, spawn.getY(), spawn.getZ() + .5);
        worker.assign(home, owner);
        station.registerBuilderWorker(worker.getUUID());
        h.getLevel().addFreshEntity(worker);

        BlockPos machine=h.absolutePos(new BlockPos(18,2,21));
        BlockPos machineFront=machine.relative(h.getLevel().getBlockState(machine)
                .getValue(HorizontalDirectionalBlock.FACING));
        boolean[] gotSnack = {false};
        boolean[] ateAtSeat = {false};
        boolean[] finishedSnack = {false};
        int[] elapsedTicks = {0};
        h.onEachTick(() -> {
            elapsedTicks[0]++;
            if (GolemBreakService.hasSnack(worker)&&!gotSnack[0]){
                if(!worker.blockPosition().equals(machineFront)){
                    h.fail("Snack collected without reaching machine front: "+worker.position());return;
                }
                gotSnack[0]=true;
            }
            if (GolemBreakService.eating(worker)) {
                ateAtSeat[0] = true;
                if (!GolemBreakService.breakRoomSeated(worker)
                        || !worker.blockPosition().equals(chair)) {
                    h.fail("Snack eating began without sitting on the chair");
                    return;
                }
            }
            if (ateAtSeat[0] && GolemBreakService.breakRoomSeated(worker)
                    && !GolemBreakService.hasSnack(worker))
                finishedSnack[0] = true;
            // Another nearby leisure fixture (such as an arcade) may be
            // selected first. Keep observing until the machine -> chair ->
            // eating sequence succeeds rather than treating that valid visit
            // as a failed snack attempt.
            if (GolemBreakService.rested(worker)
                    && gotSnack[0] && ateAtSeat[0] && finishedSnack[0]) {
                h.succeed();
                return;
            }
            if (elapsedTicks[0] >= 1790) {
                h.fail("Snack machine -> chair/table eating sequence did not complete"
                        + " gotSnack=" + gotSnack[0]
                        + " ateAtSeat=" + ateAtSeat[0]
                        + " finishedSnack=" + finishedSnack[0]
                        + " seated=" + GolemBreakService.breakRoomSeated(worker)
                        + " hasSnack=" + GolemBreakService.hasSnack(worker)
                        + " eating=" + GolemBreakService.eating(worker)
                        + " worker=" + worker.blockPosition()
                        + " service={" + GolemBreakService.debugStatus(worker) + "}"
                        + " nav="+com.caszgamermd.golemsplus.worker.WorkerNavigation.debugStatus(worker)
                        + " walking="+worker.breakRoomWalking());
            }
        });
    }
}
