package com.teammoeg.frostedheart.content.handheld.firearms.greybox.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxItem;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxMotion.Playback;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Immutable compiled bone masks. A layer's playback time and contribution are independent. */
final class WeaponLayers {
    @FunctionalInterface
    private interface Value {
        float read(GreyboxItem item, ItemStack stack, Playback playback, double now, float aim);
    }
    private record Layer(Value time, Value weight, WoodTrimRig.Clip clip, boolean additive) {}
    private static final Value FULL = (i, s, p, t, a) -> 1;
    private final Layer[] layers;
    private final int[][] byBone;

    WeaponLayers(WoodTrimRig rig, JsonArray definitions) {
        List<Layer> compiled = new ArrayList<>();
        byBone = new int[rig.channelCount()][];
        for (int index = 0; index < definitions.size(); index++) {
            try {
                var json = definitions.get(index).getAsJsonObject();
                var clip = rig.clips.get(json.get("clip").getAsString());
                if (clip == null) throw new IllegalArgumentException("Unknown layer clip " + json.get("clip"));
                var bones = json.getAsJsonArray("bones");
                int[] mask = new int[bones.size()];
                for (int n = 0; n < mask.length; n++) mask[n] = rig.channelIndex(bones.get(n).getAsString());
                var layer = new Layer(value(json.get("time")), json.has("weight") ? value(json.get("weight")) : FULL,
                        clip, json.has("additive") && json.get("additive").getAsBoolean());
                int id = compiled.size();
                compiled.add(layer);
                for (int bone : mask) {
                    int[] ids = byBone[bone];
                    if (ids != null && ids[ids.length - 1] == id) continue;
                    int[] next = ids == null ? new int[1] : Arrays.copyOf(ids, ids.length + 1);
                    next[next.length - 1] = id;
                    byBone[bone] = next;
                }
            } catch (RuntimeException invalid) {
                com.mojang.logging.LogUtils.getLogger().warn("Skipping animation layer {}: {}", index, invalid.toString());
            }
        }
        layers = compiled.toArray(Layer[]::new);
    }

    private static Value value(JsonElement expression) {
        if (expression.isJsonPrimitive() && expression.getAsJsonPrimitive().isNumber()) {
            float constant = expression.getAsFloat();
            if (!Float.isFinite(constant)) throw new IllegalArgumentException("Invalid layer value");
            return (i, s, p, t, a) -> constant;
        }
        if (expression.isJsonObject()) {
            var clock = expression.getAsJsonObject();
            String key = clock.get("clock").getAsString();
            int duration = clock.get("ticks").getAsInt();
            if (duration <= 0) throw new IllegalArgumentException("Invalid clock duration for " + key);
            return (i, s, p, t, a) -> p == null ? -1 : p.clockProgress(key, duration, t);
        }
        String key = expression.getAsString();
        return switch (key) {
            case "aim" -> (i, s, p, t, a) -> a;
            case "empty" -> (i, s, p, t, a) -> i.units(s) == 0 ? 1 : -1;
            case "loaded" -> (i, s, p, t, a) -> i.chambered(s) ? 1 : -1;
            default -> (i, s, p, t, a) -> p == null ? -1 : p.field(key, -1);
        };
    }

    /** Scratch owned by the drawing view. Each update overwrites every active layer. */
    static final class Frame {
        private WeaponLayers layout;
        private float[] times = new float[0], weights = new float[0];
        private final Matrix4f sample = new Matrix4f(), target = new Matrix4f();
        private final PoseBlend blend = new PoseBlend();

        boolean update(WeaponLayers next, GreyboxItem item, ItemStack stack, Playback playback, double now, float aim) {
            layout = next;
            if (next == null) return false;
            if (times.length < next.layers.length) {
                times = new float[next.layers.length];
                weights = new float[next.layers.length];
            }
            boolean active = false;
            for (int n = 0; n < next.layers.length; n++) {
                var layer = next.layers[n];
                float time = layer.time.read(item, stack, playback, now, aim);
                float weight = layer.weight.read(item, stack, playback, now, aim);
                weights[n] = time >= 0 && weight > 0 ? Math.min(1, weight) : 0;
                if (weights[n] == 0) continue;
                times[n] = layer.clip.timeAt(Math.min(1, time));
                active = true;
            }
            return active;
        }

        void apply(int bone, Matrix4f pose) {
            int[] mask = layout.byBone[bone];
            if (mask == null) return;
            for (int index : mask) {
                if (weights[index] == 0) continue;
                Layer layer = layout.layers[index];
                if (!layer.clip.animates(bone)) continue;
                WoodTrimRig.samplePart(layer.clip, bone, times[index], sample);
                if (layer.additive) pose.mul(sample, target); else target.set(sample);
                blend.apply(pose, target, weights[index], pose);
            }
        }
    }
}
