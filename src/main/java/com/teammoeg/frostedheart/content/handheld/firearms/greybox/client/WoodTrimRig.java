package com.teammoeg.frostedheart.content.handheld.firearms.greybox.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.FrostspinePose.Cue;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** Rigid display transforms in baked item coordinates. Geometry is shared by every clip and frame. */
final class WoodTrimRig {
    record Clip(float sourceSeconds, float startSeconds, float playbackSeconds, Track[] tracks) {
        boolean animates(int part) { return tracks[part] != null; }

        /** Convert a normalized gameplay phase to the authored timeline, including shorter pack overrides. */
        float timeAt(float progress) {
            return Math.min(sourceSeconds, startSeconds + playbackSeconds * progress);
        }
    }

    private record Track(float[] seconds, Matrix4f[] transforms) {
        void sample(float time, Matrix4f out) {
            int i = Arrays.binarySearch(seconds, time);
            if (i >= 0) { out.set(transforms[i]); return; }
            int next = -i - 1;
            if (next == 0 || next == seconds.length) {
                out.set(transforms[next == 0 ? 0 : next - 1]);
                return;
            }
            float fraction = (time - seconds[next - 1]) / (seconds[next] - seconds[next - 1]);
            transforms[next - 1].lerp(transforms[next], fraction, out);
        }
    }
    private static final String[] HANDS = {"fh_grip_main", "fh_grip_support", "fh_grip_left_main", "fh_grip_left_support"};
    record HipView(float x, float y, float z, float pitch, float yaw, float roll) {}
    static final HipView LEGACY_VIEW = new HipView(.255F, -.32F, -.49F, -3, 6, 0);
    final HipView hip;
    final String[] parts;
    private final String[] channels;
    private final Matrix4f[] handBind;
    private final int handlePart;
    final int shellPart;
    final int cartridgePart;
    final Map<String, Clip> clips = new HashMap<>();

    WoodTrimRig(JsonObject document) {
        var names = document.getAsJsonArray("parts");
        parts = new String[names.size()];
        for (int i = 0; i < parts.length; i++) parts[i] = names.get(i).getAsString();
        var hands = document.getAsJsonObject("handBind");
        handBind = hands == null ? new Matrix4f[0] : new Matrix4f[HANDS.length];
        channels = Arrays.copyOf(parts, parts.length + handBind.length);
        for (int i = 0; i < handBind.length; i++) {
            channels[parts.length + i] = HANDS[i];
            handBind[i] = readMatrix(hands.getAsJsonArray(HANDS[i]));
        }
        var view = document.getAsJsonArray("hipView");
        hip = view == null ? LEGACY_VIEW : new HipView(view.get(0).getAsFloat(), view.get(1).getAsFloat(),
                view.get(2).getAsFloat(), view.get(3).getAsFloat(), view.get(4).getAsFloat(), view.get(5).getAsFloat());
        var partNames = Arrays.asList(parts);
        handlePart = partNames.indexOf("middle");
        shellPart = partNames.indexOf("fx_shell");
        cartridgePart = partNames.indexOf("refill_cartridge");
        for (var entry : document.getAsJsonObject("clips").entrySet()) {
            clips.put(entry.getKey(), readClip(entry.getKey(), entry.getValue().getAsJsonObject()));
        }
    }

    /** Maps the game cue to a rigid part clip. Manual shot feedback comes from the view pose. */
    static String clipName(Cue cue, boolean charged) {
        return switch (cue) {
            case CYCLE -> "held_cycle";
            case REFILL -> "held_refill";
            case INSPECT -> "exterior_study";
            case CHARGE -> "pose_compare";
            case ACCEPTED -> charged ? "tail_flex" : "";
            default -> "";
        };
    }

    private Clip readClip(String name, JsonObject json) {
        float duration = json.get("seconds").getAsFloat();
        var authoredTracks = json.getAsJsonObject("tracks");
        Track[] tracks = new Track[channels.length];
        for (int i = 0; i < channels.length; i++) {
            if (authoredTracks.has(channels[i])) tracks[i] = readTrack(authoredTracks.getAsJsonArray(channels[i]));
        }
        if (json.has("playback")) {
            var window = json.getAsJsonObject("playback");
            double start = window.get("start").getAsDouble();
            double end = window.get("end").getAsDouble();
            return new Clip(duration, (float) start, (float) (end - start), tracks);
        }
        // Earlier packs supplied the whole display study. Keep their original gesture timing.
        if (name.equals("exterior_study")) return new Clip(duration, .70F, .75F, tracks);
        return new Clip(duration, 0, duration, tracks);
    }

    private static Track readTrack(JsonArray rows) {
        float[] seconds = new float[rows.size()];
        Matrix4f[] matrices = new Matrix4f[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i).getAsJsonArray();
            seconds[i] = row.get(0).getAsFloat();
            matrices[i] = readMatrix(row);
        }
        return new Track(seconds, matrices);
    }

    private static Matrix4f readMatrix(JsonArray row) {
        Matrix4f matrix = new Matrix4f();
        for (int k = 0; k < 12; k++) matrix.set(k / 3, k % 3, row.get(k + 1).getAsFloat());
        return matrix.determineProperties();
    }

    /** Owner-held frames blend across state edges, observers can sample any synchronized frame directly. */
    static final class Mixer {
        private static final float BLEND_TICKS = 2;
        private Matrix4f[] applied, blendFrom;
        private WoodTrimRig activeRig;
        private Clip targetClip;
        private double changedAt;
        private boolean resting;

        void reset() { activeRig = null; }

        /** Writes the authored skin pose in the gun root frame, including its local length scale. */
        boolean hand(boolean leftPrimary, boolean support, Matrix4f out) {
            if (activeRig == null || activeRig.handBind.length == 0) return false;
            int hand = (leftPrimary ? 2 : 0) + (support ? 1 : 0);
            Matrix4f bind = activeRig.handBind[hand];
            if (resting) out.set(bind);
            else applied[activeRig.parts.length + hand].mul(bind, out);
            return true;
        }

        /** Applies the same blended part transform just used to draw the handle. */
        boolean followHandle(Vector3f point) {
            if (activeRig == null || activeRig.handlePart < 0 || resting) return false;
            applied[activeRig.handlePart].transformPosition(point);
            return true;
        }

        /** Returns null once the static mesh represents every part's applied pose. */
        Matrix4f[] sample(WoodTrimRig rig, Clip clip, float time, double now) {
            if (activeRig != rig) {
                activeRig = rig;
                applied = matrices(rig.channels.length);
                blendFrom = matrices(rig.channels.length);
                targetClip = null;
                resting = true;
            }
            if (resting && clip == null) return null;

            if (clip != targetClip) {
                for (int i = 0; i < applied.length; i++) blendFrom[i].set(applied[i]);
                targetClip = clip;
                changedAt = now;
                resting = false;
            }
            float blend = Mth.clamp((float) (now - changedAt) / BLEND_TICKS, 0, 1);
            if (clip == null && blend == 1) {
                for (var transform : applied) transform.identity();
                resting = true;
                return null;
            }
            for (int i = 0; i < applied.length; i++) {
                samplePart(clip, i, time, applied[i]);
                if (blend < 1) blendFrom[i].lerp(applied[i], blend, applied[i]);
            }
            return applied;
        }

        private static Matrix4f[] matrices(int count) {
            Matrix4f[] result = new Matrix4f[count];
            Arrays.setAll(result, i -> new Matrix4f());
            return result;
        }
    }

    static void samplePart(Clip clip, int part, float seconds, Matrix4f out) {
        Track track = clip == null ? null : clip.tracks[part];
        if (track == null) out.identity();
        else track.sample(seconds, out);
    }
}
