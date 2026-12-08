package com.teammoeg.frostedheart.content.space.communications;

import java.util.function.Supplier;
import com.teammoeg.chorda.network.CMessage;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkEvent;

/** The client supplies only a station and optional recipe ID; prices and contents stay server-owned. */
public final class StationSupplyRequestPacket implements CMessage {
    private final String station;
    private final ResourceLocation purchase;
    public StationSupplyRequestPacket(String station,ResourceLocation purchase) { this.station=station;this.purchase=purchase; }
    public StationSupplyRequestPacket(FriendlyByteBuf b) { station=b.readUtf();purchase=b.readBoolean()?b.readResourceLocation():null; }
    @Override public void encode(FriendlyByteBuf b) { b.writeUtf(station);b.writeBoolean(purchase!=null);if(purchase!=null)b.writeResourceLocation(purchase); }
    @Override public void handle(Supplier<NetworkEvent.Context> context) {
        var ctx=context.get();ctx.enqueueWork(()->{if(ctx.getSender()!=null)StationSupplyService.handle(ctx.getSender(),station,purchase);});ctx.setPacketHandled(true);
    }
}
