package com.teammoeg.frostedheart.content.plc;

import com.teammoeg.chorda.network.CMessage;
import com.teammoeg.frostedheart.FHNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** Apply the source and channel map together after compilation. */
public record PlcApply(BlockPos pos, CompoundTag data) implements CMessage {
    static void send(BlockPos pos, CompoundTag config) {
        PlcSource.fragments(config, part -> FHNetwork.INSTANCE.sendToServer(new PlcApply(pos, part)));
    }

    public PlcApply(FriendlyByteBuf buf) { this(buf.readBlockPos(), buf.readNbt()); }
    public void encode(FriendlyByteBuf buf) { buf.writeBlockPos(pos).writeNbt(data); }
    public void handle(Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        ctx.enqueueWork(() -> {
            var player = ctx.getSender();
            if (player == null || data == null || !player.mayBuild() || !pos.closerToCenterThan(player.position(), 8)
                    || !(player.level().getBlockEntity(pos) instanceof Plc plc)) return;
            try {
                if (!(player.containerMenu instanceof PlcMenu menu) || menu.getBlock() != plc) return;
                var complete = menu.upload.accept(data);
                if (complete != null) plc.apply(complete);
            } catch (RuntimeException ex) {
                player.displayClientMessage(Component.translatable("gui.frostedheart.plc.error.prefix",
                        Component.translatable("block.frostedheart.plc"), PlcSource.diagnostic(PlcSource.message(ex))), false);
            }
        });
        ctx.setPacketHandled(true);
    }
}
