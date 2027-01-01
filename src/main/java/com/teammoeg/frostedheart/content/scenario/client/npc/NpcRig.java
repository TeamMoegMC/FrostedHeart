package com.teammoeg.frostedheart.content.scenario.client.npc;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Wide player skeleton shared by world performances and the action editor's preview. */
public final class NpcRig {
    private NpcRig() {}

    /** Angles in degrees, length relative to the model's ten-pixel shoulder-to-palm span. */
    record Arm(float pitch, float yaw, float length, float lean) {
        Arm towards(Arm other, float t) {
            return new Arm(Mth.lerp(t, pitch, other.pitch), Mth.rotLerp(t, yaw, other.yaw),
                    Mth.lerp(t, length, other.length), Mth.lerp(t, lean, other.lean));
        }
    }

    /** Reset all six pivots, rotations and scales before adding this frame's base pose. */
    public static void reset(PlayerModel<?> model) {
        model.head.resetPose();
        model.body.resetPose();
        model.rightArm.resetPose();
        model.leftArm.resetPose();
        model.rightLeg.resetPose();
        model.leftLeg.resetPose();
    }

    /** Add an actor-local head or limb rotation. The torso is a parent applied in {@link #draw}. */
    public static void rotate(PlayerModel<?> model, String part, Vec3 degrees) {
        ModelPart bone = switch (part) {
            case "head" -> model.head;
            case "right_arm" -> model.rightArm;
            case "left_arm" -> model.leftArm;
            case "right_leg" -> model.rightLeg;
            case "left_leg" -> model.leftLeg;
            default -> throw new IllegalArgumentException("Expected a head or limb, got " + part);
        };
        bone.xRot += (float) degrees.x * Mth.DEG_TO_RAD;
        bone.yRot += (float) degrees.y * Mth.DEG_TO_RAD;
        bone.zRot += (float) degrees.z * Mth.DEG_TO_RAD;
    }

    /**
     * Reach towards a point measured in blocks from the feet, facing local +Z. Lean moves
     * the shoulder pivot before solving arm length. Mirror both the pivot and the palm.
     */
    static Arm solve(Vec3 target, boolean left, boolean press) {
        int side = left ? -1 : 1;
        Vec3 aim = target.add(side * 5 / 16d, -1.375, 0);
        float lean = press ? Mth.clamp((float) (aim.length() - .625) * 60, 0, 22) : 0;
        float radians = lean * Mth.DEG_TO_RAD;
        aim = aim.add(0, .625 * (1 - Mth.cos(radians)), -.625 * Mth.sin(radians));
        double horizontal = Math.max(1 / 16d, aim.horizontalDistance());
        float angle = (float) Math.toDegrees(Math.atan2(-aim.x, aim.z) - Math.asin(side / (16 * horizontal)));
        double forward = Math.sqrt(horizontal * horizontal - 1 / 256d);
        float extension = (float) Math.toDegrees(Math.atan2(forward, -aim.y));
        if (!press)
            return new Arm(-Mth.clamp(extension, 110, 135), angle, 1, 0);
        float scale = (float) Math.hypot(forward, aim.y) / .625f;
        return new Arm(-extension, angle, Mth.clamp(scale, .5f, 1.6f), lean);
    }

    /** Apply the shoulder displacement without changing the arm angles already solved in local space. */
    static void lean(PlayerModel<?> model, float angle) {
        float sin = Mth.sin(angle), cos = Mth.cos(angle);
        model.body.xRot = angle;
        model.body.setPos(0, 12 * (1 - cos), -12 * sin);
        model.head.setPos(0, model.body.y, model.body.z);
        model.rightArm.setPos(-5, 12 - 10 * cos, -10 * sin);
        model.leftArm.setPos(5, 12 - 10 * cos, -10 * sin);
    }

    /** Blend a hand from its current pose towards the actor-local contact, preserving the other arm. */
    public static void reach(PlayerModel<?> model, String part, Vec3 target, float weight) {
        boolean left = part.equals("left_arm");
        ModelPart bone = left ? model.leftArm : model.rightArm;
        Arm goal = solve(target, left, true);
        bone.xRot = Mth.lerp(weight, bone.xRot, goal.pitch * Mth.DEG_TO_RAD);
        bone.yRot = Mth.rotLerp(weight, bone.yRot * Mth.RAD_TO_DEG, goal.yaw) * Mth.DEG_TO_RAD;
        bone.zRot *= 1 - weight;
        bone.yScale = Mth.lerp(weight, bone.yScale, goal.length);
        float angle = goal.lean * weight * Mth.DEG_TO_RAD;
        if (angle > model.body.xRot) lean(model, angle);
    }

    /** Rotate the upper body about the hips. Held items use the same parent transform. */
    public static void torso(PoseStack stack, Vec3 degrees) {
        if (degrees.lengthSqr() == 0) return;
        stack.translate(0, .75, 0);
        stack.mulPose(new Quaternionf().rotationZYX((float) degrees.z * Mth.DEG_TO_RAD,
                (float) degrees.y * Mth.DEG_TO_RAD, (float) degrees.x * Mth.DEG_TO_RAD));
        stack.translate(0, -.75, 0);
    }

    /**
     * Attach a rigid item to the palm after applying {@link #torso}. While reaching, blend
     * the mount to a shared point in feet-local coordinates. The heading is the local yaw
     * correction in degrees that makes both actors agree on the prop's world orientation.
     */
    public static void held(PlayerModel<?> model, PoseStack stack, MultiBufferSource buffers, int light,
                            ItemStack item, boolean left, Vec3 localGrip, float heading, float weight) {
        ModelPart arm = left ? model.leftArm : model.rightArm;
        Quaternionf rotation = new Quaternionf().rotationZYX(arm.zRot, arm.yRot, arm.xRot);
        Vector3f mount = rotation.transform(new Vector3f((left ? 1 : -1) / 16f, .625f * arm.yScale, -.125f))
                .add(arm.x / 16, arm.y / 16, arm.z / 16);
        rotation.rotateX(-Mth.HALF_PI).rotateY(Mth.PI);
        if (weight > 0) {
            mount.lerp(new Vector3f((float) localGrip.x, 1.5f - (float) localGrip.y, (float) -localGrip.z), weight);
            // Present flat items broadside to the viewer looking across the exchange, not edge-on.
            rotation.slerp(new Quaternionf().rotationZ(Mth.PI).rotateY(heading * Mth.DEG_TO_RAD + Mth.HALF_PI), weight);
            if (weight == 1) left = false; // One display transform while both hands are in contact.
        }
        Minecraft mc = Minecraft.getInstance();
        stack.pushPose();
        try {
            stack.translate(mount.x, mount.y, mount.z);
            stack.mulPose(rotation);
            var context = left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
            mc.getItemRenderer().renderStatic(null, item, context, left, stack, buffers, mc.level, light,
                    OverlayTexture.NO_OVERLAY, 0);
        } finally {
            stack.popPose();
        }
    }

    /** Draw the six-part model, copying the final limb pose and scale to its clothing. */
    public static void draw(PlayerModel<?> model, PoseStack stack, VertexConsumer buffer, int light,
                            float alpha, Vec3 bodyDegrees) {
        model.hat.copyFrom(model.head);
        model.jacket.copyFrom(model.body);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightPants.copyFrom(model.rightLeg);
        model.leftPants.copyFrom(model.leftLeg);
        if (bodyDegrees.lengthSqr() == 0) {
            model.renderToBuffer(stack, buffer, light, OverlayTexture.NO_OVERLAY, 1, 1, 1, alpha);
            return;
        }
        // PlayerModel's leg and torso parts are siblings. Keep both feet grounded while bowing.
        drawPair(model.rightLeg, model.rightPants, stack, buffer, light, alpha);
        drawPair(model.leftLeg, model.leftPants, stack, buffer, light, alpha);
        stack.pushPose();
        try {
            torso(stack, bodyDegrees);
            drawPair(model.body, model.jacket, stack, buffer, light, alpha);
            drawPair(model.head, model.hat, stack, buffer, light, alpha);
            drawPair(model.rightArm, model.rightSleeve, stack, buffer, light, alpha);
            drawPair(model.leftArm, model.leftSleeve, stack, buffer, light, alpha);
        } finally {
            stack.popPose();
        }
    }

    private static void drawPair(ModelPart base, ModelPart clothing, PoseStack stack, VertexConsumer buffer,
                                 int light, float alpha) {
        base.render(stack, buffer, light, OverlayTexture.NO_OVERLAY, 1, 1, 1, alpha);
        clothing.render(stack, buffer, light, OverlayTexture.NO_OVERLAY, 1, 1, 1, alpha);
    }
}
