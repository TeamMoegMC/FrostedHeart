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
package com.teammoeg.frostedresearch.knowledge.client.ui;

import blusunrize.immersiveengineering.api.multiblocks.ClientMultiblocks;
import blusunrize.immersiveengineering.api.multiblocks.ClientMultiblocks.MultiblockManualData;
import blusunrize.immersiveengineering.api.multiblocks.MultiblockHandler.IMultiblock;
import blusunrize.immersiveengineering.client.utils.IERenderTypes;
import blusunrize.immersiveengineering.client.utils.TransformingVertexBuilder;
import blusunrize.immersiveengineering.common.util.fakeworld.TemplateWorld;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.teammoeg.chorda.client.cui.base.TooltipBuilder;
import com.teammoeg.frostedresearch.FRMain;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraftforge.client.model.data.ModelData;

import java.util.List;

/**
 * 一座多方块：左边是摆好的方块，右边是敲锤成型后的样子，都慢慢转动；下面是搭它用的全部材料。画法与沉浸工程手册相同，材料也由沉浸工程统计。
 * <p>
 * One multiblock: the blocks as they are laid on the left and the formed structure on the right, both slowly turning,
 * with everything it takes to build below. Drawn the way the Engineer's Manual does it, which also counts the materials.
 */
final class MultiblockBlock implements ResearchDossierPage.Block {
    private static final int CELL = 18, TITLE = 12, VIEW = 92, TILT = 25, TURN_MILLIS = 16_000;
    private static final double TILT_RADIANS = Math.toRadians(TILT);

    private final IMultiblock multiblock;
    private MultiblockManualData manual;
    private List<StructureBlockInfo> blocks = List.of();
    private TemplateWorld world;
    private List<ItemStack> materials = List.of();
    private int length, height, width;
    private boolean prepared, broken;

    MultiblockBlock(IMultiblock multiblock) {
        this.multiblock = multiblock;
    }

    /** Reads the structure on first use, since a page can hold one that is never scrolled to. */
    private void prepare() {
        if (prepared) return;
        prepared = true;
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        try {
            manual = ClientMultiblocks.get(multiblock);
            blocks = multiblock.getStructure(level);
            for (var block : blocks) {
                length = Math.max(length, block.pos().getX() + 1);
                height = Math.max(height, block.pos().getY() + 1);
                width = Math.max(width, block.pos().getZ() + 1);
            }
            world = new TemplateWorld(blocks, pos -> true, level.registryAccess());
            var total = manual.getTotalMaterials();
            if (total != null) materials = List.copyOf(total);
        } catch (RuntimeException failure) {
            broken(failure);
        }
    }

    private void broken(RuntimeException failure) {
        broken = true;
        FRMain.LOGGER.error("Cannot draw multiblock {} in the journal", multiblock.getUniqueName(), failure);
    }

    private int materialRows(int w) {
        int perRow = Math.max(1, w / CELL);
        return (materials.size() + perRow - 1) / perRow;
    }

    @Override
    public int height(Font font, int w) {
        prepare();
        return TITLE + (broken || blocks.isEmpty() ? 0 : VIEW + 4) + materialRows(w) * CELL + 4;
    }

    @Override
    public void render(GuiGraphics g, Font font, int x, int y, int w, int mx, int my) {
        prepare();
        g.drawString(font, JournalDraw.clip(font, multiblock.getDisplayName(), w), x, y + 1, KnowledgeUiTheme.INK, false);
        int top = y + TITLE;
        if (!broken && !blocks.isEmpty()) {
            int half = (w - 4) / 2;
            boolean formed = manual.canRenderFormedStructure();
            view(g, x, top, formed ? half : w, false);
            if (formed) view(g, x + half + 4, top, half, true);
            top += VIEW + 4;
        }
        int perRow = Math.max(1, w / CELL);
        for (int i = 0; i < materials.size(); i++) {
            int ix = x + i % perRow * CELL, iy = top + i / perRow * CELL;
            g.renderFakeItem(materials.get(i), ix, iy);
            g.renderItemDecorations(font, materials.get(i), ix, iy);
        }
    }

    /** One turning picture, sized so that no corner leaves the frame at any angle. */
    private void view(GuiGraphics g, int x, int y, int w, boolean formed) {
        JournalIcons.PAGE_RECESS.draw(g, x, y, w, VIEW);
        if (broken) return;
        double across = Math.sqrt(length * length + width * width);
        double tall = height * Math.cos(TILT_RADIANS) + across * Math.sin(TILT_RADIANS);
        float scale = (float) Math.min((w - 8) / across, (VIEW - 8) / tall);
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(x + w / 2f, y + VIEW / 2f, 100);
        // Depth stays in blocks: the picture must not reach the items and tooltips drawn above the page.
        pose.scale(scale, -scale, 1);
        pose.mulPose(Axis.XP.rotationDegrees(TILT));
        pose.mulPose(Axis.YP.rotationDegrees(360f * (System.currentTimeMillis() % TURN_MILLIS) / TURN_MILLIS));
        pose.translate(-length / 2f, -height / 2f, -width / 2f);
        PoseStack.Pose before = pose.last();
        try {
            if (formed) manual.renderFormedStructure(pose, g.bufferSource());
            else laid(pose, g.bufferSource());
        } catch (RuntimeException failure) {
            broken(failure);
            while (pose.last() != before) pose.popPose();
        }
        g.flush();
        pose.popPose();
    }

    private void laid(PoseStack pose, MultiBufferSource buffers) {
        var renderer = Minecraft.getInstance().getBlockRenderer();
        var buffer = new TransformingVertexBuilder(buffers, IERenderTypes.TRANSLUCENT_FULLBRIGHT);
        buffer.setOverlay(OverlayTexture.NO_OVERLAY);
        for (var block : blocks) {
            BlockPos pos = block.pos();
            var state = world.getBlockState(pos);
            if (state.isAir()) continue;
            pose.pushPose();
            pose.translate(pos.getX(), pos.getY(), pos.getZ());
            var entity = world.getBlockEntity(pos);
            var model = renderer.getBlockModel(state);
            var data = model.getModelData(world, pos, state, entity == null ? ModelData.EMPTY : entity.getModelData());
            renderer.getModelRenderer().tesselateBlock(world, model, state, pos, pose, buffer, true, world.random,
                    state.getSeed(pos), OverlayTexture.NO_OVERLAY, data, null);
            pose.popPose();
        }
    }

    /** The material there, or null. */
    @Override
    public ItemStack ingredient(Font font, int mx, int my, int w) {
        int top = TITLE + (broken || blocks.isEmpty() ? 0 : VIEW + 4), perRow = Math.max(1, w / CELL);
        int row = Mth.floorDiv(my - top, CELL), column = mx / CELL, index = row * perRow + column;
        return row < 0 || column >= perRow || index >= materials.size() ? null : materials.get(index);
    }

    @Override
    public void tooltip(TooltipBuilder tooltip, Font font, int mx, int my, int w) {
        ItemStack material = ingredient(font, mx, my, w);
        if (material != null) tooltip.accept(material.getHoverName().copy().append(" ×" + material.getCount()));
    }
}
