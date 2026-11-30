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

import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;

import javax.annotation.Nullable;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

/**
 * Binds the cascades of the lamp light field for a program that reads lamp_light.glsl with LAMP_LIGHT_FIELD defined,
 * on CASCADE_COUNT units from a first unit, or on fewer for a program that reads only the nearest cascades, and sets
 * the field's uniforms on it. Each program keeps its own binding, which finds the uniforms again whenever the program
 * is made again. A program bound without a field reads dark open air. The cascade textures are bound straight through
 * GL, since GlStateManager tracks only the 2D textures of its first units. Allocates nothing. Render thread only.
 */
@OnlyIn(Dist.CLIENT)
public final class LampLightBinding {
    private static final int CASCADES = LampLightField.CASCADE_COUNT;
    private static final String[] SAMPLERS = {"lampCascade0", "lampCascade1", "lampCascade2", "lampCascade3",
            "lampCascade4"};
    private static final IntBuffer intQueryBuffer = BufferUtils.createIntBuffer(1);

    private final int firstUnit;
    private final int maxCascades;
    private final int[] previousTextures = new int[CASCADES];
    private final float[] sizes = new float[3 * CASCADES];
    private final float[] slotOrigins = new float[3 * CASCADES];
    private final float[] eyesInCascade = new float[3 * CASCADES];
    private final float[] cellsPerBlock = new float[3 * CASCADES];
    private final float[] inverseReaches = new float[3 * CASCADES];
    private final FloatBuffer vectorBuffer = BufferUtils.createFloatBuffer(3 * CASCADES);
    private int countUniform = -1;
    private int fadeUniform = -1;
    private int sizeUniform = -1;
    private int slotOriginUniform = -1;
    private int eyeInCascadeUniform = -1;
    private int cellsPerBlockUniform = -1;
    private int inverseReachUniform = -1;

    public LampLightBinding(int firstUnit) {
        this(firstUnit, CASCADES);
    }

    /**
     * A binding for a program that reads only the nearest cascades, as lamp_light.glsl does with
     * LAMP_NEAR_CASCADES_ONLY defined. It binds them on maxCascades units from firstUnit and gives the program at most
     * that many cascades.
     * @param maxCascades the cascades the program declares, from 1 to CASCADE_COUNT
     */
    public LampLightBinding(int firstUnit, int maxCascades) {
        if (maxCascades < 1 || maxCascades > CASCADES) {
            throw new IllegalArgumentException("A lamp light binding takes 1 to " + CASCADES + " cascades, not "
                    + maxCascades);
        }
        this.firstUnit = firstUnit;
        this.maxCascades = maxCascades;
    }

    /**
     * Points the cascade samplers of the program in use at their units and finds its uniforms, once the program is
     * linked.
     */
    public void locate(int programId) {
        for (int index = 0; index < maxCascades; index++) {
            GL20.glUniform1i(GL20.glGetUniformLocation(programId, SAMPLERS[index]), firstUnit + index);
        }
        countUniform = GL20.glGetUniformLocation(programId, "lampCascadeCount");
        fadeUniform = GL20.glGetUniformLocation(programId, "lampFieldFade");
        sizeUniform = GL20.glGetUniformLocation(programId, "lampCascadeSize");
        slotOriginUniform = GL20.glGetUniformLocation(programId, "lampSlotOrigin");
        eyeInCascadeUniform = GL20.glGetUniformLocation(programId, "lampEyeInCascade");
        cellsPerBlockUniform = GL20.glGetUniformLocation(programId, "lampCellsPerBlock");
        inverseReachUniform = GL20.glGetUniformLocation(programId, "lampInverseReach");
    }

    /**
     * Remembers the 3D textures bound on the units using raw GL, restoring the active texture unit afterwards.
     */
    public void save() {
        int previousActive = getInteger(GL13.GL_ACTIVE_TEXTURE);
        try {
            for (int index = 0; index < maxCascades; index++) {
                GL13.glActiveTexture(GL13.GL_TEXTURE0 + firstUnit + index);
                previousTextures[index] = getInteger(GL12.GL_TEXTURE_BINDING_3D);
            }
        } finally {
            GL13.glActiveTexture(previousActive);
        }
    }

    /**
     * Uploads the changes of a field and binds its cascades, or no texture without a field, and sets the uniforms on
     * the program in use for the camera with the field faded in by fade. Restores the active texture unit afterwards.
     */
    public void bind(@Nullable LampLightField field, Vec3 camera, float fade) {
        bind(field, camera.x, camera.y, camera.z, fade);
    }

    /**
     * Binds as bind does, for an eye given by its coordinates.
     */
    public void bind(@Nullable LampLightField field, double eyeX, double eyeY, double eyeZ, float fade) {
        int count = 0;
        if (field != null) {
            LampLightTextures.upload(field);
            count = Math.min(maxCascades, field.shaderUniforms(eyeX, eyeY, eyeZ, sizes, slotOrigins, eyesInCascade,
                    cellsPerBlock, inverseReaches));
        }
        int previousActive = getInteger(GL13.GL_ACTIVE_TEXTURE);
        try {
            for (int index = 0; index < maxCascades; index++) {
                GL13.glActiveTexture(GL13.GL_TEXTURE0 + firstUnit + index);
                GL11.glBindTexture(GL12.GL_TEXTURE_3D, index < count ? LampLightTextures.texture(index) : 0);
            }
        } finally {
            GL13.glActiveTexture(previousActive);
        }
        GL20.glUniform1i(countUniform, count);
        GL20.glUniform1f(fadeUniform, count > 0 ? fade : 0.0F);
        if (count > 0) {
            setVectors(sizeUniform, sizes);
            setVectors(slotOriginUniform, slotOrigins);
            setVectors(eyeInCascadeUniform, eyesInCascade);
            setVectors(cellsPerBlockUniform, cellsPerBlock);
            setVectors(inverseReachUniform, inverseReaches);
        }
    }

    /**
     * Binds the remembered 3D textures on the units again using raw GL, restoring the active texture unit afterwards.
     */
    public void restore() {
        int previousActive = getInteger(GL13.GL_ACTIVE_TEXTURE);
        try {
            for (int index = 0; index < maxCascades; index++) {
                GL13.glActiveTexture(GL13.GL_TEXTURE0 + firstUnit + index);
                GL11.glBindTexture(GL12.GL_TEXTURE_3D, previousTextures[index]);
            }
        } finally {
            GL13.glActiveTexture(previousActive);
        }
    }

    private static int getInteger(int parameter) {
        GL11.glGetIntegerv(parameter, intQueryBuffer);
        return intQueryBuffer.get(0);
    }

    private void setVectors(int location, float[] values) {
        vectorBuffer.clear();
        vectorBuffer.put(values);
        vectorBuffer.flip();
        GL20.glUniform3fv(location, vectorBuffer);
    }
}
