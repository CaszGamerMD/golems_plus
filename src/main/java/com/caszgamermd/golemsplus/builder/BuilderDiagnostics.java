package com.caszgamermd.golemsplus.builder;

import com.caszgamermd.golemsplus.GolemsPlus;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** Explicit, bounded diagnostic replies; never broadcasts worker reports. */
public final class BuilderDiagnostics {
    private BuilderDiagnostics(){}
    public record Report(BlockPos table,String message) implements CustomPacketPayload {
        public static final Type<Report> TYPE=new Type<>(GolemsPlus.id("builder_diagnostics"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Report> CODEC=
                StreamCodec.of((buf,p)->{buf.writeBlockPos(p.table());buf.writeUtf(p.message(),24000);},
                        buf->new Report(buf.readBlockPos(),buf.readUtf(24000)));
        @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
    }
    public static void initialize(){
        PayloadTypeRegistry.clientboundPlay().register(Report.TYPE,Report.CODEC);
    }
    public static void send(ServerPlayer player,BlockPos table,String message){
        String bounded=message.length()>24000?message.substring(0,24000):message;
        if(ServerPlayNetworking.canSend(player,Report.TYPE))
            ServerPlayNetworking.send(player,new Report(table,bounded));
        else player.sendSystemMessage(Component.literal("[Builder] "+bounded));
    }
}
