package com.caszgamermd.golemsplus.builder;

import com.caszgamermd.golemsplus.world.WorkerStationBlockEntity;
import com.caszgamermd.golemsplus.world.WorksiteContent;
import com.caszgamermd.golemsplus.worker.WorkerPhase;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import java.util.Map;
import java.util.WeakHashMap;

/** Experimental remote access to the ONE real OnSite inventory. No shadow
 * stock, extra crew slots, independent warehouse orders or forced chunks. */
public final class EnderSupplyRelay {
    private EnderSupplyRelay(){}
    private static final int UPDATE_TICKS=40;
    private static final Map<BuilderGolem,BlockPos> hover=new WeakHashMap<>();
    private static final Map<BuilderGolem,Trip> trips=new WeakHashMap<>();
    private static final Map<BuilderGolem,Long> retryAfter=new WeakHashMap<>();
    private static final class Trip {
        BlockPos target; long progress; double best;
        Trip(BlockPos target,long now,double distance){this.target=target;progress=now;best=distance;}
    }
    private static boolean linked(BuilderGolem relay,WorkerStationBlockEntity table){
        return relay.enderRole()&&relay.isAlive()&&relay.getUUID().equals(table.enderGolem())
                &&table.getBlockPos().equals(relay.home())&&table.owner()!=null
                &&table.owner().equals(relay.owner());
    }
    private static boolean working(WorkerStationBlockEntity table){
        return table.activeOrder()!=null&&!table.builderRecallRequested()
                &&table.phase()!=WorkerPhase.PAUSED&&table.phase()!=WorkerPhase.COMPLETE;
    }
    static void tick(ServerLevel level,BuilderGolem relay){
        if((level.getGameTime()+relay.getId())%UPDATE_TICKS!=0)return;
        if(!level.hasChunkAt(relay.home())
                ||!(level.getBlockEntity(relay.home()) instanceof WorkerStationBlockEntity table)
                ||!linked(relay,table)){
            hover.remove(relay);BuilderFlight.stop(relay);return;
        }
        if(!working(table)||BuilderSupplyInventory.selectedStorage(table)==null){
            hover.remove(relay);
            // Park the relay at the real depot when the job is inactive.
            BlockPos depot=table.builderMaterialStorage();
            if(depot!=null&&level.hasChunkAt(depot)&&!BuilderFlight.moving(relay))
                BuilderReturnService.approach(level,relay,depot,.83);
            return;
        }
        if(BuilderFlight.moving(relay))return;
        BlockPos desired=BuilderBuildService.enderHoverTarget(level,table);
        if(desired==null){hover.remove(relay);return;}
        updateHover(level,relay,desired);
    }
    static void updateHover(ServerLevel level,BuilderGolem relay,BlockPos desired){
        if(BuilderFlight.moving(relay))return;
        BlockPos prior=hover.get(relay);
        // Hysteresis: do not make every builder chase a moving depot
        // whenever construction advances by one layer.
        if(prior!=null&&Math.abs(prior.getY()-desired.getY())<=2
                &&relay.position().distanceToSqr(Vec3.atBottomCenterOf(prior))<.25
                &&BuilderFlight.clear(level,relay,relay.position()))return;
        hover.remove(relay);
        // Try a bounded set of nearby air positions, never carve or phase
        // through the build. Unloaded paths simply fall back to OnSite.
        int[][] offsets={{0,0},{2,0},{-2,0},{0,2},{0,-2}};
        int start=Math.floorMod((int)(level.getGameTime()/UPDATE_TICKS),offsets.length);
        // Always prefer the exact center if already there; rotate failed
        // approach candidates on later updates instead of retrying forever.
        if(relay.position().distanceToSqr(Vec3.atBottomCenterOf(desired))<.25
                &&BuilderFlight.clear(level,relay,relay.position())){
            hover.put(relay,desired);return;
        }
        for(int i=0;i<offsets.length;i++){
            int[] off=offsets[(start+i)%offsets.length];
            BlockPos at=desired.offset(off[0],0,off[1]);
            if(!level.hasChunkAt(at)||!BuilderFlight.clear(level,relay,Vec3.atBottomCenterOf(at)))continue;
            if(relay.position().distanceToSqr(Vec3.atBottomCenterOf(at))<.25
                    ||BuilderFlight.request(level,relay,at)){
                hover.put(relay,at);return;
            }
            // At most one expensive route search per update.
            break;
        }
    }
    static boolean closer(Vec3 worker,BlockPos relay,BlockPos chest){
        return worker.distanceToSqr(Vec3.atCenterOf(relay))<worker.distanceToSqr(Vec3.atCenterOf(chest));
    }
    /** Recheck live identity, phase, and reach at the actual inventory mutation.
     * A stale trip or a cached pose is never authority to draw remotely. */
    static boolean withinRelayReach(BuilderGolem worker,WorkerStationBlockEntity table){
        if(!(table.getLevel() instanceof ServerLevel level)||worker.level()!=level
                ||table.enderGolem()==null||!working(table)||!BuilderFlight.creative(worker)
                ||!table.builderWorkerIds().contains(worker.getUUID())
                ||!table.getBlockPos().equals(worker.home())
                ||table.owner()==null||!table.owner().equals(worker.owner()))return false;
        if(!(level.getEntity(table.enderGolem()) instanceof BuilderGolem relay)
                ||!linked(relay,table)||BuilderFlight.moving(relay))return false;
        BlockPos at=hover.get(relay);
        return at!=null&&level.hasChunkAt(at)
                &&relay.position().distanceToSqr(Vec3.atBottomCenterOf(at))<.25
                &&BuilderReturnService.withinStorageReach(worker,at);
    }
    /** Only invoked for active material staging/replenishment. The caller
     * still withdraws/deposits through the original inventory methods
     * after arriving within the normal one-block access distance. */
    static boolean approachForRefill(ServerLevel level,BuilderGolem worker,
            WorkerStationBlockEntity table,BlockPos chest){
        if(table.enderGolem()==null||!working(table)||!BuilderFlight.creative(worker))
            return BuilderReturnService.approach(level,worker,chest,.83);
        long now=level.getGameTime();
        Trip trip=trips.get(worker);
        BuilderGolem relay=level.getEntity(table.enderGolem()) instanceof BuilderGolem g?g:null;
        BlockPos at=relay==null?null:hover.get(relay);
        boolean available=relay!=null&&linked(relay,table)&&at!=null
                &&!BuilderFlight.moving(relay)&&relay.position().distanceToSqr(Vec3.atBottomCenterOf(at))<.25
                &&level.hasChunkAt(at)&&BuilderSupplyInventory.selectedStorage(table)!=null;
        if(available&&now>=retryAfter.getOrDefault(worker,0L)
                &&(trip!=null&&trip.target.equals(at)||closer(worker.position(),at,chest))){
            if(withinRelayReach(worker,table)){
                BuilderFlight.stop(worker);trips.remove(worker);return false;
            }
            double distance=worker.position().distanceToSqr(Vec3.atCenterOf(at));
            if(trip==null||!trip.target.equals(at)){
                trip=new Trip(at,now,distance);trips.put(worker,trip);
            }
            if(distance<trip.best-.25){trip.best=distance;trip.progress=now;}
            if(now-trip.progress<200){
                BuilderFlight.towardStorage(level,worker,at);return true;
            }
        }
        if(trip!=null){
            if(BuilderFlight.depotBound(worker,trip.target))BuilderFlight.stop(worker);
            trips.remove(worker);retryAfter.put(worker,now+200);
        }
        return BuilderReturnService.approach(level,worker,chest,.83);
    }
    static int configure(ServerLevel level,ServerPlayer player,WorkerStationBlockEntity table,boolean remove){
        if(remove){
            if(table.enderGolem()==null)return 0;
            if(!(level.getEntity(table.enderGolem()) instanceof BuilderGolem relay)||!linked(relay,table)){
                player.sendSystemMessage(Component.literal("Relay is unavailable; load its chunk before removing it."));return 0;
            }
            table.linkEnderGolem(player.getUUID(),null);relay.discard();
            player.sendSystemMessage(Component.literal("Ender Golem removed. OnSite inventory unchanged."));return 1;
        }
        return place(level,player,table,player.blockPosition().offset(2,1,0),
                net.minecraft.world.item.ItemStack.EMPTY)?1:0;
    }
    public static boolean place(ServerLevel level,net.minecraft.world.entity.player.Player player,
            WorkerStationBlockEntity table,BlockPos spawn,net.minecraft.world.item.ItemStack item){
        if(!table.canConfigure(player.getUUID())||!level.mayInteract(player,spawn)
                ||table.enderGolem()!=null||BuilderSupplyInventory.selectedStorage(table)==null){
            player.sendSystemMessage(Component.literal("Link OnSite Storage first; only one Ender Golem per Planner."));return false;
        }
        if(!level.hasChunkAt(spawn)||!level.getBlockState(spawn).isAir()
                ||!level.getBlockState(spawn.above()).isAir()){
            player.sendSystemMessage(Component.literal("Need two blocks of empty space to place the Ender Golem."));return false;
        }
        var relay=new BuilderGolem(WorksiteContent.ENDER_GOLEM,level);
        relay.assign(table.getBlockPos(),player.getUUID());
        relay.setCreativeFlightEnabled(true);
        relay.setPropellerEnabled(true);
        var custom=item.get(net.minecraft.core.component.DataComponents.CUSTOM_NAME);
        relay.setCustomName(custom==null?Component.literal("Ender Golem"):custom);
        relay.setCustomNameVisible(true);
        Vec3 feet=Vec3.atBottomCenterOf(spawn);
        relay.setPos(feet.x,feet.y,feet.z);
        if(!BuilderFlight.clear(level,relay,feet)||!level.addFreshEntity(relay))return false;
        if(!table.linkEnderGolem(player.getUUID(),relay.getUUID())){relay.discard();return false;}
        player.sendSystemMessage(Component.literal("Ender Golem linked to this Planner's OnSite Storage."));return true;
    }
}
