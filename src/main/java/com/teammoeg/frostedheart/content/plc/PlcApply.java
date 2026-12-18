package com.teammoeg.frostedheart.content.plc;

import com.teammoeg.chorda.network.CMessage;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** Apply the source and channel map together after compilation. */
public record PlcApply(BlockPos pos, CompoundTag data) implements CMessage {
    public PlcApply(FriendlyByteBuf buf) { this(buf.readBlockPos(), buf.readNbt()); }
    public void encode(FriendlyByteBuf buf) { buf.writeBlockPos(pos).writeNbt(data); }
    public void handle(Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        ctx.enqueueWork(() -> {
            var player = ctx.getSender();
            if (player == null || data == null || !player.mayBuild() || !pos.closerToCenterThan(player.position(), 8)
                    || !(player.level().getBlockEntity(pos) instanceof Plc plc)) return;
            try {
                plc.apply(data);
            } catch (RuntimeException ex) {
                player.displayClientMessage(Component.literal("PLC: " + ex.getMessage()), false);
            }
        });
        ctx.setPacketHandled(true);
    }
}
