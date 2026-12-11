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

import com.teammoeg.frostedheart.content.climate.render.sky.SkySetting;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import javax.annotation.Nullable;
import java.lang.management.ManagementFactory;
import java.util.Random;

/**
 * Checks FogQuality presets, clamping, and LampFogMarch parity, step monotonicity, and zero allocations across step
 * sizes 1, 2, and 4.
 */
@GameTestHolder("frostedheart_weather")
@PrefixGameTestTemplate(false)
public final class FogQualityGameTests {
    private static final int MIN_SECTION = -4;
    private static final int SECTION_COUNT = 24;
    private static final int GROUND_Y = 64;
    private static final int BASE_X = 1000;
    private static final int BASE_Z = -2000;
    private static final double EYE_X = BASE_X + 0.4;
    private static final double EYE_Y = GROUND_Y + 2.2;
    private static final double EYE_Z = BASE_Z - 12.6;
    private static final int EVEN_REACH = 280;
    private static final float[] EVEN_LIFT = {0.6F, 0.45F, 0.3F};
    private static final int FROXEL_SLICES = FogFroxelGrid.DEFAULT_SLICES;
    private static final double FROXEL_RANGE = FogFroxelGrid.DEFAULT_RANGE;

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void fogQualityPresetsAndClamping(GameTestHelper helper) {
        helper.assertTrue(FogQuality.Preset.byKey("low") == FogQuality.Preset.LOW,
                "byKey(low) should return LOW");
        helper.assertTrue(FogQuality.Preset.byKey("MEDIUM") == FogQuality.Preset.MEDIUM,
                "byKey(MEDIUM) should match case-insensitively");
        helper.assertTrue(FogQuality.Preset.byKey("high") == FogQuality.Preset.HIGH,
                "byKey(high) should return HIGH");
        helper.assertTrue(FogQuality.Preset.byKey("ultra") == FogQuality.Preset.ULTRA,
                "byKey(ultra) should return ULTRA");
        helper.assertTrue(FogQuality.Preset.byKey("unknown") == null,
                "byKey(unknown) should return null");
        helper.assertTrue(FogQuality.Preset.byKey(null) == null,
                "byKey(null) should return null");

        int defaultFroxelDiv = FogFroxelGrid.divisorOf(SkySetting.FOG_FROXEL_DIVISOR.defaultValue());
        double defaultFroxelRange = FogFroxelGrid.rangeOf(SkySetting.FOG_FROXEL_RANGE.defaultValue());
        double defaultFieldRadius = FogQuality.clampFieldRadius(SkySetting.FOG_FIELD_RADIUS.defaultValue());
        double defaultStructRange = FogQuality.clampStructureRange(SkySetting.FOG_STRUCTURE_RANGE.defaultValue());
        double defaultStructErosion = FogQuality.clampStructureErosion(SkySetting.FOG_STRUCTURE_EROSION.defaultValue());
        int defaultLampDiv = FogQuality.clampLampDivisor(SkySetting.FOG_LAMP_DIVISOR.defaultValue());
        int defaultLampStep = FogQuality.clampLampStepCells(SkySetting.FOG_LAMP_STEP_CELLS.defaultValue());
        helper.assertTrue(FogQuality.matchingPreset(defaultFroxelDiv, defaultFroxelRange, defaultFieldRadius,
                        defaultStructRange, defaultStructErosion, defaultLampDiv, defaultLampStep)
                        == FogQuality.Preset.HIGH,
                "SkySetting fog defaults should match FogQuality.Preset.HIGH");
        helper.assertTrue("high".equals(FogQuality.describePreset(defaultFroxelDiv, defaultFroxelRange,
                        defaultFieldRadius, defaultStructRange, defaultStructErosion, defaultLampDiv, defaultLampStep)),
                "describePreset on defaults should return high");

        FogQuality.Preset[] ordered = {FogQuality.Preset.LOW, FogQuality.Preset.MEDIUM,
                FogQuality.Preset.HIGH, FogQuality.Preset.ULTRA};
        for (int index = 0; index < ordered.length; index++) {
            FogQuality.Preset preset = ordered[index];
            helper.assertTrue(FogQuality.matchingPreset(preset.froxelDivisor(), preset.froxelRange(),
                            preset.fieldRadius(), preset.structureRange(), preset.structureErosion(),
                            preset.lampDivisor(), preset.lampStepCells()) == preset,
                    "Preset " + preset.key() + " should round-trip through matchingPreset");
            helper.assertTrue(preset.key().equals(FogQuality.describePreset(preset.froxelDivisor(),
                            preset.froxelRange() + 1.0e-5, preset.fieldRadius() - 1.0e-5,
                            preset.structureRange(), preset.structureErosion() + 1.0e-5,
                            preset.lampDivisor(), preset.lampStepCells())),
                    "Preset " + preset.key() + " should tolerate tiny float drift");
            if (index > 0) {
                FogQuality.Preset lower = ordered[index - 1];
                helper.assertTrue(preset.froxelDivisor() <= lower.froxelDivisor(),
                        "froxelDivisor should not increase from " + lower.key() + " to " + preset.key());
                helper.assertTrue(preset.froxelRange() >= lower.froxelRange(),
                        "froxelRange should not decrease from " + lower.key() + " to " + preset.key());
                helper.assertTrue(preset.fieldRadius() >= lower.fieldRadius(),
                        "fieldRadius should not decrease from " + lower.key() + " to " + preset.key());
                helper.assertTrue(preset.structureRange() >= lower.structureRange(),
                        "structureRange should not decrease from " + lower.key() + " to " + preset.key());
                helper.assertTrue(preset.structureErosion() >= lower.structureErosion(),
                        "structureErosion should not decrease from " + lower.key() + " to " + preset.key());
                helper.assertTrue(preset.lampDivisor() <= lower.lampDivisor(),
                        "lampDivisor should not increase from " + lower.key() + " to " + preset.key());
                helper.assertTrue(preset.lampStepCells() <= lower.lampStepCells(),
                        "lampStepCells should not increase from " + lower.key() + " to " + preset.key());
            }
        }

        helper.assertTrue("custom".equals(FogQuality.describePreset(10, 160.0, 28.0, 80.0, 0.5, 4, 2)),
                "HIGH with lampStepCells 2 should describe as custom");
        helper.assertTrue(FogQuality.matchingPreset(10, 160.0, 28.0, 80.0, 0.5, 5, 2) == null,
                "Custom lamp divisor should match no preset");

        helper.assertTrue(FogQuality.clampLampStepCells(Double.NaN) == FogQuality.DEFAULT_LAMP_STEP_CELLS,
                "NaN lampStepCells should fall back to default");
        helper.assertTrue(FogQuality.clampLampStepCells(Double.POSITIVE_INFINITY) == FogQuality.DEFAULT_LAMP_STEP_CELLS,
                "Infinite lampStepCells should fall back to default");
        helper.assertTrue(FogQuality.clampLampStepCells(-2.0) == 1, "-2 should snap to 1");
        helper.assertTrue(FogQuality.clampLampStepCells(1.0) == 1, "1.0 should snap to 1");
        helper.assertTrue(FogQuality.clampLampStepCells(1.4) == 1, "1.4 should snap to 1");
        helper.assertTrue(FogQuality.clampLampStepCells(1.6) == 2, "1.6 should snap to 2");
        helper.assertTrue(FogQuality.clampLampStepCells(2.0) == 2, "2.0 should snap to 2");
        helper.assertTrue(FogQuality.clampLampStepCells(2.9) == 2, "2.9 should snap to 2");
        helper.assertTrue(FogQuality.clampLampStepCells(3.1) == 4, "3.1 should snap to 4");
        helper.assertTrue(FogQuality.clampLampStepCells(4.0) == 4, "4.0 should snap to 4");
        helper.assertTrue(FogQuality.clampLampStepCells(16.0) == 4, "16.0 should snap to 4");

        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 600)
    public static void lampFogMarchParityMonotonicityAndZeroAllocAcrossStepCells(GameTestHelper helper) {
        float[] lifts = testLifts();
        float[] light = new float[3];
        float[] slices = new float[3 * FROXEL_SLICES];
        float[] passSlices = new float[3 * FROXEL_SLICES];

        LampLightField even = evenField();
        LampFogMarch evenMarch = new LampFogMarch();
        helper.assertTrue(evenMarch.prepare(even, BASE_X + 0.3, GROUND_Y + 8.4, BASE_Z - 0.2),
                "even field should hold light");
        for (int stepSize : FogQuality.SUPPORTED_LAMP_STEP_CELLS) {
            evenMarch.setStepCells(stepSize);
            helper.assertTrue(evenMarch.stepCells() == stepSize, "stepCells should report " + stepSize);
            for (int ray = 0; ray < 8; ray++) {
                double angle = ray * 2.0 * Math.PI / 8.0 + 0.17;
                double dirY = (ray % 3 - 1) * 0.01;
                double horiz = Math.sqrt(1.0 - dirY * dirY);
                double dirX = horiz * Math.cos(angle);
                double dirZ = horiz * Math.sin(angle);
                double endDistance = 30.0 + ray * 18.0;
                evenMarch.march(dirX, dirY, dirZ, endDistance, 1.0F, lifts, distance -> 0.01 * distance, light);
                double opacity = 1.0 - Math.exp(-0.01 * endDistance);
                for (int channel = 0; channel < 3; channel++) {
                    double expected = EVEN_LIFT[channel] * opacity;
                    helper.assertTrue(Math.abs(light[channel] - expected) <= 1.0e-4 * expected + 1.0e-6,
                            "step " + stepSize + " even ray " + ray + " channel " + channel + " gave "
                                    + light[channel] + " instead of " + expected);
                }
                evenMarch.marchFroxels(dirX, dirY, dirZ, FROXEL_RANGE, FROXEL_SLICES, FROXEL_RANGE, 1.0F, lifts,
                        distance -> 0.01 * distance, slices);
                evenMarch.marchFroxelPasses(dirX, dirY, dirZ, FROXEL_RANGE, FROXEL_SLICES, FROXEL_RANGE,
                        LampFogMarch.FROXEL_FALLBACK_SLICES_PER_PASS, 1.0F, lifts, distance -> 0.01 * distance,
                        passSlices);
                for (int slice = 1; slice <= FROXEL_SLICES; slice++) {
                    double boundary = FogFroxelGrid.boundaryDistance(slice, FROXEL_SLICES, FROXEL_RANGE);
                    double boundaryOpacity = 1.0 - Math.exp(-0.01 * boundary);
                    for (int channel = 0; channel < 3; channel++) {
                        double expected = EVEN_LIFT[channel] * boundaryOpacity;
                        float single = slices[3 * (slice - 1) + channel];
                        float passes = passSlices[3 * (slice - 1) + channel];
                        helper.assertTrue(Math.abs(single - expected) <= 1.0e-4 * expected + 1.0e-6,
                                "step " + stepSize + " froxel boundary " + slice + " gave " + single
                                        + " instead of " + expected);
                        helper.assertTrue(Math.abs(passes - single) <= 1.0e-4 * expected + 1.0e-6,
                                "step " + stepSize + " fallback passes diverged at boundary " + slice);
                    }
                }
            }
        }

        FakeSource streetSource = new FakeSource();
        for (int offsetZ = -20; offsetZ <= 140; offsetZ += 16) {
            placeTorch(streetSource, BASE_X - 5, GROUND_Y + 3, BASE_Z + offsetZ, 14);
            placeTorch(streetSource, BASE_X + 5, GROUND_Y + 3, BASE_Z + offsetZ, 14);
        }
        LampLightField street = filledField(streetSource, EYE_X, EYE_Y, EYE_Z);
        LampFogMarch clipped = new LampFogMarch();
        LampFogMarch unclipped = new LampFogMarch();
        helper.assertTrue(clipped.prepare(street, EYE_X, EYE_Y, EYE_Z), "street scene should hold light");
        unclipped.prepare(street, EYE_X, EYE_Y, EYE_Z);
        unclipped.setClipped(false);

        int[] totalSteps = new int[FogQuality.SUPPORTED_LAMP_STEP_CELLS.length];
        float[] clippedLight = new float[3];
        float[] unclippedLight = new float[3];
        float[] splitOpaque = new float[3];
        float[] splitTranslucent = new float[3];
        float[] singleTranslucent = new float[3];
        LampFogMarch.OpticalDepth depth = distance -> 0.006 * distance;

        for (int stepIndex = 0; stepIndex < FogQuality.SUPPORTED_LAMP_STEP_CELLS.length; stepIndex++) {
            int stepSize = FogQuality.SUPPORTED_LAMP_STEP_CELLS[stepIndex];
            clipped.setStepCells(stepSize);
            unclipped.setStepCells(stepSize);
            Random random = new Random(137L);
            int litRays = 0;
            for (int ray = 0; ray < 80; ray++) {
                double dirX = -0.4 + 0.8 * random.nextDouble();
                double dirY = -0.1 + 0.4 * random.nextDouble();
                double dirZ = 0.55 + 0.45 * random.nextDouble();
                double length = Math.sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ);
                double ux = dirX / length;
                double uy = dirY / length;
                double uz = dirZ / length;
                double endDistance = 30.0 + 180.0 * random.nextDouble();
                double splitDistance = endDistance * 0.4;

                clipped.march(ux, uy, uz, endDistance, 1.0F, lifts, depth, clippedLight);
                unclipped.march(ux, uy, uz, endDistance, 1.0F, lifts, depth, unclippedLight);
                totalSteps[stepIndex] += clipped.lastSteps();
                float brightest = Math.max(unclippedLight[0], Math.max(unclippedLight[1], unclippedLight[2]));
                if (brightest > 1.0e-3F) {
                    litRays++;
                }
                for (int channel = 0; channel < 3; channel++) {
                    helper.assertTrue(
                            Math.abs(clippedLight[channel] - unclippedLight[channel]) <= 1.0e-4 * brightest + 1.0e-6,
                            "step " + stepSize + " clipped diverged from unclipped on ray " + ray);
                }

                clipped.marchSplit(ux, uy, uz, endDistance, splitDistance, 1.0F, lifts, depth, splitOpaque,
                        splitTranslucent);
                clipped.march(ux, uy, uz, splitDistance, 1.0F, lifts, depth, singleTranslucent);
                float translucentBrightest = Math.max(singleTranslucent[0],
                        Math.max(singleTranslucent[1], singleTranslucent[2]));
                for (int channel = 0; channel < 3; channel++) {
                    helper.assertTrue(
                            Math.abs(splitTranslucent[channel] - singleTranslucent[channel])
                                    <= 1.0e-4 * translucentBrightest + 1.0e-6,
                            "step " + stepSize + " split translucent diverged on ray " + ray);
                }

                clipped.marchFroxels(ux, uy, uz, endDistance, FROXEL_SLICES, FROXEL_RANGE, 1.0F, lifts, depth, slices);
                clipped.marchFroxelPasses(ux, uy, uz, endDistance, FROXEL_SLICES, FROXEL_RANGE,
                        LampFogMarch.FROXEL_FALLBACK_SLICES_PER_PASS, 1.0F, lifts, depth, passSlices);
                for (int slice = 0; slice < FROXEL_SLICES; slice++) {
                    int base = 3 * slice;
                    float sliceBrightest = Math.max(slices[base], Math.max(slices[base + 1], slices[base + 2]));
                    for (int channel = 0; channel < 3; channel++) {
                        helper.assertTrue(
                                Math.abs(passSlices[base + channel] - slices[base + channel])
                                        <= 1.0e-4 * sliceBrightest + 1.0e-6,
                                "step " + stepSize + " froxel fallback diverged on ray " + ray + " slice "
                                        + (slice + 1));
                    }
                }
            }
            helper.assertTrue(litRays > 20, "step " + stepSize + " had too few lit rays: " + litRays);
        }

        helper.assertTrue(totalSteps[2] < totalSteps[1] && totalSteps[1] < totalSteps[0],
                "Larger step sizes should strictly reduce total DDA steps (step 1=" + totalSteps[0]
                        + ", step 2=" + totalSteps[1] + ", step 4=" + totalSteps[2] + ")");

        com.sun.management.ThreadMXBean threads = ManagementFactory.getThreadMXBean()
                instanceof com.sun.management.ThreadMXBean counter && counter.isThreadAllocatedMemorySupported()
                && counter.isThreadAllocatedMemoryEnabled() ? counter : null;
        if (threads != null) {
            for (int stepSize : FogQuality.SUPPORTED_LAMP_STEP_CELLS) {
                clipped.setStepCells(stepSize);
                clipped.march(0.0, 0.0, 1.0, 120.0, 1.0F, lifts, depth, clippedLight);
                clipped.marchSplit(0.0, 0.0, 1.0, 120.0, 45.0, 1.0F, lifts, depth, splitOpaque, splitTranslucent);
                clipped.marchFroxels(0.0, 0.0, 1.0, FROXEL_RANGE, FROXEL_SLICES, FROXEL_RANGE, 1.0F, lifts, depth,
                        slices);
            }
            long before = threads.getCurrentThreadAllocatedBytes();
            for (int iteration = 0; iteration < 12; iteration++) {
                int stepSize = FogQuality.SUPPORTED_LAMP_STEP_CELLS[
                        iteration % FogQuality.SUPPORTED_LAMP_STEP_CELLS.length];
                clipped.setStepCells(stepSize);
                clipped.march(0.0, 0.0, 1.0, 120.0, 1.0F, lifts, depth, clippedLight);
                clipped.marchSplit(0.0, 0.0, 1.0, 120.0, 45.0, 1.0F, lifts, depth, splitOpaque, splitTranslucent);
                clipped.marchFroxels(0.0, 0.0, 1.0, FROXEL_RANGE, FROXEL_SLICES, FROXEL_RANGE, 1.0F, lifts, depth,
                        slices);
            }
            long allocated = threads.getCurrentThreadAllocatedBytes() - before;
            helper.assertTrue(allocated == 0L, "warm variable-step LampFogMarch allocated " + allocated + " bytes");
        }

        helper.succeed();
    }

    private static LampLightField filledField(FakeSource source, double eyeX, double eyeY, double eyeZ) {
        LampLightField field = new LampLightField();
        field.reset(MIN_SECTION, SECTION_COUNT);
        field.follow(eyeX, eyeY, eyeZ);
        while (!field.isDrained()) {
            field.process(source, Integer.MAX_VALUE, Long.MAX_VALUE);
        }
        return field;
    }

    private static LampLightField evenField() {
        FakeSource source = new FakeSource();
        int sectionY = Math.floorDiv(GROUND_Y, 16);
        for (int sectionX = Math.floorDiv(BASE_X - EVEN_REACH, 16); sectionX <= Math.floorDiv(BASE_X + EVEN_REACH, 16);
                sectionX++) {
            for (int sectionZ = Math.floorDiv(BASE_Z - EVEN_REACH, 16);
                    sectionZ <= Math.floorDiv(BASE_Z + EVEN_REACH, 16); sectionZ++) {
                source.fillBlockLight(SectionPos.asLong(sectionX, sectionY, sectionZ), LampLightField.BRIGHTEST_LEVEL);
            }
        }
        return filledField(source, BASE_X + 0.3, GROUND_Y + 8.4, BASE_Z - 0.2);
    }

    private static void placeTorch(FakeSource source, int x, int y, int z, int level) {
        for (int dy = -level; dy <= level; dy++) {
            for (int dz = -level; dz <= level; dz++) {
                for (int dx = -level; dx <= level; dx++) {
                    int distance = Math.abs(dx) + Math.abs(dy) + Math.abs(dz);
                    int light = level - distance;
                    if (light > 0 && y + dy >= GROUND_Y) {
                        int existing = source.blockLightAt(x + dx, y + dy, z + dz);
                        if (light > existing) {
                            source.setBlockLight(x + dx, y + dy, z + dz, light);
                        }
                    }
                }
            }
        }
    }

    private static float[] testLifts() {
        float[] lifts = new float[3 * LampFogMarch.LIFT_LEVELS];
        for (int level = 0; level < LampFogMarch.LIFT_LEVELS; level++) {
            for (int channel = 0; channel < 3; channel++) {
                lifts[3 * level + channel] = EVEN_LIFT[channel] * level / (LampFogMarch.LIFT_LEVELS - 1.0F);
            }
        }
        return lifts;
    }

    private static final class FakeSource implements LampLightField.LightSource {
        private static final DataLayer DARK_GROUND = new DataLayer(0);
        private final Long2ObjectOpenHashMap<DataLayer> blockLayers = new Long2ObjectOpenHashMap<>();

        private static long key(int x, int y, int z) {
            return SectionPos.asLong(Math.floorDiv(x, 16), Math.floorDiv(y, 16), Math.floorDiv(z, 16));
        }

        private void setBlockLight(int x, int y, int z, int level) {
            blockLayers.computeIfAbsent(key(x, y, z), ignored -> new DataLayer()).set(x & 15, y & 15, z & 15, level);
        }

        private void fillBlockLight(long sectionKey, int level) {
            DataLayer layer = new DataLayer();
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        layer.set(x, y, z, level);
                    }
                }
            }
            blockLayers.put(sectionKey, layer);
        }

        private int blockLightAt(int x, int y, int z) {
            DataLayer layer = blockLayers.get(key(x, y, z));
            return layer != null ? layer.get(x & 15, y & 15, z & 15) : 0;
        }

        @Override
        public boolean hasChunk(int chunkX, int chunkZ) {
            return true;
        }

        @Override
        public boolean hasSkyLight() {
            return true;
        }

        @Nullable
        @Override
        public DataLayer blockLight(long sectionKey) {
            return blockLayers.get(sectionKey);
        }

        @Nullable
        @Override
        public DataLayer skyLight(long sectionKey) {
            return SectionPos.y(sectionKey) < Math.floorDiv(GROUND_Y, 16) ? DARK_GROUND : null;
        }
    }
}
