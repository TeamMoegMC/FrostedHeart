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
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks the LampLightField against sums over a fake world's light: the cells of every cascade, the sky light that
 * sections without data take from above, closed and windowed rooms, unloaded chunks, clearing, moved and budgeted
 * fields against fresh ones, the filter and the blend of the cascades, the lit boxes, the fog march's twin
 * LampFogMarch and its froxel march, the shaders' constants, the reach of the near snow's lamp light, and that a warm
 * field allocates nothing.
 */
@GameTestHolder("frostedheart_weather")
@PrefixGameTestTemplate(false)
public final class LampLightGameTests {
    private static final int MIN_SECTION = -4;
    private static final int SECTION_COUNT = 24;
    private static final int MIN_Y = MIN_SECTION * 16;
    private static final int TOP_Y = (MIN_SECTION + SECTION_COUNT) * 16;
    private static final int GROUND_Y = 64;
    private static final int BASE_X = 1000;
    private static final int BASE_Z = -2000;
    private static final double EYE_X = BASE_X + 0.3;
    private static final double EYE_Y = 70.6;
    private static final double EYE_Z = BASE_Z - 0.2;
    private static final int TORCH_LEVEL = 14;
    private static final int SAMPLED_CELLS = 3000;
    private static final float RELATIVE_TOLERANCE = 1.0e-3F;
    private static final float ABSOLUTE_TOLERANCE = 1.0e-7F;
    private static final float LEVEL_TOLERANCE = 2.0e-3F;
    private static final int SHADER_PATTERN_REACH = 250;
    private static final int SHADER_SAMPLES = 20000;
    /**
     * The half side in blocks of the even field's lit square, its eye, and the lamp color of level 15 in the march's
     * checks.
     */
    private static final int EVEN_REACH = 280;
    private static final double EVEN_EYE_X = BASE_X + 0.3;
    private static final double EVEN_EYE_Y = GROUND_Y + 8.4;
    private static final double EVEN_EYE_Z = BASE_Z - 0.2;
    private static final float[] EVEN_LIFT = {0.6F, 0.45F, 0.3F};
    /**
     * The froxel grid of the froxel march's checks, and the torches of the open air scene, one near the eye and one
     * about 50 blocks from it.
     */
    private static final int FROXEL_SLICES = FogFroxelGrid.DEFAULT_SLICES;
    private static final double FROXEL_RANGE = FogFroxelGrid.DEFAULT_RANGE;
    private static final double[] OPEN_AIR_NEAR_TORCH = {BASE_X + 4, GROUND_Y + 5, BASE_Z + 2};
    private static final double[] OPEN_AIR_FAR_TORCH = {BASE_X + 40, GROUND_Y + 5, BASE_Z + 30};
    private static final Pattern GLSL_CONST_PATTERN = Pattern.compile(
            "^\\s*const\\s+(?:int|uint|float)\\s+([A-Z0-9_]+)\\s*=\\s*([^;]+);");
    private static final Pattern COMPUTE_LAYOUT_PATTERN = Pattern.compile(
            "local_size_x\\s*=\\s*(\\d+)\\s*,\\s*local_size_y\\s*=\\s*(\\d+)");

    @GameTest(template = "phase0a_empty", timeoutTicks = 400)
    public static void lampCellsHoldTheLightOfTheirOutdoorAir(GameTestHelper helper) {
        FakeSource source = scene();
        LampLightField field = filledField(source, EYE_X, EYE_Y, EYE_Z);
        for (int cascade = 0; cascade < LampLightField.CASCADE_COUNT; cascade++) {
            checkBox(helper, field, source, cascade, BASE_X - 16, GROUND_Y - 4, BASE_Z - 16, BASE_X + 20, GROUND_Y + 20,
                    BASE_Z + 20, "around the torch");
            checkBox(helper, field, source, cascade, BASE_X + 12, GROUND_Y - 4, BASE_Z - 14, BASE_X + 34,
                    GROUND_Y + 12, BASE_Z + 8, "around the closed house");
            checkBox(helper, field, source, cascade, BASE_X - 38, GROUND_Y - 4, BASE_Z + 2, BASE_X - 16,
                    GROUND_Y + 12, BASE_Z + 24, "around the windowed room");
            checkBox(helper, field, source, cascade, BASE_X + 184, GROUND_Y - 4, BASE_Z + 134, BASE_X + 216,
                    GROUND_Y + 20, BASE_Z + 166, "around the near village light");
            checkBox(helper, field, source, cascade, BASE_X - 416, GROUND_Y - 4, BASE_Z - 316, BASE_X - 384,
                    GROUND_Y + 20, BASE_Z - 284, "around the far village light");
            checkBox(helper, field, source, cascade, BASE_X + 96, GROUND_Y - 4, BASE_Z + 96, BASE_X + 112,
                    GROUND_Y + 20, BASE_Z + 112, "in the unloaded chunk");
            checkBox(helper, field, source, cascade, BASE_X + 48, GROUND_Y, BASE_Z + 48, BASE_X + 64,
                    GROUND_Y + 40, BASE_Z + 64, "under the section whose sky light the one below takes");
            checkSampledCells(helper, field, source, cascade, new Random(17L + cascade));
            checkSlots(helper, field.cascade(cascade));
        }
        LampLightCascade nearest = field.cascade(0);
        int houseX = BASE_X + 23;
        int houseY = GROUND_Y + 2;
        int houseZ = BASE_Z - 3;
        helper.assertTrue(nearest.airAt(houseX, houseY, houseZ) == 0 && nearest.lightAt(houseX, houseY, houseZ) == 0,
                "the lit closed house holds outdoor air in cascade 0");
        int roomX = BASE_X - 27;
        int roomZ = BASE_Z + 13;
        helper.assertTrue(LampLightField.fromHalf(nearest.airAt(roomX, houseY, roomZ)) == 1.0F
                        && LampLightField.fromHalf(nearest.lightAt(roomX, houseY, roomZ)) > 0.0F,
                "the windowed room does not count as lit outdoor air in cascade 0");
        LampLightCascade middle = field.cascade(LampLightField.FIRST_FAR_CASCADE);
        int roomCellX = Math.floorDiv(roomX, middle.cellWidth());
        int roomCellY = Math.floorDiv(houseY, middle.cellHeight());
        int roomCellZ = Math.floorDiv(roomZ, middle.cellWidth());
        helper.assertTrue(middle.lightAt(roomCellX, roomCellY, roomCellZ) == 0,
                "the windowed room's light counts in a far cascade, where only open sky counts");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 400)
    public static void aBrokenTorchAndAnUnloadedChunkLeaveNoLight(GameTestHelper helper) {
        FakeSource source = new FakeSource();
        LampLightField field = filledField(source, EYE_X, EYE_Y, EYE_Z);
        int torchX = BASE_X + 5;
        int torchZ = BASE_Z + 6;
        placeTorch(source, torchX, GROUND_Y + 1, torchZ, TORCH_LEVEL, false);
        markTorch(field, torchX, GROUND_Y + 1, torchZ, TORCH_LEVEL);
        drain(field, source);
        for (int cascade = 0; cascade < LampLightField.CASCADE_COUNT; cascade++) {
            LampLightCascade cells = field.cascade(cascade);
            helper.assertTrue(cells.lightAt(Math.floorDiv(torchX, cells.cellWidth()),
                    Math.floorDiv(GROUND_Y + 1, cells.cellHeight()), Math.floorDiv(torchZ, cells.cellWidth())) != 0,
                    "cascade " + cascade + " holds no light at the torch");
        }
        source.clearBlockLight();
        markTorch(field, torchX, GROUND_Y + 1, torchZ, TORCH_LEVEL);
        drain(field, source);
        checkNoLight(helper, field, "after the torch was broken");

        int chunkX = Math.floorDiv(BASE_X + 16, 16);
        int chunkZ = Math.floorDiv(BASE_Z - 16, 16);
        placeTorch(source, chunkX * 16 + 8, GROUND_Y + 1, chunkZ * 16 + 8, 7, true);
        field.markColumn(chunkX, chunkZ);
        drain(field, source);
        helper.assertTrue(field.cascade(0).lightAt(chunkX * 16 + 8, GROUND_Y + 1, chunkZ * 16 + 8) != 0,
                "the torch in the chunk that unloads gives no light");
        source.unloaded.add(ChunkPos.asLong(chunkX, chunkZ));
        field.markColumn(chunkX, chunkZ);
        drain(field, source);
        checkNoLight(helper, field, "after the chunk unloaded");
        for (int cascade = 0; cascade < LampLightField.CASCADE_COUNT; cascade++) {
            checkBox(helper, field, source, cascade, chunkX * 16, GROUND_Y - 8, chunkZ * 16, chunkX * 16 + 16,
                    GROUND_Y + 8, chunkZ * 16 + 16, "in the unloaded chunk");
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 400)
    public static void lampFieldFiltersWithoutDarkeningAndBlendsWithoutJumps(GameTestHelper helper) {
        for (int level = 0; level <= LampLightField.BRIGHTEST_LEVEL; level++) {
            float share = level / (float) LampLightField.BRIGHTEST_LEVEL;
            float inverted = LampLightField.levelOfBrightness(LampLightField.brightnessOfLevel(share));
            helper.assertTrue(Math.abs(inverted - share) < 1.0e-6F, "the inverse curve gives " + inverted
                    + " for level " + level);
        }

        int litLevel = 9;
        int edgeX = BASE_X + 8;
        FakeSource source = new FakeSource();
        for (int x = BASE_X - 300; x < edgeX; x++) {
            for (int z = BASE_Z - 300; z < BASE_Z + 300; z++) {
                for (int y = GROUND_Y; y < GROUND_Y + 8; y++) {
                    source.setBlockLight(x, y, z, litLevel);
                }
            }
        }
        double eyeX = BASE_X + 0.5;
        double eyeY = GROUND_Y + 2.5;
        double eyeZ = BASE_Z + 0.5;
        LampLightField field = filledField(source, eyeX, eyeY, eyeZ);
        float litShare = litLevel / (float) LampLightField.BRIGHTEST_LEVEL;
        double[] distances = {3.0, 12.0, 40.0, 57.0, 100.0, 113.0, 200.0, 229.0};
        double[] heights = {GROUND_Y + 0.05, GROUND_Y + 0.5, GROUND_Y + 1.0, GROUND_Y + 2.0};
        for (double distance : distances) {
            for (double height : heights) {
                float level = field.levelAt(eyeX, eyeY, eyeZ, -distance, height - eyeY, distance * 0.3);
                helper.assertTrue(Math.abs(level - litShare) < LEVEL_TOLERANCE, "lit air next to the ground reads "
                        + level + " instead of " + litShare + " at " + distance + " blocks and height " + height);
            }
            float inGround = field.levelAt(eyeX, eyeY, eyeZ, -distance, GROUND_Y - 6.0 - eyeY, distance * 0.3);
            helper.assertTrue(!Float.isNaN(inGround) && inGround == 0.0F, "deep ground reads " + inGround + " at "
                    + distance + " blocks");
        }
        float previous = Float.MAX_VALUE;
        for (double x = edgeX - 4.0; x <= edgeX + 4.0; x += 0.125) {
            float level = field.levelAt(eyeX, eyeY, eyeZ, x - eyeX, 1.5, 0.0);
            helper.assertTrue(level <= previous + 1.0e-6F, "the light rises again to " + level + " at x " + x
                    + " past the edge of the lit air");
            previous = level;
        }
        helper.assertTrue(Math.abs(field.levelAt(eyeX, eyeY, eyeZ, edgeX - 4.0 - eyeX, 1.5, 0.0) - litShare)
                < LEVEL_TOLERANCE && field.levelAt(eyeX, eyeY, eyeZ, edgeX + 1.0 - eyeX, 1.5, 0.0) == 0.0F,
                "the light does not fade from lit air to dark open air within a cell of the edge");

        float[] weights = new float[LampLightField.CASCADE_COUNT + 1];
        for (double offset = 0.0; offset < 600.0; offset += 0.37) {
            checkWeights(helper, field, weights, offset, 0.0, 0.0);
            checkWeights(helper, field, weights, -offset * 0.7, offset * 0.2, offset * 0.7);
            checkWeights(helper, field, weights, offset * 0.1, -offset * 0.3, 0.0);
        }

        FakeSource patterned = new FakeSource();
        for (int x = BASE_X - 80; x < BASE_X + 80; x++) {
            for (int z = BASE_Z - 80; z < BASE_Z + 80; z++) {
                for (int y = GROUND_Y; y < GROUND_Y + 8; y++) {
                    patterned.setBlockLight(x, y, z, 2 + Math.floorMod(3 * x + 5 * z, 13));
                }
            }
        }
        LampLightField moving = filledField(patterned, eyeX, eyeY, eyeZ);
        double snapEyeX = moving.cascade(0).originX() + moving.cascade(0).sizeX() / 2.0
                + LampLightField.RECENTER_DISTANCE;
        moving.follow(snapEyeX - 1.0e-4, eyeY, eyeZ);
        drain(moving, patterned);
        int originBefore = moving.cascade(0).originX();
        float[] before = new float[200];
        int pointIndex = 0;
        for (double offset = -45.0; offset < 45.0 && pointIndex < before.length; offset += 0.5) {
            before[pointIndex++] = moving.levelAt(snapEyeX - 1.0e-4, eyeY, eyeZ, offset + 1.0e-4, 1.25, 4.0);
        }
        moving.follow(snapEyeX + 1.0e-4, eyeY, eyeZ);
        drain(moving, patterned);
        helper.assertTrue(moving.cascade(0).originX() != originBefore, "cascade 0 did not move past its snap");
        pointIndex = 0;
        boolean varies = false;
        for (double offset = -45.0; offset < 45.0 && pointIndex < before.length; offset += 0.5) {
            float after = moving.levelAt(snapEyeX + 1.0e-4, eyeY, eyeZ, offset - 1.0e-4, 1.25, 4.0);
            helper.assertTrue(Math.abs(after - before[pointIndex]) < LEVEL_TOLERANCE, "the light at offset " + offset
                    + " jumps from " + before[pointIndex] + " to " + after + " when cascade 0 moves");
            varies |= pointIndex > 0 && Math.abs(before[pointIndex] - before[0]) > 0.05F;
            pointIndex++;
        }
        helper.assertTrue(varies, "the patterned light reads evenly, so the snap check shows nothing");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 600)
    public static void movedAndBudgetedFieldsEqualAFreshBuild(GameTestHelper helper) {
        FakeSource source = scene();
        LampLightField moved = new LampLightField();
        moved.reset(MIN_SECTION, SECTION_COUNT);
        LampLightField budgeted = new LampLightField();
        budgeted.reset(MIN_SECTION, SECTION_COUNT);
        double eyeX = EYE_X;
        double eyeY = EYE_Y;
        double eyeZ = EYE_Z;
        int lateTorchX = BASE_X - 9;
        int lateTorchZ = BASE_Z - 11;
        int unloadedX = Math.floorDiv(BASE_X - 70, 16);
        int unloadedZ = Math.floorDiv(BASE_Z + 30, 16);
        for (int step = 0; step < 48; step++) {
            if (step == 30) {
                eyeX += 70.0;
            } else {
                eyeX += 0.9;
                eyeY += step < 24 ? 0.35 : -0.5;
                eyeZ -= 0.7;
            }
            if (step == 10) {
                placeTorch(source, lateTorchX, GROUND_Y + 2, lateTorchZ, 12, false);
                markTorch(moved, lateTorchX, GROUND_Y + 2, lateTorchZ, 12);
                markTorch(budgeted, lateTorchX, GROUND_Y + 2, lateTorchZ, 12);
            }
            if (step == 20) {
                source.unloaded.add(ChunkPos.asLong(unloadedX, unloadedZ));
                moved.markColumn(unloadedX, unloadedZ);
                budgeted.markColumn(unloadedX, unloadedZ);
            }
            moved.follow(eyeX, eyeY, eyeZ);
            drain(moved, source);
            budgeted.follow(eyeX, eyeY, eyeZ);
            budgeted.process(source, 13, Long.MAX_VALUE);
        }
        drain(budgeted, source);
        LampLightField fresh = filledField(source, eyeX, eyeY, eyeZ);
        for (int cascade = 0; cascade < LampLightField.CASCADE_COUNT; cascade++) {
            checkSameCells(helper, moved.cascade(cascade), fresh.cascade(cascade), "the moved field");
            checkSameCells(helper, budgeted.cascade(cascade), fresh.cascade(cascade), "the budgeted field");
            checkSampledCells(helper, moved, source, cascade, new Random(31L + cascade));
        }
        for (double offset = -300.0; offset < 300.0; offset += 3.7) {
            float movedLevel = moved.levelAt(eyeX, eyeY, eyeZ, offset, -4.0, offset * 0.4);
            float freshLevel = fresh.levelAt(eyeX, eyeY, eyeZ, offset, -4.0, offset * 0.4);
            helper.assertTrue(Math.abs(movedLevel - freshLevel) < LEVEL_TOLERANCE, "the moved field reads "
                    + movedLevel + " instead of " + freshLevel + " at offset " + offset);
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 600)
    public static void theShadersReadOfTheUniformsMatchesTheField(GameTestHelper helper) {
        float[] sizes = new float[3 * LampLightField.CASCADE_COUNT];
        float[] slotOrigins = new float[3 * LampLightField.CASCADE_COUNT];
        float[] eyes = new float[3 * LampLightField.CASCADE_COUNT];
        float[] cellsPerBlock = new float[3 * LampLightField.CASCADE_COUNT];
        float[] inverseReaches = new float[3 * LampLightField.CASCADE_COUNT];
        LampLightField unplaced = new LampLightField();
        unplaced.reset(MIN_SECTION, SECTION_COUNT);
        int unplacedCount = unplaced.shaderUniforms(EYE_X, EYE_Y, EYE_Z, sizes, slotOrigins, eyes, cellsPerBlock,
                inverseReaches);
        helper.assertTrue(unplacedCount == 0, "a field that never followed gives the shader " + unplacedCount
                + " cascades instead of 0");

        FakeSource patterned = new FakeSource();
        for (int x = BASE_X - SHADER_PATTERN_REACH; x < BASE_X + SHADER_PATTERN_REACH; x++) {
            for (int z = BASE_Z - SHADER_PATTERN_REACH; z < BASE_Z + SHADER_PATTERN_REACH; z++) {
                for (int y = GROUND_Y; y < GROUND_Y + 8; y++) {
                    patterned.setBlockLight(x, y, z, 2 + Math.floorMod(3 * x + 5 * z + y, 13));
                }
            }
        }
        LampLightField field = filledField(patterned, EYE_X, EYE_Y, EYE_Z);
        double eyeX = EYE_X + 37.4;
        double eyeY = EYE_Y + 5.3;
        double eyeZ = EYE_Z - 21.8;
        field.follow(eyeX, eyeY, eyeZ);
        drain(field, patterned);
        int count = field.shaderUniforms(eyeX, eyeY, eyeZ, sizes, slotOrigins, eyes, cellsPerBlock, inverseReaches);
        helper.assertTrue(count == LampLightField.CASCADE_COUNT, "a placed field gives the shader " + count
                + " cascades instead of " + LampLightField.CASCADE_COUNT);
        float[] shares = new float[2];
        Random random = new Random(17L);
        int lit = 0;
        for (int sample = 0; sample < SHADER_SAMPLES; sample++) {
            double reach = Math.pow(random.nextDouble(), 2.0) * 500.0;
            double angle = random.nextDouble() * 2.0 * Math.PI;
            float offsetX = (float) (reach * Math.cos(angle));
            float offsetY = (float) (GROUND_Y - 6.0 + random.nextDouble() * 20.0 - eyeY);
            float offsetZ = (float) (reach * Math.sin(angle));
            float expected = field.levelAt(eyeX, eyeY, eyeZ, offsetX, offsetY, offsetZ);
            float read = shaderLevel(field, count, sizes, slotOrigins, eyes, cellsPerBlock, inverseReaches, offsetX,
                    offsetY, offsetZ, shares);
            if (!(Math.abs(read - expected) < LEVEL_TOLERANCE)) {
                helper.fail("the shader reads " + read + " instead of the field's " + expected + " at offset "
                        + offsetX + " " + offsetY + " " + offsetZ);
            }
            if (expected > 0.05F) {
                lit++;
            }
        }
        helper.assertTrue(lit > SHADER_SAMPLES / 10, "only " + lit + " samples are lit, so the check shows little");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void lampShaderConstantsMatchTheField(GameTestHelper helper) {
        Map<String, Double> constants = parseShaderConstants(helper, "lamp_light.glsl");
        checkConstant(helper, "lamp_light.glsl", constants, "LAMP_CASCADE_COUNT", LampLightField.CASCADE_COUNT);
        checkConstant(helper, "lamp_light.glsl", constants, "LAMP_BRIGHTEST", LampLightField.BRIGHTEST);
        checkConstant(helper, "lamp_light.glsl", constants, "LAMP_NO_AIR", LampLightField.NO_AIR);
        checkConstant(helper, "lamp_light.glsl", constants, "LAMP_BAND_START", LampLightField.BAND_START);
        checkConstant(helper, "lamp_light.glsl", constants, "LAMP_BAND_END", LampLightField.BAND_END);
        Map<String, Double> march = parseShaderConstants(helper, "weather_fog_lamp.fsh");
        checkConstant(helper, "weather_fog_lamp.fsh", march, "LAMP_LEAST_TRANSMITTANCE",
                LampFogMarch.LEAST_TRANSMITTANCE);
        checkConstant(helper, "weather_fog_lamp.fsh", march, "LAMP_MAXIMUM_STEPS", LampFogMarch.MAXIMUM_STEPS);
        checkConstant(helper, "weather_fog_lamp.fsh", march, "LAMP_SKY_DISTANCE", LampFogMarch.SKY_DISTANCE);
        checkConstant(helper, "weather_fog_lamp.fsh", march, "LAMP_NO_CROSSING", LampFogMarch.NO_CROSSING);
        checkConstant(helper, "weather_fog_lamp.fsh", march, "LAMP_LIFT_LEVELS", LampFogMarch.LIFT_LEVELS);
        checkConstant(helper, "weather_fog_lamp.fsh", march, "LAMP_LEAST_SCALED_DEPTH",
                LampFogMarch.LEAST_SCALED_DEPTH);
        checkConstant(helper, "weather_fog_lamp.fsh", march, "LAMP_DEFAULT_STEP_CELLS", LampFogMarch.STEP_CELLS);
        helper.assertTrue(shaderText(helper, "weather_fog_lamp.fsh").contains("uniform float lampStepCells;"),
                "weather_fog_lamp.fsh must declare uniform float lampStepCells");
        checkConstant(helper, "weather_fog_lamp.fsh", march, "LAMP_COARSE_SHIFT", LampLightCascade.COARSE_SHIFT);
        checkConstant(helper, "weather_fog_lamp.fsh", march, "LAMP_COARSE_SIZE", LampLightCascade.COARSE_SIZE);
        checkConstant(helper, "weather_fog_lamp.fsh", march, "LAMP_COARSE_VECS_PER_CASCADE",
                LampLightField.COARSE_VECS_PER_CASCADE);
        Map<String, Double> composite = parseShaderConstants(helper, "weather_fog_composite.fsh");
        checkConstant(helper, "weather_fog_composite.fsh", composite, "LAMP_SKY_DISTANCE",
                LampFogMarch.SKY_DISTANCE);
        Map<String, Double> translucentComposite = parseShaderConstants(helper,
                "weather_fog_translucent_composite.fsh");
        checkConstant(helper, "weather_fog_translucent_composite.fsh", translucentComposite, "LAMP_SKY_DISTANCE",
                LampFogMarch.SKY_DISTANCE);
        checkConstant(helper, "weather_fog_translucent_composite.fsh", translucentComposite, "LEAST_ALPHA",
                TranslucentFogShader.LEAST_ALPHA);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 600)
    public static void litBoxesHoldEveryLitCell(GameTestHelper helper) {
        FakeSource source = scene();
        LampLightField field = filledField(source, EYE_X, EYE_Y, EYE_Z);
        helper.assertTrue(field.cascade(0).litBox(new int[6]), "the scene lights no cell of cascade 0");
        checkLitBoxes(helper, field, "after a fill");
        field.follow(EYE_X + 37.4, EYE_Y + 5.3, EYE_Z - 21.8);
        drain(field, source);
        checkLitBoxes(helper, field, "after a move");
        source.clearBlockLight();
        markTorch(field, BASE_X + 3, GROUND_Y + 1, BASE_Z + 2, TORCH_LEVEL);
        drain(field, source);
        checkLitBoxes(helper, field, "after the near torch was broken");
        LampLightField dark = filledField(new FakeSource(), EYE_X, EYE_Y, EYE_Z);
        float[] lows = new float[3 * LampLightField.CASCADE_COUNT];
        float[] highs = new float[3 * LampLightField.CASCADE_COUNT];
        helper.assertTrue(!dark.shaderLitBoxes(lows, highs), "a field without light gives the shader a lit box");
        helper.assertTrue(lows[0] > highs[0], "a cascade without light gives the shader the box from " + lows[0]
                + " to " + highs[0]);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 600)
    public static void lampMarchOfAnEvenFieldAddsTheLampColorTimesTheFogsOpacity(GameTestHelper helper) {
        LampLightField field = evenField();
        LampFogMarch march = new LampFogMarch();
        helper.assertTrue(march.prepare(field, EVEN_EYE_X, EVEN_EYE_Y, EVEN_EYE_Z), "the even field holds no light");
        float[] lifts = testLifts();
        float[] light = new float[3];
        for (int ray = 0; ray < 16; ray++) {
            double angle = ray * 2.0 * Math.PI / 16.0 + 0.1;
            double directionY = (ray % 3 - 1) * 0.01;
            double horizontal = Math.sqrt(1.0 - directionY * directionY);
            double endDistance = 20.0 + ray * 13.5;
            march.march(horizontal * Math.cos(angle), directionY, horizontal * Math.sin(angle), endDistance, 1.0F,
                    lifts, distance -> 0.01 * distance, light);
            double opacity = 1.0 - Math.exp(-0.01 * endDistance);
            for (int channel = 0; channel < 3; channel++) {
                double expected = EVEN_LIFT[channel] * opacity;
                helper.assertTrue(Math.abs(light[channel] - expected) <= 1.0e-4 * expected + 1.0e-6, "ray " + ray
                        + " to " + endDistance + " blocks adds " + light[channel] + " in channel " + channel
                        + " instead of the lamp color times the fog's opacity, " + expected);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 600)
    public static void lampMarchOfAFallingDepthGivesTheFogsOpacityAtTheRaysEnd(GameTestHelper helper) {
        LampLightField field = evenField();
        LampFogMarch march = new LampFogMarch();
        march.prepare(field, EVEN_EYE_X, EVEN_EYE_Y, EVEN_EYE_Z);
        float[] lifts = testLifts();
        float[] light = new float[3];
        march.march(Math.cos(0.7), 0.0, Math.sin(0.7), 200.0, 1.0F, lifts,
                distance -> distance <= 40.0 ? 0.075 * distance : 1.0, light);
        double endOpacity = EVEN_LIFT[0] * (1.0 - Math.exp(-1.0));
        helper.assertTrue(Math.abs(light[0] - endOpacity) <= 1.0e-4 * endOpacity, "a depth that falls from 3 to 1 at "
                + "40 blocks gives " + light[0] + " instead of the lamp color times the opacity at the ray's end, "
                + endOpacity);
        march.march(Math.cos(0.7), 0.0, Math.sin(0.7), 200.0, 1.0F, lifts,
                distance -> distance <= 40.0 ? 0.05 * distance
                        : distance <= 80.0 ? 1.0 : 1.0 + 0.02 * (distance - 80.0), light);
        double risenOpacity = EVEN_LIFT[0] * (1.0 - Math.exp(-3.4));
        helper.assertTrue(Math.abs(light[0] - risenOpacity) <= 1.0e-4 * risenOpacity, "a depth that falls from 2 to "
                + "1 at 40 blocks and rises to 3.4 gives " + light[0] + " instead of the lamp color times the opacity "
                + "at the ray's end, " + risenOpacity);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 600)
    public static void lampMarchKeepingToTheLitBoxesMatchesTheWholeMarch(GameTestHelper helper) {
        FakeSource source = scene();
        LampLightField field = filledField(source, EYE_X, EYE_Y, EYE_Z);
        LampFogMarch clipped = new LampFogMarch();
        LampFogMarch whole = new LampFogMarch();
        helper.assertTrue(clipped.prepare(field, EYE_X, EYE_Y, EYE_Z), "the scene holds no light");
        whole.prepare(field, EYE_X, EYE_Y, EYE_Z);
        whole.setClipped(false);
        float[] lifts = testLifts();
        float[] clippedLight = new float[3];
        float[] wholeLight = new float[3];
        double[][] targets = {{BASE_X + 3, GROUND_Y + 1, BASE_Z + 2}, {BASE_X - 22, GROUND_Y + 2, BASE_Z + 13},
                {BASE_X + 200, GROUND_Y + 1, BASE_Z + 150}, {BASE_X - 400, GROUND_Y + 2, BASE_Z - 300},
                {BASE_X + 56, GROUND_Y + 4, BASE_Z + 56}};
        Random random = new Random(29L);
        int lit = 0;
        int clippedSteps = 0;
        int wholeSteps = 0;
        int rays = 400;
        for (int ray = 0; ray < rays; ray++) {
            double directionX;
            double directionY;
            double directionZ;
            double endDistance;
            if (ray % 2 == 0) {
                double[] target = targets[(ray / 2) % targets.length];
                directionX = target[0] + random.nextGaussian() * 4.0 - EYE_X;
                directionY = target[1] + random.nextGaussian() * 2.0 - EYE_Y;
                directionZ = target[2] + random.nextGaussian() * 4.0 - EYE_Z;
                double length = Math.sqrt(directionX * directionX + directionY * directionY
                        + directionZ * directionZ);
                endDistance = length * (0.5 + random.nextDouble());
            } else {
                directionX = random.nextGaussian();
                directionY = -0.35 + 0.45 * random.nextDouble();
                directionZ = random.nextGaussian();
                endDistance = 10.0 + 590.0 * random.nextDouble();
            }
            double length = Math.sqrt(directionX * directionX + directionY * directionY + directionZ * directionZ);
            double unitX = directionX / length;
            double unitY = directionY / length;
            double unitZ = directionZ / length;
            clipped.march(unitX, unitY, unitZ, endDistance, 1.0F, lifts, distance -> 0.004 * distance, clippedLight);
            whole.march(unitX, unitY, unitZ, endDistance, 1.0F, lifts, distance -> 0.004 * distance, wholeLight);
            helper.assertTrue(whole.lastSteps() < LampFogMarch.MAXIMUM_STEPS, "ray " + ray + " ran out of steps "
                    + "walking every piece");
            clippedSteps += clipped.lastSteps();
            wholeSteps += whole.lastSteps();
            float brightest = Math.max(wholeLight[0], Math.max(wholeLight[1], wholeLight[2]));
            if (brightest > 1.0e-3F) {
                lit++;
            }
            for (int channel = 0; channel < 3; channel++) {
                helper.assertTrue(Math.abs(clippedLight[channel] - wholeLight[channel]) <= 1.0e-4 * brightest + 1.0e-6,
                        "ray " + ray + " toward " + unitX + " " + unitY + " " + unitZ + " to " + endDistance
                                + " blocks adds " + clippedLight[channel] + " in channel " + channel + " within the "
                                + "lit boxes and " + wholeLight[channel] + " walking every piece");
            }
        }
        helper.assertTrue(lit > rays / 5, "only " + lit + " rays are lit, so the check shows little");
        helper.assertTrue(clippedSteps < wholeSteps, "keeping to the lit boxes took " + clippedSteps + " pieces, not "
                + "fewer than the " + wholeSteps + " of walking every piece");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 600)
    public static void lampSplitMarchMatchesIndependentMarches(GameTestHelper helper) {
        FakeSource source = scene();
        LampLightField field = filledField(source, EYE_X, EYE_Y, EYE_Z);
        LampFogMarch march = new LampFogMarch();
        helper.assertTrue(march.prepare(field, EYE_X, EYE_Y, EYE_Z), "the scene holds no light");
        float[] lifts = testLifts();
        float[] splitOpaque = new float[3];
        float[] splitTranslucent = new float[3];
        float[] singleOpaque = new float[3];
        float[] singleTranslucent = new float[3];
        double[][] targets = {{BASE_X + 3, GROUND_Y + 1, BASE_Z + 2}, {BASE_X - 22, GROUND_Y + 2, BASE_Z + 13},
                {BASE_X + 200, GROUND_Y + 1, BASE_Z + 150}, {BASE_X - 400, GROUND_Y + 2, BASE_Z - 300},
                {BASE_X + 56, GROUND_Y + 4, BASE_Z + 56}};
        double[] splitFractions = {0.0, 0.15, 0.45, 0.75, 1.0};
        Random random = new Random(43L);
        int litTranslucent = 0;
        int litOpaque = 0;
        for (int ray = 0; ray < 200; ray++) {
            double[] target = targets[ray % targets.length];
            double dx = target[0] + random.nextGaussian() * 4.0 - EYE_X;
            double dy = target[1] + random.nextGaussian() * 2.0 - EYE_Y;
            double dz = target[2] + random.nextGaussian() * 4.0 - EYE_Z;
            double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
            double unitX = dx / length;
            double unitY = dy / length;
            double unitZ = dz / length;
            double endDistance = length * (0.6 + random.nextDouble());
            double splitDistance = endDistance * splitFractions[ray % splitFractions.length];
            LampFogMarch.OpticalDepth depth = distance -> 0.004 * distance;
            march.marchSplit(unitX, unitY, unitZ, endDistance, splitDistance, 1.0F, lifts, depth, splitOpaque,
                    splitTranslucent);
            march.march(unitX, unitY, unitZ, endDistance, 1.0F, lifts, depth, singleOpaque);
            march.march(unitX, unitY, unitZ, splitDistance, 1.0F, lifts, depth, singleTranslucent);
            float opaqueBrightest = Math.max(singleOpaque[0], Math.max(singleOpaque[1], singleOpaque[2]));
            float translucentBrightest = Math.max(singleTranslucent[0],
                    Math.max(singleTranslucent[1], singleTranslucent[2]));
            if (opaqueBrightest > 1.0e-3F) {
                litOpaque++;
            }
            if (translucentBrightest > 1.0e-3F) {
                litTranslucent++;
            }
            for (int channel = 0; channel < 3; channel++) {
                helper.assertTrue(
                        Math.abs(splitTranslucent[channel] - singleTranslucent[channel])
                                <= 1.0e-4 * translucentBrightest + 1.0e-6,
                        "ray " + ray + " translucent split at " + splitDistance + " of " + endDistance
                                + " gives " + splitTranslucent[channel] + " instead of "
                                + singleTranslucent[channel]);
                helper.assertTrue(
                        Math.abs(splitOpaque[channel] - singleOpaque[channel])
                                <= 2.0e-2 * opaqueBrightest + 5.0e-4,
                        "ray " + ray + " opaque split at " + splitDistance + " of " + endDistance
                                + " gives " + splitOpaque[channel] + " instead of " + singleOpaque[channel]);
            }
        }
        helper.assertTrue(litOpaque > 40 && litTranslucent > 20, "too few lit split rays (" + litOpaque
                + " opaque, " + litTranslucent + " translucent)");

        // Verify independent end-opacity scaling under falling optical depth (as inside a shelter):
        LampLightField even = evenField();
        march.prepare(even, EVEN_EYE_X, EVEN_EYE_Y, EVEN_EYE_Z);
        LampFogMarch.OpticalDepth fallingDepth = distance -> distance <= 40.0 ? 0.075 * distance : 1.0;
        double dirX = Math.cos(0.7);
        double dirZ = Math.sin(0.7);
        march.marchSplit(dirX, 0.0, dirZ, 200.0, 20.0, 1.0F, lifts, fallingDepth, splitOpaque, splitTranslucent);
        double expectedOpaque = EVEN_LIFT[0] * (1.0 - Math.exp(-1.0));
        double expectedTranslucent = EVEN_LIFT[0] * (1.0 - Math.exp(-1.5));
        helper.assertTrue(Math.abs(splitOpaque[0] - expectedOpaque) <= 1.0e-4 * expectedOpaque,
                "falling depth split opaque gives " + splitOpaque[0] + " instead of " + expectedOpaque);
        helper.assertTrue(Math.abs(splitTranslucent[0] - expectedTranslucent) <= 1.0e-4 * expectedTranslucent,
                "falling depth split translucent gives " + splitTranslucent[0] + " instead of "
                        + expectedTranslucent);

        // Verify warm split march allocates nothing:
        com.sun.management.ThreadMXBean threads = ManagementFactory.getThreadMXBean()
                instanceof com.sun.management.ThreadMXBean counter && counter.isThreadAllocatedMemorySupported()
                && counter.isThreadAllocatedMemoryEnabled() ? counter : null;
        if (threads != null) {
            LampFogMarch.OpticalDepth linear = distance -> 0.005 * distance;
            march.marchSplit(dirX, 0.0, dirZ, 120.0, 35.0, 1.0F, lifts, linear, splitOpaque, splitTranslucent);
            long before = threads.getCurrentThreadAllocatedBytes();
            for (int iteration = 0; iteration < 32; iteration++) {
                march.marchSplit(dirX, 0.0, dirZ, 120.0, 10.0 + iteration * 3.0, 1.0F, lifts, linear, splitOpaque,
                        splitTranslucent);
            }
            long allocated = threads.getCurrentThreadAllocatedBytes() - before;
            helper.assertTrue(allocated == 0L, "warm marchSplit allocated " + allocated + " bytes");
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 600)
    public static void lampFroxelMarchOfAnEvenFieldGivesTheFogsOpacityAtEveryBoundary(GameTestHelper helper) {
        LampLightField field = evenField();
        LampFogMarch march = new LampFogMarch();
        helper.assertTrue(march.prepare(field, EVEN_EYE_X, EVEN_EYE_Y, EVEN_EYE_Z), "the even field holds no light");
        float[] lifts = testLifts();
        float[] slices = new float[3 * FROXEL_SLICES];
        float[] passSlices = new float[3 * FROXEL_SLICES];
        float[] light = new float[3];
        // A rising depth, one that falls as into a shelter, one that falls and rises past where it fell from, and one
        // so thick that the march stops early, which leaves out less than the last share of light it walks on to:
        LampFogMarch.OpticalDepth[] depths = {distance -> 0.01 * distance,
                distance -> distance <= 40.0 ? 0.075 * distance : 1.0,
                distance -> distance <= 40.0 ? 0.05 * distance
                        : distance <= 80.0 ? 1.0 : 1.0 + 0.02 * (distance - 80.0),
                distance -> 0.6 * distance};
        double[] stoppedShares = {0.0, 0.0, 0.0, LampFogMarch.LEAST_TRANSMITTANCE};
        for (int depthIndex = 0; depthIndex < depths.length; depthIndex++) {
            LampFogMarch.OpticalDepth depth = depths[depthIndex];
            for (int ray = 0; ray < 8; ray++) {
                double angle = ray * 2.0 * Math.PI / 8.0 + 0.1;
                double directionY = (ray % 3 - 1) * 0.01;
                double horizontal = Math.sqrt(1.0 - directionY * directionY);
                double directionX = horizontal * Math.cos(angle);
                double directionZ = horizontal * Math.sin(angle);
                march.marchFroxels(directionX, directionY, directionZ, FROXEL_RANGE, FROXEL_SLICES, FROXEL_RANGE,
                        1.0F, lifts, depth, slices);
                march.marchFroxelPasses(directionX, directionY, directionZ, FROXEL_RANGE, FROXEL_SLICES,
                        FROXEL_RANGE, LampFogMarch.FROXEL_FALLBACK_SLICES_PER_PASS, 1.0F, lifts, depth, passSlices);
                for (int slice = 1; slice <= FROXEL_SLICES; slice++) {
                    double boundary = FogFroxelGrid.boundaryDistance(slice, FROXEL_SLICES, FROXEL_RANGE);
                    double opacity = 1.0 - Math.exp(-depth.at(boundary));
                    march.march(directionX, directionY, directionZ, boundary, 1.0F, lifts, depth, light);
                    for (int channel = 0; channel < 3; channel++) {
                        double expected = EVEN_LIFT[channel] * opacity;
                        double allowed = 1.0e-4 * expected + 1.0e-6 + stoppedShares[depthIndex] * EVEN_LIFT[channel];
                        float actual = slices[3 * (slice - 1) + channel];
                        float passed = passSlices[3 * (slice - 1) + channel];
                        helper.assertTrue(Math.abs(actual - expected) <= allowed, "depth " + depthIndex + " ray " + ray
                                + " gives " + actual + " in channel " + channel + " at boundary " + slice + ", "
                                + boundary + " blocks, instead of the lamp color times the fog's opacity, " + expected);
                        helper.assertTrue(Math.abs(passed - expected) <= allowed, "depth " + depthIndex + " ray " + ray
                                + " gives " + passed + " in channel " + channel + " at boundary " + slice
                                + " in passes of " + LampFogMarch.FROXEL_FALLBACK_SLICES_PER_PASS
                                + " boundaries instead of " + expected);
                        helper.assertTrue(Math.abs(actual - light[channel]) <= allowed, "depth " + depthIndex + " ray "
                                + ray + " gives " + actual + " in channel " + channel + " at boundary " + slice
                                + " while the march to it gives " + light[channel]);
                    }
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 600)
    public static void lampFroxelMarchGivesTheMarchToEveryBoundary(GameTestHelper helper) {
        FakeSource source = openAirScene();
        LampLightField field = filledField(source, EYE_X, EYE_Y, EYE_Z);
        LampFogMarch march = new LampFogMarch();
        helper.assertTrue(march.prepare(field, EYE_X, EYE_Y, EYE_Z), "the scene holds no light");
        float[] lifts = testLifts();
        float[] slices = new float[3 * FROXEL_SLICES];
        float[] passSlices = new float[3 * FROXEL_SLICES];
        float[] light = new float[3];
        // The near torch, a point past it whose rays leave its light for the dark, and the far torch across a dark
        // foreground:
        double[][] targets = {OPEN_AIR_NEAR_TORCH, {BASE_X + 12, GROUND_Y + 7, BASE_Z + 5}, OPEN_AIR_FAR_TORCH};
        LampFogMarch.OpticalDepth depth = distance -> 0.02 * distance;
        Random random = new Random(61L);
        int litBoundaries = 0;
        int wallRays = 0;
        for (int ray = 0; ray < 180; ray++) {
            double[] target = targets[ray % targets.length];
            double offsetX = target[0] + random.nextGaussian() * 2.0 - EYE_X;
            double offsetY = target[1] + random.nextGaussian() * 1.0 - EYE_Y;
            double offsetZ = target[2] + random.nextGaussian() * 2.0 - EYE_Z;
            double length = Math.sqrt(offsetX * offsetX + offsetY * offsetY + offsetZ * offsetZ);
            double unitX = offsetX / length;
            double unitY = offsetY / length;
            double unitZ = offsetZ / length;
            // Every other ray ends at a wall short of the range, behind or before the light it aims at, and every ray
            // ends at the ground as a froxel column ends at the terrain:
            boolean walled = (ray / targets.length) % 2 == 1;
            double endDistance = walled ? Math.min(FROXEL_RANGE, length * (0.5 + random.nextDouble()))
                    : FROXEL_RANGE;
            if (unitY < 0.0) {
                endDistance = Math.min(endDistance, (EYE_Y - (GROUND_Y + 0.5)) / -unitY);
            }
            if (walled) {
                wallRays++;
            }
            march.marchFroxels(unitX, unitY, unitZ, endDistance, FROXEL_SLICES, FROXEL_RANGE, 1.0F, lifts, depth,
                    slices);
            helper.assertTrue(march.lastSteps() < LampFogMarch.MAXIMUM_STEPS, "ray " + ray + " ran out of steps");
            march.marchFroxelPasses(unitX, unitY, unitZ, endDistance, FROXEL_SLICES, FROXEL_RANGE,
                    LampFogMarch.FROXEL_FALLBACK_SLICES_PER_PASS, 1.0F, lifts, depth, passSlices);
            for (int slice = 1; slice <= FROXEL_SLICES; slice++) {
                double boundary = FogFroxelGrid.boundaryDistance(slice, FROXEL_SLICES, FROXEL_RANGE);
                march.march(unitX, unitY, unitZ, Math.min(boundary, endDistance), 1.0F, lifts, depth, light);
                float brightest = Math.max(light[0], Math.max(light[1], light[2]));
                if (brightest > 1.0e-3F) {
                    litBoundaries++;
                }
                // The march takes a piece's light at its middle, so cutting the pieces at the boundaries moves it a
                // little where the filter of the cells bends:
                for (int channel = 0; channel < 3; channel++) {
                    float actual = slices[3 * (slice - 1) + channel];
                    helper.assertTrue(Math.abs(actual - light[channel]) <= 5.0e-2 * brightest + 5.0e-4, "ray " + ray
                            + " toward " + unitX + " " + unitY + " " + unitZ + " to " + endDistance + " blocks gives "
                            + actual + " in channel " + channel + " at boundary " + slice + ", " + boundary
                            + " blocks, while the march to it gives " + light[channel]);
                    float passed = passSlices[3 * (slice - 1) + channel];
                    helper.assertTrue(Math.abs(passed - actual) <= 1.0e-4 * brightest + 1.0e-6, "ray " + ray
                            + " gives " + passed + " in channel " + channel + " at boundary " + slice + " in passes of "
                            + LampFogMarch.FROXEL_FALLBACK_SLICES_PER_PASS + " boundaries and " + actual + " in one");
                }
            }
        }
        helper.assertTrue(litBoundaries > 180 * FROXEL_SLICES / 4, "only " + litBoundaries + " boundaries are lit, "
                + "so the check shows little");
        helper.assertTrue(wallRays > 0, "no ray ends at a wall");
        // A ray without a direction stays dark:
        march.marchFroxels(0.0, 0.0, 0.0, FROXEL_RANGE, FROXEL_SLICES, FROXEL_RANGE, 1.0F, lifts, depth, slices);
        for (int entry = 0; entry < slices.length; entry++) {
            helper.assertTrue(slices[entry] == 0.0F, "a ray without a direction gives " + slices[entry] + " at entry "
                    + entry);
        }
        // A warm froxel march allocates nothing:
        com.sun.management.ThreadMXBean threads = ManagementFactory.getThreadMXBean()
                instanceof com.sun.management.ThreadMXBean counter && counter.isThreadAllocatedMemorySupported()
                && counter.isThreadAllocatedMemoryEnabled() ? counter : null;
        if (threads != null) {
            LampFogMarch.OpticalDepth linear = depth;
            double unitX = Math.cos(0.7);
            double unitZ = Math.sin(0.7);
            march.marchFroxels(unitX, 0.0, unitZ, FROXEL_RANGE, FROXEL_SLICES, FROXEL_RANGE, 1.0F, lifts, linear,
                    slices);
            long before = threads.getCurrentThreadAllocatedBytes();
            for (int iteration = 0; iteration < 32; iteration++) {
                march.marchFroxels(unitX, 0.01 * (iteration % 5 - 2), unitZ, 20.0 + 5.0 * iteration, FROXEL_SLICES,
                        FROXEL_RANGE, 1.0F, lifts, linear, slices);
                march.marchFroxelPasses(unitX, 0.0, unitZ, FROXEL_RANGE, FROXEL_SLICES, FROXEL_RANGE,
                        LampFogMarch.FROXEL_FALLBACK_SLICES_PER_PASS, 1.0F, lifts, linear, passSlices);
            }
            long allocated = threads.getCurrentThreadAllocatedBytes() - before;
            helper.assertTrue(allocated == 0L, "warm froxel marches allocated " + allocated + " bytes");
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 600)
    public static void lampFroxelReadGivesTheMarchBetweenBoundaries(GameTestHelper helper) {
        LampLightField field = evenField();
        LampFogMarch march = new LampFogMarch();
        helper.assertTrue(march.prepare(field, EVEN_EYE_X, EVEN_EYE_Y, EVEN_EYE_Z), "the even field holds no light");
        float[] lifts = testLifts();
        float[] slices = new float[3 * FROXEL_SLICES];
        float[] read = new float[3];
        double extinction = 0.01;
        double directionX = Math.cos(0.3);
        double directionZ = Math.sin(0.3);
        march.marchFroxels(directionX, 0.0, directionZ, FROXEL_RANGE, FROXEL_SLICES, FROXEL_RANGE, 1.0F, lifts,
                distance -> extinction * distance, slices);
        LampFogMarch.froxelLampAtDistance(0.0, slices, FROXEL_SLICES, FROXEL_RANGE, read);
        helper.assertTrue(read[0] == 0.0F && read[1] == 0.0F && read[2] == 0.0F, "the eye reads the lamp light "
                + read[0] + " " + read[1] + " " + read[2]);
        for (int slice = 1; slice <= FROXEL_SLICES; slice++) {
            double boundary = FogFroxelGrid.boundaryDistance(slice, FROXEL_SLICES, FROXEL_RANGE);
            LampFogMarch.froxelLampAtDistance(boundary, slices, FROXEL_SLICES, FROXEL_RANGE, read);
            for (int channel = 0; channel < 3; channel++) {
                float stored = slices[3 * (slice - 1) + channel];
                helper.assertTrue(Math.abs(read[channel] - stored) <= 1.0e-5 * stored + 1.0e-7, "boundary " + slice
                        + " reads " + read[channel] + " in channel " + channel + " instead of its own " + stored);
            }
        }
        Random random = new Random(71L);
        for (int sample = 0; sample < 400; sample++) {
            double distance = sample < 40 ? 1.3 * random.nextDouble() : FROXEL_RANGE * 1.1 * random.nextDouble();
            LampFogMarch.froxelLampAtDistance(distance, slices, FROXEL_SLICES, FROXEL_RANGE, read);
            double transmittance = Math.exp(-extinction * Math.min(distance, FROXEL_RANGE));
            for (int channel = 0; channel < 3; channel++) {
                double expected = EVEN_LIFT[channel] * (1.0 - transmittance);
                float shown = LampFogMarch.clampInscatter(read[channel], EVEN_LIFT[channel], transmittance);
                helper.assertTrue(Math.abs(shown - expected) <= 1.0e-2 * expected + 1.0e-6, "a point at "
                        + distance + " blocks reads " + read[channel] + " in channel " + channel + ", held to "
                        + shown + ", while the march to it gives " + expected);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void lampFroxelShaderConstantsMatchTheMarch(GameTestHelper helper) {
        String include = "weather_fog_lamp_froxels.glsl";
        Map<String, Double> march = parseShaderConstants(helper, include);
        checkConstant(helper, include, march, "LAMP_LEAST_TRANSMITTANCE", LampFogMarch.LEAST_TRANSMITTANCE);
        checkConstant(helper, include, march, "LAMP_MAXIMUM_STEPS", LampFogMarch.MAXIMUM_STEPS);
        checkConstant(helper, include, march, "LAMP_NO_CROSSING", LampFogMarch.NO_CROSSING);
        checkConstant(helper, include, march, "LAMP_LIFT_LEVELS", LampFogMarch.LIFT_LEVELS);
        checkConstant(helper, include, march, "LAMP_LEAST_SCALED_DEPTH", LampFogMarch.LEAST_SCALED_DEPTH);
        checkConstant(helper, include, march, "LAMP_DEFAULT_STEP_CELLS", LampFogMarch.STEP_CELLS);
        helper.assertTrue(shaderText(helper, include).contains("uniform float lampStepCells;"),
                include + " must declare uniform float lampStepCells");
        checkConstant(helper, include, march, "LAMP_COARSE_SAFE_MARGIN", LampFogMarch.COARSE_SAFE_MARGIN);
        checkConstant(helper, include, march, "LAMP_COARSE_SHIFT", LampLightCascade.COARSE_SHIFT);
        checkConstant(helper, include, march, "LAMP_COARSE_SIZE", LampLightCascade.COARSE_SIZE);
        checkConstant(helper, include, march, "LAMP_COARSE_VECS_PER_CASCADE",
                LampLightField.COARSE_VECS_PER_CASCADE);
        checkConstant(helper, include, march, "FOG_DEPTH_TILE_SHIFT", SnowFarField.DEPTH_TILE_SHIFT);
        checkConstant(helper, include, march, "LAMP_FROXEL_SNOW_DIRECTION_MARGIN",
                LampFogMarch.FROXEL_SNOW_DIRECTION_MARGIN);
        Double sqrtThree = march.get("LAMP_FROXEL_SQRT_THREE");
        helper.assertTrue(sqrtThree != null && Math.abs(sqrtThree - Math.sqrt(3.0)) < 1.0e-5,
                include + " LAMP_FROXEL_SQRT_THREE does not match sqrt(3)");
        Map<String, Double> lampMarch = parseShaderConstants(helper, "weather_fog_lamp.fsh");
        checkConstant(helper, "weather_fog_lamp.fsh", lampMarch, "LAMP_COARSE_SAFE_MARGIN",
                LampFogMarch.COARSE_SAFE_MARGIN);
        Map<String, Double> excess = parseShaderConstants(helper, "weather_fog_excess.glsl");
        checkConstant(helper, "weather_fog_excess.glsl", excess, "FOG_FROXEL_NEAR", FogFroxelGrid.NEAR);
        String excessText = shaderText(helper, "weather_fog_excess.glsl");
        helper.assertTrue(excessText.contains("uniform ivec4 lampFroxelBounds;"),
                "weather_fog_excess.glsl must declare uniform ivec4 lampFroxelBounds");
        helper.assertTrue(excessText.contains("uniform int lampFroxelActiveSlices;"),
                "weather_fog_excess.glsl must declare uniform int lampFroxelActiveSlices");
        String fallback = "weather_fog_lamp_froxels.fsh";
        Map<String, Double> fallbackConstants = parseShaderConstants(helper, fallback);
        checkConstant(helper, fallback, fallbackConstants, "LAMP_FROXEL_SLICES_PER_PASS",
                LampFogMarch.FROXEL_FALLBACK_SLICES_PER_PASS);
        String fallbackText = shaderText(helper, fallback);
        for (int output = 0; output <= LampFogMarch.FROXEL_FALLBACK_SLICES_PER_PASS; output++) {
            String declaration = output < LampFogMarch.FROXEL_FALLBACK_SLICES_PER_PASS
                    ? "out vec4 froxelLamp" + output + ";" : "out vec4 carryOut;";
            helper.assertTrue(fallbackText.contains(declaration), fallback + " does not declare " + declaration);
        }
        helper.assertTrue(!fallbackText.contains("out vec4 froxelLamp" + LampFogMarch.FROXEL_FALLBACK_SLICES_PER_PASS
                + ";"), fallback + " declares more slice outputs than " + LampFogMarch.FROXEL_FALLBACK_SLICES_PER_PASS);
        String compute = "weather_fog_lamp_froxels.comp";
        String computeText = shaderText(helper, compute);
        helper.assertTrue(computeText.contains("uniform int activeSliceCount;"),
                compute + " must declare uniform int activeSliceCount");
        helper.assertTrue(computeText.contains("uniform ivec2 froxelWriteOrigin;"),
                compute + " must declare uniform ivec2 froxelWriteOrigin");
        helper.assertTrue(computeText.contains("uniform ivec2 froxelWriteLimit;"),
                compute + " must declare uniform ivec2 froxelWriteLimit");
        Matcher layout = COMPUTE_LAYOUT_PATTERN.matcher(computeText);
        helper.assertTrue(layout.find(), compute + " declares no work group size");
        int sizeX = Integer.parseInt(layout.group(1));
        int sizeY = Integer.parseInt(layout.group(2));
        helper.assertTrue(sizeX == LampFogMarch.FROXEL_COMPUTE_GROUP_SIZE
                && sizeY == LampFogMarch.FROXEL_COMPUTE_GROUP_SIZE, compute + " takes work groups of " + sizeX + " by "
                + sizeY + " instead of " + LampFogMarch.FROXEL_COMPUTE_GROUP_SIZE);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 400)
    public static void nearSnowLampLightStaysInsideTheCascadesItReads(GameTestHelper helper) {
        Map<String, Double> lamp = parseShaderConstants(helper, "lamp_light.glsl");
        checkConstant(helper, "lamp_light.glsl", lamp, "LAMP_READ_CASCADES", SnowFlakes.LOOK_LAMP_CASCADES);
        Map<String, Double> flakes = parseShaderConstants(helper, "snow_flakes.glsl");
        checkConstant(helper, "snow_flakes.glsl", flakes, "SNOW_LARGEST_FLUTTER_RADIUS_SHARE",
                SnowFlakes.LARGEST_FLUTTER_RADIUS_SHARE);
        Map<String, Double> look = parseShaderConstants(helper, "snow_flake_look.fsh");
        Double splatReach = look.get("SNOW_SPLAT_SHARE_REACH");
        helper.assertTrue(splatReach != null, "snow_flake_look.fsh is missing const SNOW_SPLAT_SHARE_REACH");
        Map<String, Double> lookComp = parseShaderConstants(helper, "snow_flake_look.comp");
        Double compSplatReach = lookComp.get("SNOW_SPLAT_SHARE_REACH");
        helper.assertTrue(compSplatReach != null && Math.abs(compSplatReach - splatReach) < 1.0e-6,
                "snow_flake_look.comp SNOW_SPLAT_SHARE_REACH must match snow_flake_look.fsh");
        // The farthest a near flake's center or a splat's lamp sample gets from the eye along any axis:
        double reach = SkySetting.SNOW_NEAR_RADIUS.maximum() + (SkySetting.SNOW_FLUTTER.maximum()
                + SkySetting.SNOW_CAVITY_SWIRL.maximum()) * SnowFlakes.LARGEST_FLUTTER_RADIUS_SHARE + splatReach;
        LampLightField field = filledField(new FakeSource(), EYE_X, EYE_Y, EYE_Z);
        int last = SnowFlakes.LOOK_LAMP_CASCADES - 1;
        LampLightCascade cascade = field.cascade(last);
        double acrossBandStart = LampLightField.BAND_START * 0.5 * cascade.sizeX() * LampLightField.cellWidth(last);
        double upBandStart = LampLightField.BAND_START * 0.5 * cascade.sizeY() * LampLightField.cellHeight(last);
        helper.assertTrue(reach < acrossBandStart && reach < upBandStart, "near snow reaches " + reach + " blocks "
                + "from the eye, past where cascade " + last + " starts to blend into the next, " + acrossBandStart
                + " blocks across and " + upBandStart + " up");
        for (String consumer : new String[] {"snow_flake_look.fsh", "snow_flake_look.comp", "snow_far_generate.comp",
                "snow_far_generate.glsl"}) {
            String text = shaderText(helper, consumer);
            helper.assertTrue(text.contains("froxelExcessAndLampAtDistance("), consumer + " does not add the lamp "
                    + "light of the fog in front of the snow");
            helper.assertTrue(!text.contains("froxelExcessAtDistance("), consumer + " still reads the excess without "
                    + "the lamp light");
            helper.assertTrue(text.contains("lampLiftMax"), consumer + " does not hold the lamp light to the fog's "
                    + "opacity");
        }
        String excess = shaderText(helper, "weather_fog_excess.glsl");
        helper.assertTrue(excess.contains("#ifdef LAMP_FROXEL_INSCATTER"), "weather_fog_excess.glsl declares the lamp "
                + "froxels outside LAMP_FROXEL_INSCATTER");
        helper.succeed();
    }

    /**
     * Compares each cascade's lit box with a scan of every cell of its window.
     */
    private static void checkLitBoxes(GameTestHelper helper, LampLightField field, String when) {
        int[] box = new int[6];
        for (int index = 0; index < field.activeCount(); index++) {
            LampLightCascade cascade = field.cascade(index);
            int[] expected = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, -1, -1, -1};
            for (int z = 0; z < cascade.sizeZ(); z++) {
                for (int y = 0; y < cascade.sizeY(); y++) {
                    for (int x = 0; x < cascade.sizeX(); x++) {
                        if (LampLightCascade.isLit(cascade.lightAt(cascade.originX() + x, cascade.originY() + y,
                                cascade.originZ() + z))) {
                            expected[0] = Math.min(expected[0], x);
                            expected[1] = Math.min(expected[1], y);
                            expected[2] = Math.min(expected[2], z);
                            expected[3] = Math.max(expected[3], x + 1);
                            expected[4] = Math.max(expected[4], y + 1);
                            expected[5] = Math.max(expected[5], z + 1);
                        }
                    }
                }
            }
            boolean anyLit = expected[3] > 0;
            boolean reported = cascade.litBox(box);
            helper.assertTrue(reported == anyLit, "cascade " + index + " " + when + " reports a lit box " + reported
                    + " while its cells hold light " + anyLit);
            if (anyLit) {
                for (int entry = 0; entry < 6; entry++) {
                    helper.assertTrue(box[entry] == expected[entry], "cascade " + index + " " + when + " has the lit "
                            + "box entry " + entry + " at " + box[entry] + " instead of " + expected[entry]);
                }
            }
        }
    }

    /**
     * A field whose outdoor air holds light 15 in the section layer from GROUND_Y over a square around the eye, so
     * every cascade reads level 1 at the height of the eye.
     */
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
        return filledField(source, EVEN_EYE_X, EVEN_EYE_Y, EVEN_EYE_Z);
    }

    /**
     * Lamp colors that grow evenly from 0 at level 0 to EVEN_LIFT at level 15.
     */
    private static float[] testLifts() {
        float[] lifts = new float[3 * LampFogMarch.LIFT_LEVELS];
        for (int level = 0; level < LampFogMarch.LIFT_LEVELS; level++) {
            for (int channel = 0; channel < 3; channel++) {
                lifts[3 * level + channel] = EVEN_LIFT[channel] * level / (LampFogMarch.LIFT_LEVELS - 1.0F);
            }
        }
        return lifts;
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 400)
    public static void lampFieldAllocatesNothingOnceWarm(GameTestHelper helper) {
        com.sun.management.ThreadMXBean threads = ManagementFactory.getThreadMXBean()
                instanceof com.sun.management.ThreadMXBean counter && counter.isThreadAllocatedMemorySupported()
                && counter.isThreadAllocatedMemoryEnabled() ? counter : null;
        if (threads == null) {
            helper.succeed();
            return;
        }
        FakeSource source = scene();
        LampLightField field = filledField(source, EYE_X, EYE_Y, EYE_Z);
        float[] shares = new float[2];
        float[] uniforms = new float[3 * LampLightField.CASCADE_COUNT];
        int[] coarseMasks = new int[LampLightField.CASCADE_COUNT * LampLightField.COARSE_WORDS_PER_CASCADE];
        walk(field, source, shares, uniforms, coarseMasks, 0.0);
        long before = threads.getCurrentThreadAllocatedBytes();
        walk(field, source, shares, uniforms, coarseMasks, 0.5);
        long allocated = threads.getCurrentThreadAllocatedBytes() - before;
        helper.assertTrue(allocated == 0L, "a warm field allocated " + allocated + " bytes in following, marking, "
                + "reading, sampling and writing the shader's uniforms, lit boxes and coarse masks");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 600)
    public static void coarseOccupancyMatchesLitCells(GameTestHelper helper) {
        FakeSource source = scene();
        LampLightField field = filledField(source, EYE_X, EYE_Y, EYE_Z);
        checkCoarseOccupancy(helper, field, "after a fill");
        field.follow(EYE_X + 37.4, EYE_Y + 5.3, EYE_Z - 21.8);
        drain(field, source);
        checkCoarseOccupancy(helper, field, "after a move");
        source.clearBlockLight();
        markTorch(field, BASE_X + 3, GROUND_Y + 1, BASE_Z + 2, TORCH_LEVEL);
        drain(field, source);
        checkCoarseOccupancy(helper, field, "after the near torch was broken");
        LampLightField dark = filledField(new FakeSource(), EYE_X, EYE_Y, EYE_Z);
        int[] darkMasks = new int[LampLightField.CASCADE_COUNT * LampLightField.COARSE_WORDS_PER_CASCADE];
        dark.shaderCoarseMasks(darkMasks);
        for (int word = 0; word < darkMasks.length; word++) {
            helper.assertTrue(darkMasks[word] == 0, "a dark field reports non-zero coarse mask word " + word);
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 600)
    public static void litVillageStreetCoarseMarchMatchesUnclipped(GameTestHelper helper) {
        FakeSource source = new FakeSource();
        for (int offsetZ = -20; offsetZ <= 160; offsetZ += 12) {
            placeTorch(source, BASE_X - 5, GROUND_Y + 3, BASE_Z + offsetZ, TORCH_LEVEL, false);
            placeTorch(source, BASE_X + 5, GROUND_Y + 3, BASE_Z + offsetZ, TORCH_LEVEL, false);
        }
        placeTorch(source, BASE_X + 18, GROUND_Y + 20, BASE_Z + 70, TORCH_LEVEL, false);
        double eyeX = BASE_X + 0.4;
        double eyeY = GROUND_Y + 2.2;
        double eyeZ = BASE_Z - 12.6;
        LampLightField field = filledField(source, eyeX, eyeY, eyeZ);
        LampFogMarch clipped = new LampFogMarch();
        LampFogMarch whole = new LampFogMarch();
        helper.assertTrue(clipped.prepare(field, eyeX, eyeY, eyeZ), "the village street holds no light");
        whole.prepare(field, eyeX, eyeY, eyeZ);
        whole.setClipped(false);
        float[] lifts = testLifts();
        float[] clippedLight = new float[3];
        float[] wholeLight = new float[3];
        Random random = new Random(71L);
        int lit = 0;
        int clippedSteps = 0;
        int wholeSteps = 0;
        int rays = 200;
        for (int ray = 0; ray < rays; ray++) {
            double dirX = ray < 100 ? -0.45 + 0.9 * random.nextDouble() : -1.1 + 2.2 * random.nextDouble();
            double dirY = ray < 100 ? -0.15 + 0.55 * random.nextDouble() : -0.15 + 0.9 * random.nextDouble();
            double dirZ = 0.5 + 0.5 * random.nextDouble();
            double length = Math.sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ);
            double unitX = dirX / length;
            double unitY = dirY / length;
            double unitZ = dirZ / length;
            double endDistance = 25.0 + 250.0 * random.nextDouble();
            clipped.march(unitX, unitY, unitZ, endDistance, 1.0F, lifts, distance -> 0.005 * distance, clippedLight);
            whole.march(unitX, unitY, unitZ, endDistance, 1.0F, lifts, distance -> 0.005 * distance, wholeLight);
            helper.assertTrue(whole.lastSteps() < LampFogMarch.MAXIMUM_STEPS, "village ray " + ray
                    + " ran out of steps walking every piece");
            clippedSteps += clipped.lastSteps();
            wholeSteps += whole.lastSteps();
            float brightest = Math.max(wholeLight[0], Math.max(wholeLight[1], wholeLight[2]));
            if (brightest > 1.0e-3F) {
                lit++;
            }
            for (int channel = 0; channel < 3; channel++) {
                helper.assertTrue(Math.abs(clippedLight[channel] - wholeLight[channel]) <= 1.0e-4 * brightest + 1.0e-6,
                        "village ray " + ray + " channel " + channel + " gives " + clippedLight[channel]
                                + " clipped and " + wholeLight[channel] + " unclipped");
            }
        }
        helper.assertTrue(lit > rays / 4, "only " + lit + " village rays are lit");
        helper.assertTrue(clippedSteps * 3 < wholeSteps * 2, "coarse skipping took " + clippedSteps
                + " steps instead of less than two thirds of " + wholeSteps);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 600)
    public static void frustumCullingClipsOnlyOffScreenLitBoxes(GameTestHelper helper) {
        Matrix4f viewProjection = new Matrix4f()
                .perspective((float) Math.toRadians(70.0), 16.0F / 9.0F, 0.05F, 512.0F);
        float[] litLows = new float[3 * LampLightField.CASCADE_COUNT];
        float[] litHighs = new float[3 * LampLightField.CASCADE_COUNT];

        // 1. A torch strictly behind the camera (looking down -Z) is culled across every cascade:
        FakeSource behindSource = new FakeSource();
        placeTorch(behindSource, BASE_X, GROUND_Y + 1, BASE_Z + 35, TORCH_LEVEL, false);
        LampLightField behindField = filledField(behindSource, EYE_X, EYE_Y, EYE_Z);
        helper.assertTrue(behindField.shaderLitBoxes(litLows, litHighs), "behind torch lights no cascade");
        helper.assertTrue(!LampFogMarch.clipLitBoxesToFrustum(viewProjection, behindField, EYE_X, EYE_Y, EYE_Z,
                litLows, litHighs), "a torch behind the camera was not culled");

        // 2. Two torches strictly left and right of the frustum whose combined box crosses the view are still culled:
        FakeSource sideSource = new FakeSource();
        placeTorch(sideSource, BASE_X - 150, GROUND_Y + 1, BASE_Z - 10, TORCH_LEVEL, false);
        placeTorch(sideSource, BASE_X + 150, GROUND_Y + 1, BASE_Z - 10, TORCH_LEVEL, false);
        LampLightField sideField = filledField(sideSource, EYE_X, EYE_Y, EYE_Z);
        helper.assertTrue(sideField.shaderLitBoxes(litLows, litHighs), "side torches light no cascade");
        helper.assertTrue(!LampFogMarch.clipLitBoxesToFrustum(viewProjection, sideField, EYE_X, EYE_Y, EYE_Z,
                litLows, litHighs), "torches strictly outside left and right frustum planes were not culled");

        // 3. With a torch in front and another far behind, frustum culling keeps the front torch and matches whole:
        FakeSource mixedSource = new FakeSource();
        placeTorch(mixedSource, BASE_X + 2, GROUND_Y + 1, BASE_Z - 18, TORCH_LEVEL, false);
        placeTorch(mixedSource, BASE_X - 6, GROUND_Y + 1, BASE_Z - 75, TORCH_LEVEL, false);
        placeTorch(mixedSource, BASE_X + 4, GROUND_Y + 1, BASE_Z + 120, TORCH_LEVEL, false);
        LampLightField mixedField = filledField(mixedSource, EYE_X, EYE_Y, EYE_Z);
        LampFogMarch frustumClipped = new LampFogMarch();
        LampFogMarch whole = new LampFogMarch();
        helper.assertTrue(frustumClipped.prepare(mixedField, EYE_X, EYE_Y, EYE_Z), "mixed scene holds no light");
        helper.assertTrue(frustumClipped.clipToFrustum(viewProjection), "visible front torches were culled");
        whole.prepare(mixedField, EYE_X, EYE_Y, EYE_Z);
        whole.setClipped(false);
        Matrix4f inverseViewProjection = new Matrix4f(viewProjection).invert();
        org.joml.Vector4f corner = new org.joml.Vector4f();
        float[] lifts = testLifts();
        float[] clippedLight = new float[3];
        float[] wholeLight = new float[3];
        Random random = new Random(97L);
        int lit = 0;
        for (int ray = 0; ray < 100; ray++) {
            float ndcX = -1.0F + 2.0F * random.nextFloat();
            float ndcY = -1.0F + 2.0F * random.nextFloat();
            corner.set(ndcX, ndcY, 1.0F, 1.0F).mul(inverseViewProjection);
            double offsetX = corner.x / corner.w;
            double offsetY = corner.y / corner.w;
            double offsetZ = corner.z / corner.w;
            double length = Math.sqrt(offsetX * offsetX + offsetY * offsetY + offsetZ * offsetZ);
            double endDistance = 20.0 + 200.0 * random.nextDouble();
            frustumClipped.march(offsetX / length, offsetY / length, offsetZ / length, endDistance, 1.0F, lifts,
                    distance -> 0.004 * distance, clippedLight);
            whole.march(offsetX / length, offsetY / length, offsetZ / length, endDistance, 1.0F, lifts,
                    distance -> 0.004 * distance, wholeLight);
            float brightest = Math.max(wholeLight[0], Math.max(wholeLight[1], wholeLight[2]));
            if (brightest > 1.0e-3F) {
                lit++;
            }
            for (int channel = 0; channel < 3; channel++) {
                helper.assertTrue(Math.abs(clippedLight[channel] - wholeLight[channel]) <= 1.0e-4 * brightest + 1.0e-6,
                        "frustum ray " + ray + " channel " + channel + " gives " + clippedLight[channel]
                                + " instead of " + wholeLight[channel]);
            }
        }
        helper.assertTrue(lit > 15, "only " + lit + " frustum rays are lit");

        com.sun.management.ThreadMXBean threads = ManagementFactory.getThreadMXBean()
                instanceof com.sun.management.ThreadMXBean counter && counter.isThreadAllocatedMemorySupported()
                && counter.isThreadAllocatedMemoryEnabled() ? counter : null;
        if (threads != null) {
            mixedField.shaderLitBoxes(litLows, litHighs);
            LampFogMarch.clipLitBoxesToFrustum(viewProjection, mixedField, EYE_X, EYE_Y, EYE_Z, litLows, litHighs);
            long before = threads.getCurrentThreadAllocatedBytes();
            for (int iteration = 0; iteration < 32; iteration++) {
                mixedField.shaderLitBoxes(litLows, litHighs);
                LampFogMarch.clipLitBoxesToFrustum(viewProjection, mixedField, EYE_X, EYE_Y, EYE_Z, litLows, litHighs);
            }
            long allocated = threads.getCurrentThreadAllocatedBytes() - before;
            helper.assertTrue(allocated == 0L, "warm clipLitBoxesToFrustum allocated " + allocated + " bytes");
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 600)
    public static void screenBoundsTightlyEncloseDistantLampsAndFallbackNearEye(GameTestHelper helper) {
        Matrix4f viewProjection = new Matrix4f()
                .perspective((float) Math.toRadians(70.0), 16.0F / 9.0F, 0.05F, 512.0F);
        Matrix4f inverseViewProjection = new Matrix4f(viewProjection).invert();
        float[] litLows = new float[3 * LampLightField.CASCADE_COUNT];
        float[] litHighs = new float[3 * LampLightField.CASCADE_COUNT];
        float[] ndcBounds = new float[4];
        int[] texelBounds = new int[4];

        // 1. A distant off-center torch produces tight NDC bounds and zero glow outside litTexelBounds:
        FakeSource distantSource = new FakeSource();
        placeTorch(distantSource, BASE_X + 24, GROUND_Y + 1, BASE_Z - 64, TORCH_LEVEL, false);
        LampLightField distantField = filledField(distantSource, EYE_X, EYE_Y, EYE_Z);
        helper.assertTrue(distantField.shaderLitBoxes(litLows, litHighs), "distant torch lights no cascade");
        helper.assertTrue(LampFogMarch.clipLitBoxesToFrustum(viewProjection, distantField, EYE_X, EYE_Y, EYE_Z,
                litLows, litHighs, ndcBounds), "distant visible torch was culled");
        float ndcArea = (ndcBounds[2] - ndcBounds[0]) * (ndcBounds[3] - ndcBounds[1]);
        helper.assertTrue(ndcBounds[0] > -0.25F && ndcArea < 2.0F,
                "distant torch NDC bounds were not tight: [" + ndcBounds[0] + ", " + ndcBounds[1] + ", "
                        + ndcBounds[2] + ", " + ndcBounds[3] + "]");

        int screenWidth = 1920;
        int screenHeight = 1080;
        int lampDivisor = 4;
        int lampWidth = (screenWidth + lampDivisor - 1) / lampDivisor;
        int lampHeight = (screenHeight + lampDivisor - 1) / lampDivisor;
        LampFogMarch.litTexelBounds(ndcBounds, screenWidth, screenHeight, lampDivisor, texelBounds);
        int scissorMinX = Math.max(0, texelBounds[0] - 1);
        int scissorMinY = Math.max(0, texelBounds[1] - 1);
        int scissorMaxX = Math.min(lampWidth - 1, texelBounds[2] + 1);
        int scissorMaxY = Math.min(lampHeight - 1, texelBounds[3] + 1);

        // Verify every coarse texel strictly outside litTexelBounds marches zero light:
        LampFogMarch whole = new LampFogMarch();
        helper.assertTrue(whole.prepare(distantField, EYE_X, EYE_Y, EYE_Z), "distant march holds no light");
        whole.setClipped(false);
        float[] lifts = testLifts();
        float[] light = new float[3];
        org.joml.Vector4f corner = new org.joml.Vector4f();
        for (int ty = 0; ty < lampHeight; ty += 5) {
            for (int tx = 0; tx < lampWidth; tx += 5) {
                if (tx >= texelBounds[0] && tx <= texelBounds[2] && ty >= texelBounds[1] && ty <= texelBounds[3]) {
                    continue;
                }
                int framePxX = Math.min(tx * lampDivisor + lampDivisor / 2, screenWidth - 1);
                int framePxY = Math.min(ty * lampDivisor + lampDivisor / 2, screenHeight - 1);
                float ndcX = (framePxX + 0.5F) / screenWidth * 2.0F - 1.0F;
                float ndcY = (framePxY + 0.5F) / screenHeight * 2.0F - 1.0F;
                corner.set(ndcX, ndcY, 1.0F, 1.0F).mul(inverseViewProjection);
                double ox = corner.x / corner.w;
                double oy = corner.y / corner.w;
                double oz = corner.z / corner.w;
                double len = Math.sqrt(ox * ox + oy * oy + oz * oz);
                whole.march(ox / len, oy / len, oz / len, 200.0, 1.0F, lifts, distance -> 0.004 * distance, light);
                float brightest = Math.max(light[0], Math.max(light[1], light[2]));
                helper.assertTrue(brightest <= 1.0e-6F,
                        "coarse texel (" + tx + ", " + ty + ") outside litTexelBounds marched light " + brightest);
            }
        }

        // Verify every screen pixel not early-outed by lampFogBounds reads only inside the 1-texel padded scissor:
        for (int py = 0; py < screenHeight; py += 7) {
            for (int px = 0; px < screenWidth; px += 7) {
                double posX = ((px + 0.5) - (lampDivisor / 2 + 0.5)) / lampDivisor;
                double posY = ((py + 0.5) - (lampDivisor / 2 + 0.5)) / lampDivisor;
                int lowX = (int) Math.floor(posX);
                int lowY = (int) Math.floor(posY);
                if (lowX + 1 < texelBounds[0] || lowX > texelBounds[2]
                        || lowY + 1 < texelBounds[1] || lowY > texelBounds[3]) {
                    continue;
                }
                for (int dy = 0; dy <= 1; dy++) {
                    for (int dx = 0; dx <= 1; dx++) {
                        int tapX = Math.max(0, Math.min(lampWidth - 1, lowX + dx));
                        int tapY = Math.max(0, Math.min(lampHeight - 1, lowY + dy));
                        helper.assertTrue(tapX >= scissorMinX && tapX <= scissorMaxX
                                && tapY >= scissorMinY && tapY <= scissorMaxY,
                                "pixel (" + px + ", " + py + ") sampled tap (" + tapX + ", " + tapY
                                        + ") outside scissor [" + scissorMinX + ", " + scissorMinY + ", "
                                        + scissorMaxX + ", " + scissorMaxY + "]");
                    }
                }
            }
        }

        // 2. A torch beside the eye whose coarse box straddles clip.w <= 0 falls back conservatively to full screen:
        FakeSource nearSource = new FakeSource();
        placeTorch(nearSource, BASE_X, GROUND_Y + 1, BASE_Z - 1, TORCH_LEVEL, false);
        LampLightField nearField = filledField(nearSource, EYE_X, EYE_Y, EYE_Z);
        helper.assertTrue(nearField.shaderLitBoxes(litLows, litHighs), "near torch lights no cascade");
        helper.assertTrue(LampFogMarch.clipLitBoxesToFrustum(viewProjection, nearField, EYE_X, EYE_Y, EYE_Z,
                litLows, litHighs, ndcBounds), "near torch was culled");
        helper.assertTrue(ndcBounds[0] == -1.0F && ndcBounds[1] == -1.0F
                && ndcBounds[2] == 1.0F && ndcBounds[3] == 1.0F,
                "near-plane torch did not fall back to full-screen NDC bounds");
        LampFogMarch.litTexelBounds(ndcBounds, 1001, 603, 8, texelBounds);
        helper.assertTrue(texelBounds[0] == 0 && texelBounds[1] == 0 && texelBounds[2] == 125 && texelBounds[3] == 75,
                "full-screen NDC bounds did not map to full odd-sized lamp target");

        // 3. Warm 7-arg clipLitBoxesToFrustum + litTexelBounds allocates zero bytes:
        com.sun.management.ThreadMXBean threads = ManagementFactory.getThreadMXBean()
                instanceof com.sun.management.ThreadMXBean counter && counter.isThreadAllocatedMemorySupported()
                && counter.isThreadAllocatedMemoryEnabled() ? counter : null;
        if (threads != null) {
            distantField.shaderLitBoxes(litLows, litHighs);
            LampFogMarch.clipLitBoxesToFrustum(viewProjection, distantField, EYE_X, EYE_Y, EYE_Z,
                    litLows, litHighs, ndcBounds);
            LampFogMarch.litTexelBounds(ndcBounds, screenWidth, screenHeight, lampDivisor, texelBounds);
            long before = threads.getCurrentThreadAllocatedBytes();
            for (int iteration = 0; iteration < 32; iteration++) {
                distantField.shaderLitBoxes(litLows, litHighs);
                LampFogMarch.clipLitBoxesToFrustum(viewProjection, distantField, EYE_X, EYE_Y, EYE_Z,
                        litLows, litHighs, ndcBounds);
                LampFogMarch.litTexelBounds(ndcBounds, screenWidth, screenHeight, lampDivisor, texelBounds);
            }
            long allocated = threads.getCurrentThreadAllocatedBytes() - before;
            helper.assertTrue(allocated == 0L,
                    "warm 7-arg clipLitBoxesToFrustum + litTexelBounds allocated " + allocated + " bytes");
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 600)
    public static void lampFroxelDarkCoarseSkipAcrossSliceBoundariesReducesStepsAndMatches(GameTestHelper helper) {
        FakeSource source = new FakeSource();
        placeTorch(source, BASE_X - 24, GROUND_Y + 1, BASE_Z - 24, TORCH_LEVEL, false);
        placeTorch(source, BASE_X + 24, GROUND_Y + 1, BASE_Z + 26, TORCH_LEVEL, false);
        LampLightField field = filledField(source, EYE_X, EYE_Y, EYE_Z);
        LampFogMarch clipped = new LampFogMarch();
        LampFogMarch unclipped = new LampFogMarch();
        helper.assertTrue(clipped.prepare(field, EYE_X, EYE_Y, EYE_Z), "scene holds no light");
        helper.assertTrue(unclipped.prepare(field, EYE_X, EYE_Y, EYE_Z), "scene holds no light");
        unclipped.setClipped(false);
        float[] lifts = testLifts();
        float[] clippedSlices = new float[3 * FROXEL_SLICES];
        float[] passSlices = new float[3 * FROXEL_SLICES];
        float[] unclippedSlices = new float[3 * FROXEL_SLICES];
        LampFogMarch.OpticalDepth depth = distance -> 0.015 * distance;
        int reducedRays = 0;
        int litRays = 0;
        for (int index = 0; index < 12; index++) {
            double targetX = BASE_X + 24 + (index - 6) * 0.6;
            double targetY = GROUND_Y + 1.5 + (index % 3) * 0.5;
            double targetZ = BASE_Z + 26 + (index % 4 - 1.5) * 0.6;
            double ox = targetX - EYE_X;
            double oy = targetY - EYE_Y;
            double oz = targetZ - EYE_Z;
            double length = Math.sqrt(ox * ox + oy * oy + oz * oz);
            double ux = ox / length;
            double uy = oy / length;
            double uz = oz / length;
            clipped.marchFroxels(ux, uy, uz, FROXEL_RANGE, FROXEL_SLICES, FROXEL_RANGE, 1.0F, lifts, depth,
                    clippedSlices);
            int clippedSteps = clipped.lastSteps();
            clipped.marchFroxelPasses(ux, uy, uz, FROXEL_RANGE, FROXEL_SLICES, FROXEL_RANGE,
                    LampFogMarch.FROXEL_FALLBACK_SLICES_PER_PASS, 1.0F, lifts, depth, passSlices);
            unclipped.marchFroxels(ux, uy, uz, FROXEL_RANGE, FROXEL_SLICES, FROXEL_RANGE, 1.0F, lifts, depth,
                    unclippedSlices);
            int unclippedSteps = unclipped.lastSteps();
            if (clippedSteps < unclippedSteps) {
                reducedRays++;
            }
            float finalBrightest = Math.max(unclippedSlices[3 * (FROXEL_SLICES - 1)],
                    Math.max(unclippedSlices[3 * (FROXEL_SLICES - 1) + 1],
                            unclippedSlices[3 * (FROXEL_SLICES - 1) + 2]));
            if (finalBrightest > 1.0e-3F) {
                litRays++;
            }
            for (int slice = 0; slice < FROXEL_SLICES; slice++) {
                int base = 3 * slice;
                float brightest = Math.max(unclippedSlices[base],
                        Math.max(unclippedSlices[base + 1], unclippedSlices[base + 2]));
                double allowed = 1.0e-4 * brightest + 1.0e-6;
                for (int channel = 0; channel < 3; channel++) {
                    helper.assertTrue(Math.abs(clippedSlices[base + channel] - unclippedSlices[base + channel])
                            <= allowed, "clipped dark-skip froxel march diverged at ray " + index + " slice "
                            + (slice + 1));
                    helper.assertTrue(Math.abs(passSlices[base + channel] - clippedSlices[base + channel])
                            <= allowed, "7-slice fallback diverged from single-pass at ray " + index + " slice "
                            + (slice + 1));
                }
            }
        }
        helper.assertTrue(litRays > 0, "none of the test rays hit the distant torch");
        helper.assertTrue(reducedRays == 12, "dark coarse skip did not reduce steps on all rays: " + reducedRays);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 600)
    public static void lampFroxelBoundsAndSnowReachCoverAllLitColumnsAndFlakes(GameTestHelper helper) {
        Matrix4f viewProjection = new Matrix4f()
                .perspective((float) Math.toRadians(70.0), 16.0F / 9.0F, 0.05F, 512.0F);
        Matrix4f inverseViewProjection = new Matrix4f(viewProjection).invert();
        float[] litLows = new float[3 * LampLightField.CASCADE_COUNT];
        float[] litHighs = new float[3 * LampLightField.CASCADE_COUNT];
        float[] ndcBounds = new float[4];
        int[] froxelBounds = new int[4];

        FakeSource distantSource = new FakeSource();
        int torchX = BASE_X + 24;
        int torchY = GROUND_Y + 1;
        int torchZ = BASE_Z - 64;
        placeTorch(distantSource, torchX, torchY, torchZ, TORCH_LEVEL, false);
        LampLightField distantField = filledField(distantSource, EYE_X, EYE_Y, EYE_Z);
        helper.assertTrue(distantField.shaderLitBoxes(litLows, litHighs), "distant torch lights no cascade");
        helper.assertTrue(LampFogMarch.clipLitBoxesToFrustum(viewProjection, distantField, EYE_X, EYE_Y, EYE_Z,
                litLows, litHighs, ndcBounds), "distant visible torch was culled");

        int screenWidth = 1920;
        int screenHeight = 1080;
        int froxelDivisor = 8;
        int columnCount = (screenWidth + froxelDivisor - 1) / froxelDivisor;
        int rowCount = (screenHeight + froxelDivisor - 1) / froxelDivisor;
        LampFogMarch.litFroxelBounds(ndcBounds, screenWidth, screenHeight, froxelDivisor, columnCount, rowCount,
                froxelBounds);
        int writeMinX = Math.max(0, froxelBounds[0] - LampFogMarch.FROXEL_WRITE_BORDER_COLUMNS);
        int writeMinY = Math.max(0, froxelBounds[1] - LampFogMarch.FROXEL_WRITE_BORDER_COLUMNS);
        int writeMaxX = Math.min(columnCount - 1, froxelBounds[2] + LampFogMarch.FROXEL_WRITE_BORDER_COLUMNS);
        int writeMaxY = Math.min(rowCount - 1, froxelBounds[3] + LampFogMarch.FROXEL_WRITE_BORDER_COLUMNS);
        helper.assertTrue(froxelBounds[0] > 0 && froxelBounds[2] < columnCount - 1,
                "distant torch froxel bounds were not tight");

        // Every froxel column strictly outside litFroxelBounds marches zero light:
        LampFogMarch whole = new LampFogMarch();
        helper.assertTrue(whole.prepare(distantField, EYE_X, EYE_Y, EYE_Z), "distant march holds no light");
        whole.setClipped(false);
        float[] lifts = testLifts();
        float[] light = new float[3];
        org.joml.Vector4f projected = new org.joml.Vector4f();
        for (int row = 0; row < rowCount; row += 3) {
            for (int col = 0; col < columnCount; col += 3) {
                if (col >= froxelBounds[0] && col <= froxelBounds[2]
                        && row >= froxelBounds[1] && row <= froxelBounds[3]) {
                    continue;
                }
                float ndcX = ((col + 0.5F) * froxelDivisor) / screenWidth * 2.0F - 1.0F;
                float ndcY = ((row + 0.5F) * froxelDivisor) / screenHeight * 2.0F - 1.0F;
                projected.set(ndcX, ndcY, 1.0F, 1.0F).mul(inverseViewProjection);
                double ox = projected.x / projected.w;
                double oy = projected.y / projected.w;
                double oz = projected.z / projected.w;
                double len = Math.sqrt(ox * ox + oy * oy + oz * oz);
                whole.march(ox / len, oy / len, oz / len, 200.0, 1.0F, lifts, distance -> 0.004 * distance, light);
                float brightest = Math.max(light[0], Math.max(light[1], light[2]));
                helper.assertTrue(brightest <= 1.0e-6F,
                        "froxel column (" + col + ", " + row + ") outside litFroxelBounds marched light " + brightest);
            }
        }

        // Random points around the torch project inside litFroxelBounds:
        Random random = new Random(17L);
        for (int sample = 0; sample < 64; sample++) {
            float rx = (float) (torchX + 0.5 - EYE_X + (random.nextDouble() - 0.5) * 4.0);
            float ry = (float) (torchY + 0.5 - EYE_Y + (random.nextDouble() - 0.5) * 4.0);
            float rz = (float) (torchZ + 0.5 - EYE_Z + (random.nextDouble() - 0.5) * 4.0);
            projected.set(rx, ry, rz, 1.0F).mul(viewProjection);
            float px = (projected.x / projected.w * 0.5F + 0.5F) * screenWidth;
            float py = (projected.y / projected.w * 0.5F + 0.5F) * screenHeight;
            int nearestCol = Math.max(0, Math.min(columnCount - 1, (int) Math.floor(px / froxelDivisor)));
            int nearestRow = Math.max(0, Math.min(rowCount - 1, (int) Math.floor(py / froxelDivisor)));
            helper.assertTrue(nearestCol >= froxelBounds[0] && nearestCol <= froxelBounds[2]
                    && nearestRow >= froxelBounds[1] && nearestRow <= froxelBounds[3],
                    "lit sample projected to (" + nearestCol + ", " + nearestRow + ") outside litFroxelBounds");
        }

        // Every pixel passing the consumer lampFroxelBounds gate reads strictly inside writeBounds even with +-1 guard:
        for (int py = 0; py < screenHeight; py += 7) {
            for (int px = 0; px < screenWidth; px += 7) {
                double uvX = (px + 0.5) / (froxelDivisor * (double) columnCount);
                double uvY = (py + 0.5) / (froxelDivisor * (double) rowCount);
                int lowCol = (int) Math.floor(uvX * columnCount - 0.5);
                int lowRow = (int) Math.floor(uvY * rowCount - 0.5);
                if (lowCol + 1 < froxelBounds[0] || lowCol > froxelBounds[2]
                        || lowRow + 1 < froxelBounds[1] || lowRow > froxelBounds[3]) {
                    continue;
                }
                for (int dy = -1; dy <= 2; dy++) {
                    for (int dx = -1; dx <= 2; dx++) {
                        int tapX = Math.max(0, Math.min(columnCount - 1, lowCol + dx));
                        int tapY = Math.max(0, Math.min(rowCount - 1, lowRow + dy));
                        helper.assertTrue(tapX >= writeMinX && tapX <= writeMaxX
                                && tapY >= writeMinY && tapY <= writeMaxY,
                                "pixel (" + px + ", " + py + ") tap (" + tapX + ", " + tapY
                                        + ") escaped writeBounds");
                    }
                }
            }
        }

        // Odd non-divisible screen sizes map full-screen NDC bounds to the full froxel grid:
        float[] fullNdc = {-1.0F, -1.0F, 1.0F, 1.0F};
        LampFogMarch.litFroxelBounds(fullNdc, 1001, 603, 8, 126, 76, froxelBounds);
        helper.assertTrue(froxelBounds[0] == 0 && froxelBounds[1] == 0
                && froxelBounds[2] == 125 && froxelBounds[3] == 75,
                "full-screen NDC bounds did not map to odd-sized froxel grid");

        // activeFroxelSliceCount covers every distance up to R * sqrt(3) including the upper interpolation boundary:
        double[] reaches = {0.5, 5.0, 10.0, 20.0, 50.0, 80.0, 120.0};
        int[] sliceCounts = {32, 64};
        for (int slices : sliceCounts) {
            double stepRatio = LampFogMarch.froxelStepRatio(slices, FROXEL_RANGE);
            for (double reach : reaches) {
                int active = LampFogMarch.activeFroxelSliceCount(reach, slices, FROXEL_RANGE);
                helper.assertTrue(active >= 1 && active <= slices, "active slices out of range: " + active);
                double maxDist = Math.min(FROXEL_RANGE, reach * Math.sqrt(3.0));
                if (maxDist <= FogFroxelGrid.NEAR) {
                    helper.assertTrue(active >= 1, "near-eye reach must keep slice 1 active");
                } else if (maxDist < FROXEL_RANGE) {
                    double position = FogFroxelGrid.slicePosition(maxDist, slices, FROXEL_RANGE);
                    int upperBoundary = Math.min(slices, (int) Math.floor(position) + 1);
                    helper.assertTrue(upperBoundary <= active,
                            "reach " + reach + " needs boundary " + upperBoundary + " > active " + active);
                } else {
                    helper.assertTrue(active == slices, "reach exceeding range must keep all slices active");
                }
                // Per-column cap covers neighboring-direction flake distances up to the next slice boundary:
                for (int sample = 0; sample < 40; sample++) {
                    double fx = (random.nextDouble() * 2.0 - 1.0) * reach;
                    double fy = (random.nextDouble() * 2.0 - 1.0) * reach;
                    double fz = (random.nextDouble() * 2.0 - 1.0) * reach;
                    double dist = Math.sqrt(fx * fx + fy * fy + fz * fz);
                    if (!(dist > 1.0e-3)) {
                        continue;
                    }
                    double ux = fx / dist;
                    double uy = fy / dist;
                    double uz = fz / dist;
                    // Perturb direction by ~2.5 deg (worst-case 1-column neighbor at 720p, 110 deg FOV, divisor 16):
                    double nx = ux + (random.nextDouble() * 2.0 - 1.0) * 0.035;
                    double ny = uy + (random.nextDouble() * 2.0 - 1.0) * 0.035;
                    double nz = uz + (random.nextDouble() * 2.0 - 1.0) * 0.035;
                    double nLen = Math.sqrt(nx * nx + ny * ny + nz * nz);
                    double cap = LampFogMarch.froxelColumnSnowLimit(nx / nLen, ny / nLen, nz / nLen, reach, stepRatio);
                    double neededUpper = Math.min(FROXEL_RANGE, dist * stepRatio);
                    helper.assertTrue(cap + 1.0e-6 >= neededUpper,
                            "per-column cap " + cap + " fell below upper boundary " + neededUpper);
                }
            }
        }

        // Shared SnowFlakes sizing and froxelSnowReach parity across calm, flutter, tier and radius changes:
        SnowFlakes.FrameSizing sizing = new SnowFlakes.FrameSizing();
        SnowFlakes.FrameSizing scratch = new SnowFlakes.FrameSizing();
        double calmReach = SnowFlakes.froxelSnowReach(0, false, true, 40.0, 0.0, 0.5, 0.06, 0.06,
                true, 0.0, 3.0, true, true, FROXEL_RANGE, false, 0.5, 0.25, scratch);
        helper.assertTrue(calmReach == 0.0, "calm fog day should skip lamp froxels, got reach " + calmReach);
        double nearOnlyReach = SnowFlakes.froxelSnowReach(2, false, true, 40.0, 0.05, 0.5, 0.06, 0.06,
                true, 0.12, 3.0, true, false, FROXEL_RANGE, false, 0.6, 0.4, scratch);
        SnowFlakes.computeFrameSizing(2, false, true, true, 40.0, 0.05, 0.5, 0.06, 0.06,
                true, 0.12, 3.0, true, sizing);
        double expectedFlutter = (0.6 + 0.4) * SnowFlakes.LARGEST_FLUTTER_RADIUS_SHARE;
        helper.assertTrue(nearOnlyReach + 1.0e-6 >= 0.5 * sizing.boxSide + expectedFlutter,
                "near-only reach missed flutter margin: " + nearOnlyReach);
        // When runUpdate is false and current tier (1) has a larger box than predicted tier (2), reach uses larger box:
        SnowFlakes.computeFrameSizing(1, false, true, false, 40.0, 0.08, 0.5, 0.06, 0.06,
                true, 0.12, 3.0, true, sizing);
        double heldTierReach = SnowFlakes.froxelSnowReach(1, false, true, 40.0, 0.08, 0.5, 0.06, 0.06,
                true, 0.12, 3.0, true, true, FROXEL_RANGE, false, 0.5, 0.25, scratch);
        double expectedHeldFar = SnowFarField.maxRange(sizing.boxSide, FROXEL_RANGE, 0.08, false);
        helper.assertTrue(heldTierReach + 1.0e-6 >= Math.max(0.5 * sizing.boxSide, expectedHeldFar),
                "reach underestimated held tier box when runUpdate is false");
        // Radius change resets base tier to 0:
        double radiusResetReach = SnowFlakes.froxelSnowReach(2, true, true, 48.0, 0.05, 0.5, 0.06, 0.06,
                true, 0.12, 3.0, true, false, FROXEL_RANGE, false, 0.5, 0.0, scratch);
        helper.assertTrue(radiusResetReach >= 24.0, "radius change did not conservatively cover tier 0 box");

        // Warm calls allocate zero bytes:
        com.sun.management.ThreadMXBean threads = ManagementFactory.getThreadMXBean()
                instanceof com.sun.management.ThreadMXBean counter && counter.isThreadAllocatedMemorySupported()
                && counter.isThreadAllocatedMemoryEnabled() ? counter : null;
        if (threads != null) {
            LampFogMarch.litFroxelBounds(ndcBounds, screenWidth, screenHeight, froxelDivisor, columnCount, rowCount,
                    froxelBounds);
            LampFogMarch.activeFroxelSliceCount(80.0, FROXEL_SLICES, FROXEL_RANGE);
            LampFogMarch.froxelColumnSnowLimit(0.6, 0.0, 0.8, 80.0, 1.18);
            SnowFlakes.computeFrameSizing(2, false, true, true, 40.0, 0.05, 0.5, 0.06, 0.06,
                    true, 0.12, 3.0, true, sizing);
            SnowFlakes.froxelSnowReach(2, false, true, 40.0, 0.05, 0.5, 0.06, 0.06,
                    true, 0.12, 3.0, true, true, FROXEL_RANGE, false, 0.5, 0.25, scratch);
            long before = threads.getCurrentThreadAllocatedBytes();
            for (int iteration = 0; iteration < 32; iteration++) {
                LampFogMarch.litFroxelBounds(ndcBounds, screenWidth, screenHeight, froxelDivisor, columnCount, rowCount,
                        froxelBounds);
                LampFogMarch.activeFroxelSliceCount(80.0, FROXEL_SLICES, FROXEL_RANGE);
                LampFogMarch.froxelColumnSnowLimit(0.6, 0.0, 0.8, 80.0, 1.18);
                SnowFlakes.computeFrameSizing(2, false, true, true, 40.0, 0.05, 0.5, 0.06, 0.06,
                        true, 0.12, 3.0, true, sizing);
                SnowFlakes.froxelSnowReach(2, false, true, 40.0, 0.05, 0.5, 0.06, 0.06,
                        true, 0.12, 3.0, true, true, FROXEL_RANGE, false, 0.5, 0.25, scratch);
            }
            long allocated = threads.getCurrentThreadAllocatedBytes() - before;
            helper.assertTrue(allocated == 0L, "warm Option A helpers allocated " + allocated + " bytes");
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 600)
    public static void lampMarchIsContinuousAcrossMajorAxisSeam(GameTestHelper helper) {
        FakeSource source = openAirScene();
        float[] lifts = testLifts();
        double[] excesses = new double[FROXEL_SLICES];
        for (int slice = 1; slice <= FROXEL_SLICES; slice++) {
            double boundary = FogFroxelGrid.boundaryDistance(slice, FROXEL_SLICES, FROXEL_RANGE);
            excesses[slice - 1] = 1.0 * Math.min(boundary, 3.0);
        }
        LampFogMarch.OpticalDepth puffDepth = distance -> 0.06 * distance
                + FogFroxelGrid.excessAtDistance(distance, excesses, FROXEL_SLICES, FROXEL_RANGE);
        double[][][] seamPairs = {
                {{1.001, -0.3, -0.999}, {0.999, -0.3, -1.001}},
                {{1.001, -0.999, -0.5}, {0.999, -1.001, -0.5}},
                {{0.5, -0.999, -1.001}, {0.5, -1.001, -0.999}}
        };
        LampFogMarch clipped = new LampFogMarch();
        LampFogMarch whole = new LampFogMarch();
        whole.setClipped(false);
        float[] firstLight = new float[3];
        float[] secondLight = new float[3];
        float[] wholeLight = new float[3];
        int litChecks = 0;
        for (int phase = 0; phase < 4; phase++) {
            double eyeX = BASE_X - 2.0 + 0.45 * phase;
            double eyeY = GROUND_Y + 2.62;
            double eyeZ = BASE_Z + 5.0 + 0.35 * phase;
            LampLightField field = filledField(source, eyeX, eyeY, eyeZ);
            helper.assertTrue(clipped.prepare(field, eyeX, eyeY, eyeZ), "seam scene holds no light");
            whole.prepare(field, eyeX, eyeY, eyeZ);
            for (int pair = 0; pair < seamPairs.length; pair++) {
                double[] d0 = seamPairs[pair][0];
                double[] d1 = seamPairs[pair][1];
                double len0 = Math.sqrt(d0[0] * d0[0] + d0[1] * d0[1] + d0[2] * d0[2]);
                double len1 = Math.sqrt(d1[0] * d1[0] + d1[1] * d1[1] + d1[2] * d1[2]);
                clipped.march(d0[0] / len0, d0[1] / len0, d0[2] / len0, 24.0, 1.0F, lifts, puffDepth, firstLight);
                clipped.march(d1[0] / len1, d1[1] / len1, d1[2] / len1, 24.0, 1.0F, lifts, puffDepth, secondLight);
                whole.march(d0[0] / len0, d0[1] / len0, d0[2] / len0, 24.0, 1.0F, lifts, puffDepth, wholeLight);
                float brightest = Math.max(firstLight[0], Math.max(firstLight[1], firstLight[2]));
                if (brightest > 1.0e-2F) {
                    litChecks++;
                }
                for (int channel = 0; channel < 3; channel++) {
                    double seamDiff = Math.abs(firstLight[channel] - secondLight[channel]);
                    helper.assertTrue(seamDiff <= 4.0e-3 * Math.max(brightest, 0.25F) + 1.0e-3,
                            "major-axis seam pair " + pair + " at phase " + phase + " jumped by " + seamDiff
                                    + " in channel " + channel + " (" + firstLight[channel] + " vs "
                                    + secondLight[channel] + ")");
                    double clipDiff = Math.abs(firstLight[channel] - wholeLight[channel]);
                    helper.assertTrue(clipDiff <= 1.0e-4 * brightest + 1.0e-6,
                            "3D DDA clipped march differed from unclipped by " + clipDiff + " in channel " + channel);
                }
            }
        }
        helper.assertTrue(litChecks >= 4, "too few lit major-axis seam checks: " + litChecks);

        String lampShader = shaderText(helper, "weather_fog_lamp.fsh");
        String froxelShader = shaderText(helper, "weather_fog_lamp_froxels.glsl");
        helper.assertTrue(lampShader.contains("ddaStep") && !lampShader.contains("majorSlotEye"),
                "weather_fog_lamp.fsh should use 3D DDA without major-axis switching");
        helper.assertTrue(froxelShader.contains("ddaStep") && !froxelShader.contains("majorSlotEye"),
                "weather_fog_lamp_froxels.glsl should use 3D DDA without major-axis switching");
        helper.succeed();
    }

    private static void checkCoarseOccupancy(GameTestHelper helper, LampLightField field, String when) {
        int[] masks = new int[LampLightField.CASCADE_COUNT * LampLightField.COARSE_WORDS_PER_CASCADE];
        field.shaderCoarseMasks(masks);
        for (int index = 0; index < field.activeCount(); index++) {
            LampLightCascade cascade = field.cascade(index);
            int coarseXCount = cascade.coarseX();
            int coarseYCount = cascade.coarseY();
            int coarseZCount = cascade.coarseZ();
            boolean[] expected = new boolean[coarseXCount * coarseYCount * coarseZCount];
            for (int slotZ = 0; slotZ < cascade.sizeZ(); slotZ++) {
                for (int slotY = 0; slotY < cascade.sizeY(); slotY++) {
                    for (int slotX = 0; slotX < cascade.sizeX(); slotX++) {
                        short light = cascade.values().get(cascade.valueIndex(slotX, slotY, slotZ));
                        if (LampLightCascade.isLit(light)) {
                            int coarseIndex = ((slotZ >> LampLightCascade.COARSE_SHIFT) * coarseYCount
                                    + (slotY >> LampLightCascade.COARSE_SHIFT)) * coarseXCount
                                    + (slotX >> LampLightCascade.COARSE_SHIFT);
                            expected[coarseIndex] = true;
                        }
                    }
                }
            }
            int baseOffset = index * LampLightField.COARSE_WORDS_PER_CASCADE;
            for (int coarseZ = 0; coarseZ < coarseZCount; coarseZ++) {
                for (int coarseY = 0; coarseY < coarseYCount; coarseY++) {
                    for (int coarseX = 0; coarseX < coarseXCount; coarseX++) {
                        boolean expectLit = expected[(coarseZ * coarseYCount + coarseY) * coarseXCount + coarseX];
                        boolean actualLit = cascade.isCoarseSlotLit(coarseX, coarseY, coarseZ);
                        int word = masks[baseOffset + coarseY * 2 + (coarseZ >> 2)];
                        boolean maskLit = (word & (1 << (((coarseZ & 3) << 3) | coarseX))) != 0;
                        helper.assertTrue(actualLit == expectLit && maskLit == expectLit, "cascade " + index + " "
                                + when + " coarse slot (" + coarseX + ", " + coarseY + ", " + coarseZ + ") reports "
                                + actualLit + " / mask " + maskLit + " instead of " + expectLit);
                    }
                }
            }
        }
    }

    /**
     * Moves the eye around and back while marking sections, reading them within a budget, sampling and writing the
     * shader's uniforms.
     */
    private static void walk(LampLightField field, FakeSource source, float[] shares, float[] uniforms,
            int[] coarseMasks, double shift) {
        for (int step = 0; step < 40; step++) {
            double eyeX = EYE_X + shift + (step < 20 ? step : 40 - step) * 1.3;
            double eyeZ = EYE_Z + (step < 20 ? step : 40 - step) * 0.8;
            field.follow(eyeX, EYE_Y, eyeZ);
            field.markSections(Math.floorDiv(BASE_X, 16), Math.floorDiv(BASE_Z, 16), 3, 5);
            field.process(source, 40, Long.MAX_VALUE);
            field.sharesAt(eyeX, EYE_Y, eyeZ, step * 7.0 - 120.0, -3.0, step * 2.0, shares);
            field.shaderUniforms(eyeX, EYE_Y, eyeZ, uniforms, uniforms, uniforms, uniforms, uniforms);
            field.shaderLitBoxes(uniforms, uniforms);
            field.shaderCoarseMasks(coarseMasks);
        }
        drain(field, source);
    }

    /**
     * The level that lampLevelAt in lamp_light.glsl reads from the uniforms, in float as the shader computes it, with
     * each cascade sampled as a linearly filtered texture repeating on every axis.
     */
    private static float shaderLevel(LampLightField field, int count, float[] sizes, float[] slotOrigins,
            float[] eyes, float[] cellsPerBlock, float[] inverseReaches, float offsetX, float offsetY, float offsetZ,
            float[] shares) {
        float bandStart = (float) LampLightField.BAND_START;
        float bandEnd = (float) LampLightField.BAND_END;
        float light = 0.0F;
        float air = 0.0F;
        float remaining = 1.0F;
        for (int cascade = 0; cascade < LampLightField.CASCADE_COUNT; cascade++) {
            if (cascade >= count || remaining <= 0.0F) {
                break;
            }
            int base = 3 * cascade;
            float distance = Math.max(Math.max(Math.abs(offsetX) * inverseReaches[base],
                    Math.abs(offsetY) * inverseReaches[base + 1]), Math.abs(offsetZ) * inverseReaches[base + 2]);
            if (distance >= bandEnd) {
                continue;
            }
            float weight = Math.max(0.0F, Math.min(1.0F, (distance - bandStart) / (bandEnd - bandStart)));
            float inX = Math.max(0.5F, Math.min(sizes[base] - 0.5F, eyes[base] + offsetX * cellsPerBlock[base]));
            float inY = Math.max(0.5F, Math.min(sizes[base + 1] - 0.5F,
                    eyes[base + 1] + offsetY * cellsPerBlock[base + 1]));
            float inZ = Math.max(0.5F, Math.min(sizes[base + 2] - 0.5F,
                    eyes[base + 2] + offsetZ * cellsPerBlock[base + 2]));
            sampleTexture(field.cascade(cascade), (slotOrigins[base] + inX) / sizes[base],
                    (slotOrigins[base + 1] + inY) / sizes[base + 1], (slotOrigins[base + 2] + inZ) / sizes[base + 2],
                    shares);
            light += remaining * (1.0F - weight) * shares[0];
            air += remaining * (1.0F - weight) * shares[1];
            remaining *= weight;
        }
        air += remaining;
        return LampLightField.levelOfBrightness(air > LampLightField.NO_AIR ? light / air : 0.0F);
    }

    /**
     * Samples a cascade's slots at a texture coordinate as GL_LINEAR with GL_REPEAT does.
     */
    private static void sampleTexture(LampLightCascade cascade, float u, float v, float w, float[] shares) {
        float texelX = u * cascade.sizeX() - 0.5F;
        float texelY = v * cascade.sizeY() - 0.5F;
        float texelZ = w * cascade.sizeZ() - 0.5F;
        int lowX = (int) Math.floor(texelX);
        int lowY = (int) Math.floor(texelY);
        int lowZ = (int) Math.floor(texelZ);
        float fractionX = texelX - lowX;
        float fractionY = texelY - lowY;
        float fractionZ = texelZ - lowZ;
        float light = 0.0F;
        float air = 0.0F;
        for (int corner = 0; corner < 8; corner++) {
            int stepX = corner & 1;
            int stepY = corner >> 1 & 1;
            int stepZ = corner >> 2 & 1;
            float weight = (stepX == 1 ? fractionX : 1.0F - fractionX) * (stepY == 1 ? fractionY : 1.0F - fractionY)
                    * (stepZ == 1 ? fractionZ : 1.0F - fractionZ);
            int index = cascade.valueIndex(Math.floorMod(lowX + stepX, cascade.sizeX()),
                    Math.floorMod(lowY + stepY, cascade.sizeY()), Math.floorMod(lowZ + stepZ, cascade.sizeZ()));
            light += weight * LampLightField.fromHalf(cascade.values().get(index));
            air += weight * LampLightField.fromHalf(cascade.values().get(index + 1));
        }
        shares[0] = light;
        shares[1] = air;
    }

    private static LampLightField filledField(FakeSource source, double eyeX, double eyeY, double eyeZ) {
        LampLightField field = new LampLightField();
        field.reset(MIN_SECTION, SECTION_COUNT);
        field.setActiveCount(LampLightField.CASCADE_COUNT);
        field.follow(eyeX, eyeY, eyeZ);
        drain(field, source);
        return field;
    }

    private static void drain(LampLightField field, FakeSource source) {
        field.process(source, Integer.MAX_VALUE, Long.MAX_VALUE);
    }

    /**
     * The fake world: a torch near the eye, a lit closed house, a lit windowed room whose window lights the air
     * outside, two village lights far away, a torch in an unloaded chunk, and a section without sky light data under a
     * section whose lowest layer is half dark.
     */
    private static FakeSource scene() {
        FakeSource source = new FakeSource();
        placeTorch(source, BASE_X + 3, GROUND_Y + 1, BASE_Z + 2, TORCH_LEVEL, false);
        for (int x = BASE_X + 20; x <= BASE_X + 26; x++) {
            for (int y = GROUND_Y; y <= GROUND_Y + 5; y++) {
                for (int z = BASE_Z - 6; z <= BASE_Z; z++) {
                    boolean wall = x == BASE_X + 20 || x == BASE_X + 26 || y == GROUND_Y || y == GROUND_Y + 5
                            || z == BASE_Z - 6 || z == BASE_Z;
                    source.setSkyLight(x, y, z, 0);
                    source.setBlockLight(x, y, z, wall ? 0 : 13);
                }
            }
        }
        for (int x = BASE_X - 30; x <= BASE_X - 24; x++) {
            for (int y = GROUND_Y; y <= GROUND_Y + 5; y++) {
                for (int z = BASE_Z + 10; z <= BASE_Z + 16; z++) {
                    boolean wall = x == BASE_X - 30 || x == BASE_X - 24 || y == GROUND_Y || y == GROUND_Y + 5
                            || z == BASE_Z + 10 || z == BASE_Z + 16;
                    source.setSkyLight(x, y, z, wall ? 0 : 13);
                    source.setBlockLight(x, y, z, wall ? 0 : 12);
                }
            }
        }
        for (int y = GROUND_Y + 1; y <= GROUND_Y + 3; y++) {
            for (int z = BASE_Z + 12; z <= BASE_Z + 14; z++) {
                for (int step = 1; step <= 4; step++) {
                    source.setBlockLight(BASE_X - 24 + step, y, z, 12 - step);
                }
            }
        }
        placeTorch(source, BASE_X + 200, GROUND_Y + 1, BASE_Z + 150, TORCH_LEVEL, false);
        placeTorch(source, BASE_X - 400, GROUND_Y + 2, BASE_Z - 300, TORCH_LEVEL, false);
        int unloadedX = Math.floorDiv(BASE_X + 104, 16);
        int unloadedZ = Math.floorDiv(BASE_Z + 104, 16);
        placeTorch(source, unloadedX * 16 + 8, GROUND_Y + 1, unloadedZ * 16 + 8, 7, true);
        source.unloaded.add(ChunkPos.asLong(unloadedX, unloadedZ));
        int roofX = BASE_X + 48;
        int roofZ = BASE_Z + 48;
        for (int x = roofX; x < roofX + 16; x++) {
            for (int z = roofZ; z < roofZ + 16; z++) {
                source.setSkyLight(x, GROUND_Y + 16, z, x < roofX + 8 ? 0 : 15);
                source.setBlockLight(x, GROUND_Y + 4, z, 10);
            }
        }
        return source;
    }

    /**
     * Two torches in open air over flat ground, so the lamp light along a ray that stays above the ground has no edge.
     */
    private static FakeSource openAirScene() {
        FakeSource source = new FakeSource();
        placeTorch(source, (int) OPEN_AIR_NEAR_TORCH[0], (int) OPEN_AIR_NEAR_TORCH[1], (int) OPEN_AIR_NEAR_TORCH[2],
                TORCH_LEVEL, false);
        placeTorch(source, (int) OPEN_AIR_FAR_TORCH[0], (int) OPEN_AIR_FAR_TORCH[1], (int) OPEN_AIR_FAR_TORCH[2],
                TORCH_LEVEL, false);
        return source;
    }

    /**
     * Gives the air around a point the diamond of block light a torch makes, down to level 1 and not below the ground,
     * staying inside the point's chunk when asked.
     */
    private static void placeTorch(FakeSource source, int torchX, int torchY, int torchZ, int level,
            boolean insideChunk) {
        int chunkX = Math.floorDiv(torchX, 16);
        int chunkZ = Math.floorDiv(torchZ, 16);
        for (int dx = -level; dx <= level; dx++) {
            for (int dy = -level; dy <= level; dy++) {
                for (int dz = -level; dz <= level; dz++) {
                    int light = level - Math.abs(dx) - Math.abs(dy) - Math.abs(dz);
                    int x = torchX + dx;
                    int y = torchY + dy;
                    int z = torchZ + dz;
                    if (light <= 0 || y < GROUND_Y) {
                        continue;
                    }
                    if (insideChunk && (Math.floorDiv(x, 16) != chunkX || Math.floorDiv(z, 16) != chunkZ)) {
                        continue;
                    }
                    source.setBlockLight(x, y, z, Math.max(light, source.blockLightAt(x, y, z)));
                }
            }
        }
    }

    private static void markTorch(LampLightField field, int torchX, int torchY, int torchZ, int level) {
        for (int chunkX = Math.floorDiv(torchX - level, 16); chunkX <= Math.floorDiv(torchX + level, 16); chunkX++) {
            for (int chunkZ = Math.floorDiv(torchZ - level, 16); chunkZ <= Math.floorDiv(torchZ + level, 16);
                    chunkZ++) {
                field.markSections(chunkX, chunkZ, Math.floorDiv(torchY - level, 16),
                        Math.floorDiv(torchY + level, 16));
            }
        }
    }

    /**
     * Checks the cells of a cascade that hold any block of a box, within its window, against sums over their blocks.
     */
    private static void checkBox(GameTestHelper helper, LampLightField field, FakeSource source, int cascade,
            int lowX, int lowY, int lowZ, int highX, int highY, int highZ, String where) {
        LampLightCascade cells = field.cascade(cascade);
        int width = cells.cellWidth();
        int height = cells.cellHeight();
        float[] expected = new float[2];
        for (int cellZ = Math.floorDiv(lowZ, width); cellZ <= Math.floorDiv(highZ - 1, width); cellZ++) {
            for (int cellY = Math.floorDiv(lowY, height); cellY <= Math.floorDiv(highY - 1, height); cellY++) {
                for (int cellX = Math.floorDiv(lowX, width); cellX <= Math.floorDiv(highX - 1, width); cellX++) {
                    if (cells.containsCell(cellX, cellY, cellZ)) {
                        checkCell(helper, cells, source, cellX, cellY, cellZ, expected, where);
                    }
                }
            }
        }
    }

    private static void checkSampledCells(GameTestHelper helper, LampLightField field, FakeSource source,
            int cascade, Random random) {
        LampLightCascade cells = field.cascade(cascade);
        float[] expected = new float[2];
        for (int sample = 0; sample < SAMPLED_CELLS; sample++) {
            int cellX = cells.originX() + random.nextInt(cells.sizeX());
            int cellY = cells.originY() + random.nextInt(cells.sizeY());
            int cellZ = cells.originZ() + random.nextInt(cells.sizeZ());
            checkCell(helper, cells, source, cellX, cellY, cellZ, expected, "at a sampled cell");
        }
    }

    private static void checkCell(GameTestHelper helper, LampLightCascade cells, FakeSource source, int cellX,
            int cellY, int cellZ, float[] expected, String where) {
        expectedShares(source, cells, cellX, cellY, cellZ, expected);
        float light = LampLightField.fromHalf(cells.lightAt(cellX, cellY, cellZ));
        float air = LampLightField.fromHalf(cells.airAt(cellX, cellY, cellZ));
        if (!near(light, expected[0]) || !near(air, expected[1])) {
            helper.fail("cascade " + cells.index() + " holds " + light + " " + air + " instead of " + expected[0] + " "
                    + expected[1] + " at cell " + cellX + " " + cellY + " " + cellZ + " " + where);
        }
    }

    /**
     * The light share and the air share of a cell summed over its blocks, dark open air in unloaded chunks and outside
     * the level.
     */
    private static void expectedShares(FakeSource source, LampLightCascade cells, int cellX, int cellY, int cellZ,
            float[] result) {
        int width = cells.cellWidth();
        int height = cells.cellHeight();
        int lowX = cellX * width;
        int lowY = cellY * height;
        int lowZ = cellZ * width;
        if (lowY < MIN_Y || lowY >= TOP_Y || source.unloaded.contains(ChunkPos.asLong(Math.floorDiv(lowX, 16),
                Math.floorDiv(lowZ, 16)))) {
            result[0] = 0.0F;
            result[1] = 1.0F;
            return;
        }
        double light = 0.0;
        double air = 0.0;
        for (int y = lowY; y < lowY + height; y++) {
            for (int z = lowZ; z < lowZ + width; z++) {
                for (int x = lowX; x < lowX + width; x++) {
                    int sky = source.skyLightAt(x, y, z);
                    boolean outdoor = cells.index() < LampLightField.FIRST_FAR_CASCADE ? sky > 0
                            : sky == LampLightField.OPEN_SKY_LIGHT;
                    if (outdoor) {
                        light += LampLightField.brightnessOfLevel(source.blockLightAt(x, y, z)
                                / (float) LampLightField.BRIGHTEST_LEVEL);
                        air += 1.0;
                    }
                }
            }
        }
        double blocks = width * height * width;
        result[0] = (float) (light / blocks);
        result[1] = (float) (air / blocks);
    }

    private static boolean near(float actual, float expected) {
        return Math.abs(actual - expected) <= Math.abs(expected) * RELATIVE_TOLERANCE + ABSOLUTE_TOLERANCE;
    }

    /**
     * Checks that the window's cells take every slot once and that each section's cells share one brick.
     */
    private static void checkSlots(GameTestHelper helper, LampLightCascade cells) {
        int count = cells.sizeX() * cells.sizeY() * cells.sizeZ();
        boolean[] taken = new boolean[count];
        for (int cellZ = cells.originZ(); cellZ < cells.originZ() + cells.sizeZ(); cellZ++) {
            for (int cellY = cells.originY(); cellY < cells.originY() + cells.sizeY(); cellY++) {
                for (int cellX = cells.originX(); cellX < cells.originX() + cells.sizeX(); cellX++) {
                    int slot = cells.valueIndex(cells.slotX(cellX), cells.slotY(cellY), cells.slotZ(cellZ))
                            / LampLightCascade.CHANNELS;
                    if (taken[slot]) {
                        helper.fail("cascade " + cells.index() + " gives two cells the slot " + slot);
                    }
                    taken[slot] = true;
                    int sectionX = Math.floorDiv(cellX * cells.cellWidth(), 16);
                    int sectionY = Math.floorDiv(cellY * cells.cellHeight(), 16);
                    int sectionZ = Math.floorDiv(cellZ * cells.cellWidth(), 16);
                    int brickX = cells.slotX(sectionX * cells.brickWidth()) / cells.brickWidth();
                    int brickY = cells.slotY(sectionY * cells.brickHeight()) / cells.brickHeight();
                    int brickZ = cells.slotZ(sectionZ * cells.brickWidth()) / cells.brickWidth();
                    if (cells.slotX(cellX) / cells.brickWidth() != brickX
                            || cells.slotY(cellY) / cells.brickHeight() != brickY
                            || cells.slotZ(cellZ) / cells.brickWidth() != brickZ) {
                        helper.fail("cascade " + cells.index() + " puts cell " + cellX + " " + cellY + " " + cellZ
                                + " outside its section's brick");
                    }
                }
            }
        }
    }

    private static void checkNoLight(GameTestHelper helper, LampLightField field, String when) {
        for (int cascade = 0; cascade < LampLightField.CASCADE_COUNT; cascade++) {
            LampLightCascade cells = field.cascade(cascade);
            int count = cells.sizeX() * cells.sizeY() * cells.sizeZ();
            for (int cell = 0; cell < count; cell++) {
                if (cells.values().get(cell * LampLightCascade.CHANNELS) != 0) {
                    helper.fail("cascade " + cascade + " keeps light in slot " + cell + " " + when);
                }
            }
        }
    }

    /**
     * Checks that two cascades hold the same values for every cell in both windows.
     */
    private static void checkSameCells(GameTestHelper helper, LampLightCascade actual, LampLightCascade expected,
            String what) {
        int lowX = Math.max(actual.originX(), expected.originX());
        int lowY = Math.max(actual.originY(), expected.originY());
        int lowZ = Math.max(actual.originZ(), expected.originZ());
        int highX = Math.min(actual.originX() + actual.sizeX(), expected.originX() + expected.sizeX());
        int highY = Math.min(actual.originY() + actual.sizeY(), expected.originY() + expected.sizeY());
        int highZ = Math.min(actual.originZ() + actual.sizeZ(), expected.originZ() + expected.sizeZ());
        helper.assertTrue(highX - lowX > actual.sizeX() / 2 && highZ - lowZ > actual.sizeZ() / 2,
                what + " cascade " + actual.index() + " lies far from the fresh one");
        for (int cellZ = lowZ; cellZ < highZ; cellZ++) {
            for (int cellY = lowY; cellY < highY; cellY++) {
                for (int cellX = lowX; cellX < highX; cellX++) {
                    if (actual.lightAt(cellX, cellY, cellZ) != expected.lightAt(cellX, cellY, cellZ)
                            || actual.airAt(cellX, cellY, cellZ) != expected.airAt(cellX, cellY, cellZ)) {
                        helper.fail(what + " cascade " + actual.index() + " holds "
                                + LampLightField.fromHalf(actual.lightAt(cellX, cellY, cellZ)) + " "
                                + LampLightField.fromHalf(actual.airAt(cellX, cellY, cellZ)) + " instead of "
                                + LampLightField.fromHalf(expected.lightAt(cellX, cellY, cellZ)) + " "
                                + LampLightField.fromHalf(expected.airAt(cellX, cellY, cellZ)) + " at cell " + cellX
                                + " " + cellY + " " + cellZ);
                    }
                }
            }
        }
    }

    private static void checkWeights(GameTestHelper helper, LampLightField field, float[] weights, double offsetX,
            double offsetY, double offsetZ) {
        field.weightsAt(offsetX, offsetY, offsetZ, weights);
        float sum = 0.0F;
        int blended = 0;
        for (int index = 0; index < weights.length; index++) {
            helper.assertTrue(weights[index] >= 0.0F, "a weight is negative at offset " + offsetX + " " + offsetY + " "
                    + offsetZ);
            sum += weights[index];
            if (weights[index] > 0.0F) {
                blended++;
            }
        }
        helper.assertTrue(Math.abs(sum - 1.0F) < 1.0e-6F && blended <= 2, "the weights sum to " + sum + " over "
                + blended + " cascades at offset " + offsetX + " " + offsetY + " " + offsetZ);
    }

    private static Map<String, Double> parseShaderConstants(GameTestHelper helper, String shaderFile) {
        String text = shaderText(helper, shaderFile);
        Map<String, Double> constants = new HashMap<>();
        for (String line : text.split("\\R")) {
            Matcher matcher = GLSL_CONST_PATTERN.matcher(line);
            if (matcher.find()) {
                try {
                    constants.put(matcher.group(1), Double.parseDouble(matcher.group(2).trim()));
                } catch (NumberFormatException ignored) {
                    // Constants that are expressions are not compared.
                }
            }
        }
        return constants;
    }

    private static String shaderText(GameTestHelper helper, String shaderFile) {
        String resourcePath = "/assets/frostedheart/shaders/" + shaderFile;
        try (InputStream stream = LampLightField.class.getResourceAsStream(resourcePath)) {
            if (stream == null) {
                helper.fail("Shader resource " + resourcePath + " was not found on the classpath");
                return "";
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            helper.fail("Failed to read shader resource " + resourcePath + ": " + exception.getMessage());
            return "";
        }
    }

    private static void checkConstant(GameTestHelper helper, String shaderFile, Map<String, Double> constants,
            String name, double expected) {
        Double actual = constants.get(name);
        helper.assertTrue(actual != null, shaderFile + " is missing const " + name);
        helper.assertTrue(Math.abs(actual - expected) <= Math.abs(expected) * 1.0e-6, shaderFile + " defines "
                + name + " = " + actual + " instead of Java value " + expected);
    }

    /**
     * Light data by section, with ground below GROUND_Y whose sky light is 0 in every section without data of its own,
     * and no data above it unless set.
     */
    private static final class FakeSource implements LampLightField.LightSource {
        private static final DataLayer DARK_GROUND = new DataLayer(0);

        private final Long2ObjectOpenHashMap<DataLayer> blockLayers = new Long2ObjectOpenHashMap<>();
        private final Long2ObjectOpenHashMap<DataLayer> skyLayers = new Long2ObjectOpenHashMap<>();
        private final LongOpenHashSet unloaded = new LongOpenHashSet();

        private static long key(int x, int y, int z) {
            return SectionPos.asLong(Math.floorDiv(x, 16), Math.floorDiv(y, 16), Math.floorDiv(z, 16));
        }

        private void setBlockLight(int x, int y, int z, int level) {
            blockLayers.computeIfAbsent(key(x, y, z), ignored -> new DataLayer()).set(x & 15, y & 15, z & 15, level);
        }

        private void setSkyLight(int x, int y, int z, int level) {
            skyLayers.computeIfAbsent(key(x, y, z), ignored -> new DataLayer(LampLightField.OPEN_SKY_LIGHT))
                    .set(x & 15, y & 15, z & 15, level);
        }

        private void clearBlockLight() {
            blockLayers.clear();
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

        /**
         * The sky light of a block by vanilla's rule for sections without data.
         */
        private int skyLightAt(int x, int y, int z) {
            int sectionX = Math.floorDiv(x, 16);
            int sectionZ = Math.floorDiv(z, 16);
            DataLayer own = skyLight(key(x, y, z));
            if (own != null) {
                return own.get(x & 15, y & 15, z & 15);
            }
            for (int sectionY = Math.floorDiv(y, 16) + 1; sectionY <= MIN_SECTION + SECTION_COUNT; sectionY++) {
                DataLayer above = skyLight(SectionPos.asLong(sectionX, sectionY, sectionZ));
                if (above != null) {
                    return above.get(x & 15, 0, z & 15);
                }
            }
            return LampLightField.OPEN_SKY_LIGHT;
        }

        @Override
        public boolean hasChunk(int chunkX, int chunkZ) {
            return !unloaded.contains(ChunkPos.asLong(chunkX, chunkZ));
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
            DataLayer layer = skyLayers.get(sectionKey);
            if (layer != null) {
                return layer;
            }
            return SectionPos.y(sectionKey) < Math.floorDiv(GROUND_Y, 16) ? DARK_GROUND : null;
        }
    }
}
