package com.caszgamermd.golemsplus.worker;

import com.caszgamermd.golemsplus.beekeeper.BeekeeperGolem;
import com.caszgamermd.golemsplus.builder.BuilderGolem;
import com.caszgamermd.golemsplus.cooking.ChefGolem;
import com.caszgamermd.golemsplus.fishing.FisherGolem;
import com.caszgamermd.golemsplus.trader.TraderGolem;
import com.caszgamermd.golemsplus.world.WorkerStationBlockEntity;
import com.caszgamermd.golemsplus.world.WorksiteContent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

/**
 * Crafted worker: use on the ground near an owned matching job block.
 * An entity is not created for free by the workstation.
 */
public final class WorkerGolemItem extends Item {
    private final WorkerSpecialty profession;
    private final boolean enderRelay;
    public WorkerGolemItem(WorkerSpecialty profession,Properties properties) {
        this(profession,properties,false);
    }
    public WorkerGolemItem(WorkerSpecialty profession,Properties properties,boolean enderRelay) {
        super(properties);
        this.profession=profession;
        this.enderRelay=enderRelay;
    }
    @Override public InteractionResult useOn(UseOnContext context) {
        Player player=context.getPlayer();
        if(player==null)return InteractionResult.PASS;
        if(!(context.getLevel() instanceof ServerLevel level))
            return InteractionResult.SUCCESS;
        BlockPos placed=context.getClickedPos().relative(context.getClickedFace());
        if(!level.getBlockState(placed).isAir()
                ||!level.getBlockState(placed.above()).isAir()) {
            player.sendSystemMessage(Component.literal(
                    "Need two blocks of empty space to place this Golem"));
            return InteractionResult.FAIL;
        }
        WorkerStationBlockEntity station=null;
        BlockPos nearest=null;
        double best=Double.MAX_VALUE;
        for(int dx=-10;dx<=10;dx++)for(int dy=-5;dy<=5;dy++)
            for(int dz=-10;dz<=10;dz++){
                BlockPos pos=placed.offset(dx,dy,dz);
                double distance=placed.distSqr(pos);
                if(distance>100||distance>=best||!level.hasChunkAt(pos))continue;
                if(!(level.getBlockEntity(pos) instanceof WorkerStationBlockEntity found)
                        ||!(found.getBlockState().getBlock()
                             instanceof com.caszgamermd.golemsplus.world.WorkerStationBlock block)
                        ||block.specialty()!=profession
                        ||!level.mayInteract(player,pos)
                        ||(found.owner()!=null
                            &&!found.owner().equals(player.getUUID())))continue;
                station=found;nearest=pos;best=distance;
            }
        if(station==null){
            player.sendSystemMessage(Component.literal(
                    "Place near your matching job block (within 10 blocks)"));
            return InteractionResult.FAIL;
        }
        if(!station.claimIfUnowned(player.getUUID())){
            player.sendSystemMessage(Component.literal(
                    "This job block belongs to another player"));
            return InteractionResult.FAIL;
        }
        if(enderRelay){
            if(!level.mayInteract(player,placed))return InteractionResult.FAIL;
            if(!com.caszgamermd.golemsplus.builder.EnderSupplyRelay.place(
                    level,player,station,placed,context.getItemInHand()))return InteractionResult.FAIL;
            if(!player.getAbilities().instabuild)context.getItemInHand().shrink(1);
            return InteractionResult.SUCCESS;
        }
        int count=switch(profession) {
            case BUILDER -> station.builderWorkerIds().size();
            case TRADER -> station.traderWorkerIds().size();
            case BEEKEEPER -> station.beekeeperWorkers().size();
            case COOKING -> station.chefWorkerIds().size();
            case FISHING -> station.fisherWorkerIds().size();
        };
        if(count>=(profession==WorkerSpecialty.BUILDER?8:4)){
            player.sendSystemMessage(Component.literal(
                    "This workstation already has its maximum crew"));
            return InteractionResult.FAIL;
        }
        PathfinderMob worker=switch(profession) {
            case BUILDER -> new BuilderGolem(WorksiteContent.BUILDER_GOLEM,level);
            case TRADER -> new TraderGolem(WorksiteContent.TRADER_GOLEM,level);
            case BEEKEEPER -> new BeekeeperGolem(WorksiteContent.BEEKEEPER_GOLEM,level);
            case COOKING -> new ChefGolem(WorksiteContent.CHEF_GOLEM,level);
            case FISHING -> new FisherGolem(WorksiteContent.FISHER_GOLEM,level);
        };
        if(worker==null)return InteractionResult.FAIL;
        if(worker instanceof BuilderGolem g)g.assign(nearest,player.getUUID());
        else if(worker instanceof TraderGolem g)g.assign(nearest,player.getUUID());
        else if(worker instanceof BeekeeperGolem g)g.assign(nearest,player.getUUID());
        else if(worker instanceof ChefGolem g)g.assign(nearest,player.getUUID());
        else if(worker instanceof FisherGolem g)g.assign(nearest,player.getUUID());
        if(context.getItemInHand().has(net.minecraft.core.component.DataComponents.CUSTOM_NAME))
            worker.setCustomName(context.getItemInHand().get(
                    net.minecraft.core.component.DataComponents.CUSTOM_NAME));
        worker.setPos(placed.getX()+.5,placed.getY(),placed.getZ()+.5);
        if(!level.addFreshEntity(worker)){
            player.sendSystemMessage(Component.literal("Cannot place Golem here"));
            return InteractionResult.FAIL;
        }
        if(!station.registerCraftedWorker(profession,worker.getUUID())){
            worker.discard();
            player.sendSystemMessage(Component.literal(
                    "Could not register Golem with this workstation"));
            return InteractionResult.FAIL;
        }
        if(!player.getAbilities().instabuild)
            context.getItemInHand().shrink(1);
        player.sendSystemMessage(Component.literal(
                profession.name()+" Golem assigned to "+nearest.toShortString()));
        return InteractionResult.SUCCESS;
    }
}
