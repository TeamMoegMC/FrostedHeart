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
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * 方块上方朝向镜头的一行字，实验台的状态和实验桌的用途共用。透过方块也能看到，远处会放大以便看清。
 * <p>
 * One line of text above a block, facing the camera, shared by the table's status and the benches' labels. It shows
 * through blocks and grows with distance so it stays readable.
 */
public final class WorldLabels {
    private WorldLabels() {
    }

    /**
     * 在方块实体渲染器里画一行字。 / Draws one line from a block entity renderer.
     *
     * @param height 离方块底面的高度 / the height above the block's bottom
     * @param center 方块中心，用来算距离 / the block's centre, for the distance
     */
    public static void draw(PoseStack pose, MultiBufferSource buffers, Component text, int color, int light, double height, Vec3 center) {
        Minecraft minecraft = Minecraft.getInstance();
        Font font = minecraft.font;
        pose.pushPose();
        pose.translate(0.5, height, 0.5);
        pose.mulPose(minecraft.getEntityRenderDispatcher().cameraOrientation());
        // Past six blocks the line grows with distance, so it stays readable out to its range.
        double distance = Math.sqrt(minecraft.gameRenderer.getMainCamera().getPosition().distanceToSqr(center));
        float scale = 0.022F * (float) Math.max(1.0, distance / 6.0);
        pose.scale(-scale, -scale, scale);
        Matrix4f matrix = pose.last().pose();
        float x = -font.width(text) / 2F;
        // Draw the backdrop before any glyphs. A font can switch atlases mid-word,
        // in which case a background batched with the glyphs can darken only part of the line.
        int alpha = (int) (minecraft.options.getBackgroundOpacity(0.45F) * 255);
        if (alpha > 0) {
            var background = buffers.getBuffer(RenderType.textBackgroundSeeThrough());
            background.vertex(matrix, x - 1, -1, 0).color(0, 0, 0, alpha).uv2(light).endVertex();
            background.vertex(matrix, x - 1, 9, 0).color(0, 0, 0, alpha).uv2(light).endVertex();
            background.vertex(matrix, 1 - x, 9, 0).color(0, 0, 0, alpha).uv2(light).endVertex();
            background.vertex(matrix, 1 - x, -1, 0).color(0, 0, 0, alpha).uv2(light).endVertex();
        }
        font.drawInBatch(text, x, 0, color, false, matrix, buffers, Font.DisplayMode.SEE_THROUGH, 0, light);
        pose.popPose();
    }
}
