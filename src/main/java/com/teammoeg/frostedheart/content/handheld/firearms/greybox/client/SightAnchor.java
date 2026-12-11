package com.teammoeg.frostedheart.content.handheld.firearms.greybox.client;

import com.google.gson.JsonObject;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** A model-space virtual eye pose. At full ADS its origin and axes coincide with the view camera. */
final class SightAnchor {
    private final int bone;
    final float fovScale;
    private final Vector3f eye;
    private final Quaternionf axes;

    SightAnchor(JsonObject json, WoodTrimRig rig) {
        bone = rig.channelIndex(json.get("bone").getAsString());
        if (bone >= rig.parts.length) throw new IllegalArgumentException("Sight requires a model part");
        fovScale = net.minecraft.util.GsonHelper.getAsFloat(json, "fovScale", 1);
        if (!(fovScale > 0 && Float.isFinite(fovScale))) throw new IllegalArgumentException("Invalid sight FOV scale");
        eye = vector(json, "position");
        Vector3f angles = vector(json, "rotation");
        float radians = (float) (Math.PI / 180);
        axes = new Quaternionf().rotationYXZ(angles.y * radians, angles.x * radians, angles.z * radians);
    }

    private static Vector3f vector(JsonObject json, String key) {
        var v = json.getAsJsonArray(key);
        var result = new Vector3f(v.get(0).getAsFloat(), v.get(1).getAsFloat(), v.get(2).getAsFloat());
        if (v.size() != 3 || !result.isFinite()) throw new IllegalArgumentException("Invalid sight " + key);
        return result;
    }

    /** Solve the root rotation and the camera-space translation of the configured model pivot. */
    void solve(FrostspineModels.Frame pose, float scale, Vector3fc pivot, Quaternionf rotation, Vector3f translation) {
        solve(pose.transform(bone), scale, pivot, rotation, translation);
    }

    void solve(Matrix4f animated, float scale, Vector3fc pivot, Quaternionf rotation, Vector3f translation) {
        translation.set(eye);
        if (animated == null) rotation.set(axes);
        else {
            animated.transformPosition(translation);
            animated.getUnnormalizedRotation(rotation).normalize().mul(axes);
        }
        rotation.conjugate().transform(translation.sub(pivot).mul(-scale));
    }
}
