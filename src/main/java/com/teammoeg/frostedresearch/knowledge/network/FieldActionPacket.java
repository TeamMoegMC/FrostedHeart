package com.teammoeg.frostedresearch.knowledge.network;

import com.teammoeg.chorda.network.CMessage;
import com.teammoeg.frostedresearch.knowledge.experiment.FieldExperiments;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** Select a run or change a registration in a notebook, or retry the current question at a desk. */
public record FieldActionPacket(Action action, String run, String role, InteractionHand hand, int question) implements CMessage {
    public enum Action { SELECT, REMOVE, RETRY }

    public FieldActionPacket(FriendlyByteBuf buf) {
        this(buf.readEnum(Action.class), buf.readUtf(36), buf.readUtf(64), buf.readEnum(InteractionHand.class), buf.readVarInt());
    }

    @Override public void encode(FriendlyByteBuf buf) {
        buf.writeEnum(action).writeUtf(run).writeUtf(role).writeEnum(hand).writeVarInt(question);
    }

    @Override public void handle(Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get();
        context.enqueueWork(() -> {
            var player = context.getSender();
            if (player != null) FieldExperiments.action(player, this);
        });
        context.setPacketHandled(true);
    }
}
