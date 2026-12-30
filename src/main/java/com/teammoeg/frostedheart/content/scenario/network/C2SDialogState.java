package com.teammoeg.frostedheart.content.scenario.network;

import java.util.UUID;
import java.util.function.Supplier;
import com.teammoeg.chorda.network.CMessage;
import com.teammoeg.frostedheart.content.scenario.DialogFreeze;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

public record C2SDialogState(UUID token, boolean open) implements CMessage {
    public C2SDialogState(FriendlyByteBuf buf) { this(buf.readUUID(), buf.readBoolean()); }
    public void encode(FriendlyByteBuf buf) { buf.writeUUID(token).writeBoolean(open); }
    public void handle(Supplier<NetworkEvent.Context> supplier) {
        var ctx = supplier.get();
        var player = ctx.getSender();
        if (player != null) ctx.enqueueWork(() -> DialogFreeze.response(player, token, open));
        ctx.setPacketHandled(true);
    }
}
