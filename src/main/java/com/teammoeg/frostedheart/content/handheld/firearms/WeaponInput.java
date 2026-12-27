package com.teammoeg.frostedheart.content.handheld.firearms;

import com.teammoeg.chorda.network.CMessage;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** C2S game intent; no hit, rotation, quantity, target or damage is supplied by the client. */
public record WeaponInput(int op, long token, int number, int itemId) implements CMessage {
    public static final int BIND = 0, PRIMARY_DOWN = 1, PRIMARY_UP = 2, REPLENISH = 3, CANCEL = 4, TOGGLE_LOW_READY = 5, AUXILIARY_DOWN = 6, AUXILIARY_UP = 7, SWITCH_MODE = 8;

    public static WeaponInput bind(long request, int slot, WeaponItem item) {
        return new WeaponInput(BIND, request, slot, net.minecraft.world.item.Item.getId(item));
    }

    public static WeaponInput action(int op, long session, int sequence) {
        return new WeaponInput(op, session, sequence, -1);
    }

    public WeaponInput(FriendlyByteBuf buffer) {
        this(buffer.readUnsignedByte(), buffer);
    }

    private WeaponInput(int op, FriendlyByteBuf buffer) {
        this(op, buffer.readVarLong(), buffer.readVarInt(), op == BIND ? buffer.readVarInt() : -1);
    }

    @Override
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeByte(op);
        buffer.writeVarLong(token);
        buffer.writeVarInt(number);
        if (op == BIND) buffer.writeVarInt(itemId);
    }

    @Override
    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        if (context.getDirection() == NetworkDirection.PLAY_TO_SERVER
                && op >= BIND && op <= SWITCH_MODE) {
            context.enqueueWork(() -> {
                ServerPlayer sender = context.getSender();
                if (sender != null && sender.connection.isAcceptingMessages()) WeaponServer.receive(sender, this);
            });
        }
        context.setPacketHandled(true);
    }
}
