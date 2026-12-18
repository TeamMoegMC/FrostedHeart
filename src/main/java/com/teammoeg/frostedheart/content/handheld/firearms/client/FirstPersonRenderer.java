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

package com.teammoeg.frostedheart.content.handheld.firearms.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.teammoeg.chorda.client.pose.HeldGripPose;
import com.teammoeg.chorda.client.pose.HeldGripPose.Point;
import com.teammoeg.frostedheart.content.handheld.firearms.ViewmodelPose;
import com.teammoeg.frostedheart.content.handheld.firearms.ViewmodelPose.Cue;
import com.teammoeg.frostedheart.content.handheld.firearms.WeaponItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.ForgeRenderTypes;
import net.minecraftforge.fml.ModList;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.UUID;

/** Renders the held item and two vanilla skin arms from one sampled root transform. */
public final class FirstPersonRenderer {
    private static final ViewmodelPose.Mixer MIXER = new ViewmodelPose.Mixer();
    private static final Vector3f SIGHT_POSITION = new Vector3f();
    private static final Quaternionf SIGHT_ROTATION = new Quaternionf(), REFERENCE = new Quaternionf(), CORRECTION = new Quaternionf();
    private static final Quaternionf BODY = new Quaternionf();
    private static final boolean OCULUS_LOADED = ModList.get().isLoaded("oculus");
    private static final Matrix3f VIEW_LIGHT_ROTATION = new Matrix3f();
    private static final ViewmodelPose.Pose EQUIP = new ViewmodelPose.Pose(), LOWERED = new ViewmodelPose.Pose();
    private static final Matrix4f HAND = new Matrix4f();
    private static final Matrix3f SKIN_NORMAL = new Matrix3f();
    private static final WeaponModels.Frame FRAME = new WeaponModels.Frame();
    private static final SkinArm[][] SKINS = new SkinArm[2][];

    private static ItemStack displayed = ItemStack.EMPTY;
    private static UUID displayedId;
    private static int lastHolderId = Integer.MIN_VALUE;
    private static double lastFrame = Double.NEGATIVE_INFINITY;

    private FirstPersonRenderer() {}

    private static void resetPose() {
        MIXER.reset();
        FRAME.mixer.reset();
    }

    static void clear() {
        resetPose();
        displayed = ItemStack.EMPTY;
        displayedId = null;
        lastHolderId = Integer.MIN_VALUE;
        lastFrame = Double.NEGATIVE_INFINITY;
    }

    /** Inspect the same sample consumed by the latest matching first-person render. */
    static void describeFrame(ItemStack held, java.util.Map<String, Object> result) {
        if (displayed != held && (displayedId == null || !WeaponItem.hasIdentity(held, displayedId))) return;
        if (WeaponClient.animationClock(0) - lastFrame > 7) return;
        // A client tick can publish a new step before the next render. Report both clocks explicitly.
        result.put("renderedAction", (int) (FRAME.segment() >>> 32));
        result.put("renderedStep", (int) FRAME.segment());
        result.put("renderedAtTick", lastFrame);
        result.put("renderedSlot", FRAME.sample.slot());
        result.put("renderedClip", FRAME.sample.source());
        result.put("sourceSeconds", FRAME.sample.seconds());
        result.put("renderFallback", FRAME.sample.fallback());
    }

    /**
     * Returns false for ordinary vanilla rendering, including a missing first-person
     * model. The caller is already inside the correct vanilla/Oculus hand pass.
     */
    public static boolean firstPerson(AbstractClientPlayer player, InteractionHand hand, ItemStack stack,
                                      ItemStack displayedOffhand, float partialTick, float equipProgress,
                                      PoseStack poses, MultiBufferSource buffers, int light) {
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || !(stack.getItem() instanceof WeaponItem item)) return false;
        var models = WeaponModels.get(item);
        if (models == null) return false;

        double now = WeaponClient.animationClock(partialTick);
        if (lastHolderId != player.getId() || now < lastFrame || now - lastFrame > 7) resetPose();
        if (displayed != stack || displayedId == null) {
            UUID nextId = WeaponItem.identity(stack);
            if ((nextId == null && displayed != stack) || (nextId != null && !nextId.equals(displayedId))) resetPose();
            displayed = stack;
            displayedId = nextId;
        }
        lastHolderId = player.getId();
        lastFrame = now;
        var playback = WeaponClient.ownPlayback(displayedId);
        FRAME.prepare(models, item, playback);
        var motion = WeaponClient.viewmodelPose(stack, displayedId, partialTick, MIXER, FRAME, FRAME.view());
        float aimWeight = WeaponClient.aimWeight(partialTick);
        models.evaluate(aimWeight, FRAME, now, stack);

        HumanoidArm primary = player.getMainArm();
        float side = HeldGripPose.side(primary);
        boolean support = displayedOffhand.isEmpty() && player.getOffhandItem().isEmpty();
        var hip = FRAME.hipView();
        var display = FRAME.firstPerson();
        var pivot = display.pivot();
        float modelScale = display.scale();
        float handPositionScale = display.handPositionScale();
        var views = FRAME.view();
        views.sampleOverlay("equip", HeldGripPose.equipWeight(equipProgress), EQUIP);
        views.sampleOverlay("lowered", WeaponClient.loweringWeight(partialTick), LOWERED);
        Point rear = new Point(side * (hip.x() + motion.x() + EQUIP.x() + LOWERED.x()),
                hip.y() + motion.y() + EQUIP.y() + LOWERED.y(),
                hip.z() + motion.z() + EQUIP.z() + LOWERED.z());
        BODY.rotationYXZ(side * (hip.yaw() + motion.yaw() + EQUIP.yaw() + LOWERED.yaw()) * Mth.DEG_TO_RAD,
                (hip.pitch() + motion.pitch() + EQUIP.pitch() + LOWERED.pitch()) * Mth.DEG_TO_RAD,
                side * (hip.roll() + motion.roll() + EQUIP.roll() + LOWERED.roll()) * Mth.DEG_TO_RAD);
        var sight = FRAME.sight(playback);
        if (sight != null && aimWeight > 0 && (MIXER.cue() == Cue.AIM || MIXER.aimOverlay())) {
            sight.solve(FRAME, modelScale, pivot, SIGHT_ROTATION, SIGHT_POSITION);
            var endpoint = FRAME.view().aimEndpoint();
            REFERENCE.rotationYXZ(side * (hip.yaw() + endpoint.yaw()) * Mth.DEG_TO_RAD,
                    (hip.pitch() + endpoint.pitch()) * Mth.DEG_TO_RAD, side * (hip.roll() + endpoint.roll()) * Mth.DEG_TO_RAD);
            // Apply only the correction to the authored endpoint, retaining the editor's approach and recoil.
            SIGHT_ROTATION.mul(REFERENCE.conjugate());
            CORRECTION.identity().slerp(SIGHT_ROTATION, aimWeight);
            BODY.premul(CORRECTION);
            rear = new Point(rear.x() + aimWeight * (SIGHT_POSITION.x - side * (hip.x() + endpoint.x())),
                    rear.y() + aimWeight * (SIGHT_POSITION.y - hip.y() - endpoint.y()),
                    rear.z() + aimWeight * (SIGHT_POSITION.z - hip.z() - endpoint.z()));
        }
        float flash = models.muzzle == null || playback == null ? 0
                : models.muzzle.intensity(playback.shotAge((int) Math.floor(now), partialTick));
        if (flash > 0) light = models.muzzle.litSurface(light, flash);
        poses.pushPose();
        try {
            // Vanilla world lighting rotates with the camera. Rotate the hand-pass normals by
            // the same basis so the directional term stays fixed as the player looks around.
            if (!OCULUS_LOADED || !net.irisshaders.iris.api.v0.IrisApi.getInstance().isShaderPackInUse()) {
                VIEW_LIGHT_ROTATION.set(RenderSystem.getInverseViewRotationMatrix()).transpose();
                poses.last().normal().mulLocal(VIEW_LIGHT_ROTATION);
            }
            poses.pushPose();
            poses.translate(rear.x(), rear.y(), rear.z());
            poses.mulPose(BODY);
            poses.scale(modelScale, modelScale, modelScale);
            poses.translate(-pivot.x(), -pivot.y(), -pivot.z());
            models.draw(FRAME, stack, poses, buffers, light, OverlayTexture.NO_OVERLAY);
            if (flash > 0) {
                models.muzzle.draw(flash, poses, buffers);
            }
            if (models.chargeIndicator) {
                WeaponItemRenderer.chargeIndicator(stack, poses, buffers, light, OverlayTexture.NO_OVERLAY, partialTick);
            }
            poses.popPose();

            if (!player.isInvisible()) {
                boolean leftPrimary = primary == HumanoidArm.LEFT;
                drawAuthoredArm(player, leftPrimary, false, rear, handPositionScale, poses, buffers, light);
                if (support) drawAuthoredArm(player, leftPrimary, true, rear, handPositionScale, poses, buffers, light);
            }
        } finally {
            poses.popPose();
        }
        return true;
    }

    static void drawModel(BakedModel model, ItemStack stack, PoseStack poses,
                          MultiBufferSource buffers, int light, int overlay) {
        Minecraft.getInstance().getItemRenderer().renderModelLists(model, stack, light, overlay, poses, layer(buffers, stack));
    }

    private static VertexConsumer layer(MultiBufferSource buffers, ItemStack stack) {
        return ItemRenderer.getFoilBufferDirect(buffers, ForgeRenderTypes.ITEM_LAYERED_SOLID.get(), true, stack.hasFoil());
    }

    /** Draw the authored contact frame using the current player's native skin and sleeve. */
    private static void drawAuthoredArm(AbstractClientPlayer player, boolean leftPrimary, boolean support,
                                        Point rear, float handPositionScale, PoseStack poses,
                                        MultiBufferSource buffers, int light) {
        if (!FRAME.mixer.hand(leftPrimary, support, HAND)) return;
        HAND.setTranslation(HAND.m30() * handPositionScale, HAND.m31() * handPositionScale, HAND.m32() * handPositionScale);
        if (!FRAME.mixer.mountSkin(leftPrimary, support, HAND)) return;
        // Zero-scale authored keys hide the arm. A singular transform has no surface normal.
        if (Math.abs(HAND.determinant3x3()) < 1e-9F) return;
        poses.pushPose();
        try {
            poses.translate(rear.x(), rear.y(), rear.z());
            poses.mulPose(BODY);
            poses.last().pose().mul(HAND);
            poses.last().normal().mul(HAND.normal(SKIN_NORMAL));
            boolean slim = "slim".equals(player.getModelName());
            boolean left = leftPrimary != support;
            SkinArm skin = skinArms(slim)[left ? 1 : 0];
            var texture = player.getSkinTextureLocation();
            skin.arm.render(poses, buffers.getBuffer(RenderType.entitySolid(texture)), light, OverlayTexture.NO_OVERLAY);
            if (player.isModelPartShown(left ? PlayerModelPart.LEFT_SLEEVE : PlayerModelPart.RIGHT_SLEEVE)) {
                skin.sleeve.render(poses, buffers.getBuffer(RenderType.entityTranslucent(texture)), light, OverlayTexture.NO_OVERLAY);
            }
        } finally {
            poses.popPose();
        }
    }

    /** Private vanilla model parts, baked once per skin width and resource generation. */
    private static SkinArm[] skinArms(boolean slim) {
        int index = slim ? 1 : 0;
        if (SKINS[index] == null) {
            ModelPart root = Minecraft.getInstance().getEntityModels().bakeLayer(slim ? ModelLayers.PLAYER_SLIM : ModelLayers.PLAYER);
            SKINS[index] = new SkinArm[]{SkinArm.from(root, false), SkinArm.from(root, true)};
        }
        return SKINS[index];
    }

    static void invalidateSkinModels() { java.util.Arrays.fill(SKINS, null); }

    private record SkinArm(ModelPart arm, ModelPart sleeve) {
        /** Anchor the actual vanilla arm's outer palm corner, shared with its clothing layer. */
        static SkinArm from(ModelPart root, boolean left) {
            String side = left ? "left_" : "right_";
            ModelPart arm = root.getChild(side + "arm"), sleeve = root.getChild(side + "sleeve");
            arm.visit(new PoseStack(), (pose, path, index, cube) -> {
                if (index == 0 && path.isEmpty()) {
                    arm.setPos(-(left ? cube.maxX : cube.minX), -cube.maxY, -cube.maxZ);
                    sleeve.setPos(arm.x, arm.y, arm.z);
                }
            });
            return new SkinArm(arm, sleeve);
        }
    }
}
