package com.teammoeg.frostedheart.content.handheld.firearms.client;

import com.google.gson.JsonObject;
import com.teammoeg.frostedheart.content.handheld.firearms.WeaponMotion.WallProbe;
import com.mojang.logging.LogUtils;
import net.minecraft.util.GsonHelper;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** Baked placement and transition parameters for one first-person display. */
record FirstPersonDisplay(Vector3fc pivot, float scale, float handReferenceScale, float blendTicks, Response response) {
    /** Authoring uses durations in game ticks. Playback only needs the precomputed steps. */
    record Response(float aimIn, float aimOut, float lower, float raise, float recoveryTicks, WallProbe wall) {
        static final Response DEFAULT = new Response(.24F, .31F, .35F, .20F, 7, WallProbe.DEFAULT);

        static Response read(JsonObject json) {
            WallProbe wall = DEFAULT.wall;
            if (json.has("wallReach") || json.has("wallFullAt")) {
                float reach = number(json, "wallReach", (float) wall.reach(), false);
                float full = number(json, "wallFullAt", (float) wall.fullAt(), true);
                if (full < reach && reach <= 16) wall = new WallProbe(reach, full);
                else LogUtils.getLogger().warn("Ignoring firstPerson probe: expected 0 <= wallFullAt < wallReach <= 16");
            }
            return new Response(step(json, "aimInTicks", DEFAULT.aimIn), step(json, "aimOutTicks", DEFAULT.aimOut),
                    step(json, "lowerTicks", DEFAULT.lower), step(json, "raiseTicks", DEFAULT.raise),
                    number(json, "recoveryTicks", DEFAULT.recoveryTicks, true), wall);
        }

        private static float step(JsonObject json, String name, float fallback) {
            if (!json.has(name)) return fallback;
            float ticks = number(json, name, 1 / fallback, true);
            return ticks <= 1 ? 1 : 1 / ticks;
        }
    }

    static final float DEFAULT_BLEND_TICKS = 2;
    // Item geometry is in corner-frame block coordinates. The fallback pivots about its center.
    private static final Vector3fc ITEM_CENTER = new Vector3f(.5F, .5F, .5F);

    static FirstPersonDisplay read(JsonObject json) {
        return new FirstPersonDisplay(vector(json, "pivot", ITEM_CENTER), number(json, "scale", 1, false),
                number(json, "handReferenceScale", 1, false),
                number(json, "blendTicks", DEFAULT_BLEND_TICKS, true), Response.read(json));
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
}
