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

import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.thermal.field.ThermalAnalyticField;
import com.teammoeg.frostedheart.content.climate.thermal.field.ThermalFieldKey;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialThermalLaw;
import com.teammoeg.frostedheart.content.climate.thermal.solver.TiledThermalField;
import com.teammoeg.frostedheart.gametest.thermal.NaturalClimatePin;
import com.teammoeg.frostedheart.util.mixin.ICampfireExtra;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("frostedheart_thermal_behavior")
@PrefixGameTestTemplate(false)
public final class ThermalStage3PhaseVetoGameTests {
    private static final String TEMPLATE = "phase0a_empty";
    private static final ResourceLocation TEST_PROVIDER = new ResourceLocation("frostedheart", "stage3_phase_veto_test");
    private static final int COLD_SECTION_Y = 14;
    private static final float PINNED_NATURAL_C = -20.0F;

    private static Runnable cleanup = () -> { };

    private ThermalStage3PhaseVetoGameTests() {
    }

    @AfterBatch(batch = "stage3_phase_veto_livelock")
    public static void cleanUpLivelock(ServerLevel level) {
        cleanup.run();
    }

    @AfterBatch(batch = "stage3_phase_veto_retire")
    public static void cleanUpRetire(ServerLevel level) {
        cleanup.run();
    }

    @AfterBatch(batch = "stage3_phase_veto_rearm")
    public static void cleanUpRearm(ServerLevel level) {
        cleanup.run();
    }

    @GameTest(template = TEMPLATE, batch = "stage3_phase_veto_livelock", timeoutTicks = 260)
    public static void vetoedDirtUnderFloorSphereDoesNotStarveWaterFreezing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos sectionOrigin = coldSectionOrigin(helper);
        long sectionKey = SectionPos.asLong(
                sectionOrigin.getX() >> 4,
                sectionOrigin.getY() >> 4,
                sectionOrigin.getZ() >> 4);
        int oldRandomTickSpeed = level.getGameRules().getInt(GameRules.RULE_RANDOMTICKING);
        // Random ticks stay off until the phases are armed, so that they cannot freeze the water first.
        level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(0, level.getServer());

        BlockState dirtState = Blocks.DIRT.defaultBlockState();
        BlockState waterState = Blocks.WATER.defaultBlockState();
        BlockState stoneState = Blocks.STONE.defaultBlockState();
        NaturalClimatePin.pin(level, sectionOrigin, PINNED_NATURAL_C);
        List<BlockPos> dirtPositions = new ArrayList<>(200);
        for (int z = 0; z < 12; z++) {
            for (int x = 0; x < 16; x++) {
                BlockPos pos = sectionOrigin.offset(x, 0, z);
                level.setBlockAndUpdate(pos, dirtState);
                dirtPositions.add(pos);
            }
        }
        for (int x = 0; x < 8; x++) {
            BlockPos pos = sectionOrigin.offset(x, 1, 0);
            level.setBlockAndUpdate(pos, dirtState);
            dirtPositions.add(pos);
        }

        BlockPos waterPos = sectionOrigin.offset(8, 14, 8);
        level.setBlockAndUpdate(waterPos.below(), stoneState);
        level.setBlockAndUpdate(waterPos.north(), stoneState);
        level.setBlockAndUpdate(waterPos.south(), stoneState);
        level.setBlockAndUpdate(waterPos.east(), stoneState);
        level.setBlockAndUpdate(waterPos.west(), stoneState);
        level.setBlockAndUpdate(waterPos, waterState);

        BlockPos bootstrapFire = sectionOrigin.offset(-16, 0, 0);
        placeLitCampfire(level, bootstrapFire);

        ThermalFieldKey sphereKey = new ThermalFieldKey(TEST_PROVIDER, 1L, sectionOrigin.asLong(), 0);
        MinecraftGameplayFields.upsertSphere(
                level,
                sphereKey,
                10,
                ThermalAnalyticField.CombineMode.FLOOR_FROM_NATURAL,
                sectionOrigin.getX() + 8.0D,
                sectionOrigin.getY() + 0.5D,
                sectionOrigin.getZ() + 6.0D,
                11.5D,
                40.0D);
        cleanup = () -> {
            NaturalClimatePin.release(level);
            MinecraftGameplayFields.remove(level, sphereKey);
            level.setBlockAndUpdate(bootstrapFire, Blocks.AIR.defaultBlockState());
            level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(oldRandomTickSpeed, level.getServer());
        };

        helper.runAfterDelay(25, () -> {
            MinecraftThermalInput input = MinecraftThermalInput.active(level);
            helper.assertTrue(input != null, "Thermal runtime must be active");
            whenWorkerIdle(helper, input, 30, () -> {
                double naturalDirtC = WorldTemperature.naturalAir(level, dirtPositions.get(0));
                double naturalWaterC = WorldTemperature.naturalAir(level, waterPos);
                double floorDirtC = MinecraftGameplayFields.guaranteedFloor(level, dirtPositions.get(0));
                double floorWaterC = MinecraftGameplayFields.guaranteedFloor(level, waterPos);
                helper.assertTrue(naturalDirtC < -10.0D && naturalWaterC < -5.0D,
                        "Fixture must sit below dirt and water freeze points: naturalDirtC="
                                + naturalDirtC + ", naturalWaterC=" + naturalWaterC);
                helper.assertTrue(floorDirtC >= -10.0D,
                        "Dirt must be protected by floor sphere: floor=" + floorDirtC + ", natural=" + naturalDirtC);
                helper.assertTrue(floorWaterC < -5.0D,
                        "Water must lie outside floor sphere: floor=" + floorWaterC + ", natural=" + naturalWaterC);

                SectionResidencyManager residency = input.residencyForTest();
                TiledThermalField field = input.fieldForTest();
                residency.ensureBricksResident(sectionKey, -1L, level.getGameTime(), true);

                int dirtStateId = Block.BLOCK_STATE_REGISTRY.getId(dirtState);
                int waterStateId = Block.BLOCK_STATE_REGISTRY.getId(waterState);
                int armedDirt = 0;
                for (BlockPos dirtPos : dirtPositions) {
                    if (field.forcePhaseIntent(dirtPos.asLong(), dirtStateId, MaterialThermalLaw.COOLING)) {
                        armedDirt++;
                    }
                }
                boolean armedWater = field.forcePhaseIntent(waterPos.asLong(), waterStateId, MaterialThermalLaw.COOLING);
                helper.assertTrue(armedDirt == 200 && armedWater,
                        "All 200 dirt blocks and the water block must arm COOLING phase: armedDirt=" + armedDirt
                                + ", armedWater=" + armedWater);
                level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(3, level.getServer());

                helper.runAfterDelay(110, () -> {
                    BlockState finalWater = level.getBlockState(waterPos);
                    BlockState finalDirt = level.getBlockState(dirtPositions.get(0));
                    helper.assertTrue(finalWater.is(FHBlocks.THIN_ICE_BLOCK.get()),
                            "Water above 200 vetoed dirt blocks must freeze into thin_ice within 5 cuts: water="
                                    + finalWater + ", naturalWaterC=" + naturalWaterC + ", naturalDirtC=" + naturalDirtC);
                    helper.assertTrue(finalDirt.is(Blocks.DIRT),
                            "Vetoed dirt inside floor sphere must remain dirt: dirt=" + finalDirt);
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(template = TEMPLATE, batch = "stage3_phase_veto_rearm", timeoutTicks = 520)
    public static void vetoedBlocksRearmOnEpochChangeAndClearOnEdit(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos sectionOrigin = coldSectionOrigin(helper);
        long sectionKey = SectionPos.asLong(
                sectionOrigin.getX() >> 4,
                sectionOrigin.getY() >> 4,
                sectionOrigin.getZ() >> 4);
        int oldRandomTickSpeed = level.getGameRules().getInt(GameRules.RULE_RANDOMTICKING);
        level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(3, level.getServer());

        BlockState dirtState = Blocks.DIRT.defaultBlockState();
        BlockState waterState = Blocks.WATER.defaultBlockState();
        BlockState stoneState = Blocks.STONE.defaultBlockState();
        NaturalClimatePin.pin(level, sectionOrigin, PINNED_NATURAL_C);
        List<BlockPos> dirtPositions = new ArrayList<>(24);
        for (int z = 0; z < 3; z++) {
            for (int x = 0; x < 8; x++) {
                BlockPos pos = sectionOrigin.offset(x, 0, z);
                level.setBlockAndUpdate(pos, dirtState);
                dirtPositions.add(pos);
            }
        }
        // Keep dirt bricks (0,0,0) and (1,0,0) inside the 1-brick sourceSeedMask ring via a stone-isolated campfire above.
        for (int z = 0; z < 4; z++) {
            for (int x = 0; x < 8; x++) {
                level.setBlockAndUpdate(sectionOrigin.offset(x, 4, z), stoneState);
            }
        }
        BlockPos keeperFire = sectionOrigin.offset(4, 5, 1);
        placeLitCampfire(level, keeperFire);

        BlockPos waterPos = sectionOrigin.offset(10, 14, 2);
        level.setBlockAndUpdate(waterPos.below(), stoneState);
        level.setBlockAndUpdate(waterPos.north(), stoneState);
        level.setBlockAndUpdate(waterPos.south(), stoneState);
        level.setBlockAndUpdate(waterPos.east(), stoneState);
        level.setBlockAndUpdate(waterPos.west(), stoneState);

        ThermalFieldKey sphereKey = new ThermalFieldKey(TEST_PROVIDER, 2L, sectionOrigin.asLong(), 0);
        MinecraftGameplayFields.upsertSphere(
                level,
                sphereKey,
                10,
                ThermalAnalyticField.CombineMode.FLOOR_FROM_NATURAL,
                sectionOrigin.getX() + 4.0D,
                sectionOrigin.getY() + 0.5D,
                sectionOrigin.getZ() + 1.5D,
                6.0D,
                40.0D);
        cleanup = () -> {
            NaturalClimatePin.release(level);
            MinecraftGameplayFields.remove(level, sphereKey);
            level.setBlockAndUpdate(keeperFire, Blocks.AIR.defaultBlockState());
            for (int z = 0; z < 4; z++) {
                for (int x = 0; x < 8; x++) {
                    level.setBlockAndUpdate(sectionOrigin.offset(x, 4, z), Blocks.AIR.defaultBlockState());
                }
            }
            level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(oldRandomTickSpeed, level.getServer());
        };

        helper.runAfterDelay(25, () -> {
            MinecraftThermalInput input = MinecraftThermalInput.active(level);
            helper.assertTrue(input != null, "Thermal runtime must be active");
            whenWorkerIdle(helper, input, 30, () -> {
                SectionResidencyManager residency = input.residencyForTest();
                TiledThermalField field = input.fieldForTest();
                residency.ensureBricksResident(sectionKey, -1L, level.getGameTime(), true);
                // Wait one cut so grown bricks are committed into the accepted frame before arming phases.
                helper.runAfterDelay(25, () -> whenWorkerIdle(helper, input, 30, () -> {
                    int dirtStateId = Block.BLOCK_STATE_REGISTRY.getId(dirtState);
                    int armedDirt = 0;
                    for (BlockPos dirtPos : dirtPositions) {
                        if (field.forcePhaseIntent(dirtPos.asLong(), dirtStateId, MaterialThermalLaw.COOLING)) {
                            armedDirt++;
                        }
                    }
                    helper.assertTrue(armedDirt == 24,
                            "All 24 dirt blocks must arm COOLING phase: armed=" + armedDirt);

                    // Wait 2 cuts for all 24 dirt blocks to be vetoed and synced to the field.
                    helper.runAfterDelay(50, () -> {
                        int vetoedBeforeEdit = input.phaseControllerForTest().vetoedCount();
                        helper.assertTrue(vetoedBeforeEdit >= 24,
                                "All 24 dirt blocks must be recorded in VetoedPhaseMap: count=" + vetoedBeforeEdit);
                        // Edit one vetoed dirt block twice before sync -> veto clears and repeated edit never drops clear.
                        BlockPos editedPos = dirtPositions.get(0);
                        level.setBlockAndUpdate(editedPos, stoneState);
                        level.setBlockAndUpdate(editedPos, Blocks.COBBLESTONE.defaultBlockState());
                        int vetoedAfterEdit = input.phaseControllerForTest().vetoedCount();
                        helper.assertTrue(vetoedAfterEdit == vetoedBeforeEdit - 1,
                                "Editing a vetoed block must clear its veto immediately: before="
                                        + vetoedBeforeEdit + ", after=" + vetoedAfterEdit);

                        // Remove floor sphere -> epoch bumps -> first cut probes <= 16 entries, next cuts finish all 23.
                        MinecraftGameplayFields.remove(level, sphereKey);
                        helper.runAfterDelay(20, () -> {
                            int convertedAfterOneCut = 0;
                            for (int i = 1; i < dirtPositions.size(); i++) {
                                if (level.getBlockState(dirtPositions.get(i)).is(FHBlocks.DIRT_PERMAFROST.get())) {
                                    convertedAfterOneCut++;
                                }
                            }
                            helper.assertTrue(convertedAfterOneCut <= 16,
                                    "First cut after epoch bump must stay within 16-entry re-arm probe cap: converted="
                                            + convertedAfterOneCut);
                        });
                        helper.runAfterDelay(90, () -> {
                            int converted = 0;
                            for (int i = 1; i < dirtPositions.size(); i++) {
                                if (level.getBlockState(dirtPositions.get(i)).is(FHBlocks.DIRT_PERMAFROST.get())) {
                                    converted++;
                                }
                            }
                            helper.assertTrue(converted == 23,
                                    "Removing floor sphere must re-arm and freeze all 23 remaining dirt blocks: converted=" + converted);

                            // Verify RULE_RANDOMTICKING = 0 veto re-arms when restored to 3.
                            level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(0, level.getServer());
                            // Placed only now because a random tick could freeze it earlier.
                            level.setBlockAndUpdate(waterPos, waterState);
                            whenWorkerIdle(helper, input, 30, () -> {
                                residency.ensureBricksResident(sectionKey, -1L, level.getGameTime(), true);
                                helper.runAfterDelay(25, () -> whenWorkerIdle(helper, input, 30, () -> {
                                    int waterStateId = Block.BLOCK_STATE_REGISTRY.getId(waterState);
                                    boolean armedWater = field.forcePhaseIntent(waterPos.asLong(), waterStateId, MaterialThermalLaw.COOLING);
                                    helper.assertTrue(armedWater, "Water block must arm COOLING phase");
                                    // One cut blocks the water. A longer wait would let its idle brick leave the live field.
                                    helper.runAfterDelay(25, () -> {
                                        helper.assertTrue(level.getBlockState(waterPos).is(Blocks.WATER),
                                                "Water must stay liquid while randomTickSpeed=0");
                                        level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(3, level.getServer());
                                        helper.runAfterDelay(65, () -> {
                                            helper.assertTrue(level.getBlockState(waterPos).is(FHBlocks.THIN_ICE_BLOCK.get()),
                                                    "Restoring randomTickSpeed must re-arm vetoed water into thin_ice: state="
                                                            + level.getBlockState(waterPos));
                                            helper.succeed();
                                        });
                                    });
                                }));
                            });
                        });
                    });
                }));
            });
        });
    }

    @GameTest(template = TEMPLATE, batch = "stage3_phase_veto_retire", timeoutTicks = 300)
    public static void vetoedDirtAtEquilibriumReleasesResidencyAndClearsVetoMap(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos sectionOrigin = coldSectionOrigin(helper);
        long sectionKey = SectionPos.asLong(
                sectionOrigin.getX() >> 4,
                sectionOrigin.getY() >> 4,
                sectionOrigin.getZ() >> 4);
        int oldRandomTickSpeed = level.getGameRules().getInt(GameRules.RULE_RANDOMTICKING);
        level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(3, level.getServer());

        BlockState dirtState = Blocks.DIRT.defaultBlockState();
        NaturalClimatePin.pin(level, sectionOrigin, PINNED_NATURAL_C);
        cleanup = () -> NaturalClimatePin.release(level);
        List<BlockPos> dirtPositions = new ArrayList<>(16);
        for (int z = 0; z < 4; z++) {
            for (int x = 0; x < 4; x++) {
                BlockPos pos = sectionOrigin.offset(x, 0, z);
                level.setBlockAndUpdate(pos, dirtState);
                dirtPositions.add(pos);
            }
        }

        // Far-away bootstrap campfire keeps the runtime alive without heating the target section.
        BlockPos bootstrapFire = sectionOrigin.offset(-48, 0, 0);
        placeLitCampfire(level, bootstrapFire);

        ThermalFieldKey sphereKey = new ThermalFieldKey(TEST_PROVIDER, 3L, sectionOrigin.asLong(), 0);
        MinecraftGameplayFields.upsertSphere(
                level,
                sphereKey,
                10,
                ThermalAnalyticField.CombineMode.FLOOR_FROM_NATURAL,
                sectionOrigin.getX() + 2.0D,
                sectionOrigin.getY() + 0.5D,
                sectionOrigin.getZ() + 2.0D,
                6.0D,
                40.0D);

        helper.runAfterDelay(25, () -> {
            MinecraftThermalInput input = MinecraftThermalInput.active(level);
            helper.assertTrue(input != null, "Thermal runtime must be active");
            whenWorkerIdle(helper, input, 30, () -> {
                SectionResidencyManager residency = input.residencyForTest();
                TiledThermalField field = input.fieldForTest();
                // Admit only brick 0 where the 16 dirt blocks live.
                residency.ensureBricksResident(sectionKey, 1L, level.getGameTime(), true);
                int dirtStateId = Block.BLOCK_STATE_REGISTRY.getId(dirtState);
                int armedDirt = 0;
                for (BlockPos dirtPos : dirtPositions) {
                    if (field.forcePhaseIntent(dirtPos.asLong(), dirtStateId, MaterialThermalLaw.COOLING)) {
                        armedDirt++;
                    }
                }
                helper.assertTrue(armedDirt == 16, "All 16 dirt blocks must arm COOLING phase: armed=" + armedDirt);

                // Wait for veto sync + EXIT_COOLDOWN_STEPS cuts (~180 ticks) and assert section retired cleanly.
                helper.runAfterDelay(190, () -> {
                    try {
                        TiledThermalField.Sample probe = new TiledThermalField.Sample();
                        boolean readOk = field.read(dirtPositions.get(0).asLong(), true, probe);
                        TiledThermalField.ResidencyAnalysis analysis = new TiledThermalField.ResidencyAnalysis();
                        field.analyzeSectionResidency(sectionKey, 0.5D, 0.25D, analysis);
                        helper.assertTrue(!field.hasSection(sectionKey),
                                "Section holding only equilibrium vetoed dirt must retire cleanly: allocated="
                                        + Long.toHexString(field.allocatedBricks(sectionKey))
                                        + ", activeOrPhase=" + Long.toHexString(analysis.activeOrPhaseMask)
                                        + ", vetoedCount=" + input.phaseControllerForTest().vetoedCount()
                                        + ", readOk=" + readOk
                                        + ", waiting=" + probe.waiting()
                                        + ", vetoed=" + probe.vetoed()
                                        + ", tempC=" + probe.temperatureC()
                                        + ", naturalC=" + probe.naturalC());
                        helper.assertTrue(input.phaseControllerForTest().vetoedCount() == 0,
                                "Retiring vetoed section must clear its VetoedPhaseMap entries: remaining="
                                        + input.phaseControllerForTest().vetoedCount());
                    } finally {
                        MinecraftGameplayFields.remove(level, sphereKey);
                        level.setBlockAndUpdate(bootstrapFire, Blocks.AIR.defaultBlockState());
                        level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING)
                                .set(oldRandomTickSpeed, level.getServer());
                    }
                    helper.succeed();
                });
            });
        });
    }

    private static BlockPos coldSectionOrigin(GameTestHelper helper) {
        BlockPos base = helper.absolutePos(BlockPos.ZERO);
        int sectionX = base.getX() >> 4;
        int sectionZ = base.getZ() >> 4;
        return new BlockPos(sectionX << 4, COLD_SECTION_Y << 4, sectionZ << 4);
    }

    private static void whenWorkerIdle(GameTestHelper helper, MinecraftThermalInput input, int remainingAttempts, Runnable action) {
        if (input.workerIdleForTest()) {
            action.run();
            return;
        }
        helper.assertTrue(remainingAttempts > 0, "Thermal worker did not become idle in time");
        helper.runAfterDelay(1, () -> whenWorkerIdle(helper, input, remainingAttempts - 1, action));
    }

    private static void placeLitCampfire(ServerLevel level, BlockPos pos) {
        level.setBlockAndUpdate(pos, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true));
        BlockEntity entity = level.getBlockEntity(pos);
        if (entity != null) {
            entity.getCapability(ForgeCapabilities.ITEM_HANDLER).ifPresent(handler ->
                    handler.insertItem(0, new ItemStack(Items.COAL, 8), false));
            if (entity instanceof ICampfireExtra campfire && campfire.getLifeTime() <= 0) {
                campfire.setLifeTime(12000);
            }
        }
    }
}
