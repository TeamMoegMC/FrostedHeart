package com.teammoeg.frostedresearch.knowledge.network;

import com.teammoeg.chorda.network.CMessage;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeClientState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import java.util.UUID;
import java.util.function.Supplier;

/** A field snapshot or a run ID announcing a pending reading, without the rest of the knowledge archive. */
public record FieldUpdatePacket(CompoundTag trials) implements CMessage {
    public FieldUpdatePacket(FriendlyByteBuf buf) { this(buf.readNbt()); }

    /** Hide the next switch until the normal results snapshot arrives. No report or save write is needed. */
    public static FieldUpdatePacket measuring(UUID run) {
        var update = new CompoundTag();
        update.putUUID("measuring", run);
        return new FieldUpdatePacket(update);
    }

    @Override public void encode(FriendlyByteBuf buf) { buf.writeNbt(trials); }

    @Override public void handle(Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get();
        context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> KnowledgeClientState.fieldUpdate(trials)));
        context.setPacketHandled(true);
    }
}
