package com.teammoeg.frostedheart.content.handheld.firearms.greybox;

import com.teammoeg.chorda.network.CMessage;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.client.GreyboxClient;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Supplier;

/** S2C binding acknowledgement, action state edge or one short-lived effect. */
public record GreyboxDisplay(int kind, int actorId, long session, int phase, int ticks, int duration, ReloadView reload, int result, long request,
                             @Nullable UUID stackId, @Nullable Vec3 end, @Nullable CompoundTag fields, int revision, boolean releaseInput) implements CMessage {
    public static final int BOUND = 0, STATE = 1, SHOT = 2, REFUSED = 3, TRACKING = 4;

    public boolean hitBlock() { return kind == SHOT && result == GreyboxHit.Outcome.BLOCKED.ordinal(); }

    public boolean hitEntity() { return kind == SHOT && result == GreyboxHit.Outcome.ENTITY.ordinal(); }

    /** Identifies a replayable step and its acknowledged marker prefix, including late tracking. */
    public record ReloadView(int action, int step, int markers, String slot, java.util.List<Integer> markerTicks, java.util.List<String> markerNames, int transferred) {
        public static final ReloadView IDLE = new ReloadView(0, 0, 0, "", java.util.List.of(), java.util.List.of(), 0);

        static ReloadView read(FriendlyByteBuf buf) {
            int id = buf.readVarInt();
            if (id == 0) return IDLE;
            int step = buf.readVarInt(), committed = buf.readVarInt();
            String slot = buf.readUtf(128);
            var ticks = buf.readList(FriendlyByteBuf::readVarInt);
            var names = buf.readBoolean() ? buf.readList(b -> b.readUtf(128)) : java.util.Collections.nCopies(ticks.size(), "roundAccepted");
            if (names.size() != ticks.size()) throw new IllegalArgumentException("Reload marker schedule mismatch");
            return new ReloadView(id, step, committed, slot, ticks, names, buf.readVarInt());
        }

        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(action);
            if (action == 0) return;
            buf.writeVarInt(step);
            buf.writeVarInt(markers);
            buf.writeUtf(slot, 128);
            buf.writeCollection(markerTicks, FriendlyByteBuf::writeVarInt);
            boolean custom = false;
            for (String event : markerNames) if (!event.equals("roundAccepted")) { custom = true; break; }
            buf.writeBoolean(custom);
            if (custom) buf.writeCollection(markerNames, (b, name) -> b.writeUtf(name, 128));
            buf.writeVarInt(transferred);
        }
    }

    static GreyboxDisplay bound(int player, long session, long request, UUID stackId,
                                GreyboxActions.Phase phase, int ticks, int duration, ReloadView reload) {
        return new GreyboxDisplay(BOUND, player, session, phase.ordinal(), ticks, duration, reload, -1, request, stackId, null, null, 0, false);
    }

    static GreyboxDisplay state(int player, long session, UUID stackId, GreyboxActions.Phase phase, int ticks, int duration, ReloadView reload) {
        return new GreyboxDisplay(STATE, player, session, phase.ordinal(), ticks, duration, reload, -1, 0, stackId, null, null, 0, false);
    }

    static GreyboxDisplay refused(int player, long session, int input, GreyboxActions.Phase phase, int ticks, int duration, ReloadView reload) {
        return new GreyboxDisplay(REFUSED, player, session, phase.ordinal(), ticks, duration, reload, -1, input, null, null, null, 0, false);
    }

    static GreyboxDisplay shot(int player, long session, UUID stackId, GreyboxActions.Phase phase, GreyboxHit.Outcome result, Vec3 impact) {
        return new GreyboxDisplay(SHOT, player, session, phase.ordinal(), 0, 0, ReloadView.IDLE, result.ordinal(), 0, stackId, impact, null, 0, false);
    }

    GreyboxDisplay tracking() {
        return new GreyboxDisplay(TRACKING, actorId, session, phase, ticks, duration, reload, result, request, stackId, end,
                fields, revision, releaseInput);
    }

    GreyboxDisplay envelope(int revision, boolean releaseInput, @Nullable CompoundTag fields) {
        return new GreyboxDisplay(kind, actorId, session, phase, ticks, duration, reload, result, request, stackId, end,
                fields, revision, releaseInput);
    }

    public GreyboxDisplay(FriendlyByteBuf buffer) {
        this(buffer.readUnsignedByte(), buffer.readVarInt(), buffer.readVarLong(), buffer.readUnsignedByte(),
                buffer.readVarInt(), buffer.readVarInt(), ReloadView.read(buffer), buffer.readByte(), buffer.readVarLong(), buffer.readBoolean() ? buffer.readUUID() : null,
                buffer.readBoolean() ? new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble()) : null, buffer.readNbt(), buffer.readVarInt(), buffer.readBoolean());
    }

    @Override
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeByte(kind);
        buffer.writeVarInt(actorId);
        buffer.writeVarLong(session);
        buffer.writeByte(phase);
        buffer.writeVarInt(ticks);
        buffer.writeVarInt(duration);
        reload.write(buffer);
        buffer.writeByte(result);
        buffer.writeVarLong(request);
        buffer.writeBoolean(stackId != null);
        if (stackId != null) buffer.writeUUID(stackId);
        buffer.writeBoolean(end != null);
        if (end != null) buffer.writeDouble(end.x).writeDouble(end.y).writeDouble(end.z);
        buffer.writeNbt(fields);
        buffer.writeVarInt(revision);
        buffer.writeBoolean(releaseInput);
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
