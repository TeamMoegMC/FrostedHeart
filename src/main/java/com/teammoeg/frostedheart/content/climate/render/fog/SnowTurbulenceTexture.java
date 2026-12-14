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

package com.teammoeg.frostedheart.content.climate.render.fog;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.logging.LogUtils;
import net.minecraft.Util;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.concurrent.CompletableFuture;

/**
 * Owns the 64^3 GL_RGBA16F 3D texture holding SnowTurbulence's periodic divergence-free velocity field.
 * The field is baked once per session on Util.backgroundExecutor() starting behind the loading screen of the first
 * world entry or on the first snowfall update, whichever comes first, and uploaded
 * on the render thread once ready. Until then, or if generation or upload fails, texture() returns 0 and snowflakes
 * move without turbulence.
 * Render thread only.
 */
@OnlyIn(Dist.CLIENT)
final class SnowTurbulenceTexture {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final IntBuffer intQueryBuffer = BufferUtils.createIntBuffer(1);
    @Nullable
    private static CompletableFuture<BakedTurbulence> generation;
    private static int texture;
    private static boolean failed;

    private SnowTurbulenceTexture() {
    }

    /**
     * Starts the background bake on first use and uploads the 3D texture on the first frame after it finishes.
     * Restores the active unit's 3D texture binding and unpack pixel store state after uploading.
     */
    static void prepare() {
        if (texture != 0 || failed) {
            return;
        }
        if (generation == null) {
            generation = CompletableFuture.supplyAsync(SnowTurbulenceTexture::bakeAsync, Util.backgroundExecutor());
            return;
        }
        if (!generation.isDone()) {
            return;
        }
        BakedTurbulence baked;
        try {
            baked = generation.join();
        } catch (RuntimeException exception) {
            failed = true;
            LOGGER.error("The snowflake turbulence field could not be baked, so turbulence stays off.", exception);
            return;
        } finally {
            generation = null;
        }
        upload(baked);
    }

    private static BakedTurbulence bakeAsync() {
        SnowTurbulence field = SnowTurbulence.generate(SnowTurbulence.DEFAULT_SEED);
        float[] data = field.rgba();
        FloatBuffer buffer = BufferUtils.createFloatBuffer(data.length);
        buffer.put(data).flip();
        return new BakedTurbulence(field.size(), buffer);
    }

    /**
     * The 3D texture id, or 0 while baking or after an error.
     */
    static int texture() {
        return texture;
    }

    /**
     * Whether the bake has ended, with the texture uploaded or with an error.
     */
    static boolean isSettled() {
        return texture != 0 || failed;
    }

    static String describe() {
        if (failed) {
            return "turbulence failed";
        }
        if (texture == 0) {
            return generation != null ? "turbulence baking" : "turbulence not started";
        }
        return "turbulence 64^3";
    }

    private static void upload(BakedTurbulence baked) {
        int size = baked.size;
        FloatBuffer buffer = baked.buffer;
        buffer.rewind();
        GL11.glGetIntegerv(GL12.GL_TEXTURE_BINDING_3D, intQueryBuffer);
        int previousTexture = intQueryBuffer.get(0);
        int created = GL11.glGenTextures();
        try {
            GlStateManager._pixelStore(GL11.GL_UNPACK_ROW_LENGTH, 0);
            GlStateManager._pixelStore(GL12.GL_UNPACK_IMAGE_HEIGHT, 0);
            GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_PIXELS, 0);
            GlStateManager._pixelStore(GL11.GL_UNPACK_SKIP_ROWS, 0);
            GlStateManager._pixelStore(GL12.GL_UNPACK_SKIP_IMAGES, 0);
            GlStateManager._pixelStore(GL11.GL_UNPACK_ALIGNMENT, 4);
            GL11.glBindTexture(GL12.GL_TEXTURE_3D, created);
            GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
            GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT);
            GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL12.GL_TEXTURE_WRAP_R, GL11.GL_REPEAT);
            GL12.glTexImage3D(GL12.GL_TEXTURE_3D, 0, GL30.GL_RGBA16F, size, size, size, 0, GL11.GL_RGBA,
                    GL11.GL_FLOAT, buffer);
        } catch (RuntimeException exception) {
            GL11.glDeleteTextures(created);
            failed = true;
            LOGGER.error("The snowflake turbulence texture could not be uploaded, so turbulence stays off.", exception);
            return;
        } finally {
            GL11.glBindTexture(GL12.GL_TEXTURE_3D, previousTexture);
        }
        texture = created;
    }

    private static final class BakedTurbulence {
        private final int size;
        private final FloatBuffer buffer;

        private BakedTurbulence(int size, FloatBuffer buffer) {
            this.size = size;
            this.buffer = buffer;
        }
    }
}
