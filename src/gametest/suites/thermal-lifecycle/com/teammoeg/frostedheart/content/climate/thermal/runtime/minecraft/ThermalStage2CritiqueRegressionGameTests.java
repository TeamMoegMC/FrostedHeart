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

import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialSample;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialThermalLaw;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.DormantChunkThermalState;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.MaterialSectionState;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.PendingHeatCheckpoint;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftThermalProfiles;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input.ThermalSectionTracker;
import com.teammoeg.frostedheart.content.climate.thermal.solver.TiledThermalField;
import com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.ThermalSourceRegistry;
import com.teammoeg.frostedheart.gametest.thermal.NaturalClimatePin;
import com.teammoeg.frostedheart.gametest.thermal.ThermalBehaviorSupport;
import com.teammoeg.frostedheart.util.mixin.ICampfireExtra;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("frostedheart_thermal_behavior")
@PrefixGameTestTemplate(false)
public final class ThermalStage2CritiqueRegressionGameTests {
    private static final String TEMPLATE = "phase0a_empty";
    private static final float PINNED_NATURAL_C = -6.0F;

    private static Runnable cleanUpEditShrink = () -> { };

    private ThermalStage2CritiqueRegressionGameTests() {
    }

    @GameTest(template = TEMPLATE, batch = "stage2_unload_save", timeoutTicks = 240)
    public static void unloadMarksUnsavedAndPostUnloadSavePreservesPendingHeat(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = alignedOrigin(helper);
        buildSealedCampfireRoom(level, origin);
        BlockPos fire = origin.offset(2, 1, 2);
        BlockPos airAbove = fire.above();

        helper.runAfterDelay(65, () -> {
            MinecraftThermalInput input = MinecraftThermalInput.active(level);
            helper.assertTrue(input != null, "Thermal runtime must be active");
            LevelChunk chunk = level.getChunkAt(fire);
            long chunkKey = chunk.getPos().toLong();
            long gameTick = level.getGameTime();

            PendingHeatCheckpoint.Builder builder = new PendingHeatCheckpoint.Builder(1);
            builder.add(airAbove.asLong(), (byte) 0, -1, gameTick, gameTick, 12000.0D);
            input.physicalSourcesForTest().restorePendingCheckpoint(builder.build(gameTick), gameTick, 1800.0D);

            chunk.setUnsaved(false);
            MinecraftThermalInput.onChunkUnload(level, chunk);
            helper.assertTrue(chunk.isUnsaved(), "Chunk must be marked unsaved after unload thermal flush");

            DormantChunkThermalState afterUnload = MinecraftThermalInput.dormantState(chunk);
            helper.assertTrue(afterUnload != null && !afterUnload.pending().empty(),
                    "Dormant pending heat must be captured at chunk unload");
            double pendingBeforeSave = totalPendingJoules(afterUnload.pending());
            helper.assertTrue(pendingBeforeSave >= 11900.0D,
                    "Captured pending heat should include injected joules: " + pendingBeforeSave);

            // First post-unload save must skip the flush and must never call setUnsaved(true).
            chunk.setUnsaved(false);
            MinecraftThermalInput.checkpointForSave(level, chunk);
            helper.assertTrue(!chunk.isUnsaved(), "checkpointForSave must never mark chunk unsaved");
            DormantChunkThermalState afterSave = MinecraftThermalInput.dormantState(chunk);
            helper.assertTrue(afterSave != null && afterSave.pending() == afterUnload.pending(),
                    "Post-unload checkpointForSave must skip flush via unloadFlushedChunks and keep identical pending instance");
            double pendingAfterSave = totalPendingJoules(afterSave.pending());
            helper.assertTrue(Math.abs(pendingAfterSave - pendingBeforeSave) < 1e-6D,
                    "Post-unload save changed pending heat: before=" + pendingBeforeSave + ", after=" + pendingAfterSave);

            // Serialize to NBT, verify a second save still preserves coldPending, then decode and reload.
            CompoundTag diskTag = new CompoundTag();
            afterSave.encode(diskTag);
            MinecraftThermalInput.checkpointForSave(level, chunk);
            DormantChunkThermalState afterSecondSave = MinecraftThermalInput.dormantState(chunk);
            helper.assertTrue(afterSecondSave != null
                            && Math.abs(totalPendingJoules(afterSecondSave.pending()) - pendingBeforeSave) < 1e-6D,
                    "Second save on unloaded chunk instance must preserve coldPending");

            DormantChunkThermalState decoded = DormantChunkThermalState.decode(
                    diskTag, chunk.getMinSection(), chunk.getSections().length);
            helper.assertTrue(decoded != null && !decoded.coldPending().empty(),
                    "Disk round-trip must decode coldPending");
            MinecraftThermalInput.setDormantState(chunk, decoded);

            MinecraftThermalInput.onChunkLoad(level, chunk);
            input.drainPendingSourcesForChunkForTest(chunkKey, level.getGameTime());
            double restored = input.physicalSourcesForTest().pendingTotalJoulesForChunk(chunkKey);
            helper.assertTrue(Math.abs(restored - pendingBeforeSave) < 1.0D,
                    "Chunk reload must restore exact pending joules from disk: expected="
                            + pendingBeforeSave + ", actual=" + restored);
            helper.succeed();
        });
    }

    @GameTest(template = TEMPLATE, batch = "stage2_cold_pending_save", timeoutTicks = 200)
    public static void undrainedColdPendingSurvivesSaveAndUnload(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = alignedOrigin(helper);
        buildSealedCampfireRoom(level, origin);
        BlockPos fire = origin.offset(2, 1, 2);
        BlockPos airAbove = fire.above();

        helper.runAfterDelay(65, () -> {
            MinecraftThermalInput input = MinecraftThermalInput.active(level);
            helper.assertTrue(input != null, "Thermal runtime must be active");
            whenWorkerIdle(helper, input, 30, () -> {
                LevelChunk chunk = level.getChunkAt(fire);
                long chunkKey = chunk.getPos().toLong();
                long gameTick = level.getGameTime();

                // Simulate a chunk decoded from disk whose coldPending has not been drained into the registry yet.
                input.physicalSourcesForTest().discardPendingForChunk(chunkKey);
                DormantChunkThermalState diskSource = new DormantChunkThermalState(
                        chunk.getMinSection(), chunk.getSections().length);
                PendingHeatCheckpoint.Builder builder = new PendingHeatCheckpoint.Builder(1);
                builder.add(airAbove.asLong(), (byte) 0, -1, gameTick, gameTick, 12000.0D);
                PendingHeatCheckpoint cold = builder.build(gameTick);
                diskSource.setPending(cold, cold, 0L);
                CompoundTag encodedBefore = new CompoundTag();
                diskSource.encode(encodedBefore);
                DormantChunkThermalState decoded = DormantChunkThermalState.decode(
                        encodedBefore, chunk.getMinSection(), chunk.getSections().length);
                helper.assertTrue(decoded != null && !decoded.coldPending().empty(),
                        "Decoded chunk must carry undrained coldPending");
                MinecraftThermalInput.setDormantState(chunk, decoded);

                // Autosave and unload before drainPendingSources runs must not erase coldPending.
                MinecraftThermalInput.checkpointForSave(level, chunk);
                DormantChunkThermalState afterSave = MinecraftThermalInput.dormantState(chunk);
                double savedBeforeReload = afterSave == null ? 0.0D : totalPendingJoules(afterSave.pending());
                helper.assertTrue(Math.abs(savedBeforeReload - 12000.0D) < 1.0D,
                        "Save before discovery drain must preserve exact undrained coldPending: actual="
                                + savedBeforeReload);

                CompoundTag savedTag = new CompoundTag();
                afterSave.encode(savedTag);
                DormantChunkThermalState reloadedAfterSave = DormantChunkThermalState.decode(
                        savedTag, chunk.getMinSection(), chunk.getSections().length);
                double reloadedBeforeUnload = reloadedAfterSave == null ? 0.0D : totalPendingJoules(reloadedAfterSave.pending());
                helper.assertTrue(Math.abs(reloadedBeforeUnload - 12000.0D) < 1.0D,
                        "Encoded save before discovery drain must keep exact coldPending on disk: actual="
                                + reloadedBeforeUnload);

                MinecraftThermalInput.setDormantState(chunk, reloadedAfterSave);
                MinecraftThermalInput.onChunkUnload(level, chunk);
                DormantChunkThermalState afterUnload = MinecraftThermalInput.dormantState(chunk);
                helper.assertTrue(afterUnload != null && totalPendingJoules(afterUnload.pending()) >= 11999.0D,
                        "Unload before discovery drain must preserve undrained coldPending");

                // Mixed-age PendingHeatCheckpoint.merge must not over-cool fresh live records using an old cold referenceTick.
                long oldTick = Math.max(0L, gameTick - 40000L);
                PendingHeatCheckpoint.Builder oldBuilder = new PendingHeatCheckpoint.Builder(1);
                oldBuilder.add(airAbove.asLong(), (byte) 0, -1, oldTick, oldTick, 10000.0D);
                PendingHeatCheckpoint oldCold = oldBuilder.build(oldTick);
                PendingHeatCheckpoint.Builder freshBuilder = new PendingHeatCheckpoint.Builder(1);
                freshBuilder.add(airAbove.above().asLong(), (byte) 1, -1, gameTick, gameTick, 5000.0D);
                PendingHeatCheckpoint freshLive = freshBuilder.build(gameTick);
                PendingHeatCheckpoint merged = PendingHeatCheckpoint.merge(oldCold, freshLive);
                double freshCooled = merged.cooledEnergyJ(1, gameTick, 1800.0D);
                helper.assertTrue(Math.abs(freshCooled - 5000.0D) < 1e-6D,
                        "Merged fresh live record must not be cooled using old cold referenceTick: actual=" + freshCooled);

                PendingHeatCheckpoint.Builder unboundedBuilder = new PendingHeatCheckpoint.Builder(1);
                unboundedBuilder.add(airAbove.asLong(), (byte) 0, -1, oldTick, oldTick, 10000.0D);
                PendingHeatCheckpoint unboundedCold = unboundedBuilder.build(Long.MAX_VALUE);
                PendingHeatCheckpoint mergedUnbounded = PendingHeatCheckpoint.merge(unboundedCold, freshLive);
                helper.assertTrue(mergedUnbounded.referenceTick() == Long.MAX_VALUE,
                        "Merging with an unbounded legacy checkpoint must preserve Long.MAX_VALUE referenceTick");
                double unboundedFreshCooled = mergedUnbounded.cooledEnergyJ(1, gameTick, 1800.0D);
                helper.assertTrue(Math.abs(unboundedFreshCooled - 5000.0D) < 1e-6D,
                        "Merged fresh record with unbounded legacy checkpoint must keep exact cooling: actual="
                                + unboundedFreshCooled);

                // Recovery flush (preserveAsCold=false) must flush truly pending-only chunks without duplicating into coldPending.
                input.residencyForTest().flushPendingRetirements();
                for (int i = 0; i < chunk.getSections().length; i++) {
                    long secKey = SectionPos.asLong(chunk.getPos().x, chunk.getSectionYFromSectionIndex(i), chunk.getPos().z);
                    helper.assertTrue(!input.fieldForTest().hasSection(secKey),
                            "Chunk must have zero resident sections to exercise pending-only flush");
                }
                MinecraftThermalInput.onChunkLoad(level, chunk);
                MinecraftThermalInput.setDormantState(chunk, null);
                input.physicalSourcesForTest().discardPendingForChunk(chunkKey);
                input.physicalSourcesForTest().restorePendingCheckpoint(freshLive, gameTick, 1800.0D);
                input.flushAllSectionsForTest(gameTick, false);
                DormantChunkThermalState afterRecoveryFlush = MinecraftThermalInput.dormantState(chunk);
                double recoveryTotal = afterRecoveryFlush == null ? 0.0D : totalPendingJoules(afterRecoveryFlush.pending());
                helper.assertTrue(afterRecoveryFlush != null && afterRecoveryFlush.coldPending().empty()
                                && Math.abs(recoveryTotal - 5000.0D) < 1e-3D,
                        "Recoverable worker-failure flush must save pending-only chunk without promoting to coldPending: actual="
                                + recoveryTotal);
                // Add a 1000 J sentinel so checkpointForSave must actually execute (proving onChunkLoad cleared unloadFlushedChunks)
                // without duplicating the earlier recovery flush.
                PendingHeatCheckpoint.Builder sentinelBuilder = new PendingHeatCheckpoint.Builder(1);
                sentinelBuilder.add(airAbove.above(2).asLong(), (byte) 2, -1, gameTick, gameTick, 1000.0D);
                input.physicalSourcesForTest().restorePendingCheckpoint(sentinelBuilder.build(gameTick), gameTick, 1800.0D);
                MinecraftThermalInput.checkpointForSave(level, chunk);
                DormantChunkThermalState afterNextSave = MinecraftThermalInput.dormantState(chunk);
                double savedTotal = afterNextSave == null ? 0.0D : totalPendingJoules(afterNextSave.pending());
                helper.assertTrue(Math.abs(savedTotal - 6000.0D) < 1e-3D,
                        "Next save after onChunkLoad and recovery flush must run and keep live pending once: actual=" + savedTotal);

                // Shutdown flush (preserveAsCold=true) must preserve pending-only chunks as coldPending.
                input.flushAllSectionsForTest(gameTick, true);
                DormantChunkThermalState afterCloseFlush = MinecraftThermalInput.dormantState(chunk);
                double closeColdTotal = afterCloseFlush == null ? 0.0D : totalPendingJoules(afterCloseFlush.coldPending());
                helper.assertTrue(Math.abs(closeColdTotal - 6000.0D) < 1e-3D,
                        "Shutdown flush must preserve pending-only chunk into coldPending: actual=" + closeColdTotal);
                helper.succeed();
            });
        });
    }

    @GameTest(template = TEMPLATE, batch = "stage2_retire_unsaved", timeoutTicks = 200)
    public static void retirementFlushMarksCleanChunkUnsaved(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = alignedOrigin(helper);
        buildSealedCampfireRoom(level, origin);
        BlockPos fire = origin.offset(2, 1, 2);

        helper.runAfterDelay(65, () -> {
            MinecraftThermalInput input = MinecraftThermalInput.active(level);
            helper.assertTrue(input != null, "Thermal runtime must be active");
            whenWorkerIdle(helper, input, 30, () -> {
                LevelChunk chunk = level.getChunkAt(fire);
                long sectionKey = SectionPos.asLong(fire.getX() >> 4, fire.getY() >> 4, fire.getZ() >> 4);
                long allocated = input.fieldForTest().allocatedBricks(sectionKey);
                helper.assertTrue(allocated != 0L, "Heated room section must have resident bricks");

                MinecraftThermalInput.setDormantState(chunk, null);
                chunk.setUnsaved(false);
                input.residencyForTest().flushDroppingBricksToDormant(sectionKey, allocated, level.getGameTime());
                DormantChunkThermalState retired = MinecraftThermalInput.dormantState(chunk);
                helper.assertTrue(chunk.isUnsaved() && retired != null && !retired.isEmpty(),
                        "Retirement flush of warm resident bricks must store dormant state and mark clean chunk unsaved");
                helper.succeed();
            });
        });
    }

    @GameTest(template = TEMPLATE, batch = "stage2_unload_inflight", timeoutTicks = 200)
    public static void unloadDuringInFlightCutDoesNotDoublePendingHeatOnReload(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = alignedOrigin(helper);
        buildSealedCampfireRoom(level, origin);
        BlockPos fire = origin.offset(2, 1, 2);
        BlockPos airPos = fire.above();

        helper.runAfterDelay(65, () -> {
            MinecraftThermalInput input = MinecraftThermalInput.active(level);
            helper.assertTrue(input != null, "Thermal runtime must be active");
            TiledThermalField field = input.fieldForTest();
            ThermalSourceRegistry sources = input.physicalSourcesForTest();
            LevelChunk chunk = level.getChunkAt(fire);
            long chunkKey = chunk.getPos().toLong();
            long gameTick = level.getGameTime();

            // 1. Commit path + reload-before-settlement capture must not double joules.
            sources.discardPendingForChunk(chunkKey);
            double injectedJ = 15000.0D;
            PendingHeatCheckpoint.Builder builder = new PendingHeatCheckpoint.Builder(1);
            builder.add(airPos.asLong(), (byte) 0, -1, gameTick, gameTick, injectedJ);
            sources.restorePendingCheckpoint(builder.build(gameTick), gameTick, 1800.0D);

            ThermalSourceRegistry.CutStep commitStep = sources.prepareCut(99001L, gameTick, gameTick + 1L, field);
            int targetSlot = findPositionSlot(commitStep, airPos.asLong());
            helper.assertTrue(targetSlot >= 0, "CutStep must include the pending air record");
            commitStep.defer(targetSlot, injectedJ);

            PendingHeatCheckpoint savedAtUnload = sources.capturePendingForChunk(chunkKey, gameTick, commitStep);
            double savedJ = totalPendingJoules(savedAtUnload);
            helper.assertTrue(savedJ >= injectedJ - 1e-3D, "Unload checkpoint must capture in-flight joules: " + savedJ);

            commitStep.markChunkUnloaded(chunkKey);
            sources.discardPendingForChunk(chunkKey);

            // Reload and flush again BEFORE commitStep settles: capturePendingForChunk must not add in-flight joules twice.
            sources.restorePendingCheckpoint(savedAtUnload, gameTick, 1800.0D);
            PendingHeatCheckpoint secondCapture = sources.capturePendingForChunk(chunkKey, gameTick, commitStep);
            double secondCaptureJ = totalPendingJoules(secondCapture);
            helper.assertTrue(Math.abs(secondCaptureJ - savedJ) < 1e-3D,
                    "Second capture after reload before settlement must not double in-flight joules: expected="
                            + savedJ + ", actual=" + secondCaptureJ);

            commitStep.commit();
            double afterCommit = sources.pendingTotalJoulesForChunk(chunkKey);
            helper.assertTrue(Math.abs(afterCommit - savedJ) < 1e-3D,
                    "Committed cut must not re-add deferred joules for unloaded chunk: expected="
                            + savedJ + ", actual=" + afterCommit);

            // 2. Cancel path must also skip chunks unloaded during the cut.
            sources.discardPendingForChunk(chunkKey);
            sources.restorePendingCheckpoint(builder.build(gameTick), gameTick, 1800.0D);
            ThermalSourceRegistry.CutStep cancelStep = sources.prepareCut(99002L, gameTick, gameTick + 1L, field);
            helper.assertTrue(findPositionSlot(cancelStep, airPos.asLong()) >= 0,
                    "Cancel CutStep must include the pending air record");
            cancelStep.markChunkUnloaded(chunkKey);
            sources.discardPendingForChunk(chunkKey);
            cancelStep.cancel();
            double afterCancel = sources.pendingTotalJoulesForChunk(chunkKey);
            helper.assertTrue(afterCancel < 1e-6D,
                    "Cancelled cut must not re-add joules for unloaded chunk: " + afterCancel);
            helper.succeed();
        });
    }

    @AfterBatch(batch = "stage2_edit_shrink")
    public static void cleanUpEditShrink(ServerLevel level) {
        cleanUpEditShrink.run();
    }

    @GameTest(template = TEMPLATE, batch = "stage2_edit_shrink", timeoutTicks = 280)
    public static void editDuringMaintainShrinkKeepsTrackerAndFieldAligned(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        // A fresh runtime has no sections of earlier tests waiting for retirement.
        MinecraftThermalInput.closeActiveLevel(level);
        BlockPos origin = alignedOrigin(helper);
        NaturalClimatePin.pin(level, origin, PINNED_NATURAL_C);
        // Any other block change in the section would defer the shrink again.
        int oldRandomTickSpeed = level.getGameRules().getInt(GameRules.RULE_RANDOMTICKING);
        level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(0, level.getServer());
        cleanUpEditShrink = () -> {
            NaturalClimatePin.release(level);
            level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(oldRandomTickSpeed, level.getServer());
        };
        BlockPos sectionOrigin = new BlockPos(origin.getX() & ~15, origin.getY() & ~15, origin.getZ() & ~15);
        ThermalBehaviorSupport.closeTerrain(level, sectionOrigin, 16, 16, 16);
        // The cold brick needs one air block that the test can warm:
        level.setBlockAndUpdate(sectionOrigin.offset(13, 5, 13), Blocks.AIR.defaultBlockState());
        buildSealedCampfireRoom(level, origin);
        BlockPos fire = origin.offset(2, 1, 2);

        helper.runAfterDelay(65, () -> {
            MinecraftThermalInput input = MinecraftThermalInput.active(level);
            helper.assertTrue(input != null, "Thermal runtime must be active");
            TiledThermalField field = input.fieldForTest();
            SectionResidencyManager residency = input.residencyForTest();
            ThermalSourceRegistry sources = input.physicalSourcesForTest();

            // Extinguish the campfire and wait until the worker is genuinely idle before mutating.
            level.setBlockAndUpdate(fire, Blocks.AIR.defaultBlockState());
            long sec = SectionPos.asLong(fire.getX() >> 4, fire.getY() >> 4, fire.getZ() >> 4);
            long coldBrickBit = 1L << 31;
            long keepBrickBit = 1L << ((fire.getX() & 15) / 4 + (fire.getZ() & 15) / 4 * 4 + (fire.getY() & 15) / 4 * 16);
            whenWorkerIdle(helper, input, 30, () -> {
                residency.ensureBricksResident(sec, coldBrickBit, level.getGameTime(), false);
                BlockPos editPos = origin.offset(2, 2, 2);

                helper.runAfterDelay(25, () -> whenWorkerIdle(helper, input, 30, () -> {
                    long tick = level.getGameTime();
                    long allocated = field.allocatedBricks(sec);
                    helper.assertTrue((allocated & coldBrickBit) != 0L && (allocated & keepBrickBit) != 0L,
                            "Expected the cold brick and the campfire brick resident before shrink test: "
                                    + Long.toHexString(allocated));
                    helper.assertTrue(!field.hasPendingGeometryChange(sec),
                            "Tile should have clean geometry after cut commit before edit");

                    // A pass over the warm brick starts its cooldown from zero.
                    field.restoreIdleAirBricks(sec, coldBrickBit, (brick, cell, naturalC) -> naturalC + 20.0D, false);
                    residency.maintain(sources, tick);
                    helper.assertTrue(!field.hasPendingGeometryChange(sec), "Only the block edit below may defer the shrink");

                    // 1. Partial shrink case: one brick warm, all others (including coldBrickBit) cold, plus a pending block edit.
                    field.restoreIdleAirBricks(sec, allocated & ~keepBrickBit, (brick, cell, naturalC) -> naturalC, false);
                    field.restoreIdleAirBricks(sec, keepBrickBit, (brick, cell, naturalC) -> naturalC + 20.0D, false);
                    TiledThermalField.ResidencyAnalysis preAnalysis = new TiledThermalField.ResidencyAnalysis();
                    field.analyzeSectionResidency(sec, 0.5D, 0.2D, preAnalysis);
                    helper.assertTrue((preAnalysis.activeOrPhaseMask & coldBrickBit) == 0L,
                            "Cold brick must be below EXIT_C so shrink branch is genuinely eligible");

                    LevelChunk chunk = level.getChunkAt(fire);
                    MinecraftThermalInput.setDormantState(chunk, null);
                    level.setBlockAndUpdate(editPos, Blocks.OAK_PLANKS.defaultBlockState());
                    residency.maintain(sources, tick);
                    residency.maintain(sources, tick + 1L);
                    residency.maintain(sources, tick + 2L);

                    ThermalSectionTracker tracker = residency.tracker(sec);
                    long fieldAllocated = field.allocatedBricks(sec);
                    helper.assertTrue(tracker != null, "Section tracker must remain attached when shrink is deferred");
                    helper.assertTrue((fieldAllocated & coldBrickBit) != 0L,
                            "Tile with pending geometry change must defer shrink until next cut");
                    helper.assertTrue(tracker.residentBricks() == fieldAllocated,
                            "Tracker residentBricks must match field allocatedBricks after edit during shrink: tracker="
                                    + Long.toHexString(tracker.residentBricks()) + ", field=" + Long.toHexString(fieldAllocated));
                    helper.assertTrue(MinecraftThermalInput.dormantState(chunk) == null,
                            "Deferred shrink must not flush dropping bricks to dormant before shrink runs");

                    // 2. After the next real cut commits geometry, shrink must succeed without another cooldown and keep tracker aligned.
                    whenGeometryCommitted(helper, input, sec, 60, () -> {
                        long postTick = level.getGameTime();
                        long currentAllocated = field.allocatedBricks(sec);
                        field.restoreIdleAirBricks(sec, currentAllocated & ~keepBrickBit, (brick, cell, naturalC) -> naturalC, false);
                        field.restoreIdleAirBricks(sec, keepBrickBit, (brick, cell, naturalC) -> naturalC + 20.0D, false);
                        // A restarted cooldown would need more than this one pass.
                        residency.maintain(sources, postTick);
                        long postAllocated = field.allocatedBricks(sec);
                        ThermalSectionTracker postTracker = residency.tracker(sec);
                        helper.assertTrue((postAllocated & coldBrickBit) == 0L,
                                "Cold brick must shrink once geometry change has committed");
                        helper.assertTrue(postTracker != null && postTracker.residentBricks() == postAllocated,
                                "Tracker residentBricks must match field allocatedBricks after post-commit shrink");
                        helper.succeed();
                    });
                }));
            });
        });
    }

    @GameTest(template = TEMPLATE, batch = "stage2_overbudget_natural", timeoutTicks = 100)
    public static void overBudgetMaterialOnlySectionUsesCachedNaturalNotZero(GameTestHelper helper) {
        MinecraftThermalProfiles.Snapshot profiles = MinecraftThermalProfiles.prepare();
        int stoneStateId = Block.BLOCK_STATE_REGISTRY.getId(Blocks.STONE.defaultBlockState());
        int stoneSig = profiles.states().signatureId(Blocks.STONE.defaultBlockState());
        int stoneProfileId = profiles.signatures().materialProfileId(stoneSig);
        MaterialThermalLaw stoneLaw = profiles.materials().profileOrNull(stoneProfileId).thermalLaw();

        double coldNaturalC = -30.0D;
        double warmStoneC = 20.0D;
        int warmPosition = 0;

        int[] signatures = new int[4096];
        double[] enthalpies = new double[4096];
        byte[] branches = new byte[4096];
        Arrays.fill(signatures, stoneSig);
        Arrays.fill(enthalpies, stoneLaw.enthalpyAtTemperature(coldNaturalC));
        enthalpies[warmPosition] = stoneLaw.enthalpyAtTemperature(warmStoneC);

        MaterialSectionState.CaptureScratch scratch = new MaterialSectionState.CaptureScratch();
        MaterialSectionState captured = MaterialSectionState.captureCells(
                signatures, enthalpies, branches, 100L, profiles.signatures(), profiles.materials(), scratch);

        DormantChunkThermalState state = new DormantChunkThermalState(0, 2);
        state.captureNatural(0, 100L, coldNaturalC);
        state.captureNatural(1, 100L, coldNaturalC);
        state.replaceMaterials(0, captured);
        state.replaceMaterials(1, captured);

        CompoundTag encoded = new CompoundTag();
        state.encode(encoded);
        DormantChunkThermalState decoded = DormantChunkThermalState.decode(encoded, 0, 2);
        helper.assertTrue(decoded != null, "Encoded over-budget state must decode");
        MaterialSectionState decodedMaterials = decoded.materials(0);
        helper.assertTrue(decodedMaterials != null && decodedMaterials.size() < 4096,
                "Over-budget material section must be compacted");
        MaterialSample sample = new MaterialSample();
        DormantChunkThermalState.MaterialRead read = decoded.readMaterial(0, warmPosition, stoneStateId, sample);
        helper.assertTrue(read == DormantChunkThermalState.MaterialRead.MATCH,
                "Warm stone record (+20 C vs -30 C natural) must survive compaction over -30 C natural records");

        // Re-encode the decoded material-only state (and a copyForCapture clone) without re-calling captureNatural.
        DormantChunkThermalState copied = decoded.copyForCapture();
        copied.replaceMaterials(0, captured);
        CompoundTag reencoded = new CompoundTag();
        copied.encode(reencoded);
        var sections = reencoded.getCompound("FrostedHeartThermal").getList("sections", net.minecraft.nbt.Tag.TAG_COMPOUND);
        helper.assertTrue(sections.size() == 2 && sections.getCompound(0).getDouble("natural_c") == coldNaturalC,
                "A material-only section must not replace its saved natural with zero");
        DormantChunkThermalState redecoded = DormantChunkThermalState.decode(reencoded, 0, 2);
        helper.assertTrue(redecoded != null, "Re-encoded over-budget state must decode");
        DormantChunkThermalState.MaterialRead reread = redecoded.readMaterial(0, warmPosition, stoneStateId, sample);
        helper.assertTrue(reread == DormantChunkThermalState.MaterialRead.MATCH,
                "Decoded and copied material-only section must retain cached natural across re-encode compaction");
        helper.succeed();
    }

    @GameTest(template = TEMPLATE, batch = "stage2_summary_parity", timeoutTicks = 240)
    public static void workerResidencySummaryMatchesDirectScanInLiveWorld(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = alignedOrigin(helper);
        buildSealedCampfireRoom(level, origin);
        BlockPos fire = origin.offset(2, 1, 2);

        helper.runAfterDelay(80, () -> {
            MinecraftThermalInput input = MinecraftThermalInput.active(level);
            helper.assertTrue(input != null, "Thermal runtime must be active");
            TiledThermalField field = input.fieldForTest();
            long sec = SectionPos.asLong(fire.getX() >> 4, fire.getY() >> 4, fire.getZ() >> 4);
            whenSummaryValid(helper, input, sec, 40, () -> {
                double maxDep = field.sectionMaxDepartureC(sec);
                helper.assertTrue(maxDep > 2.0D,
                        "Heated room must have non-trivial departure for summary parity check: " + maxDep);

                TiledThermalField.ResidencyAnalysis summary = new TiledThermalField.ResidencyAnalysis();
                TiledThermalField.ResidencyAnalysis direct = new TiledThermalField.ResidencyAnalysis();
                double[] thresholds = {0.5D, 2.0D, 6.0D};
                for (double enterC : thresholds) {
                    helper.assertTrue(field.analyzeSectionResidency(sec, enterC, 0.2D, summary),
                            "Summary residency analysis failed at enterC=" + enterC);
                    helper.assertTrue(field.analyzeSectionResidencyDirect(sec, enterC, 0.2D, direct),
                            "Direct residency analysis failed at enterC=" + enterC);
                    helper.assertTrue(summary.activeOrPhaseMask != 0L,
                            "Heated room must have non-zero activeOrPhaseMask");
                    helper.assertTrue(summary.allocatedMask == direct.allocatedMask
                                    && summary.activeOrPhaseMask == direct.activeOrPhaseMask
                                    && summary.expandBrickMask == direct.expandBrickMask,
                            "Summary masks must match direct scan at enterC=" + enterC);
                    for (int brick = 0; brick < 64; brick++) {
                        helper.assertTrue(summary.expandFaceMasks[brick] == direct.expandFaceMasks[brick],
                                "Summary face mask must match direct scan at enterC=" + enterC + ", brick=" + brick);
                    }
                }
                helper.succeed();
            });
        });
    }

    @GameTest(template = TEMPLATE, batch = "stage2_source_indexing", timeoutTicks = 240)
    public static void sourceIndexingHandlesFacesSameEmissionEditsAndBrokenEmitters(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = alignedOrigin(helper);
        buildSealedCampfireRoom(level, origin);
        BlockPos fire = origin.offset(2, 1, 2);
        BlockPos furnacePos = origin.offset(1, 1, 2);

        BlockState litNorth = Blocks.FURNACE.defaultBlockState()
                .setValue(FurnaceBlock.FACING, Direction.NORTH)
                .setValue(FurnaceBlock.LIT, true);
        BlockState litSouth = litNorth.setValue(FurnaceBlock.FACING, Direction.SOUTH);
        level.setBlockAndUpdate(furnacePos, litNorth);

        helper.runAfterDelay(65, () -> {
            MinecraftThermalInput input = MinecraftThermalInput.active(level);
            helper.assertTrue(input != null, "Thermal runtime must be active");
            ThermalSourceRegistry sources = input.physicalSourcesForTest();
            TiledThermalField field = input.fieldForTest();
            SectionResidencyManager residency = input.residencyForTest();
            long chunkKey = level.getChunkAt(fire).getPos().toLong();
            long gameTick = level.getGameTime();

            // 1. Faces 0 and 8 at the same position must not collide in ChunkPendingBucket.recordKey.
            sources.discardPendingForChunk(chunkKey);
            PendingHeatCheckpoint.Builder faceBuilder = new PendingHeatCheckpoint.Builder(2);
            faceBuilder.add(fire.above().asLong(), (byte) 0, -1, gameTick, gameTick, 100.0D);
            faceBuilder.add(fire.above().asLong(), (byte) 8, -1, gameTick, gameTick, 200.0D);
            sources.restorePendingCheckpoint(faceBuilder.build(gameTick), gameTick, 1800.0D);
            PendingHeatCheckpoint capturedFaces = sources.capturePendingForChunk(chunkKey, gameTick, null);
            helper.assertTrue(capturedFaces.size() == 2,
                    "Distinct checkpoint faces 0 and 8 must not alias in ChunkPendingBucket: size=" + capturedFaces.size());

            // 2. Same-emission furnace rotation must refresh cachedSourceStateId so heat is dispatched, not dropped.
            level.setBlockAndUpdate(furnacePos, litSouth);
            whenWorkerIdle(helper, input, 30, () -> {
                long tick = level.getGameTime();
                residency.maintain(sources, tick);
                ThermalSourceRegistry.CutStep step = sources.prepareCut(99003L, tick, tick + 2L, field);
                int furnaceSlot = findPositionSlot(step, furnacePos.asLong());
                helper.assertTrue(furnaceSlot >= 0,
                        "Rotated lit furnace must dispatch SOURCE_MATERIAL heat with refreshed cachedSourceStateId");
                helper.assertTrue(step.materialStateId(furnaceSlot) == Block.BLOCK_STATE_REGISTRY.getId(litSouth),
                        "Dispatched furnace record must carry the updated blockstate id");
                step.commit();

                // 2b. Consecutive steady-state cuts with active emitters must not bump seedRevision.
                sources.discardPendingForChunk(chunkKey);
                long steadyRev0 = sources.seedRevision();
                ThermalSourceRegistry.CutStep steady1 = sources.prepareCut(990031L, tick + 2L, tick + 3L, field);
                steady1.commit();
                long steadyRev1 = sources.seedRevision();
                ThermalSourceRegistry.CutStep steady2 = sources.prepareCut(990032L, tick + 3L, tick + 4L, field);
                steady2.commit();
                long steadyRev2 = sources.seedRevision();
                helper.assertTrue(steady1.size() > 0 && steady2.size() > 0,
                        "Steady-state cuts with active emitters must dispatch heat");
                helper.assertTrue(steadyRev0 == steadyRev1 && steadyRev1 == steadyRev2,
                        "Steady-state cuts with empty pending queue must not invalidate seedRevision: "
                                + steadyRev0 + " -> " + steadyRev1 + " -> " + steadyRev2);

                // Wait 5 ticks so gameTime advances past tick + 4L, then extinguish and break cleanly.
                helper.runAfterDelay(5, () -> whenWorkerIdle(helper, input, 30, () -> {
                    long laterTick = level.getGameTime();
                    // 3. Extinguishing a lit furnace must deliver its final partial-cut heat into the unlit body.
                    sources.discardPendingForChunk(chunkKey);
                    BlockState unlitSouth = litSouth.setValue(FurnaceBlock.LIT, false);
                    level.setBlockAndUpdate(furnacePos, unlitSouth);
                    residency.maintain(sources, laterTick);
                    ThermalSourceRegistry.CutStep extinguishStep = sources.prepareCut(99004L, laterTick, laterTick + 1L, field);
                    int unlitSlot = findPositionSlot(extinguishStep, furnacePos.asLong());
                    helper.assertTrue(unlitSlot >= 0,
                            "Extinguished furnace must dispatch its final partial-cut heat into the unlit body");
                    helper.assertTrue(extinguishStep.materialStateId(unlitSlot) == Block.BLOCK_STATE_REGISTRY.getId(unlitSouth),
                            "Extinguished furnace final slice must carry the unlit blockstate id");
                    extinguishStep.cancel();

                    // 4. Breaking a lit campfire must drop its real removeInternal pending record and bump seedRevision.
                    sources.discardPendingForChunk(chunkKey);
                    level.setBlockAndUpdate(fire, Blocks.AIR.defaultBlockState());
                    residency.maintain(sources, laterTick + 1L);
                    ThermalSourceRegistry.CutStep afterBreak = sources.prepareCut(99005L, laterTick + 1L, laterTick + 2L, field);
                    helper.assertTrue(findPositionSlot(afterBreak, fire.asLong()) < 0,
                            "Broken campfire air cell must not dispatch a SOURCE_MATERIAL record");
                    PendingHeatCheckpoint remainingAfterBreak = sources.capturePendingForChunk(chunkKey, laterTick + 1L, null);
                    for (int i = 0; i < remainingAfterBreak.size(); i++) {
                        helper.assertTrue(!(remainingAfterBreak.position(i) == fire.asLong() && remainingAfterBreak.face(i) < 0),
                                "Broken campfire SOURCE_MATERIAL record must be dropped, not kept pending");
                    }
                    afterBreak.cancel();

                    // Also verify explicit stale material record at broken air cell is dropped and bumps seedRevision.
                    sources.discardPendingForChunk(chunkKey);
                    PendingHeatCheckpoint.Builder staleBuilder = new PendingHeatCheckpoint.Builder(1);
                    staleBuilder.add(fire.asLong(), (byte) -1, Block.BLOCK_STATE_REGISTRY.getId(Blocks.CAMPFIRE.defaultBlockState()),
                            laterTick + 1L, laterTick + 1L, 500.0D);
                    sources.restorePendingCheckpoint(staleBuilder.build(laterTick + 1L), laterTick + 1L, 1800.0D);
                    long seedRevBeforeDrop = sources.seedRevision();
                    ThermalSourceRegistry.CutStep dropStep = sources.prepareCut(99006L, laterTick + 1L, laterTick + 2L, field);
                    dropStep.cancel();
                    helper.assertTrue(sources.pendingTotalJoulesForChunk(chunkKey) < 1e-6D,
                            "Stale SOURCE_MATERIAL record on broken air cell must be dropped, not pinned forever");
                    helper.assertTrue(sources.seedRevision() != seedRevBeforeDrop,
                            "Dropping stale pending records in prepareCut must bump seedRevision");

                    // 5. Merging sub-1 J pending records across the 1.0 J seed threshold must bump seedRevision.
                    sources.discardPendingForChunk(chunkKey);
                    long revBeforeSmall = sources.seedRevision();
                    PendingHeatCheckpoint.Builder smallA = new PendingHeatCheckpoint.Builder(1);
                    smallA.add(fire.above(2).asLong(), (byte) 0, -1, laterTick + 1L, laterTick + 1L, 0.5D);
                    sources.restorePendingCheckpoint(smallA.build(laterTick + 1L), laterTick + 1L, 1800.0D);
                    long revAfterSmallA = sources.seedRevision();
                    PendingHeatCheckpoint.Builder smallB = new PendingHeatCheckpoint.Builder(1);
                    smallB.add(fire.above(2).asLong(), (byte) 0, -1, laterTick + 1L, laterTick + 1L, 0.6D);
                    sources.restorePendingCheckpoint(smallB.build(laterTick + 1L), laterTick + 1L, 1800.0D);
                    long revAfterCross = sources.seedRevision();
                    helper.assertTrue(revAfterSmallA == revBeforeSmall && revAfterCross != revAfterSmallA,
                            "Crossing 1.0 J pending seed threshold must bump seedRevision: "
                                    + revBeforeSmall + " -> " + revAfterSmallA + " -> " + revAfterCross);
                    helper.succeed();
                }));
            });
        });
    }

    private static void whenWorkerIdle(GameTestHelper helper, MinecraftThermalInput input, int remainingAttempts, Runnable action) {
        if (input.workerIdleForTest()) {
            action.run();
            return;
        }
        helper.assertTrue(remainingAttempts > 0, "Thermal worker did not become idle in time");
        helper.runAfterDelay(1, () -> whenWorkerIdle(helper, input, remainingAttempts - 1, action));
    }

    private static void whenGeometryCommitted(
            GameTestHelper helper, MinecraftThermalInput input, long sec, int remainingAttempts, Runnable action) {
        if (input.workerIdleForTest() && !input.fieldForTest().hasPendingGeometryChange(sec)) {
            action.run();
            return;
        }
        helper.assertTrue(remainingAttempts > 0, "Geometry change must clear after subsequent cut commit");
        helper.runAfterDelay(1, () -> whenGeometryCommitted(helper, input, sec, remainingAttempts - 1, action));
    }

    private static void whenSummaryValid(
            GameTestHelper helper, MinecraftThermalInput input, long sec, int remainingAttempts, Runnable action) {
        if (input.workerIdleForTest() && input.fieldForTest().hasSection(sec) && input.fieldForTest().hasValidResidencySummary(sec)) {
            action.run();
            return;
        }
        helper.assertTrue(remainingAttempts > 0, "Committed live section did not reach a valid worker residency summary");
        helper.runAfterDelay(1, () -> whenSummaryValid(helper, input, sec, remainingAttempts - 1, action));
    }

    private static int findPositionSlot(ThermalSourceRegistry.CutStep step, long posKey) {
        for (int i = 0; i < step.size(); i++) {
            if (step.position(i) == posKey) {
                return i;
            }
        }
        return -1;
    }

    private static BlockPos alignedOrigin(GameTestHelper helper) {
        BlockPos base = helper.absolutePos(BlockPos.ZERO);
        return new BlockPos((base.getX() & ~15) + 2, base.getY() + 1, (base.getZ() & ~15) + 2);
    }

    private static void buildSealedCampfireRoom(ServerLevel level, BlockPos origin) {
        for (int x = 0; x <= 4; x++) {
            for (int y = 0; y <= 3; y++) {
                for (int z = 0; z <= 4; z++) {
                    boolean shell = x == 0 || x == 4 || y == 0 || y == 3 || z == 0 || z == 4;
                    level.setBlockAndUpdate(origin.offset(x, y, z),
                            shell ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
                }
            }
        }
        BlockPos fire = origin.offset(2, 1, 2);
        level.setBlockAndUpdate(fire, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true));
        BlockEntity entity = level.getBlockEntity(fire);
        if (entity != null) {
            entity.getCapability(ForgeCapabilities.ITEM_HANDLER).ifPresent(handler ->
                    handler.insertItem(0, new ItemStack(Items.COAL, 8), false));
            if (entity instanceof ICampfireExtra campfire && campfire.getLifeTime() <= 0) {
                campfire.setLifeTime(12000);
            }
        }
    }

    private static double totalPendingJoules(PendingHeatCheckpoint checkpoint) {
        double total = 0.0D;
        for (int i = 0; i < checkpoint.size(); i++) {
            total += checkpoint.energyJ(i);
        }
        return total;
    }
}
