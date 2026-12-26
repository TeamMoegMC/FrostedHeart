/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.content.town.network;

import java.util.BitSet;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import com.teammoeg.chorda.network.CMessage;
import com.teammoeg.frostedheart.content.town.TeamTownData;
import com.teammoeg.frostedheart.content.town.client.TownClientUpdates;
import com.teammoeg.frostedheart.item.townmanager.TownSealReviewScreen;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/** One page for the requesting administrator, independent of their own team's town view. */
public record TownSealReviewPacket(boolean pendingOnly, int hours, int offsetHours, int page, int pages, List<Entry> entries) implements CMessage {
    public static final int PAGE_SIZE = 3;

    /** The stable Chorda holder ID identifies the target even while its members are offline. */
    public record Entry(UUID teamId, String teamName, String townName, long modifiedAt, BitSet pixels, BitSet pending) {
        private Entry(FriendlyByteBuf buffer) {
            this(buffer.readUUID(), buffer.readUtf(), buffer.readUtf(), buffer.readLong(),
                    buffer.readFixedBitSet(TeamTownData.SEAL_BITS),
                    buffer.readBoolean() ? buffer.readFixedBitSet(TeamTownData.SEAL_BITS) : new BitSet());
        }
    }

    public TownSealReviewPacket(FriendlyByteBuf buffer) {
        this(buffer.readBoolean(), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readList(Entry::new));
    }

    @Override
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeBoolean(pendingOnly);
        buffer.writeVarInt(hours);
        buffer.writeVarInt(offsetHours);
        buffer.writeVarInt(page);
        buffer.writeVarInt(pages);
        buffer.writeCollection(entries, (out, entry) -> {
            out.writeUUID(entry.teamId());
            out.writeUtf(entry.teamName());
            out.writeUtf(entry.townName());
            out.writeLong(entry.modifiedAt());
            out.writeFixedBitSet(entry.pixels(), TeamTownData.SEAL_BITS);
            out.writeBoolean(!entry.pending().isEmpty());
            if (!entry.pending().isEmpty()) out.writeFixedBitSet(entry.pending(), TeamTownData.SEAL_BITS);
        });
    }

    @Override
    public void handle(Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        if (ctx.getDirection().getReceptionSide().isClient()) ctx.enqueueWork(() -> {
            if (TownClientUpdates.isCurrentConnection(ctx.getNetworkManager())) TownSealReviewScreen.open(this);
        });
        ctx.setPacketHandled(true);
    }
}
