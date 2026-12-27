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
import com.teammoeg.frostedheart.content.climate.block.IcicleBlock;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialThermalLaw;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.MaterialSectionState;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftThermalProfiles;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.ThermalMemoryBudget;
import com.teammoeg.frostedheart.content.climate.thermal.solver.TiledThermalField;
import com.teammoeg.frostedheart.content.climate.thermal.source.ThermalHeatStep;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("frostedheart_icicle")
@PrefixGameTestTemplate(false)
public final class IcicleThermalGameTests {
    @GameTest(template = "phase0a_empty", batch = "icicle_worker_cycle", timeoutTicks = 80)
    public static void phaseReceiptConsumesBudgetThroughRealWorkerMigration(GameTestHelper helper) {
        var level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        var anchor = helper.absolutePos(new BlockPos(4, 12, 4));
        var origin = new BlockPos(anchor.getX() & ~3, anchor.getY() & ~3, anchor.getZ() & ~3);
        for (int x = 0; x < 4; x++) {
            for (int y = 0; y < 4; y++) {
                for (int z = 0; z < 4; z++) {
                    level.setBlockAndUpdate(origin.offset(x, y, z), Blocks.STONE.defaultBlockState());
                }
            }
        }
        BlockPos source = origin.offset(1, 2, 1);
        BlockState icicle = FHBlocks.ICICLE.get().defaultBlockState();
        level.setBlockAndUpdate(source, icicle);
        level.setBlockAndUpdate(source.east(), Blocks.AIR.defaultBlockState());

        MinecraftThermalProfiles.Snapshot profiles = MinecraftThermalProfiles.prepare();
        ThermalMemoryBudget budget = new ThermalMemoryBudget(8L * 1024L * 1024L);
        try (TiledThermalField field = new TiledThermalField(budget, profiles.signatures(),
                profiles.materials(), 1500.0D, 0.0D, 0.0D, 4, 0L)) {
            long section = SectionPos.asLong(origin);
            int brick = ((origin.getX() & 15) >>> 2)
                    | (((origin.getZ() & 15) >>> 2) << 2)
                    | (((origin.getY() & 15) >>> 2) << 4);
            int[] captured = new int[4096];
            int stoneSig = profiles.states().signatureId(Blocks.STONE.defaultBlockState());
            int airSig = profiles.states().signatureId(Blocks.AIR.defaultBlockState());
            int icicleSig = profiles.states().signatureId(icicle);
            Arrays.fill(captured, stoneSig);
            captured[cellOf(source)] = icicleSig;
            captured[cellOf(source.east())] = airSig;

            MaterialThermalLaw.Transition edge = MinecraftThermalProfiles.materialLaw(icicle).heating();
            helper.assertTrue(field.admit(section, captured, 1L << brick, edge.transitionTemperatureC()),
                    "tile must admit");
            double latentBudget = edge.targetEnthalpyJ() - edge.sourceEnthalpyJ();
            int generation = field.currentMaterialGeneration(source.asLong());

            SingleHeatStep step1 = new SingleHeatStep(1L, 0L, 1L, source.asLong(), generation, latentBudget * 2.0D);
            helper.assertTrue(field.begin(step1), "first step must begin");
            helper.assertTrue(field.advance(Long.MAX_VALUE), "first step must complete");
            helper.assertTrue(field.commit(), "first step must commit");
            near(helper, latentBudget, latentBudget * 2.0D - step1.deferred, "heat stops at one latent endpoint");

            int[] completedCount = {0};
            field.collectCompletedPhaseRequests((pos, secKey, gen, profId, stateId, branch, targetId, enthalpyJ, seq) -> {
                if (pos == source.asLong()) {
                    completedCount[0]++;
                }
            });
            helper.assertTrue(completedCount[0] == 1, "one completed material request");

            double ledger = field.externalEnergyJ();
            BlockState receipt = icicle.cycle(IcicleBlock.MELT_CYCLE);
            int receiptSig = profiles.states().signatureId(receipt);
            helper.assertTrue(field.changeCell(source.asLong(), receiptSig, TiledThermalField.Change.GAMEPLAY),
                    "gameplay migration must stage on field");

            SingleHeatStep step2 = new SingleHeatStep(2L, 1L, 2L, source.asLong(), generation, 0.0D);
            helper.assertTrue(field.begin(step2), "migration step must begin");
            helper.assertTrue(field.advance(Long.MAX_VALUE), "migration step must complete");
            helper.assertTrue(field.commit(), "migration step must commit");

            TiledThermalField.Sample sample = new TiledThermalField.Sample();
            helper.assertTrue(field.read(source.asLong(), true, sample), "migrated icicle must be readable");
            near(helper, edge.sourceEnthalpyJ(), sample.enthalpyJ(),
                    "existing material migration consumes the paid latent interval");
            near(helper, latentBudget, field.externalEnergyJ() - ledger,
                    "phase work exported through existing energy ledger");

            TiledThermalField.SectionSnapshot snapshot = new TiledThermalField.SectionSnapshot();
            helper.assertTrue(field.snapshotAccepted(section, snapshot), "snapshot must succeed");
            MaterialSectionState saved = MaterialSectionState.captureCells(
                    snapshot.signatures, snapshot.enthalpyJ, snapshot.branches, snapshot.sampleTick,
                    profiles.signatures(), profiles.materials(), new MaterialSectionState.CaptureScratch());
            helper.assertTrue(saved != null, "completed cycle produces a coherent material checkpoint");
            int index = saved.find(cellOf(source));
            helper.assertTrue(index >= 0, "icicle record must exist in checkpoint");
            near(helper, edge.sourceEnthalpyJ(), saved.enthalpyJ(index), "checkpoint contains consumed progress");

            int nextGeneration = field.currentMaterialGeneration(source.asLong());
            SingleHeatStep step3 = new SingleHeatStep(3L, 2L, 3L, source.asLong(), nextGeneration, latentBudget / 2.0D);
            helper.assertTrue(field.begin(step3), "half-budget step must begin");
            helper.assertTrue(field.advance(Long.MAX_VALUE), "half-budget step must complete");
            helper.assertTrue(field.commit(), "half-budget step must commit");
            near(helper, 0.0D, step3.deferred, "source can absorb another interval");

            completedCount[0] = 0;
            field.collectCompletedPhaseRequests((pos, secKey, gen, profId, stateId, branch, targetId, enthalpyJ, seq) -> {
                if (pos == source.asLong()) {
                    completedCount[0]++;
                }
            });
            helper.assertTrue(completedCount[0] == 0, "half another budget cannot trigger another shortening");
        }
        helper.succeed();
    }

    private static int cellOf(BlockPos pos) {
        return (pos.getX() & 15) | ((pos.getZ() & 15) << 4) | ((pos.getY() & 15) << 8);
    }

    private static void near(GameTestHelper helper, double expected, double actual, String message) {
        helper.assertTrue(Math.abs(expected - actual) <= 1e-6 * Math.max(1.0D, Math.abs(expected)),
                message + ": " + actual);
    }

    private static final class SingleHeatStep implements ThermalHeatStep {
        private final long sequence;
        private final long fromTick;
        private final long toTick;
        private final long position;
        private final int generation;
        private final double joules;
        double deferred;

        SingleHeatStep(long sequence, long fromTick, long toTick, long position, int generation, double joules) {
            this.sequence = sequence;
            this.fromTick = fromTick;
            this.toTick = toTick;
            this.position = position;
            this.generation = generation;
            this.joules = joules;
        }

        @Override public long sequence() { return sequence; }
        @Override public long fromTick() { return fromTick; }
        @Override public long toTick() { return toTick; }
        @Override public int size() { return joules == 0.0D ? 0 : 1; }
        @Override public long position(int slot) { return position; }
        @Override public int materialGeneration(int slot) { return generation; }
        @Override public int face(int slot) { return -1; }
        @Override public double joules(int slot) { return joules; }
        @Override public double pendingJoules(int slot) { return 0.0D; }
        @Override public void defer(int slot, double amount) { deferred += amount; }
        @Override public void commit() { }
        @Override public void cancel() { }
    }
}
