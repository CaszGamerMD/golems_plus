package com.caszgamermd.golemsplus.builder;

import java.util.WeakHashMap;
import com.caszgamermd.golemsplus.world.WorkerStationBlockEntity;
import com.caszgamermd.golemsplus.world.WorksiteContent;
import com.caszgamermd.golemsplus.worker.WorkerPhase;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** The Ender link exposes the exact real storage at a reachable airborne
 * terminal. No copied inventory, additional crew slot or idle return target. */
public final class EnderGolemRelay {
    private EnderGolemRelay(){}
    private static final class Metrics {long transfers,items;}
    private static final WeakHashMap<WorkerStationBlockEntity,Metrics> metrics=new WeakHashMap<>();
    private static final WeakHashMap<BuilderGolem,Long> retryGround=new WeakHashMap<>();
    // A relay must not run dozens of expensive A* searches in one tick
    // when the center of an enclosed layer has no accessible hover pose.
    static final int MAX_ROUTE_PROBES=2, MAX_CELL_PROBES=12;
    private static final class HoverSearch {
        BlockPos target;
        int cursor;
        long nextProbe;
        BlockPos accepted;
    }
    private static final WeakHashMap<BuilderGolem,HoverSearch> hoverSearches=new WeakHashMap<>();
    private static final java.util.List<BlockPos> HOVER_OFFSETS=hoverOffsets();
    private static java.util.List<BlockPos> hoverOffsets(){
        var offsets=new java.util.LinkedHashSet<BlockPos>();
        for(int dy:new int[]{0,2,4})for(int r:new int[]{0,2,4,8})
            for(int dx=-r;dx<=r;dx+=Math.max(1,r))for(int dz=-r;dz<=r;dz+=Math.max(1,r))
                offsets.add(new BlockPos(dx,dy,dz));
        return java.util.List.copyOf(offsets);
    }
    static boolean suitableHover(BlockPos at,BlockPos target){
        int dy=at.getY()-target.getY();
        return Math.abs(at.getX()-target.getX())<=8&&Math.abs(at.getZ()-target.getZ())<=8
                &&dy>=-2&&dy<=6;
    }
    private static boolean active(WorkerStationBlockEntity table){
        return table.activeOrder()!=null&&table.phase()!=WorkerPhase.PAUSED
                &&table.phase()!=WorkerPhase.COMPLETE&&table.builderMaterialStorage()!=null
                &&table.builderMaterialStorage().equals(table.builderUnloadingStorage());
    }
    static BuilderGolem linked(ServerLevel level,WorkerStationBlockEntity table){
        return table.enderRelay()!=null&&level.getEntity(table.enderRelay()) instanceof BuilderGolem relay
                &&relay.isEnderRelay()&&relay.isAlive()&&table.getBlockPos().equals(relay.home())
                &&java.util.Objects.equals(table.owner(),relay.owner())?relay:null;
    }
    private static BuilderGolem available(ServerLevel level,BuilderGolem worker,WorkerStationBlockEntity table){
        if(!active(table)||worker.isEnderRelay()||!BuilderFlight.creative(worker)
                ||!table.builderWorkerIds().contains(worker.getUUID())
                ||!table.getBlockPos().equals(worker.home())
                ||!java.util.Objects.equals(table.owner(),worker.owner()))return null;
        var relay=linked(level,table);
        return relay==null||BuilderFlight.moving(relay)?null:relay;
    }
    static boolean canTransfer(ServerLevel level,BuilderGolem worker,WorkerStationBlockEntity table){
        var relay=available(level,worker,table);
        return relay!=null&&worker.distanceToSqr(relay)<=4.0
                &&BuilderSupplyInventory.selectedStorage(table)!=null;
    }
    static BlockPos refillTarget(ServerLevel level,BuilderGolem worker,WorkerStationBlockEntity table){
        BlockPos ground=table.builderUnloadingStorage();
        if(ground==null||retryGround.getOrDefault(worker,0L)>level.getGameTime())return ground;
        var relay=available(level,worker,table);
        if(relay==null)return ground;
        return worker.distanceToSqr(relay)<worker.distanceToSqr(ground.getX()+.5,ground.getY()+.5,ground.getZ()+.5)
                ?relay.blockPosition():ground;
    }
    static boolean approachRefill(ServerLevel level,BuilderGolem worker,WorkerStationBlockEntity table,double speed){
        BlockPos ground=table.builderUnloadingStorage();
        BlockPos target=refillTarget(level,worker,table);
        if(target==null||target.equals(ground))return BuilderReturnService.approach(level,worker,ground,speed);
        if(canTransfer(level,worker,table)){BuilderFlight.stop(worker);return false;}
        if(BuilderFlight.towardStorage(level,worker,target))return true;
        // A failed relay route never traps a builder. Use the original depot.
        retryGround.put(worker,level.getGameTime()+100);
        return BuilderReturnService.approach(level,worker,ground,speed);
    }
    static void recordTransfer(BuilderGolem worker,WorkerStationBlockEntity table,int count){
        var m=metrics.computeIfAbsent(table,k->new Metrics());
        m.transfers++;m.items+=count;
    }
    public static String metrics(WorkerStationBlockEntity table){
        var m=metrics.get(table);
        return "transfers="+(m==null?0:m.transfers)+" items="+(m==null?0:m.items);
    }
    static void tick(ServerLevel level,BuilderGolem relay){
        if(!level.hasChunkAt(relay.home())
                ||!(level.getBlockEntity(relay.home()) instanceof WorkerStationBlockEntity table)
                ||linked(level,table)!=relay){BuilderFlight.stop(relay);return;}
        if(BuilderFlight.moving(relay))return;
        relay.setPropellerSpinning(true);
        if(!active(table)){
            hoverSearches.remove(relay);
            BlockPos depot=table.builderUnloadingStorage();
            if(depot!=null)BuilderFlight.towardStorage(level,relay,depot);
            return;
        }
        BlockPos target=BuilderBuildService.enderHoverTarget(level,table);
        if(target==null)return;
        var search=hoverSearches.computeIfAbsent(relay,k->new HoverSearch());
        // Keep a successful alternate hover pose while it remains useful.
        // Otherwise the next update would immediately retry the blocked
        // central pose even after the relay found a safe nearby position.
        if(search.accepted!=null&&relay.blockPosition().distSqr(search.accepted)<=1
                &&suitableHover(relay.blockPosition(),target)
                &&BuilderFlight.clear(level,relay,relay.position()))return;
        if(relay.blockPosition().distSqr(target)<=4)return;
        long now=level.getGameTime();
        if(now<search.nextProbe)return;
        if(search.target==null||search.target.distSqr(target)>16){
            search.target=target;search.cursor=0;search.accepted=null;
        }
        search.nextProbe=now+20;
        int routes=0;
        for(int cells=0;cells<MAX_CELL_PROBES&&routes<MAX_ROUTE_PROBES;cells++){
            BlockPos p=target.offset(HOVER_OFFSETS.get(Math.floorMod(search.cursor++,HOVER_OFFSETS.size())));
            if(!level.hasChunkAt(p)||!BuilderFlight.clear(level,relay,
                    new Vec3(p.getX()+.5,p.getY(),p.getZ()+.5)))continue;
            routes++;
            if(BuilderFlight.request(level,relay,p)){
                search.accepted=p;search.cursor=0;return;
            }
        }
    }
    static InteractionResult interact(BuilderGolem relay,Player player){
        if(!(relay.level() instanceof ServerLevel level))return InteractionResult.SUCCESS;
        if(!player.getUUID().equals(relay.owner()))return InteractionResult.FAIL;
        if(level.hasChunkAt(relay.home())&&level.getBlockEntity(relay.home()) instanceof WorkerStationBlockEntity table
                &&relay.getUUID().equals(table.enderRelay())){
            if(player.isShiftKeyDown()){
                table.unregisterEnderRelay(relay.getUUID());
                relay.dropCargo(level);
                net.minecraft.world.Containers.dropItemStack(level,relay.getX(),relay.getY(),relay.getZ(),
                        new ItemStack(WorksiteContent.ENDER_WORKER_ITEM));
                relay.discard();
            }else player.sendSystemMessage(Component.literal("Ender Golem linked to "+table.builderMaterialStorage()+" | "+metrics(table)));
        }
        return InteractionResult.SUCCESS;
    }
}
