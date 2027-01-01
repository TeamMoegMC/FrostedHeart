package com.teammoeg.frostedheart.content.scenario.npc;

import com.teammoeg.chorda.network.CMessage;
import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.content.scenario.FHScenario;
import com.teammoeg.frostedheart.content.scenario.client.npc.NpcPlayback;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.*;
import java.util.function.Supplier;

/** One reader's complete cue sheet for a block. A negative sequence withdraws the scene. */
public record NpcFrame(UUID scene, int sequence, int duration, int fade, List<Actor> actors, List<Cue> cues,
                       int blockId, int elapsed, Map<String, NpcAction> actions, List<Motion> motions,
                       Map<String, String> hands) implements CMessage {
    public NpcFrame(UUID scene, int sequence, int duration, int fade, List<Actor> actors, List<Cue> cues) {
        this(scene, sequence, duration, fade, actors, cues, sequence, 0, Map.of(), List.of(), initialHands(actors));
    }

    private static Map<String, String> initialHands(List<Actor> actors) {
        Map<String, String> hands = new HashMap<>();
        for (Actor actor : actors) {
            if (!actor.hand.isEmpty()) hands.put(actor.id + ".right_arm", actor.hand);
            if (!actor.offhand.isEmpty()) hands.put(actor.id + ".left_arm", actor.offhand);
        }
        return Map.copyOf(hands);
    }

    /** Motion times are absolute within a block, even when an obstruction replaces its remaining route. */
    public record Motion(int index, String id, String who, String other, int at, int repeat, Vec3 target, Vec3 grip) {
        public String actor(String role) { return role.equals("who") ? who : other; }
        public String hand(String bone) {
            int dot = bone.indexOf('.');
            return actor(bone.substring(0, dot)) + bone.substring(dot);
        }
        Motion(FriendlyByteBuf buf) {
            this(buf.readVarInt(), buf.readUtf(), buf.readUtf(), buf.readUtf(), buf.readVarInt(), buf.readVarInt(),
                    readPoint(buf), readPoint(buf));
        }
        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(index).writeUtf(id).writeUtf(who).writeUtf(other).writeVarInt(at).writeVarInt(repeat);
            writePoint(buf, target);
            writePoint(buf, grip);
        }
    }

    /** Project visual attachments from the snapshot. Reapplying the same tick never transfers an item twice. */
    public Map<String, String> handsAt(int tick) {
        if (tick <= elapsed || motions.isEmpty()) return hands;
        Map<String, String> result = null;
        // Transfers sharing a hand are disjoint, and motions are sorted by start time.
        for (Motion motion : motions) {
            var change = actions.get(motion.id).handoff();
            if (change == null) continue;
            int at = motion.at + change.at();
            if (at <= elapsed || at > tick) continue;
            if (result == null) result = new HashMap<>(hands);
            String from = motion.hand(change.from()), to = motion.hand(change.to());
            String item = result.remove(from);
            if (item == null || result.putIfAbsent(to, item) != null)
                throw new IllegalStateException("Expected occupied " + from + " and empty " + to + " for " + motion.id);
        }
        return result == null ? hands : Map.copyOf(result);
    }

    private static Vec3 readPoint(FriendlyByteBuf buf) {
        return new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
    }
    private static void writePoint(FriendlyByteBuf buf, Vec3 value) {
        buf.writeDouble(value.x).writeDouble(value.y).writeDouble(value.z);
    }

    public record Actor(String id, String skin, String hand, String offhand, Vec3 position, Vec3 facing) {
        public Actor(String id, String skin, String hand, Vec3 position, Vec3 facing) {
            this(id, skin, hand, "", position, facing);
        }
        Actor(FriendlyByteBuf buf) {
            this(buf.readUtf(), buf.readUtf(), buf.readUtf(), buf.readUtf(), readPoint(buf), readPoint(buf));
        }
        void write(FriendlyByteBuf buf) {
            buf.writeUtf(id).writeUtf(skin).writeUtf(hand).writeUtf(offhand);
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
        this(buf.readUUID(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readList(Actor::new), buf.readList(Cue::new), buf.readVarInt(), buf.readVarInt(),
                buf.readMap(b -> b.readUtf(), NpcAction::read), buf.readList(Motion::new),
                buf.readMap(b -> b.readUtf(), b -> b.readUtf()));
    }

    @Override public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(scene).writeVarInt(sequence).writeVarInt(duration).writeVarInt(fade);
        buf.writeCollection(actors, (out, actor) -> actor.write(out));
        buf.writeCollection(cues, (out, cue) -> cue.write(out));
        buf.writeVarInt(blockId).writeVarInt(elapsed);
        buf.writeMap(actions, (b, id) -> b.writeUtf(id), (b, action) -> action.write(b));
        buf.writeCollection(motions, (out, motion) -> motion.write(out));
        buf.writeMap(hands, (b, slot) -> b.writeUtf(slot), (b, item) -> b.writeUtf(item));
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
