package com.teammoeg.frostedheart.content.handheld.firearms.greybox;

import com.teammoeg.chorda.network.CMessage;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** C2S game intent; no hit, rotation, quantity, target or damage is supplied by the client. */
public record GreyboxInput(int op, long token, int number, int profile) implements CMessage {
    public static final int BIND = 0, PRIMARY_DOWN = 1, PRIMARY_UP = 2, REPLENISH = 3, CANCEL = 4, TOGGLE_LOW_READY = 5, AUXILIARY_DOWN = 6, AUXILIARY_UP = 7, SWITCH_MODE = 8;

    public static GreyboxInput bind(long request, int slot, int profile) {
        return new GreyboxInput(BIND, request, slot, profile);
    }

    public static GreyboxInput action(int op, long session, int sequence) {
        return new GreyboxInput(op, session, sequence, -1);
    }

    public GreyboxInput(FriendlyByteBuf buffer) {
        this(buffer.readUnsignedByte(), buffer.readVarLong(), buffer.readVarInt(), buffer.readByte());
    }

    @Override
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeByte(op);
        buffer.writeVarLong(token);
        buffer.writeVarInt(number);
        buffer.writeByte(profile);
    }

    @Override
    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        if (context.getDirection() == NetworkDirection.PLAY_TO_SERVER
                && op >= BIND && op <= SWITCH_MODE) {
            context.enqueueWork(() -> {
                ServerPlayer sender = context.getSender();
                if (sender != null && sender.connection.isAcceptingMessages()) GreyboxActions.receive(sender, this);
            });
        }
        context.setPacketHandled(true);
    }
}
