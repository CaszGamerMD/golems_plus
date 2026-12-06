package com.caszgamermd.golemsplus.builder;

import java.util.UUID;
import com.caszgamermd.golemsplus.world.WorkerStationBlockEntity;
import com.caszgamermd.golemsplus.world.WorksiteContent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;

/** Independent relay slot; never consumes a builder assignment. */
public final class EnderGolemItem extends Item {
    public EnderGolemItem(Properties p){super(p);}
    public static BuilderGolem placeLinked(ServerLevel level,WorkerStationBlockEntity table,UUID owner,BlockPos at){
        if(!table.isBuilder()||!owner.equals(table.owner())||table.enderRelay()!=null
                ||BuilderSupplyInventory.selectedStorage(table)==null
                ||!level.hasChunkAt(at)||!level.getBlockState(at).isAir()
                ||!level.getBlockState(at.above()).isAir())return null;
        var relay=new BuilderGolem(WorksiteContent.ENDER_GOLEM,level);
        relay.assign(table.getBlockPos(),owner);
        relay.setPos(at.getX()+.5,at.getY(),at.getZ()+.5);
        if(!level.addFreshEntity(relay))return null;
        if(!table.registerEnderRelay(relay.getUUID())){relay.discard();return null;}
        return relay;
    }
    @Override public InteractionResult useOn(UseOnContext c){
        var player=c.getPlayer();
        if(player==null)return InteractionResult.PASS;
        if(!(c.getLevel() instanceof ServerLevel level))return InteractionResult.SUCCESS;
        BlockPos at=c.getClickedPos().relative(c.getClickedFace());
        WorkerStationBlockEntity best=null;double distance=101;
        for(BlockPos p:BlockPos.betweenClosed(at.offset(-10,-5,-10),at.offset(10,5,10))){
            double d=p.distSqr(at);
            if(d>100||d>=distance||!level.hasChunkAt(p)||!level.mayInteract(player,p))continue;
            if(level.getBlockEntity(p) instanceof WorkerStationBlockEntity table
                    &&table.isBuilder()&&player.getUUID().equals(table.owner())){
                best=table;distance=d;
            }
        }
        if(best==null||!level.mayInteract(player,at)
                ||placeLinked(level,best,player.getUUID(),at)==null){
            player.sendSystemMessage(Component.literal("Place near your owned Builder Planner with linked OnSite Storage and no existing Ender Golem"));
            return InteractionResult.FAIL;
        }
        if(!player.getAbilities().instabuild)c.getItemInHand().shrink(1);
        player.sendSystemMessage(Component.literal("Ender Golem linked to Planner and OnSite Storage"));
        return InteractionResult.SUCCESS;
    }
}
