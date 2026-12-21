package com.teammoeg.frostedheart.content.scenario.objectives;

import java.util.function.Supplier;
import com.teammoeg.chorda.network.CMessage;
import com.teammoeg.frostedheart.content.scenario.FHScenario;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

public final class ObjectivePackets {
    private ObjectivePackets() {}

    public record Snapshot(CompoundTag data) implements CMessage {
        public Snapshot(FriendlyByteBuf buffer) { this(buffer.readNbt()); }
        public void encode(FriendlyByteBuf buffer) { buffer.writeNbt(data); }
        public void handle(Supplier<NetworkEvent.Context> supplier) {
            var ctx = supplier.get();
            if (ctx.getDirection().getReceptionSide().isClient())
                ctx.enqueueWork(() -> ObjectiveScreen.install(data));
            ctx.setPacketHandled(true);
        }
    }

    public record Action(String id, String action) implements CMessage {
        public Action(FriendlyByteBuf buffer) { this(buffer.readUtf(), buffer.readUtf()); }
        public void encode(FriendlyByteBuf buffer) { buffer.writeUtf(id); buffer.writeUtf(action); }
        public void handle(Supplier<NetworkEvent.Context> supplier) {
            var ctx = supplier.get();
            var player = ctx.getSender();
            if (player != null) ctx.enqueueWork(() -> {
                var owner = FHScenario.getNullable(player);
                if (owner == null) return;
                if (action.equals("track") || action.equals("archive") || action.equals("claim")
                        || action.equals("focus") || action.equals("unfocus"))
                    owner.objectives.action(id, action);
                else owner.objectives.debugAction(player, id, action);
            });
            ctx.setPacketHandled(true);
        }
    }
}
