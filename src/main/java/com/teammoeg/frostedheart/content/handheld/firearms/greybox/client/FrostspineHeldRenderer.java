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
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.UUID;

/** Renders the approved A1 prop and two vanilla skin arms from one sampled root transform. */
public final class FrostspineHeldRenderer {
    private static final float SCALE = 1.24F;
    // A1 art contacts in baked model coordinates: rear wood near the bottom, front wood underside.
    private static final Point REAR = new Point(.500F, .501F, .7871875F);
    private static final Point FRONT = new Point(.500F, .5154F, .3559375F);
    private static final float FRONT_SLIDE = .028F;
    private static final FrostspinePose.Mixer MIXER = new FrostspinePose.Mixer();
    // Used only synchronously on the render thread. Nothing retained across draw calls except the mixer.
    private static final Quaternionf BODY = new Quaternionf();
    private static final Quaternionf WRIST = new Quaternionf();
    private static final Quaternionf ACCENT = new Quaternionf();
    private static final Quaternionf CASE = new Quaternionf();
    private static final Vector3f SUPPORT_OFFSET = new Vector3f();
    private static final Vector3f ACCENT_POINT = new Vector3f();
    private static final Point RIGHT_REAR_PALM = skinPalm(1, 9.05F, -.55F);
    private static final Point LEFT_REAR_PALM = skinPalm(-1, 9.05F, -.55F);
    private static final Point RIGHT_FRONT_PALM = skinPalm(1, 9.30F, 1.05F);
    private static final Point LEFT_FRONT_PALM = skinPalm(-1, 9.30F, 1.05F);
    private static final Point RIGHT_REAR_SHOULDER = new Point(.57F, -.76F, -.20F);
    private static final Point LEFT_REAR_SHOULDER = new Point(-.57F, -.76F, -.20F);
    private static final Point RIGHT_FRONT_SHOULDER = new Point(.43F, -.74F, -.28F);
    private static final Point LEFT_FRONT_SHOULDER = new Point(-.43F, -.74F, -.28F);
    private static ItemStack displayed = ItemStack.EMPTY;
    private static UUID displayedId;
    private static int lastHolderId = Integer.MIN_VALUE;
    private static double lastFrame = Double.NEGATIVE_INFINITY;

    private FrostspineHeldRenderer() {}

    static void clear() {
        MIXER.reset();
        displayed = ItemStack.EMPTY;
        displayedId = null;
        lastHolderId = Integer.MIN_VALUE;
        lastFrame = Double.NEGATIVE_INFINITY;
    }

    /**
     * Returns false for ordinary vanilla rendering, including the occupied offhand and missing A1
     * model. The caller is already inside the correct vanilla/Oculus hand pass.
     */
    public static boolean firstPerson(AbstractClientPlayer player, InteractionHand hand, ItemStack stack,
                                      ItemStack displayedOffhand, float partialTick, float equipProgress,
                                      PoseStack poses, MultiBufferSource buffers, int light) {
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || !isManual(stack)) return false;
        FrostspineModels.Parts models = FrostspineModels.parts();
        if (models == null) return false;

        double now = GreyboxClient.frostspineClock(partialTick);
        if (lastHolderId != player.getId() || now < lastFrame || now - lastFrame > 7) MIXER.reset();
        if (displayed != stack) {
            UUID nextId = GreyboxItem.identity(stack);
            if (nextId == null || !nextId.equals(displayedId)) MIXER.reset();
            displayed = stack;
            displayedId = nextId;
        }
        lastHolderId = player.getId();
        lastFrame = now;
        var motion = GreyboxClient.frostspinePose(stack, partialTick, MIXER);
        float accent = Mth.clamp(motion.accent(), 0, 1);
        if (accent > 0) ACCENT.rotationZ(29 * accent * Mth.DEG_TO_RAD);

        HumanoidArm primary = player.getMainArm();
        float side = HeldGripPose.side(primary);
        boolean support = displayedOffhand.isEmpty() && player.getOffhandItem().isEmpty();
        Point rear = new Point(side * (.32F + motion.x()),
                -.35F + motion.y() - .57F * HeldGripPose.equipWeight(equipProgress), -.55F + motion.z());
        BODY.rotationY(side * (13 + motion.yaw()) * Mth.DEG_TO_RAD)
                .rotateX((4 + motion.pitch()) * Mth.DEG_TO_RAD)
                .rotateZ(side * motion.roll() * Mth.DEG_TO_RAD);
        poses.pushPose();
        poses.translate(rear.x(), rear.y(), rear.z());
        poses.mulPose(BODY);
        poses.scale(SCALE, SCALE, SCALE);
        REAR.placeAtOrigin(poses); // Do not apply an additional item-center shift to the raw vertex origin.
        ItemRenderer items = Minecraft.getInstance().getItemRenderer();
        VertexConsumer vertices = layer(buffers, stack);
        if (accent > 0) {
            items.renderModelLists(models.shell(), stack, light, OverlayTexture.NO_OVERLAY, poses, vertices);
            Point pivot = FrostspineModels.ACCENT_PIVOT;
            poses.pushPose();
            poses.translate(pivot.x() + accentX(accent), pivot.y() + accentY(accent), pivot.z());
            poses.mulPose(ACCENT);
            pivot.placeAtOrigin(poses);
            items.renderModelLists(models.accent(), stack, light, OverlayTexture.NO_OVERLAY, poses, vertices);
            poses.popPose();
        } else {
            items.renderModelLists(models.complete(), stack, light, OverlayTexture.NO_OVERLAY, poses, vertices);
        }
        poses.popPose();

        if (!player.isInvisible()
                && Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer renderer) {
            // Compute support with the same art-space → view-space transform as the drawn surface.
            // The small authored slide stays on the solid exterior wood, not a separate hand animation.
            Point front = null;
            if (support) {
                float slide = Mth.clamp(motion.support(), -1, 1) * FRONT_SLIDE;
                SUPPORT_OFFSET.set(FRONT.x(), FRONT.y(), FRONT.z() + slide);
                if (accent > 0) {
                    Point contact = FrostspineModels.ACCENT_CONTACT;
                    Point pivot = FrostspineModels.ACCENT_PIVOT;
                    ACCENT.transform(ACCENT_POINT.set(contact.x() - pivot.x(), contact.y() - pivot.y(),
                            contact.z() - pivot.z())).add(pivot.x() + accentX(accent), pivot.y() + accentY(accent), pivot.z());
                    float reach = HeldGripPose.equipWeight(Mth.clamp(accent * 1.6F, 0, 1));
                    SUPPORT_OFFSET.lerp(ACCENT_POINT, reach);
                    SUPPORT_OFFSET.add(0, .03F * 4 * reach * (1 - reach), 0);
                }
                BODY.transform(SUPPORT_OFFSET.sub(REAR.x(), REAR.y(), REAR.z()).mul(SCALE));
                front = new Point(rear.x() + SUPPORT_OFFSET.x, rear.y() + SUPPORT_OFFSET.y, rear.z() + SUPPORT_OFFSET.z);
            }
            drawArm(renderer, player, primary, rear, false, poses, buffers, light);
            if (front != null) drawArm(renderer, player, primary.getOpposite(), front, true, poses, buffers, light);
        }
        float casing = GreyboxClient.casingProgress(stack, partialTick);
        if (casing >= 0) drawCasing(casing, side, rear, poses, buffers, light);
        return true;
    }

    private static float accentX(float amount) {
        return .025F * amount;
    }

    private static float accentY(float amount) {
        return .059F * amount;
    }

    /** A hollow voxel accent starts beside the decoration in the sampled pose, not mid-air. */
    private static void drawCasing(float progress, float side, Point rear, PoseStack poses,
                                   MultiBufferSource buffers, int light) {
        BakedModel caseModel = FrostspineModels.spentCase();
        if (caseModel == null) return;
        Point pivot = FrostspineModels.ACCENT_PIVOT;
        BODY.transform(ACCENT_POINT.set(pivot.x() - REAR.x(), pivot.y() - REAR.y(), pivot.z() - REAR.z()).mul(SCALE));
        float arc = progress * (1 - progress) * 4;
        poses.pushPose();
        poses.translate(rear.x() + ACCENT_POINT.x + side * (.026F + .22F * progress),
                rear.y() + ACCENT_POINT.y + .042F + .13F * arc - .22F * progress * progress,
                rear.z() + ACCENT_POINT.z - .15F * progress);
        // Keep the hollow face readable as it rolls away; this is not a world object.
        poses.mulPose(CASE.rotationZ(-side * (.25F + 2.1F * progress))
                .rotateY(side * (.22F + .85F * progress)).rotateX(1.03F + .62F * progress));
        float size = .105F * (1 - .22F * progress);
        poses.scale(size, size, size);
        poses.translate(-.5F, -.5F, -.5F);
        drawModel(caseModel, ItemStack.EMPTY, poses, buffers, light, OverlayTexture.NO_OVERLAY);
        poses.popPose();
    }

    static boolean isManual(ItemStack stack) {
        return stack.getItem() instanceof GreyboxItem item && item.profileCode() == GreyboxItem.Profile.MANUAL.ordinal();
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
        float x = side * .48F;
        return new Point((-side * 5 + x * Mth.cos(bob) - y * Mth.sin(bob)) / 16,
                (2 + x * Mth.sin(bob) + y * Mth.cos(bob)) / 16, z / 16);
    }

    private static void drawArm(PlayerRenderer renderer, AbstractClientPlayer player, HumanoidArm arm,
                                Point target, boolean support, PoseStack poses, MultiBufferSource buffers, int light) {
        boolean right = arm == HumanoidArm.RIGHT;
        Point palm = support ? (right ? RIGHT_FRONT_PALM : LEFT_FRONT_PALM) : (right ? RIGHT_REAR_PALM : LEFT_REAR_PALM);
        Point shoulder = support ? (right ? RIGHT_FRONT_SHOULDER : LEFT_FRONT_SHOULDER)
                : (right ? RIGHT_REAR_SHOULDER : LEFT_REAR_SHOULDER);
        float roll = HeldGripPose.side(arm) * (support ? -.25F : .08F);
        poses.pushPose();
        HeldGripPose.placeArm(poses, palm, target, shoulder, roll, WRIST);
        // Fit the stock skin cuboid inside the 1P framing without moving its anchored palm.
        poses.translate(palm.x(), palm.y(), palm.z());
        poses.scale(.84F, .84F, .84F);
        palm.placeAtOrigin(poses);
        if (right) renderer.renderRightHand(poses, buffers, light, player);
        else renderer.renderLeftHand(poses, buffers, light, player);
        poses.popPose();
    }
}
