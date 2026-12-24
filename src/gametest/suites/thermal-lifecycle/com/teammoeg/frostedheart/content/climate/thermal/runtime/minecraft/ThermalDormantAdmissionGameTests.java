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

package com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft;

import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.AirFieldCheckpoint;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.DormantChunkThermalState;
import com.teammoeg.frostedheart.content.climate.thermal.solver.TiledThermalField;
import com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.ThermalSourceRegistry;
import com.teammoeg.frostedheart.util.mixin.ICampfireExtra;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Stored heat of a loading chunk must reach the live field, whatever the worker is doing at that moment. */
@GameTestHolder("frostedheart_thermal_behavior")
@PrefixGameTestTemplate(false)
public final class ThermalDormantAdmissionGameTests {
    private static final int STORED_SECTION_Y = 14;
    private static final int STORED_BRICK = 21;
    private static final double STORED_AIR_C = 25.0D;
    private static final int IDLE_ATTEMPTS = 400;
    private static final int ADMISSION_ATTEMPTS = 400;

    private ThermalDormantAdmissionGameTests() {
    }

    /** A failed admission retries after capacity returns, without another chunk-load notification. */
    @GameTest(template = "phase0a_empty", batch = "dormant_admission_pressure", timeoutTicks = 600)
    public static void storedHeatRetriesAfterPressure(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(2, 2, 2));
        LevelChunk chunk = level.getChunkAt(origin);
        var previous = MinecraftThermalInput.dormantState(chunk);
        MinecraftThermalInput.closeActiveLevel(level);
        var input = MinecraftThermalInput.start(level, origin);
        long key = SectionPos.asLong(chunk.getPos().x, STORED_SECTION_Y, chunk.getPos().z);
        var field = input.fieldForTest();
        long tick = level.getGameTime();
        MinecraftThermalInput.setDormantState(chunk, storedWarmAir(level, chunk, tick));
        MinecraftThermalInput.onChunkLoad(level, chunk);
        long before = MinecraftThermalInput.thermalBudgetRefusals();
        long spare = MinecraftThermalInput.thermalBudgetLimitBytes() - MinecraftThermalInput.thermalBudgetUsedBytes();
        try (var held = field.reserveGeometryStorage(spare, 0, 0, false)) {
            helper.assertTrue(held != null, "Pressure fixture must own spare capacity");
            input.drainPendingSourcesForChunkForTest(chunk.getPos().toLong(), tick);
            helper.assertTrue(!field.hasSection(key) && MinecraftThermalInput.thermalBudgetRefusals() > before,
                    "The first attempt must be refused");
        }
        whenAdmitted(helper, field, key, ADMISSION_ATTEMPTS, () -> {
            try {
                var pos = storedBrickOrigin(chunk).offset(1, 1, 1);
                var sample = new TiledThermalField.Sample();
                helper.assertTrue(field.sampleAir(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, sample)
                                && sample.temperatureC() > WorldTemperature.naturalAir(level, pos) + 10,
                        "Retry must restore heat, not just allocate the section");
            } finally {
                MinecraftThermalInput.closeActiveLevel(level);
                MinecraftThermalInput.setDormantState(chunk, previous);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "phase0a_empty", batch = "dormant_admission_during_step", timeoutTicks = 1200)
    public static void chunkLoadedDuringRunningStepStillAdmitsStoredHeat(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos fire = helper.absolutePos(new BlockPos(2, 2, 2));
        placeLitCampfire(level, fire);

        helper.runAfterDelay(25, () -> {
            MinecraftThermalInput input = MinecraftThermalInput.active(level);
            helper.assertTrue(input != null, "Thermal runtime must be active");
            whenCommittedAndIdle(helper, input, IDLE_ATTEMPTS, () -> {
                LevelChunk chunk = level.getChunkAt(fire);
                TiledThermalField field = input.fieldForTest();
                ThermalSourceRegistry sources = input.physicalSourcesForTest();
                long sectionKey = SectionPos.asLong(chunk.getPos().x, STORED_SECTION_Y, chunk.getPos().z);
                long gameTick = level.getGameTime();
                helper.assertTrue(!field.hasSection(sectionKey), "Stored section must start outside the live field");

                // The field stays busy until cancel, as it does while the worker computes a step.
                long acceptedTick = field.acceptedTick();
                ThermalSourceRegistry.CutStep runningStep =
                        sources.prepareCut(99201L, acceptedTick, acceptedTick + 1L, field);
                helper.assertTrue(field.begin(runningStep), "Fixture step must start");
                MinecraftThermalInput.setDormantState(chunk, storedWarmAir(level, chunk, gameTick));
                MinecraftThermalInput.onChunkLoad(level, chunk);
                input.drainPendingSourcesForChunkForTest(chunk.getPos().toLong(), gameTick);
                helper.assertTrue(!field.hasSection(sectionKey), "A busy field cannot take a new section");
                field.cancel();

                whenAdmitted(helper, field, sectionKey, ADMISSION_ATTEMPTS, () -> {
                    try {
                        TiledThermalField.Sample sample = new TiledThermalField.Sample();
                        BlockPos stored = storedBrickOrigin(chunk).offset(1, 1, 1);
                        helper.assertTrue(field.sampleAir(
                                        stored.getX() + 0.5D, stored.getY() + 0.5D, stored.getZ() + 0.5D, sample),
                                "Admitted air must be readable");
                        double naturalC = WorldTemperature.naturalAir(level, stored);
                        helper.assertTrue(sample.temperatureC() > naturalC + 10.0D,
                                "Admitted air must keep its stored warmth: air=" + sample.temperatureC()
                                        + ", natural=" + naturalC);
                    } finally {
                        level.setBlockAndUpdate(fire, Blocks.AIR.defaultBlockState());
                        MinecraftThermalInput.closeActiveLevel(level);
                        MinecraftThermalInput.setDormantState(chunk, null);
                    }
                    helper.succeed();
                });
            });
        });
    }

    private static DormantChunkThermalState storedWarmAir(ServerLevel level, LevelChunk chunk, long gameTick) {
        BlockPos origin = storedBrickOrigin(chunk);
        double naturalC = WorldTemperature.naturalAir(level, origin);
        double[] temperatures = new double[64];
        Arrays.fill(temperatures, STORED_AIR_C);
        AirFieldCheckpoint.Capture capture = new AirFieldCheckpoint.Capture(naturalC).atTick(gameTick);
        capture.addCellBrick(chunk.getPos().getMinBlockX(), SectionPos.sectionToBlockCoord(STORED_SECTION_Y),
                chunk.getPos().getMinBlockZ(), STORED_BRICK, -1L, temperatures);
        DormantChunkThermalState state = new DormantChunkThermalState(chunk.getMinSection(), chunk.getSectionsCount());
        state.replace(STORED_SECTION_Y,
                new DormantChunkThermalState.SectionEntry(gameTick, naturalC, capture.finish()));
        return state;
    }

    private static BlockPos storedBrickOrigin(LevelChunk chunk) {
        return new BlockPos(
                chunk.getPos().getMinBlockX() + ((STORED_BRICK & 3) << 2),
                SectionPos.sectionToBlockCoord(STORED_SECTION_Y) + ((STORED_BRICK >>> 4) << 2),
                chunk.getPos().getMinBlockZ() + ((STORED_BRICK >>> 2 & 3) << 2));
    }

    /** Other loaded chunks with stored heat can be ahead in the queue. */
    private static void whenAdmitted(
            GameTestHelper helper, TiledThermalField field, long sectionKey, int remainingAttempts, Runnable action) {
        if (field.hasSection(sectionKey)) {
            action.run();
            return;
        }
        helper.assertTrue(remainingAttempts > 0,
                "Heat stored in a chunk that loads during a running step must reach the live field");
        helper.runAfterDelay(1, () -> whenAdmitted(helper, field, sectionKey, remainingAttempts - 1, action));
    }

    private static void whenCommittedAndIdle(
            GameTestHelper helper, MinecraftThermalInput input, int remainingAttempts, Runnable action) {
        if (input.workerIdleForTest() && input.fieldForTest().tileCount() > 0) {
            action.run();
            return;
        }
        helper.assertTrue(remainingAttempts > 0, "Thermal worker did not become idle in time");
        helper.runAfterDelay(1, () -> whenCommittedAndIdle(helper, input, remainingAttempts - 1, action));
    }

    private static void placeLitCampfire(ServerLevel level, BlockPos position) {
        level.setBlockAndUpdate(position.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(position, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true));
        BlockEntity entity = level.getBlockEntity(position);
        if (entity != null) {
            entity.getCapability(ForgeCapabilities.ITEM_HANDLER).ifPresent(handler ->
                    handler.insertItem(0, new ItemStack(Items.COAL, 8), false));
            if (entity instanceof ICampfireExtra campfire && campfire.getLifeTime() <= 0) {
                campfire.setLifeTime(12000);
            }
        }
    }
}
