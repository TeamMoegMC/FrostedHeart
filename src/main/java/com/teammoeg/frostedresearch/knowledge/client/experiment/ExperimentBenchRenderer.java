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

/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedresearch.knowledge.client.experiment;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentBenchBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * 实验桌上的物品：普通物品平放在台面上，方块类物品缩小立着；数量越多叠得越高，最多三层，和 Create 置物台的摆法相近。
 * <p>
 * The stack on an experiment bench: flat items lie on the top board, block items stand smaller; a larger stack shows
 * up to three copies, a little apart, much as Create's depot shows its items.
 */
public final class ExperimentBenchRenderer implements BlockEntityRenderer<ExperimentBenchBlockEntity> {
    /**
     * The top board's upper face.
     */
    private static final double TOP = 1.0;
    private final ItemRenderer items;

    public ExperimentBenchRenderer(BlockEntityRendererProvider.Context context) {
        items = context.getItemRenderer();
    }

    @Override
    public boolean shouldRender(ExperimentBenchBlockEntity bench, Vec3 camera) {
        return (!bench.stack().isEmpty() || ExperimentSitePreview.mark(bench.getBlockPos()).isPresent())
                && BlockEntityRenderer.super.shouldRender(bench, camera);
    }

    @Override
    public void render(ExperimentBenchBlockEntity bench, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Level level = bench.getLevel();
        if (level == null) return;
        label(bench, pose, buffers);
        ItemStack stack = bench.stack();
        if (stack.isEmpty()) return;
        // The bench is solid below its items, so they are lit by the space above it.
        int lit = LevelRenderer.getLightColor(level, bench.getBlockPos().above());
        int seed = (int) bench.getBlockPos().asLong();
        BakedModel model = items.getModel(stack, level, null, seed);
        boolean block = model.isGui3d();
        int copies = copies(stack);
        // A fixed turn per bench, so a row of benches does not look stamped out.
        float turn = (Math.floorMod(seed * 31, 360));

        for (int i = 0; i < copies; i++) {
            pose.pushPose();
            if (block) {
                // Block items stand on the board, a step apart and a little higher for each copy.
                double spread = copies == 1 ? 0 : 0.14;
                double angle = Math.toRadians(turn + i * 120);
                pose.translate(0.5 + spread * Math.cos(angle), TOP + 0.125 + i * 0.03, 0.5 + spread * Math.sin(angle));
                pose.mulPose(Axis.YP.rotationDegrees(turn + i * 23));
                pose.scale(0.5f, 0.5f, 0.5f);
            } else {
                // Flat items lie on the board, each copy a sliver above the last and slightly turned.
                pose.translate(0.5, TOP + 1 / 64f + i / 48f, 0.5);
                pose.mulPose(Axis.YP.rotationDegrees(turn + i * 17));
                pose.mulPose(Axis.XP.rotationDegrees(90));
                pose.scale(0.55f, 0.55f, 0.55f);
            }
            items.render(stack, ItemDisplayContext.FIXED, false, pose, buffers, lit, overlay, model);
            pose.popPose();
        }
    }

    /**
     * 预览场地时，准星对着的那张桌子上方写明它在这项实验里的用途；实验进行中锁定的桌子加上「实验中」。
     * 只写准星对着的那张：桌子挨着摆时，每张都写会叠成一片；其余的桌子看描框颜色，提示面板里有颜色说明。
     * <p>
     * While a site is previewed, the bench under the crosshair says what it is for, and a bench locked by the running
     * experiment says so too. Only that one: benches stand side by side, and a line over each would pile up. The others
     * read by their outline colour, which the panel explains.
     */
    private static void label(ExperimentBenchBlockEntity bench, PoseStack pose, MultiBufferSource buffers) {
        var mark = ExperimentSitePreview.mark(bench.getBlockPos()).orElse(null);
        Minecraft minecraft = Minecraft.getInstance();
        if (mark == null || minecraft.options.hideGui || minecraft.player == null) return;
        if (!bench.getBlockPos().equals(ExperimentSitePreview.targeted())) return;
        Vec3 center = Vec3.atCenterOf(bench.getBlockPos());
        Component text = mark.label().component((int) Math.floorMod(System.currentTimeMillis() / 1000, 1 << 30));
        if (bench.lockKind() != null)
            text = text.copy().append(" · ").append(Component.translatable("gui.frostedresearch.experiment.bench.label.locked"));
        int color = 0xFF000000 | ExperimentSitePreview.color(mark.role());
        WorldLabels.draw(pose, buffers, text, color, LightTexture.FULL_BRIGHT, bench.stack().isEmpty() ? 1.35 : 1.7, center);
    }

    /**
     * One copy below 4 items, two below 16, three from 16 on.
     */
    private static int copies(ItemStack stack) {
        return 1 + Mth.clamp(Mth.log2(Math.max(1, stack.getCount())) / 2, 0, 2);
    }
}
