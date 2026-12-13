package com.teammoeg.frostedheart.content.handheld.firearms.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.teammoeg.frostedheart.content.handheld.firearms.ViewmodelPose;
import net.minecraft.resources.ResourceLocation;
import java.io.IOException;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** Rigid display transforms in baked item coordinates. Geometry is shared by every clip and frame. */
final class WeaponRig {
    record Clip(float sourceSeconds, float startSeconds, float playbackSeconds, Track[] tracks, Visibility[] visibility, com.teammoeg.frostedheart.content.handheld.firearms.ViewmodelPose.Track view) {
        boolean animates(int part) { return tracks[part] != null; }

        /** Returns the authored visibility at this source time. */
        boolean visible(int part, float seconds) {
            return visibility[part] == null || visibility[part].at(seconds);
        }

        /** Convert a normalized gameplay phase to the authored timeline, including shorter pack overrides. */
        float timeAt(float progress) {
            return Math.min(sourceSeconds, startSeconds + playbackSeconds * progress);
        }

        /** Returns the normalized position within this binding's window. */
        float progressAt(float seconds) {
            return playbackSeconds == 0 ? 0 : Mth.clamp((seconds - startSeconds) / playbackSeconds, 0, 1);
        }
    }

    private record Visibility(float[] seconds, boolean[] values) {
        boolean at(float time) {
            int key = Arrays.binarySearch(seconds, time);
            return values[key >= 0 ? key : Math.max(0, -key - 2)];
        }
    }

    private record Track(float[] seconds, Matrix4f[] transforms, Matrix4f[] beforeJumps) {
        void sample(float time, Matrix4f out) {
            int i = Arrays.binarySearch(seconds, time);
            if (i >= 0) { out.set(transforms[i]); return; }
            int next = -i - 1;
            if (next == 0 || next == seconds.length) {
                out.set(transforms[next == 0 ? 0 : next - 1]);
                return;
            }
            float fraction = (time - seconds[next - 1]) / (seconds[next] - seconds[next - 1]);
            Matrix4f end = beforeJumps == null || beforeJumps[next] == null ? transforms[next] : beforeJumps[next];
            transforms[next - 1].lerp(end, fraction, out);
        }
    }
    private static final String[] HANDS = {"fh_grip_main", "fh_grip_support", "fh_grip_left_main", "fh_grip_left_support"};
    record HipView(float x, float y, float z, float pitch, float yaw, float roll) {
        static final HipView IDENTITY = new HipView(0, 0, 0, 0, 0, 0);

        static HipView read(JsonArray values) {
            if (values.size() != 6) throw new IllegalArgumentException("Expected six placement coordinates");
            for (var value : values) if (!Float.isFinite(value.getAsFloat())) {
                throw new IllegalArgumentException("Non-finite placement coordinate");
            }
            return new HipView(values.get(0).getAsFloat(), values.get(1).getAsFloat(), values.get(2).getAsFloat(),
                    values.get(3).getAsFloat(), values.get(4).getAsFloat(), values.get(5).getAsFloat());
        }
    }
    final HipView hip;
    final String[] parts;
    private final String[] channels;
    private final Matrix4f[] handBind;
    private final Matrix4f[] skinMount;
    final Map<String, Clip> clips = new HashMap<>();
    final Map<String, SightAnchor> sights = new HashMap<>();

    WeaponRig(JsonObject document, ViewmodelClips.Source source) {
        var names = document.getAsJsonArray("parts");
        parts = new String[names.size()];
        for (int i = 0; i < parts.length; i++) parts[i] = names.get(i).getAsString();
        var hands = document.getAsJsonObject("handBind");
        handBind = hands == null ? new Matrix4f[0] : new Matrix4f[HANDS.length];
        skinMount = new Matrix4f[HANDS.length];
        var mounts = document.getAsJsonObject("skinMount");
        channels = Arrays.copyOf(parts, parts.length + handBind.length);
        for (int i = 0; i < handBind.length; i++) {
            channels[parts.length + i] = HANDS[i];
            handBind[i] = readMatrix(hands.getAsJsonArray(HANDS[i]));
            if (mounts != null && mounts.has(HANDS[i])) {
                try {
                    skinMount[i] = readMatrix(mounts.getAsJsonArray(HANDS[i]), 0);
                } catch (RuntimeException invalid) {
                    com.mojang.logging.LogUtils.getLogger().warn("Ignoring skin mount {}: {}", HANDS[i], invalid.toString());
                }
            }
        }
        var view = document.getAsJsonArray("hipView");
        hip = view == null ? HipView.IDENTITY : HipView.read(view);
        if (document.has("sights")) {
            document.getAsJsonObject("sights").entrySet().forEach(entry -> {
                try { sights.put(entry.getKey(), new SightAnchor(entry.getValue().getAsJsonObject(), this)); }
                catch (RuntimeException invalid) { com.mojang.logging.LogUtils.getLogger().warn("Invalid sight {}: {}", entry.getKey(), invalid.toString()); }
            });
        }
        readClips(document.getAsJsonObject("clips"), source);
        // Variants share their base window and all unchanged tracks. Null hides one part for this clip.
        if (document.has("variants")) {
            for (var entry : document.getAsJsonObject("variants").entrySet()) {
                try {
                    bindVariant(entry.getKey(), entry.getValue().getAsJsonObject());
                } catch (RuntimeException invalid) {
                    com.mojang.logging.LogUtils.getLogger().warn("Skipping animation variant {}: {}", entry.getKey(), invalid.toString());
                }
            }
        }
    }

    /** An extended display shares the baked tracks without adding its own clips to the base rig. */
    WeaponRig(WeaponRig base, JsonObject additions, ViewmodelClips.Source source) {
        parts = base.parts;
        channels = base.channels;
        handBind = base.handBind;
        skinMount = base.skinMount;
        hip = base.hip;
        sights.putAll(base.sights);
        clips.putAll(base.clips);
        readClips(additions, source);
    }

    private void readClips(JsonObject entries, ViewmodelClips.Source source) {
        for (var entry : entries.entrySet()) {
            String name = entry.getKey();
            try {
                var ref = entry.getValue();
                if (ref.isJsonObject()) clips.put(name, readClip(name, ref.getAsJsonObject()));
                else try (var reader = source.open(new ResourceLocation(ref.getAsString()))) {
                    clips.put(name, readClip(name, JsonParser.parseReader(reader).getAsJsonObject()));
                }
            } catch (RuntimeException | IOException invalid) {
                com.mojang.logging.LogUtils.getLogger().warn("Skipping animation {} ({}): {}", name,
                        entry.getValue().isJsonPrimitive() ? entry.getValue().getAsString() : "inline", invalid.toString());
            }
        }
    }

    private void bindVariant(String name, JsonObject variant) {
        String baseName = variant.get("base").getAsString();
        Clip base = clips.get(baseName);
        if (base == null || clips.containsKey(name))
            throw new IllegalArgumentException("Invalid animation variant " + name + " based on " + baseName);
        Track[] tracks = base.tracks.clone();
        Visibility[] visibility = base.visibility.clone();
        for (var override : variant.getAsJsonObject("tracks").entrySet()) {
            int index = Arrays.asList(channels).indexOf(override.getKey());
            if (index < 0) throw new IllegalArgumentException("Unknown variant channel " + override.getKey());
            tracks[index] = override.getValue().isJsonNull() ? null : readTrack(override.getValue().getAsJsonArray());
        }
        readVisibility(variant, visibility);
        clips.put(name, new Clip(base.sourceSeconds, base.startSeconds, base.playbackSeconds, tracks, visibility, base.view));
    }

    int channelCount() { return channels.length; }

    int channelIndex(String name) {
        int index = Arrays.asList(channels).indexOf(name);
        if (index < 0) throw new IllegalArgumentException("Unknown animation bone " + name);
        return index;
    }

    private Clip readClip(String name, JsonObject json) {
        float duration = json.get("seconds").getAsFloat();
        if (!Float.isFinite(duration) || duration < 0) throw new IllegalArgumentException("Invalid clip duration");
        var authoredTracks = json.getAsJsonObject("tracks");
        Track[] tracks = new Track[channels.length];
        for (int i = 0; i < channels.length; i++) {
            if (!authoredTracks.has(channels[i])) continue;
            try {
                tracks[i] = readTrack(authoredTracks.getAsJsonArray(channels[i]));
            } catch (RuntimeException invalid) {
                com.mojang.logging.LogUtils.getLogger().warn("Skipping {} channel {}: {}", name, channels[i], invalid.toString());
            }
        }
        Visibility[] visibility = new Visibility[parts.length];
        readVisibility(json, visibility);
        var view = json.has("view") ? ViewmodelClips.linear(json.getAsJsonArray("view"), net.minecraft.util.GsonHelper.getAsBoolean(json, "viewOverlayAim", false),
                net.minecraft.util.GsonHelper.getAsString(json, "viewAimedVariant", "")) : null;
        if (json.has("playback")) {
            var window = json.getAsJsonObject("playback");
            double start = window.get("start").getAsDouble();
            double end = window.get("end").getAsDouble();
            if (!(start >= 0 && start <= end && end <= duration + 1e-5)) throw new IllegalArgumentException("Invalid playback window");
            return new Clip(duration, (float) start, (float) (end - start), tracks, visibility, view);
        }
        return new Clip(duration, 0, duration, tracks, visibility, view);
    }

    private void readVisibility(JsonObject json, Visibility[] result) {
        if (!json.has("visibility")) return;
        for (var entry : json.getAsJsonObject("visibility").entrySet()) {
            int part = channelIndex(entry.getKey());
            if (part >= parts.length) throw new IllegalArgumentException("Visibility requires a model part: " + entry.getKey());
            var rows = entry.getValue().getAsJsonArray();
            if (rows.isEmpty()) throw new IllegalArgumentException("Empty visibility track for " + entry.getKey());
            float[] seconds = new float[rows.size()];
            boolean[] values = new boolean[rows.size()];
            for (int i = 0; i < rows.size(); i++) {
                var row = rows.get(i).getAsJsonArray();
                seconds[i] = row.get(0).getAsFloat();
                if (!Float.isFinite(seconds[i]) || seconds[i] < 0 || (i > 0 && seconds[i] <= seconds[i - 1]))
                    throw new IllegalArgumentException("Unordered visibility keys for " + entry.getKey());
                if (!row.get(1).isJsonPrimitive() || !row.get(1).getAsJsonPrimitive().isBoolean())
                    throw new IllegalArgumentException("Visibility must be a boolean for " + entry.getKey());
                values[i] = row.get(1).getAsBoolean();
            }
            result[part] = new Visibility(seconds, values);
        }
    }

    private static Track readTrack(JsonArray rows) {
        if (rows.isEmpty()) throw new IllegalArgumentException("Empty animation channel");
        float[] seconds = new float[rows.size()];
        Matrix4f[] matrices = new Matrix4f[rows.size()];
        Matrix4f[] beforeJumps = null;
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i).getAsJsonArray();
            seconds[i] = row.get(0).getAsFloat();
            if (!Float.isFinite(seconds[i]) || seconds[i] < 0 || (i > 0 && seconds[i] <= seconds[i - 1]))
                throw new IllegalArgumentException("Invalid channel timestamp at " + i);
            matrices[i] = readMatrix(row);
            if (row.size() == 25) {
                if (i == 0) throw new IllegalArgumentException("The first animation key has no left interval");
                if (beforeJumps == null) beforeJumps = new Matrix4f[rows.size()];
                beforeJumps[i] = readMatrix(row, 13);
            } else if (row.size() != 13) throw new IllegalArgumentException("Invalid animation key width");
        }
        return new Track(seconds, matrices, beforeJumps);
    }

    private static Matrix4f readMatrix(JsonArray row) {
        return readMatrix(row, 1);
    }

    private static Matrix4f readMatrix(JsonArray row, int start) {
        Matrix4f matrix = new Matrix4f();
        for (int k = 0; k < 12; k++) matrix.set(k / 3, k % 3, row.get(start + k).getAsFloat());
        if (!matrix.isFinite()) throw new IllegalArgumentException("Non-finite channel transform");
        return matrix.determineProperties();
    }

    /** Owner-held frames blend across state edges, observers can sample any synchronized frame directly. */
    static final class Mixer {
        final WeaponLayers.Frame layerFrame = new WeaponLayers.Frame();
        private final PoseBlend transition = new PoseBlend();
        private Matrix4f[] applied, blendFrom;
        private boolean[] propBlend;
        private float lastTime;
        private WeaponRig activeRig;
        private Clip targetClip;
        private long segment;
        private double changedAt;
        private boolean resting, layered;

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

        /** Convert the sampled wrist to the skin contact frame after applying wrist-space offsets. */
        boolean mountSkin(boolean leftPrimary, boolean support, Matrix4f wrist) {
            Matrix4f mount = activeRig.skinMount[(leftPrimary ? 2 : 0) + (support ? 1 : 0)];
            if (mount == null) return false;
            wrist.mul(mount);
            return true;
        }

        /** Returns null once the static mesh represents every part's applied pose. */
        Matrix4f[] sample(WeaponRig rig, Clip clip, float time, double now) {
            return sample(rig, clip, time, now, null, false, 0, FirstPersonDisplay.DEFAULT_BLEND_TICKS);
        }

        Matrix4f[] sample(WeaponRig rig, Clip clip, float time, double now, boolean[] props, boolean hasLayers, long nextSegment, float blendTicks) {
            if (activeRig != rig) {
                activeRig = rig;
                applied = matrices(rig.channels.length);
                blendFrom = matrices(rig.channels.length);
                propBlend = new boolean[rig.parts.length];
                targetClip = null;
                layered = false;
                resting = true;
            }
            if (resting && clip == null && !hasLayers) return null;

            if (clip != targetClip || segment != nextSegment || layered != hasLayers) {
                for (int i = 0; i < applied.length; i++) {
                    blendFrom[i].set(applied[i]);
                    // A new segment can reuse the same channel for a different object.
                    if (props != null && i < props.length && props[i]) {
                        propBlend[i] = segment == nextSegment && targetClip != null
                                && targetClip.animates(i) && targetClip.visible(i, lastTime)
                                && applied[i].determinant3x3() > 1e-10f;
                    }
                }
                segment = nextSegment;
                layered = hasLayers;
                targetClip = clip;
                changedAt = now;
                resting = false;
            }
            lastTime = time;
            float blend = ViewmodelPose.transitionWeight(now - changedAt, blendTicks);
            if (clip == null && !hasLayers && blend == 1) {
                for (var transform : applied) transform.identity();
                resting = true;
                return null;
            }
            for (int i = 0; i < applied.length; i++) {
                samplePart(clip, i, time, applied[i]);
                if (props != null && i < props.length && props[i]) {
                    // Hidden or newly appearing props have no pose to interpolate from.
                    if (blend >= 1 || !propBlend[i]) continue;
                    if (clip == null || !clip.animates(i) || !clip.visible(i, time)
                            || applied[i].determinant3x3() <= 1e-10f) {
                        propBlend[i] = false;
                        continue;
                    }
                } else if (hasLayers) layerFrame.apply(i, applied[i]);
                if (blend < 1) transition.apply(blendFrom[i], applied[i], blend, applied[i]);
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
