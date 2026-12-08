package com.teammoeg.frostedheart.content.handheld.firearms.greybox;

import com.teammoeg.chorda.network.CMessage;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.client.GreyboxClient;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Supplier;

/** S2C binding acknowledgement, action state edge or one short-lived effect. */
public record GreyboxDisplay(int kind, int actorId, long session, int phase, int ticks, int duration, int result, long request,
                             @Nullable UUID stackId, @Nullable Vec3 end) implements CMessage {
    public static final int BOUND = 0, STATE = 1, SHOT = 2, REFUSED = 3;

    static GreyboxDisplay bound(int player, long session, long request, UUID stackId,
                                GreyboxActions.Phase phase, int ticks, int duration) {
        return new GreyboxDisplay(BOUND, player, session, phase.ordinal(), ticks, duration, -1, request, stackId, null);
    }

    static GreyboxDisplay state(int player, long session, UUID stackId, GreyboxActions.Phase phase, int ticks, int duration) {
        return new GreyboxDisplay(STATE, player, session, phase.ordinal(), ticks, duration, -1, 0, stackId, null);
    }

    static GreyboxDisplay refused(int player, long session, GreyboxActions.Phase phase, int ticks, int duration) {
        return new GreyboxDisplay(REFUSED, player, session, phase.ordinal(), ticks, duration, -1, 0, null, null);
    }

    static GreyboxDisplay shot(int player, long session, UUID stackId, GreyboxActions.Phase phase, GreyboxHit.Outcome result, Vec3 impact) {
        return new GreyboxDisplay(SHOT, player, session, phase.ordinal(), 0, 0, result.ordinal(), 0, stackId, impact);
    }

    public GreyboxDisplay(FriendlyByteBuf buffer) {
        this(buffer.readUnsignedByte(), buffer.readVarInt(), buffer.readVarLong(), buffer.readUnsignedByte(),
                buffer.readVarInt(), buffer.readVarInt(), buffer.readByte(), buffer.readVarLong(), buffer.readBoolean() ? buffer.readUUID() : null,
                buffer.readBoolean() ? new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble()) : null);
    }

    @Override
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeByte(kind);
        buffer.writeVarInt(actorId);
        buffer.writeVarLong(session);
        buffer.writeByte(phase);
        buffer.writeVarInt(ticks);
        buffer.writeVarInt(duration);
        buffer.writeByte(result);
        buffer.writeVarLong(request);
        buffer.writeBoolean(stackId != null);
        if (stackId != null) buffer.writeUUID(stackId);
        buffer.writeBoolean(end != null);
        if (end != null) buffer.writeDouble(end.x).writeDouble(end.y).writeDouble(end.z);
    }

    @Override
    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        if (context.getDirection() == NetworkDirection.PLAY_TO_CLIENT) {
            context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> GreyboxClient.accept(this)));
        }
        context.setPacketHandled(true);
    }
}
