package com.teammoeg.frostedheart.content.handheld.firearms.greybox.client;

import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** Baked placement and transition parameters for one first-person display. */
record FirstPersonDisplay(Vector3fc pivot, float scale, float handReferenceScale, Vector3fc supportOffset, float blendTicks) {
    static final float DEFAULT_BLEND_TICKS = 2;
    // Item geometry is in corner-frame block coordinates. The fallback pivots about its center.
    private static final Vector3fc ITEM_CENTER = new Vector3f(.5F, .5F, .5F);
    private static final Vector3fc NO_OFFSET = new Vector3f();

    static FirstPersonDisplay read(JsonObject json) {
        return new FirstPersonDisplay(vector(json, "pivot", ITEM_CENTER), number(json, "scale", 1, false),
                number(json, "handReferenceScale", 1, false), vector(json, "supportOffset", NO_OFFSET),
                number(json, "blendTicks", DEFAULT_BLEND_TICKS, true));
    }

    private static float number(JsonObject json, String key, float fallback, boolean allowZero) {
        try {
            float value = GsonHelper.getAsFloat(json, key, fallback);
            if (Float.isFinite(value) && (allowZero ? value >= 0 : value > 0)) return value;
        } catch (RuntimeException invalid) {
            LogUtils.getLogger().warn("Ignoring invalid firstPerson.{}: {}", key, invalid.toString());
            return fallback;
        }
        LogUtils.getLogger().warn("Ignoring invalid firstPerson.{}", key);
        return fallback;
    }

    private static Vector3fc vector(JsonObject json, String key, Vector3fc fallback) {
        if (!json.has(key)) return fallback;
        try {
            var array = json.getAsJsonArray(key);
            if (array.size() == 3) {
                var result = new Vector3f(array.get(0).getAsFloat(), array.get(1).getAsFloat(), array.get(2).getAsFloat());
                if (result.isFinite()) return result;
            }
        } catch (RuntimeException invalid) {
            LogUtils.getLogger().warn("Ignoring invalid firstPerson.{}: {}", key, invalid.toString());
            return fallback;
        }
        LogUtils.getLogger().warn("Ignoring invalid firstPerson.{}", key);
        return fallback;
    }

    /** Scales hand positions with the mesh while keeping stock skin dimensions in pixels. */
    float handPositionScale() { return scale / handReferenceScale; }

    /** Applies the authored support offset in stored hand coordinates before render scaling. */
    void offsetSupportHand(Matrix4f hand, float weight) {
        if (weight == 0 || supportOffset == NO_OFFSET) return;
        float amount = Mth.clamp(weight, -1, 1) * handReferenceScale;
        hand.m30(hand.m30() + supportOffset.x() * amount)
                .m31(hand.m31() + supportOffset.y() * amount)
                .m32(hand.m32() + supportOffset.z() * amount);
    }
}
