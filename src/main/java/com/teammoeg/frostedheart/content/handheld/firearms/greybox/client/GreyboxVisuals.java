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
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

/** Abstract voxel instrument with a colored moving marker; no real mechanism or on-model text. */
public final class GreyboxVisuals extends BlockEntityWithoutLevelRenderer {
    private static final IClientItemExtensions EXTENSION = new IClientItemExtensions() {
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
        if (FrostspineHeldRenderer.isManual(stack)) {
            var model = FrostspineModels.model();
            if (model != null) {
                // ItemRenderer has already applied display transforms and raw model centering.
                FrostspineHeldRenderer.drawModel(model, stack, poses, buffers, light, overlay);
                return;
            }
        }
        float partialTick = client.getFrameTime();
        boolean hasSupply = item.units(stack) > 0;
        var motion = GreyboxClient.heldPose(stack, display, partialTick, hasSupply);
        if (motion == null) {
            Phase phase = item.needsCycle(stack) ? Phase.NEEDS_CYCLE : Phase.READY;
            motion = GreyboxMotion.pose(phase, 0, hasSupply, 0, false);
        }
        Block signal = switch (motion.light()) {
            case READY -> Blocks.GREEN_TERRACOTTA;
            case EMPTY -> Blocks.GRAY_TERRACOTTA;
            case AMBER -> Blocks.ORANGE_CONCRETE;
            case TEAL -> Blocks.CYAN_CONCRETE;
            case LIT -> Blocks.SEA_LANTERN;
            case VIOLET -> Blocks.PURPLE_CONCRETE;
            case RED -> Blocks.RED_CONCRETE;
        };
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

    private void part(Block block, PoseStack poses, MultiBufferSource buffers, int light, int overlay,
                      float x, float y, float z, float sx, float sy, float sz) {
        poses.pushPose();
        poses.translate(x, y, z);
        poses.scale(sx, sy, sz);
        client.getBlockRenderer().renderSingleBlock(block.defaultBlockState(), poses, buffers, light, overlay);
        poses.popPose();
    }
}
