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

package com.teammoeg.frostedheart.content.climate.block.stove.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.teammoeg.frostedheart.content.climate.block.stove.CassetteStoveBlock;
import com.teammoeg.frostedheart.content.climate.block.stove.CassetteStoveBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Renders only occupied griddle positions; the stove and its knob are ordinary baked models. */
public final class CassetteStoveRenderer implements BlockEntityRenderer<CassetteStoveBlockEntity> {
    private static final float UNIT = 1.0F / 16.0F;
    private static final float FOOD_SCALE = 0.24F;
    // A vanilla generated icon is one model unit thick before scaling.
    private static final float FOOD_Y = (CassetteStoveBlock.PLATE_Y + 0.13F) * UNIT;
    private final ItemRenderer items;

    public CassetteStoveRenderer(BlockEntityRendererProvider.Context context) {
        items = context.getItemRenderer();
    }

    @Override
    public int getViewDistance() {
        return 24;
    }

    @Override
    public void render(CassetteStoveBlockEntity stove, float partialTick, PoseStack pose, MultiBufferSource buffers,
            int light, int overlay) {
        Level level = stove.getLevel();
        if (level == null) return;

        boolean placedTransform = false;
        float yaw = -stove.getBlockState().getValue(CassetteStoveBlock.FACING).toYRot();
        int seed = (int) stove.getBlockPos().asLong();
        for (int i = 0; i < CassetteStoveBlockEntity.FOOD_SLOTS; i++) {
            ItemStack food = stove.getFood(i);
            if (food.isEmpty()) continue;
            if (!placedTransform) {
                pose.pushPose();
                pose.translate(0.5F, FOOD_Y, 0.5F);
                pose.mulPose(Axis.YP.rotationDegrees(yaw));
                placedTransform = true;
            }
            pose.pushPose();
            pose.translate(CassetteStoveBlock.foodX(i) * UNIT - 0.5F, 0.0F,
                    CassetteStoveBlock.foodZ(i) * UNIT - 0.5F);
            pose.mulPose(Axis.XP.rotationDegrees(90.0F));
            pose.scale(FOOD_SCALE, FOOD_SCALE, FOOD_SCALE);
            items.renderStatic(food, ItemDisplayContext.FIXED, light, overlay, pose, buffers, level, seed + i);
            pose.popPose();
        }
        if (placedTransform) pose.popPose();
    }
}
