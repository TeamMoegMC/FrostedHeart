package com.teammoeg.frostedheart.content.health.energy;

import com.teammoeg.chorda.client.ClientUtils;
import com.teammoeg.chorda.network.CMessage;
import com.teammoeg.frostedheart.bootstrap.common.FHCapabilities;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Owner-only snapshot shared by the status wheel and drawing desk. */
public record PlayerEnergySyncPacket(int points) implements CMessage {
    public PlayerEnergySyncPacket(FriendlyByteBuf buffer) { this(buffer.readVarInt()); }

    @Override public void encode(FriendlyByteBuf buffer) { buffer.writeVarInt(points); }

    @Override public void handle(Supplier<NetworkEvent.Context> context) {
        context.get().enqueueWork(() -> FHCapabilities.PLAYER_ENERGY.getCapability(ClientUtils.getPlayer())
                .ifPresent(data -> data.receive(points)));
        context.get().setPacketHandled(true);
    }
}
