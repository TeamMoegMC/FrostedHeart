/*
 * Copyright (c) 2026 TeamMoeg
 *
 * This file is part of Frosted Heart.
 *
 * Frosted Heart is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * Frosted Heart is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Frosted Heart. If not, see <https://www.gnu.org/licenses/>.
 *
 */

package com.teammoeg.frostedheart.content.handheld.firearms.greybox.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.teammoeg.chorda.client.pose.HeldGripPose;
import com.teammoeg.chorda.client.pose.HeldGripPose.Point;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxConfig;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.FrostspinePose;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.ForgeRenderTypes;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.UUID;

/** Renders the WoodTrim prop and two vanilla skin arms from one sampled root transform. */
public final class FrostspineHeldRenderer {
    // WoodTrim art contacts in baked model coordinates: rear wood near the bottom, front wood underside.
    private static final Point REAR = new Point(.500F, .483F, .835F);
    private static final Point FRONT = new Point(.500F, .50734F, .56714F);
    private static final Point HANDLE = new Point(.550F, .552F, .712F);
    private static final float FRONT_SLIDE = .028F;
    private static final FrostspinePose.Mixer MIXER = new FrostspinePose.Mixer();
    // Used only synchronously on the render thread. Nothing retained across draw calls except the mixer.
    // PlayerRenderer queries Forge arm poses even for an isolated first-person skin arm.
    static boolean drawingFirstPersonSkin;
    private static final Quaternionf BODY = new Quaternionf();
    private static final Matrix4f HAND = new Matrix4f();
    private static final Vector3f HAND_SCALE = new Vector3f();
    private static final Quaternionf WRIST = new Quaternionf();
    private static final WoodTrimRig.Mixer PART_MIXER = new WoodTrimRig.Mixer();
    private static final Vector3f CONTACT_OFFSET = new Vector3f();
    private static final Point RIGHT_REAR_PALM = skinPalm(1, 9.05F, -.55F);
    private static final Point LEFT_REAR_PALM = skinPalm(-1, 9.05F, -.55F);
    private static final Point RIGHT_FRONT_PALM = skinPalm(1, 9.25F, 1.05F);
    private static final Point LEFT_FRONT_PALM = skinPalm(-1, 9.25F, 1.05F);
    private static final Point RIGHT_REAR_SHOULDER = new Point(.57F, -.76F, -.20F);
    private static final Point LEFT_REAR_SHOULDER = new Point(-.57F, -.76F, -.20F);
    // Aim the fixed-length support sleeve down and toward the viewer so its shoulder end exits the frame.
    private static final Point RIGHT_FRONT_SHOULDER = new Point(.34F, -1.38F, .10F);
    private static final Point LEFT_FRONT_SHOULDER = new Point(-.34F, -1.38F, .10F);
    private static ItemStack displayed = ItemStack.EMPTY;
    private static UUID displayedId;
    private static int lastHolderId = Integer.MIN_VALUE;
    private static double lastFrame = Double.NEGATIVE_INFINITY;

    private FrostspineHeldRenderer() {}

    private static void resetPose() {
        MIXER.reset();
        PART_MIXER.reset();
    }

    static void clear() {
        resetPose();
        displayed = ItemStack.EMPTY;
        displayedId = null;
        lastHolderId = Integer.MIN_VALUE;
        lastFrame = Double.NEGATIVE_INFINITY;
    }

    /**
     * Returns false for ordinary vanilla rendering, including the occupied offhand and missing WoodTrim
     * model. The caller is already inside the correct vanilla/Oculus hand pass.
     */
    public static boolean firstPerson(AbstractClientPlayer player, InteractionHand hand, ItemStack stack,
                                      ItemStack displayedOffhand, float partialTick, float equipProgress,
                                      PoseStack poses, MultiBufferSource buffers, int light) {
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || !(stack.getItem() instanceof GreyboxItem item)) return false;
        if (!FrostspineModels.available()) return false;

        double now = GreyboxClient.frostspineClock(partialTick);
        if (lastHolderId != player.getId() || now < lastFrame || now - lastFrame > 7) resetPose();
        if (displayed != stack) {
            UUID nextId = GreyboxItem.identity(stack);
            if (nextId == null || !nextId.equals(displayedId)) resetPose();
            displayed = stack;
            displayedId = nextId;
        }
        lastHolderId = player.getId();
        lastFrame = now;
        var motion = GreyboxClient.frostspinePose(stack, partialTick, MIXER);

        HumanoidArm primary = player.getMainArm();
        float side = HeldGripPose.side(primary);
        boolean support = displayedOffhand.isEmpty() && player.getOffhandItem().isEmpty();
        float tuck = GreyboxClient.loweringWeight(partialTick);
        float equip = HeldGripPose.equipWeight(equipProgress);
        var hip = FrostspineModels.hipView();
        float modelScale = item.isBoltAction() ? FHConfig.CLIENT.BOLT_ACTION_RIFLE.scale.get().floatValue()
                : GreyboxConfig.DEFAULT_SCALE;
        Point rear = new Point(side * (hip.x() + motion.x() + .075F * equip + .035F * tuck),
                hip.y() + motion.y() - .08F * tuck - .24F * equip,
                hip.z() + motion.z() + .12F * tuck + .07F * equip);
        BODY.rotationY(side * (hip.yaw() + motion.yaw() + 6 * equip) * Mth.DEG_TO_RAD)
                .rotateX((hip.pitch() + motion.pitch() - 29 * tuck - 17 * equip) * Mth.DEG_TO_RAD)
                .rotateZ(side * (hip.roll() + motion.roll() - 12 * equip) * Mth.DEG_TO_RAD);
        poses.pushPose();
        poses.translate(rear.x(), rear.y(), rear.z());
        poses.mulPose(BODY);
        poses.scale(modelScale, modelScale, modelScale);
        REAR.placeAtOrigin(poses); // Do not apply an additional item-center shift to the raw vertex origin.
        FrostspineModels.draw(MIXER.cue(), MIXER.progress(), PART_MIXER, now, stack, poses, buffers, light, OverlayTexture.NO_OVERLAY);
        if (item.profileCode() == GreyboxItem.Profile.CHARGE.ordinal()) {
            GreyboxVisuals.chargeIndicator(stack, poses, buffers, light, OverlayTexture.NO_OVERLAY, partialTick);
        }
        poses.popPose();

        if (!player.isInvisible()
                && Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer renderer) {
            boolean leftPrimary = primary == HumanoidArm.LEFT;
            if (PART_MIXER.hand(leftPrimary, false, HAND)) {
                drawAuthoredArm(renderer, player, primary, rear, modelScale, false, poses, buffers, light);
                if (support && PART_MIXER.hand(leftPrimary, true, HAND)) {
                    float slide = Mth.clamp(motion.support(), -1, 1) * FRONT_SLIDE * GreyboxConfig.DEFAULT_SCALE;
                    HAND.m31(HAND.m31() - .085F * slide).m32(HAND.m32() + slide);
                    drawAuthoredArm(renderer, player, primary.getOpposite(), rear, modelScale, true, poses, buffers, light);
                }
                return true;
            }
            // Previously published packs may supply only rigid gun tracks.
            float slide = Mth.clamp(motion.support(), -1, 1) * FRONT_SLIDE;
            Point mainPalm = palmContact(rear, modelScale, REAR.x() + side * .016F, REAR.y() - .012F, REAR.z());
            Point front = support ? palmContact(rear, modelScale, FRONT.x() - side * .010F,
                    FRONT.y() - .016F - .085F * slide, FRONT.z() + slide) : null;
            // The authored prop has a right-side contact. Both player handedness options use
            // the hand on that side; an occupied offhand stays in its vanilla layer.
            float reach = motion.accent();
            if (reach > 0 && (side > 0 || support) && FrostspineModels.hasRig()) {
                Point resting = side > 0 ? mainPalm : front;
                CONTACT_OFFSET.set(HANDLE.x(), HANDLE.y(), HANDLE.z());
                if (PART_MIXER.followHandle(CONTACT_OFFSET)) {
                    // Approach the visible outer surface, with a wider arc while between contacts.
                    CONTACT_OFFSET.x += .019F + .080F * (1 - reach);
                    CONTACT_OFFSET.y -= .009F;
                    transformContact(CONTACT_OFFSET, modelScale);
                    Point movingPalm = new Point(Mth.lerp(reach, resting.x(), rear.x() + CONTACT_OFFSET.x),
                            Mth.lerp(reach, resting.y(), rear.y() + CONTACT_OFFSET.y),
                            Mth.lerp(reach, resting.z(), rear.z() + CONTACT_OFFSET.z));
                    if (side > 0) mainPalm = movingPalm;
                    else front = movingPalm;
                }
            }
            drawArm(renderer, player, primary, mainPalm, false, poses, buffers, light);
            if (front != null) drawArm(renderer, player, primary.getOpposite(), front, true, poses, buffers, light);
        }
        return true;
    }

    private static Point palmContact(Point rear, float modelScale, float x, float y, float z) {
        CONTACT_OFFSET.set(x, y, z);
        transformContact(CONTACT_OFFSET, modelScale);
        return new Point(rear.x() + CONTACT_OFFSET.x, rear.y() + CONTACT_OFFSET.y, rear.z() + CONTACT_OFFSET.z);
    }

    /** Converts a sampled mesh contact into an offset from the rear grip in view coordinates. */
    private static void transformContact(Vector3f point, float modelScale) {
        BODY.transform(point.sub(REAR.x(), REAR.y(), REAR.z()).mul(modelScale));
    }

    static void drawModel(BakedModel model, ItemStack stack, PoseStack poses,
                          MultiBufferSource buffers, int light, int overlay) {
        Minecraft.getInstance().getItemRenderer().renderModelLists(model, stack, light, overlay, poses, layer(buffers, stack));
    }

    private static VertexConsumer layer(MultiBufferSource buffers, ItemStack stack) {
        return ItemRenderer.getFoilBufferDirect(buffers, ForgeRenderTypes.ITEM_LAYERED_SOLID.get(), true, stack.hasFoil());
    }

    private static Point skinPalm(float side, float y, float z) {
        // The stock PlayerRenderer resets arm pitch for these skin calls; age-zero vanilla bob is ±0.1 Z.
        float bob = side * .1F;
        float x = -side * 2.40F;
        return new Point((-side * 5 + x * Mth.cos(bob) - y * Mth.sin(bob)) / 16,
                (2 + x * Mth.sin(bob) + y * Mth.cos(bob)) / 16, z / 16);
    }

    /** Places the stock skin arm at the palm transform sampled on the same clock as the mesh. */
    private static void drawAuthoredArm(PlayerRenderer renderer, AbstractClientPlayer player, HumanoidArm arm,
                                        Point rear, float modelScale, boolean support, PoseStack poses, MultiBufferSource buffers, int light) {
        poses.pushPose();
        poses.translate(rear.x(), rear.y(), rear.z());
        poses.mulPose(BODY);
        // Hand anchors are exported at the reference mesh scale; keep sleeve width in skin pixels.
        float contactScale = modelScale / GreyboxConfig.DEFAULT_SCALE;
        poses.translate(HAND.m30() * contactScale, HAND.m31() * contactScale, HAND.m32() * contactScale);
        poses.mulPose(HAND.getUnnormalizedRotation(WRIST).normalize());
        HAND.getScale(HAND_SCALE);
        poses.scale(HAND_SCALE.x, HAND_SCALE.y, HAND_SCALE.z);
        skinPalm(arm, support).placeAtOrigin(poses);
        drawSkin(renderer, player, arm, poses, buffers, light);
    }

    private static Point skinPalm(HumanoidArm arm, boolean support) {
        boolean right = arm == HumanoidArm.RIGHT;
        return support ? (right ? RIGHT_FRONT_PALM : LEFT_FRONT_PALM) : (right ? RIGHT_REAR_PALM : LEFT_REAR_PALM);
    }

    private static void drawArm(PlayerRenderer renderer, AbstractClientPlayer player, HumanoidArm arm,
                                Point target, boolean support, PoseStack poses, MultiBufferSource buffers, int light) {
        boolean right = arm == HumanoidArm.RIGHT;
        Point palm = skinPalm(arm, support);
        Point shoulder = support ? (right ? RIGHT_FRONT_SHOULDER : LEFT_FRONT_SHOULDER)
                : (right ? RIGHT_REAR_SHOULDER : LEFT_REAR_SHOULDER);
        float roll = HeldGripPose.side(arm) * (support ? -.25F : .08F);
        poses.pushPose();
        HeldGripPose.placeArm(poses, palm, target, shoulder, roll, WRIST);
        drawSkin(renderer, player, arm, poses, buffers, light);
    }

    /** Draws skin and sleeve, then releases the caller's isolated arm pose. */
    private static void drawSkin(PlayerRenderer renderer, AbstractClientPlayer player, HumanoidArm arm,
                                 PoseStack poses, MultiBufferSource buffers, int light) {
        drawingFirstPersonSkin = true;
        try {
            if (arm == HumanoidArm.RIGHT) renderer.renderRightHand(poses, buffers, light, player);
            else renderer.renderLeftHand(poses, buffers, light, player);
        } finally {
            drawingFirstPersonSkin = false;
            poses.popPose();
        }
    }
}
