/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.AirBackingMeter;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.AirRouteValidity;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.BlockBrickLayout;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.PagePublication;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.ThermalBrickCellLayout;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.ThermalCellArena;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.ThermalPageHandle;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.ThermalMemoryBudget;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.message.ResolvedGeometryBatch;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.message.ThermalInputBatch;
import com.teammoeg.frostedheart.content.climate.thermal.source.ThermalSourceLedger;
import com.teammoeg.frostedheart.content.climate.thermal.solver.PhaseTransitionRuntime;
import com.teammoeg.frostedheart.content.climate.thermal.solver.ThermalSolver;
import com.teammoeg.frostedheart.content.climate.thermal.source.SpatialSourceIngress;
import com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.WorkerPhysicalSourceBindings;
import com.teammoeg.frostedheart.content.climate.thermal.topology.WorkerPageStore;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("frostedheart_geometry_backing")
@PrefixGameTestTemplate(false)
public final class ThermalGeometryBackingGameTests {
    /** Independent installed union for checking the consolidated reconciliation after each physical cut. */
    private static long referenceInventory(ThermalMaterialBehaviorGameTests.Simulation sim) {
        try (var meter = new AirBackingMeter(true)) {
            SpatialSourceIngress ingress = ThermalLoadedWorldGameTests.read(sim.engine, "sourceIngress");
            WorkerPhysicalSourceBindings bindings = ThermalLoadedWorldGameTests.read(sim.engine, "sourceBindings");
            ThermalSolver solver = ThermalLoadedWorldGameTests.read(sim.engine, "solver");
            ThermalSourceLedger sources = ThermalLoadedWorldGameTests.read(sim.engine, "sources");
            WorkerPageStore pages = ThermalLoadedWorldGameTests.read(sim.engine, "pages");
            PhaseTransitionRuntime phases = ThermalLoadedWorldGameTests.read(sim.engine, "phases");
            ingress.recordBacking(meter); sim.query.recordAirLayoutBacking(meter);
            sim.arena.recordBacking(meter); solver.recordBacking(meter); sources.recordBacking(meter); pages.recordBacking(meter);
            bindings.recordBacking(meter); phases.recordBacking(meter);
            return meter.bytes();
        }
    }

    /** A previous publication can share all, some, or only the route witnesses of the current Bricks. */
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void retainedPublicationPairChargesTheSameUnion(GameTestHelper helper) {
        var witness = new AirRouteValidity(new ThermalPageHandle[0], new long[0]);
        var validity = new AirRouteValidity[64]; validity[0] = validity[63] = witness;
        var plain = new BlockBrickLayout(new byte[64], new long[] {-1L}, 1, 0);
        var routed = plain.withAirRoutes(1L | Long.MIN_VALUE, new long[64], validity);
        var shared = new PagePublication.Brick(0, 1, null, plain, 1, true);
        var cells = PagePublication.EMPTY.copyBricks(); cells[0] = cells[1] = cells[63] = shared;
        var first = PagePublication.owned(0, 1, 1, cells);
        var edits = first.copyBricks(); edits[1] = new PagePublication.Brick(0, 1, null, routed, 1, true);
        edits[63] = new PagePublication.Brick(0, 1, null, plain, 1, true);
        var second = PagePublication.owned(0, 2, 2, edits);
        for (boolean summaries : new boolean[] {false, true}) {
            for (var previous : new PagePublication[] {null, first, first.withIdentities(2, 2), second, PagePublication.EMPTY}) {
                try (var expected = new AirBackingMeter(summaries); var actual = new AirBackingMeter(summaries)) {
                    witness.recordBacking(expected); witness.recordBacking(actual);
                    first.recordBacking(expected);
                    if (previous != null) previous.recordBacking(expected);
                    first.recordBackingWithPrevious(actual, previous);
                    if (previous != null) previous.recordBackingWithPrevious(actual, first);
                    helper.assertTrue(expected.bytes() == actual.bytes() && expected.entries() == actual.entries(),
                            "Every shared and distinct backing identity must remain charged exactly once");
                }
            }
        }
        helper.succeed();
    }

    /** The column generation and lookup generation can survive independently in the same inventory. */
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void sourceLedgerGroupsMatchIndividualArrays(GameTestHelper helper) throws ReflectiveOperationException {
        var grow = ThermalSourceLedger.class.getDeclaredMethod("ensureStorageCapacity", int.class);
        var rehash = ThermalSourceLedger.class.getDeclaredMethod("rehash", int.class);
        grow.setAccessible(true);
        rehash.setAccessible(true);
        for (int capacity : new int[] {0, 1, 8, 64, 65, 2049}) {
            try (var ledger = new ThermalSourceLedger(0, capacity, 4, 8192);
                    var summary = new AirBackingMeter(true); var detail = new AirBackingMeter(false)) {
                for (int step = 0; step < 4; step++) {
                    if (step == 1) grow.invoke(ledger, Math.max(2, capacity + 1));
                    if (step == 2) {
                        long[] keys = ThermalLoadedWorldGameTests.read(ledger, "tableSourceIds");
                        rehash.invoke(ledger, keys.length * 2);
                    }
                    ledger.recordBacking(summary);
                    ledger.recordBacking(detail);
                    helper.assertTrue(summary.bytes() == detail.bytes(), "Ledger bytes at capacity " + capacity + ", step " + step);
                    helper.assertTrue(summary.entries() == 2 + Math.min(step, 2), "Only distinct generations are charged");
                }
            }
        }
        helper.succeed();
    }

    /** Old and grown column generations can be visited in the same inventory. */
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void arenaColumnSummaryFollowsPhysicalCapacity(GameTestHelper helper) {
        long emptySummary, emptyDetail;
        var empty = new ThermalCellArena(0);
        try (var summary = new AirBackingMeter(true); var detail = new AirBackingMeter(false)) {
            empty.recordStorageBacking(summary); empty.recordStorageBacking(detail);
            emptySummary = summary.bytes(); emptyDetail = detail.bytes();
        }
        for (int capacity : new int[] {1, 63, 64, 65, 4095, 4096, 4097}) {
            var arena = new ThermalCellArena(capacity);
            try (var summary = new AirBackingMeter(true); var detail = new AirBackingMeter(false)) {
                arena.recordStorageBacking(summary); arena.recordStorageBacking(detail);
                helper.assertTrue(summary.bytes() - emptySummary == detail.bytes() - emptyDetail,
                        "Column totals agree across slot and occupancy mask boundaries");
                if (capacity == 1) {
                    var cells = new ThermalBrickCellLayout(); cells.reset(0, 64, 0);
                    cells.addMaterialCell(0, 64, 0, 100, 0); cells.addMaterialCell(1, 64, 0, 100, 0);
                    helper.assertTrue(arena.stageBrickCells(0, 1, cells, 0, 0, 8) != null, "Grow the arena");
                    arena.recordStorageBacking(summary); arena.recordStorageBacking(detail);
                    long both = summary.bytes(); arena.recordStorageBacking(summary);
                    helper.assertTrue(both == summary.bytes() && both - emptySummary == detail.bytes() - emptyDetail,
                            "Each distinct storage generation is counted once");
                }
            }
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "fixed_geometry_backing", timeoutTicks = 600)
    public static void repeatedLocalEditsStayChargedWithoutRepeatedDimensionInventories(GameTestHelper helper) throws Exception {
        var level = helper.getLevel(); var origin = new BlockPos(565248, 192, 565248); var wall = origin.offset(1, 1, 1);
        var expansion = origin.east(64);
        level.setChunkForced(origin.getX() >> 4, origin.getZ() >> 4, true);
        level.setChunkForced(expansion.getX() >> 4, expansion.getZ() >> 4, true);
        for (int x = 0; x < 4; x++) for (int y = 0; y < 4; y++) for (int z = 0; z < 4; z++)
            for (var base : new BlockPos[] {origin, expansion}) level.setBlockAndUpdate(base.offset(x, y, z), Blocks.AIR.defaultBlockState());
        MinecraftThermalInput.closeActiveLevel(level);
        try (var simulation = new ThermalMaterialBehaviorGameTests.Simulation(helper, origin, 4, 4, 4, 0, false)) {
            var completion = simulation.engine.getClass().getDeclaredMethod("completionCapacityBytes"); completion.setAccessible(true);
            long initialRuns = runs(simulation), maximumConservativeBytes = 0;
            for (int edit = 0; edit < 6; edit++) {
                var next = (edit % 2 == 0 ? Blocks.STONE : Blocks.AIR).defaultBlockState();
                simulation.publish(simulation.change(wall, next, ResolvedGeometryBatch.MaterialChanges.REPLACE), ThermalInputBatch.NO_PHASE_ACKS);
                long required = referenceInventory(simulation) + (long) completion.invoke(simulation.engine);
                ThermalMemoryBudget.Reservation retained = ThermalLoadedWorldGameTests.read(simulation.engine, "airReservation");
                helper.assertTrue(retained.bytes() >= required, "Every installed value, previous publication and shared witness stays charged before reconciliation; required="
                        + required + ",charged=" + retained.bytes());
                maximumConservativeBytes = Math.max(maximumConservativeBytes, retained.bytes() - required);
                helper.assertTrue(simulation.fixed.acceptedTick() == 0, "Geometry accounting does not introduce a physical catch-up step");
            }
            long editInventories = runs(simulation) - initialRuns;
            var page = new com.teammoeg.frostedheart.content.climate.thermal.mesh.ThermalPageHandle(net.minecraft.core.SectionPos.asLong(expansion), 1);
            byte[] sky = new byte[256]; java.util.Arrays.fill(sky, (byte) 16);
            var admission = new ThermalInputBatch.PageAdmission(page, 0, 1, 1,
                    simulation.capture.captureBricks(page.sectionKey(), null, simulation.capture.unresolvedPage(), 1), 0, sky, null, null);
            long beforePressureRuns = runs(simulation);
            try (var occupied = simulation.budget.tryReserve(simulation.budget.limitBytes() - simulation.budget.usedBytes() - 2048)) {
                helper.assertTrue(occupied != null, "Apply real optional-admission pressure while small handoffs await reconciliation");
                simulation.engine.offerInput(new com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.message.ThermalInputEnvelope(
                        new ThermalInputBatch(1, ++simulation.sequence, 0, new ThermalInputBatch.PageAdmission[] {admission},
                                ThermalInputBatch.NO_RETIREMENTS, ThermalInputBatch.NO_RESIDENCY_UPDATES, ResolvedGeometryBatch.EMPTY,
                                ThermalInputBatch.NO_ENVIRONMENT_UPDATES, ThermalInputBatch.NO_PHASE_ACKS, Double.NaN),
                        new com.teammoeg.frostedheart.content.climate.thermal.source.SpatialSourceTimeline.Window[0]));
                for (int round = 0; round < 256 && simulation.engine.hasReadyWork(); round++) {
                    simulation.engine.processWorkRound(); while (simulation.engine.pollWorkCompletion() != null) { }
                }
                helper.assertTrue(!simulation.engine.hasReadyWork() && !simulation.fixed.hasSection(page.sectionKey()),
                        "After one pressure reconciliation the genuinely full admission waits without repeatedly cancelling/restarting its candidate");
                helper.assertTrue(runs(simulation) - beforePressureRuns == 1, "Capacity pressure reconciles the pending handoffs exactly once");
            }
            simulation.publish(ResolvedGeometryBatch.EMPTY, ThermalInputBatch.NO_PHASE_ACKS);
            helper.assertTrue(simulation.fixed.hasSection(page.sectionKey()), "A real capacity release resumes the same spatial admission");
            long beforeIntervalRuns = runs(simulation);
            simulation.tick = 20; simulation.publish(ResolvedGeometryBatch.EMPTY, ThermalInputBatch.NO_PHASE_ACKS);
            for (int round = 0; round < 256 && simulation.engine.hasReadyWork(); round++) {
                simulation.engine.processWorkRound(); while (simulation.engine.pollWorkCompletion() != null) { }
            }
            long afterIntervalRuns = runs(simulation) - initialRuns;
            long required = referenceInventory(simulation) + (long) completion.invoke(simulation.engine);
            ThermalMemoryBudget.Reservation retained = ThermalLoadedWorldGameTests.read(simulation.engine, "airReservation");
            helper.assertTrue(retained.bytes() >= required, "Interval reconciliation preserves the complete retained union");
            FHMain.LOGGER.info("THERMAL_GEOMETRY_BACKING,localEdits=6,editInventories={},afterIntervalInventories={},maximumConservativeBytes={},chargedBytes={},unionBytes={},acceptedTick={},pressureInventory=1,waitingAdmissionResumed=true",
                    editInventories, afterIntervalRuns, maximumConservativeBytes, retained.bytes(), required, simulation.fixed.acceptedTick());
            helper.assertTrue(editInventories <= 1, "Six small edits must not rescan the whole dimension six times; actual=" + editInventories);
            helper.assertTrue(runs(simulation) - beforeIntervalRuns == 1,
                    "The next physical interval reconciles accumulated ownership once");
        } finally {
            MinecraftThermalInput.closeActiveLevel(level);
            level.setChunkForced(origin.getX() >> 4, origin.getZ() >> 4, false);
            level.setChunkForced(expansion.getX() >> 4, expansion.getZ() >> 4, false);
        }
        helper.succeed();
    }

    private static long runs(ThermalMaterialBehaviorGameTests.Simulation simulation) {
        return ThermalLoadedWorldGameTests.<Long>read(simulation.engine, "backingInventoryRuns");
    }
}
