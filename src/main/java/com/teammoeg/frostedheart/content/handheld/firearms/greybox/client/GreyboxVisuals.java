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
import com.mojang.math.Axis;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxActions.Phase;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxItem;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.GreyboxMotion;
import com.teammoeg.frostedheart.content.handheld.firearms.greybox.FrostspinePose.Cue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.AnimationUtils;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.util.Mth;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

/** Renders baked WoodTrim inventory and observer views, with a block-model fallback during reload. */
public final class GreyboxVisuals extends BlockEntityWithoutLevelRenderer {
    private static final HumanoidModel.ArmPose RIFLE_HOLD = HumanoidModel.ArmPose.create(
            "FROSTEDHEART_RIFLE_HOLD", true, GreyboxVisuals::poseArms);

    private static void poseArms(HumanoidModel<?> model, LivingEntity holder, HumanoidArm arm) {
        boolean right = arm == HumanoidArm.RIGHT;
        AnimationUtils.animateCrossbowHold(model.rightArm, model.leftArm, model.head, right);
        var primary = right ? model.rightArm : model.leftArm;
        var support = right ? model.leftArm : model.rightArm;
        var playback = GreyboxClient.heldPlayback(holder.getMainHandItem());
        float lowered = holder.isSprinting() || (playback != null && playback.phase() == Phase.LOW_READY) ? .65F : 0;
        if (playback != null && (playback.phase() == Phase.CYCLING || playback.phase() == Phase.REPLENISHING)) {
            float partial = Minecraft.getInstance().getFrameTime();
            float progress = playback.progress((int) GreyboxClient.frostspineClock(0), partial);
            float reach = Mth.sin(progress * Mth.PI);
            var movingArm = playback.phase() == Phase.CYCLING ? primary : support;
            movingArm.yRot += (right ? -1 : 1) * .34F * reach;
            lowered += .24F * reach;
        }
        primary.xRot += lowered;
        support.xRot += lowered;
    }

    private static final IClientItemExtensions EXTENSION = new IClientItemExtensions() {
        @Override
        public HumanoidModel.ArmPose getArmPose(LivingEntity holder, InteractionHand hand, ItemStack stack) {
            if (FrostspineHeldRenderer.drawingFirstPersonSkin || holder.isSwimming() || holder.isFallFlying()
                    || holder.isUsingItem() || hand != InteractionHand.MAIN_HAND) return null;
            return holder.getOffhandItem().isEmpty() ? RIFLE_HOLD : null;
        }

        @Override
        public BlockEntityWithoutLevelRenderer getCustomRenderer() {
            if (renderer == null) renderer = new GreyboxVisuals(Minecraft.getInstance());
            return renderer;
        }
    };
    private static GreyboxVisuals renderer;
    private final Minecraft client;

    private GreyboxVisuals(Minecraft client) {
        super(client.getBlockEntityRenderDispatcher(), client.getEntityModels());
        this.client = client;
    }

    public static IClientItemExtensions extension() {
        return EXTENSION;
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext display, PoseStack poses,
                             MultiBufferSource buffers, int light, int overlay) {
        if (!(stack.getItem() instanceof GreyboxItem item)) return;
        float partialTick = client.getFrameTime();
        if (FrostspineModels.available()) {
            boolean held = display.firstPerson() || display == ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                    || display == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
            var playback = held ? GreyboxClient.heldPlayback(stack) : null;
            double now = GreyboxClient.frostspineClock(partialTick);
            int tick = (int) Math.floor(now);
            Cue cue = playback == null ? Cue.REST : GreyboxClient.phaseCue(playback.phase());
            float progress = playback == null ? 0 : playback.progress(tick, partialTick);
            if (cue == Cue.REST && playback != null && playback.flashWeight(tick, partialTick) > 0) {
                cue = playback.didRefuse() ? Cue.REFUSED : Cue.ACCEPTED;
                progress = 1 - playback.flashWeight(tick, partialTick);
            }
            FrostspineModels.draw(cue, progress, null, now, stack, poses, buffers, light, overlay);
            if (item.profileCode() == GreyboxItem.Profile.CHARGE.ordinal()) {
                indicator(stack, playback, poses, buffers, light, overlay, tick, partialTick);
            }
            return;
        }
        boolean hasSupply = item.units(stack) > 0;
        var motion = GreyboxClient.heldPose(stack, display, partialTick, hasSupply);
        if (motion == null) {
            Phase phase = item.needsCycle(stack) ? Phase.NEEDS_CYCLE : Phase.READY;
            motion = GreyboxMotion.pose(phase, 0, hasSupply, 0, false);
        }
        Block signal = signal(motion.light());
        poses.pushPose();
        poses.translate(.5, .5, .5);
        if (display.firstPerson()) {
            int side = display == ItemDisplayContext.FIRST_PERSON_LEFT_HAND ? -1 : 1;
            float inspect = GreyboxClient.inspectionWeight(stack);
            if (inspect > 0) {
                // Turn the whole prop toward the viewer; inspection does not move or recolor its marker.
                poses.translate(-side * .24F * inspect, .10F * inspect, .045F * inspect);
                poses.mulPose(Axis.YP.rotationDegrees(side * 36 * inspect));
                poses.mulPose(Axis.ZP.rotationDegrees(side * 18 * inspect));
            } else {
                float aim = GreyboxClient.aimWeight(partialTick);
                poses.translate(-side * .13 * aim, .045 * aim, -.1 * aim);
            }
        }
        poses.mulPose(Axis.XP.rotationDegrees(motion.lean()));
        if (motion.roll() != 0) poses.mulPose(Axis.ZP.rotationDegrees(motion.roll()));
        poses.translate(-.5, -.5, -.5);
        boolean energy = item.profileCode() == GreyboxItem.Profile.CHARGE.ordinal();
        part(energy ? Blocks.POLISHED_DEEPSLATE : Blocks.SMOOTH_QUARTZ, poses, buffers, light, overlay,
                .29F, .22F, .10F, .42F, .31F, .74F);
        part(Blocks.SMOOTH_STONE, poses, buffers, light, overlay, .33F, .53F, .13F, .34F, .10F, .68F);
        part(energy ? Blocks.BLUE_TERRACOTTA : Blocks.LIGHT_GRAY_CONCRETE, poses, buffers, light, overlay,
                .32F, .13F, .41F, .36F, .14F, .38F);
        part(signal, poses, buffers, signal == Blocks.SEA_LANTERN ? LightTexture.FULL_BRIGHT : light, overlay,
                GreyboxMotion.MARKER_X + motion.markerSide(), motion.markerHeight(), motion.markerTravel(),
                .28F, GreyboxMotion.MARKER_HEIGHT, .18F);
        poses.popPose();
    }

    /** A small status lamp keeps the two variants distinguishable in the inventory and in hand. */
    static void chargeIndicator(ItemStack stack, PoseStack poses, MultiBufferSource buffers, int light, int overlay, float partial) {
        indicator(stack, GreyboxClient.heldPlayback(stack), poses, buffers, light, overlay,
                (int) GreyboxClient.frostspineClock(0), partial);
    }

    private static void indicator(ItemStack stack, GreyboxMotion.Playback playback, PoseStack poses, MultiBufferSource buffers,
                                  int light, int overlay, int tick, float partial) {
        boolean supplied = ((GreyboxItem) stack.getItem()).units(stack) > 0;
        var color = playback == null ? (supplied ? GreyboxMotion.Light.READY : GreyboxMotion.Light.EMPTY)
                : playback.sample(tick, partial, supplied).light();
        part(signal(color), poses, buffers, color == GreyboxMotion.Light.LIT ? LightTexture.FULL_BRIGHT : light, overlay,
                .476F, .571F, .714F, .048F, .022F, .055F);
    }

    private static Block signal(GreyboxMotion.Light light) {
        return switch (light) {
            case READY -> Blocks.GREEN_TERRACOTTA;
            case EMPTY -> Blocks.GRAY_TERRACOTTA;
            case AMBER -> Blocks.ORANGE_CONCRETE;
            case TEAL -> Blocks.CYAN_CONCRETE;
            case LIT -> Blocks.SEA_LANTERN;
            case VIOLET -> Blocks.PURPLE_CONCRETE;
            case RED -> Blocks.RED_CONCRETE;
        };
    }

    private static void part(Block block, PoseStack poses, MultiBufferSource buffers, int light, int overlay,
                      float x, float y, float z, float sx, float sy, float sz) {
        poses.pushPose();
        poses.translate(x, y, z);
        poses.scale(sx, sy, sz);
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(block.defaultBlockState(), poses, buffers, light, overlay);
        poses.popPose();
    }
}
