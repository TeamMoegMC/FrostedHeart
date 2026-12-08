package com.teammoeg.frostedheart.content.space.communications;

import java.util.function.Supplier;
import com.teammoeg.chorda.network.CMessage;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/** Requests only a balance; ownership is resolved from the sender on the server. */
public final class StationCreditRequestPacket implements CMessage {
    public StationCreditRequestPacket() {}
    public StationCreditRequestPacket(FriendlyByteBuf buffer) {}
    @Override public void encode(FriendlyByteBuf buffer) {}
    @Override public void handle(Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();
        ctx.enqueueWork(()-> { if(ctx.getSender()!=null) StationCreditService.sync(ctx.getSender()); });
        ctx.setPacketHandled(true);
    }
}
