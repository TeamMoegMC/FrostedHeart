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

package com.teammoeg.frostedheart.content.climate.snowyleaves.texture;

/**
 * Pure float UV remapping helpers for retargeting baked leaf quads onto generated atlas sprites.
 */
public final class SnowyLeafQuadMath {
    private static final float MIN_VALID_SPAN = 1.0e-7F;

    private SnowyLeafQuadMath() {
    }

    /**
     * Maps a single UV coordinate from a source sprite bounds interval into a target sprite bounds interval.
     */
    public static float remapUv(
            float coordinate,
            float sourceMin,
            float sourceMax,
            float targetMin,
            float targetMax
    ) {
        float sourceSpan = sourceMax - sourceMin;
        if (Math.abs(sourceSpan) < MIN_VALID_SPAN) {
            return targetMin;
        }
        float normalized = (coordinate - sourceMin) / sourceSpan;
        return targetMin + (normalized * (targetMax - targetMin));
    }

    /**
     * Remaps the UV coordinates of all four vertices in a packed quad vertex array in place.
     */
    public static void remapQuadVerticesUv(
            int[] vertices,
            int vertexStrideInts,
            int uvIntOffset,
            float sourceU0,
            float sourceU1,
            float sourceV0,
            float sourceV1,
            float targetU0,
            float targetU1,
            float targetV0,
            float targetV1
    ) {
        if (vertexStrideInts <= 0 || uvIntOffset < 0 || (uvIntOffset + 1) >= vertexStrideInts) {
            return;
        }
        int vertexCount = vertices.length / vertexStrideInts;
        for (int vertexIndex = 0; vertexIndex < vertexCount; vertexIndex++) {
            int uvBaseIndex = (vertexIndex * vertexStrideInts) + uvIntOffset;
            float sourceU = Float.intBitsToFloat(vertices[uvBaseIndex]);
            float sourceV = Float.intBitsToFloat(vertices[uvBaseIndex + 1]);
            float targetU = remapUv(sourceU, sourceU0, sourceU1, targetU0, targetU1);
            float targetV = remapUv(sourceV, sourceV0, sourceV1, targetV0, targetV1);
            vertices[uvBaseIndex] = Float.floatToRawIntBits(targetU);
            vertices[uvBaseIndex + 1] = Float.floatToRawIntBits(targetV);
        }
    }
}
