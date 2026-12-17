package com.teammoeg.frostedresearch.knowledge.network;

import com.teammoeg.chorda.network.CMessage;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeClientState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** Refresh just the team's notes after a completed reading, without resending the knowledge archive. */
public record FieldUpdatePacket(CompoundTag trials) implements CMessage {
    public FieldUpdatePacket(FriendlyByteBuf buf) { this(buf.readNbt()); }

    @Override public void encode(FriendlyByteBuf buf) { buf.writeNbt(trials); }

    @Override public void handle(Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> KnowledgeClientState.fieldUpdate(trials)));
        context.setPacketHandled(true);
    }
}
