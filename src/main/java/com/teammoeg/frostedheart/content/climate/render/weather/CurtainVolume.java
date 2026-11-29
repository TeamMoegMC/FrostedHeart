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

package com.teammoeg.frostedheart.content.climate.render.weather;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.WhiteCurtainFieldModel.VisualKernel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import static org.lwjgl.opengl.GL33C.*;

/** Horizontal extent of the snowy part of a travelling event, in world blocks. */
final class CurtainVolume {
    double minX, minZ, maxX, maxZ;

    /** Clips both moving boundaries to the corridor. A passed leading edge can still leave deep snow behind. */
    boolean set(VisualKernel kernel, double seconds) {
        if (kernel.firstSnowHour < 0) return false;
        double leading = kernel.leadingSnowDeltaChunks(seconds) * 16.0;
        double trailing = kernel.trailingSnowDeltaChunks(seconds) * 16.0;
        minX = kernel.minBlockX;
        maxX = kernel.maxBlockXExclusive;
        minZ = kernel.minBlockZ;
        maxZ = kernel.maxBlockZExclusive;
        if (kernel.moveX > 0) {
            double origin = minX + 8.0;
            minX = Math.max(minX, origin + trailing);
            maxX = Math.min(maxX, origin + leading);
        } else if (kernel.moveX < 0) {
            double origin = maxX - 8.0;
            minX = Math.max(minX, origin - leading);
            maxX = Math.min(maxX, origin - trailing);
        } else if (kernel.moveZ > 0) {
            double origin = minZ + 8.0;
            minZ = Math.max(minZ, origin + trailing);
            maxZ = Math.min(maxZ, origin + leading);
        } else {
            double origin = maxZ - 8.0;
            minZ = Math.max(minZ, origin - leading);
            maxZ = Math.min(maxZ, origin - trailing);
        }
        return minX < maxX && minZ < maxZ;
    }

    /** Chunk-centre heights for nearby ridge and valley relief. Missing chunks are never requested. */
    static final class Surface {
        static final int SIDE = 17;
        static final float UV_PER_BLOCK = 1.0F / (SIDE * 16);
        private final float[] heights = new float[SIDE * SIDE];
        private int startChunkX, startChunkZ, refreshRow, texture;
        private boolean initialized, dirty;
        private long lastSampleTick;
        float minimum, maximum;

        /** Rebuild when the patch moves. A stationary patch revisits one row every four game ticks. */
        void update(ClientLevel level, CurtainVolume extent, double eyeX, double eyeZ) {
            int cx = Mth.floor(Mth.clamp(eyeX, extent.minX, extent.maxX)) >> 4;
            int cz = Mth.floor(Mth.clamp(eyeZ, extent.minZ, extent.maxZ)) >> 4;
            int x0 = cx - SIDE / 2, z0 = cz - SIDE / 2;
            boolean moved = !initialized || x0 != startChunkX || z0 != startChunkZ;
            long tick = level.getGameTime();
            if (!moved && tick >= lastSampleTick && tick - lastSampleTick < 4) return;
            lastSampleTick = tick;
            startChunkX = x0;
            startChunkZ = z0;
            int first = moved ? 0 : refreshRow;
            int end = moved ? SIDE : refreshRow + 1;
            float fallback = initialized ? heights[heights.length / 2] : level.getSeaLevel();
            if (moved) {
                LevelChunk centre = level.getChunkSource().getChunkNow(cx, cz);
                if (centre != null) fallback = centre.getHeight(Heightmap.Types.MOTION_BLOCKING, 8, 8) + 1;
            }
            boolean changed = moved;
            for (int z = first; z < end; z++) {
                for (int x = 0; x < SIDE; x++) {
                    LevelChunk chunk = level.getChunkSource().getChunkNow(x0 + x, z0 + z);
                    int index = z * SIDE + x;
                    if (chunk == null && !moved) continue;
                    float value = chunk == null ? fallback : chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, 8, 8) + 1;
                    if (heights[index] != value) changed = true;
                    heights[index] = value;
                }
            }
            refreshRow = moved ? 0 : (refreshRow + 1) % SIDE;
            initialized = true;
            if (!changed) return;
            minimum = maximum = heights[0];
            for (float h : heights) {
                minimum = Math.min(minimum, h);
                maximum = Math.max(maximum, h);
            }
            dirty = true;
        }

        float u(double eyeX) { return (float) ((eyeX - startChunkX * 16.0) * UV_PER_BLOCK); }
        float v(double eyeZ) { return (float) ((eyeZ - startChunkZ * 16.0) * UV_PER_BLOCK); }

        /** Upload changed relief on texture unit two. Flat patches use the constant uniform. */
        int texture() {
            if (minimum == maximum) return 0;
            if (!dirty) return texture;
            RenderSystem.activeTexture(GL_TEXTURE2);
            if (texture == 0) {
                texture = glGenTextures();
                RenderSystem.bindTexture(texture);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
                glTexImage2D(GL_TEXTURE_2D, 0, GL_R32F, SIDE, SIDE, 0, GL_RED, GL_FLOAT, heights);
            } else {
                RenderSystem.bindTexture(texture);
                glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, SIDE, SIDE, GL_RED, GL_FLOAT, heights);
            }
            dirty = false;
            return texture;
        }

        void reset() {
            if (texture != 0) GlStateManager._deleteTexture(texture);
            texture = 0;
            initialized = false;
        }
    }
}
