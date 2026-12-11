package com.teammoeg.frostedheart.content.handheld.firearms.greybox.client;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Reusable translation, shortest-arc rotation and scale blending for visible rigid poses. */
final class PoseBlend {
    private final Vector3f position = new Vector3f(), nextPosition = new Vector3f();
    private final Vector3f scale = new Vector3f(), nextScale = new Vector3f();
    private final Quaternionf rotation = new Quaternionf(), nextRotation = new Quaternionf();

    void apply(Matrix4f from, Matrix4f to, float weight, Matrix4f out) {
        if (weight <= 0) { out.set(from); return; }
        if (weight >= 1) { out.set(to); return; }
        // Singular (hidden props) and reflected transforms cannot share one positive-scale TRS basis.
        if (from.determinant3x3() < 1e-10f || to.determinant3x3() < 1e-10f) {
            from.lerp(to, weight, out);
            return;
        }
        from.getTranslation(position).lerp(to.getTranslation(nextPosition), weight);
        from.getScale(scale).lerp(to.getScale(nextScale), weight);
        from.getUnnormalizedRotation(rotation).normalize().slerp(to.getUnnormalizedRotation(nextRotation).normalize(), weight);
        out.translationRotateScale(position, rotation, scale);
    }
}
