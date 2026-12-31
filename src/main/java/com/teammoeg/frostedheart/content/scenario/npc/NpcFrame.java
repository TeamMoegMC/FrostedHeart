package com.teammoeg.frostedheart.content.scenario.npc;

import com.teammoeg.chorda.network.CMessage;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.content.scenario.FHScenario;
import com.teammoeg.frostedheart.content.scenario.client.npc.NpcPlayback;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/** One reader's complete cue sheet for a block. A negative sequence withdraws the scene. */
public record NpcFrame(UUID scene, int sequence, int duration, int fade, List<Actor> actors, List<Cue> cues) implements CMessage {
    private static Vec3 readPoint(FriendlyByteBuf buf) {
        return new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
    }
    private static void writePoint(FriendlyByteBuf buf, Vec3 value) {
        buf.writeDouble(value.x).writeDouble(value.y).writeDouble(value.z);
    }

    public record Actor(String id, String skin, String hand, Vec3 position, Vec3 facing) {
        Actor(FriendlyByteBuf buf) {
            this(buf.readUtf(), buf.readUtf(), buf.readUtf(), readPoint(buf), readPoint(buf));
        }
        void write(FriendlyByteBuf buf) {
            buf.writeUtf(id).writeUtf(skin).writeUtf(hand);
            writePoint(buf, position);
            writePoint(buf, facing);
        }
    }

    /** Path is a movement polyline or a single object point. Actor targets follow the live actor instead. */
    public record Cue(String kind, String who, int at, int duration, String value, String target, List<Vec3> path) {
        Cue(FriendlyByteBuf buf) {
            this(buf.readUtf(), buf.readUtf(), buf.readVarInt(), buf.readVarInt(), buf.readUtf(), buf.readUtf(),
                    buf.readList(NpcFrame::readPoint));
        }
        void write(FriendlyByteBuf buf) {
            buf.writeUtf(kind).writeUtf(who).writeVarInt(at).writeVarInt(duration).writeUtf(value).writeUtf(target);
            buf.writeCollection(path, NpcFrame::writePoint);
        }
    }

    public NpcFrame(FriendlyByteBuf buf) {
        this(buf.readUUID(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readList(Actor::new), buf.readList(Cue::new));
    }

    @Override public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(scene).writeVarInt(sequence).writeVarInt(duration).writeVarInt(fade);
        buf.writeCollection(actors, (out, actor) -> actor.write(out));
        buf.writeCollection(cues, (out, cue) -> cue.write(out));
    }

    @Override public void handle(Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get();
        if (context.getDirection().getReceptionSide().isClient())
            context.enqueueWork(() -> NpcPlayback.accept(this));
        context.setPacketHandled(true);
    }

    public static void finished(UUID id, int sequence) {
        FHNetwork.INSTANCE.sendToServer(new Response(id, sequence, false));
    }

    public static void skip(UUID id, int sequence) {
        FHNetwork.INSTANCE.sendToServer(new Response(id, sequence, true));
    }

    /** Motion acknowledgements never advance a line of dialogue, even when the two overlap. */
    public record Response(UUID scene, int sequence, boolean skip) implements CMessage {
        public Response(FriendlyByteBuf buf) {
            this(buf.readUUID(), buf.readVarInt(), buf.readBoolean());
        }
        @Override public void encode(FriendlyByteBuf buf) {
            buf.writeUUID(scene).writeVarInt(sequence).writeBoolean(skip);
        }
        @Override public void handle(Supplier<NetworkEvent.Context> supplier) {
            var context = supplier.get();
            var player = context.getSender();
            if (player != null) context.enqueueWork(() -> {
                var conductor = FHScenario.getNullable(player);
                if (conductor == null) return;
                var stage = conductor.getCurrentAct().npcStage();
                if (stage != null) stage.respond(this);
            });
            context.setPacketHandled(true);
        }
    }
}
