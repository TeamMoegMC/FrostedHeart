/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.content.climate.thermal.solver;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.climate.data.StateTransitionData;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.BlockBrickLayout;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.BlockFace;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialBoundaryRegistry;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialThermalLaw;
import com.teammoeg.frostedheart.content.climate.thermal.source.AirMixingRegion;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.AirFieldCheckpoint;
import com.teammoeg.frostedheart.content.climate.thermal.profile.ThermalSignatureTable;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftThermalProfiles;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.ThermalMemoryBudget;
import com.teammoeg.frostedheart.content.climate.thermal.source.SpatialEnergyBanks;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Ownership checks for the fixed-space core under production integration. */
@GameTestHolder("frostedheart_tiled_thermal")
@PrefixGameTestTemplate(false)
public final class TiledThermalFieldGameTests {
    /** Boost-only rows must keep air passage routing scalar and use the strongest facing solid boost once. */
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void solidBoostAndAirFaceOverridesAreIndependent(GameTestHelper helper) {
        var law = MaterialThermalLaw.sensible(5400);
        int stone = 1, boostOnly = 2, both = 3;
        var registry = new MaterialBoundaryRegistry(List.of(
                new MaterialBoundaryRegistry.Profile(stone, 1.4, 10, law),
                new MaterialBoundaryRegistry.Profile(boostOnly, 1.4, 10, law),
                new MaterialBoundaryRegistry.Profile(both, 1.4, 10, law)),
                Map.of(both, Map.of(BlockFace.NEGATIVE_Y, 5.0, BlockFace.POSITIVE_X, 0.0)),
                Map.of(boostOnly, Map.of(BlockFace.POSITIVE_Y, 3.0), both, Map.of(BlockFace.NEGATIVE_Y, 2.0)));
        helper.assertTrue(!registry.hasDirectionalFaces(boostOnly), "a solid boost alone keeps air routes scalar");
        helper.assertTrue(registry.hasDirectionalFaces(both), "an air face override requires direction");
        near(helper, 10, registry.fullFaceConductance(stone, stone, 1), "ordinary solid pair");
        near(helper, 30, registry.fullFaceConductance(boostOnly, stone, 1), "boost-only upper face");
        near(helper, 20, registry.fullFaceConductance(boostOnly, both, 1), "larger of the facing boosts");
        near(helper, 10, registry.fullFaceConductance(both, boostOnly, 1), "reversed pair uses opposite faces");
        near(helper, 1.4, registry.fullFaceConductance(boostOnly, 0, 1), "air above the boosted face");
        near(helper, 5, registry.fullFaceConductance(0, both, 1), "air below the overridden face");
        near(helper, 0, registry.fullFaceConductance(both, stone, 0), "insulating face override");
        helper.succeed();
    }

    /** Exact arguments, adjacent doubles and evicted entries keep the reference relaxation bits. */
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void repeatedMaterialRelaxationMatchesDirectEvaluation(GameTestHelper helper) {
        var result = new ThermalExchangeKernel.MutableMaterialPairResult();
        double[] arguments = {0.0, -0.0, Double.MIN_VALUE, 1e-12, 0.125, Math.nextUp(0.125), 1, 1e6};
        for (int pass = 0; pass < 2; pass++) {
            for (double x : arguments) {
                for (int i = 0; i < 2; i++) {
                    helper.assertTrue(Double.doubleToRawLongBits(result.relaxation(x))
                                    == Double.doubleToRawLongBits(-Math.expm1(-x)),
                            "material relaxation must reproduce the exact exponent at " + x);
                }
            }
            for (int i = 0; i < 128; i++) result.relaxation(i * 0.03125);
        }
        helper.succeed();
    }

    /** Precomputed air exchange weights must reproduce the generic pair calculation. */
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void equalAirPairWeightsMatchTheGenericKernel(GameTestHelper helper) {
        var generic = new ThermalExchangeKernel.MutablePairResult();
        var prepared = new ThermalExchangeKernel.MutablePairResult();
        for (double capacity : new double[] {0.125, 1199.75, 1600}) {
            double inverse = 1 / capacity;
            for (double seconds : new double[] {0.025, 0.475, 0.5})
                for (double conductance : new double[] {0.01, 4, 10, 16, 9.12345, Double.MAX_VALUE, Double.POSITIVE_INFINITY}) {
                    double weight = ThermalExchangeKernel.equalCapacityPairWeight(capacity, inverse, conductance, seconds);
                    for (double first : new double[] {-6400.25, 0, 8125.75, Double.MAX_VALUE}) {
                        double second = -136.5;
                        var expected = ThermalExchangeKernel.exchangePairWithInverseInto(first, capacity, inverse,
                                second, capacity, inverse, conductance, seconds, generic);
                        var actual = ThermalExchangeKernel.applyPairWeight(first, second, first * inverse,
                                second * inverse, weight, prepared);
                        helper.assertTrue(expected == actual
                                        && Double.doubleToLongBits(generic.enthalpyAJ()) == Double.doubleToLongBits(prepared.enthalpyAJ())
                                        && Double.doubleToLongBits(generic.enthalpyBJ()) == Double.doubleToLongBits(prepared.enthalpyBJ()),
                                "Equal-capacity faces must deliver identical signed joules and status");
                    }
                }
        }
        helper.succeed();
    }

    /** Twelve isolated pairs share a cut and its coefficient cache. Each world face touches both air and solid. */
    @GameTest(template = "phase0a_empty", batch = "directional_material_faces")
    public static void worldFacesUseOpposingMaterialValues(GameTestHelper helper) throws Exception {
        var cache = StateTransitionData.class.getDeclaredField("cache");
        cache.setAccessible(true);
        @SuppressWarnings("unchecked") var old = (Map<BlockState, StateTransitionData>) cache.get(null);
        var stone = StateTransitionData.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"block":{"Name":"minecraft:stone"},"conductance_w_per_k":1.4,
                 "face_conductance_w_per_k":{"west":0,"east":2,"down":3,"up":4,"north":5,"south":6}}
                """)).result().orElseThrow();
        var cobble = StateTransitionData.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString("""
                {"block":{"Name":"minecraft:cobblestone"},"face_conductance_w_per_k":{"down":9}}
                """)).result().orElseThrow();
        var roundTrip = StateTransitionData.CODEC.encodeStart(JsonOps.INSTANCE, stone)
                .flatMap(json -> StateTransitionData.CODEC.parse(JsonOps.INSTANCE, json));
        helper.assertTrue(roundTrip.result().orElseThrow().equals(stone), "directional recipe round-trip");
        try {
            var definitions = new HashMap<>(old);
            definitions.put(stone.block(), stone);
            definitions.put(cobble.block(), cobble);
            cache.set(null, Map.copyOf(definitions));
            MinecraftThermalProfiles.invalidate();
            var profiles = MinecraftThermalProfiles.prepare();
            int stoneSignature = profiles.states().signatureId(stone.block());
            int solid = profiles.states().signatureId(cobble.block());
            int air = profiles.states().signatureId(Blocks.AIR.defaultBlockState());
            int[] geometry = new int[4096];
            Arrays.fill(geometry, ThermalSignatureTable.UNRESOLVED);
            double[] initial = new double[4096];
            var sides = new Direction[]{Direction.WEST, Direction.EAST, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH};
            double[] g = {0, 2, 3, 4, 5, 6};
            var centers = new BlockPos[12];
            var stoneLaw = MinecraftThermalProfiles.materialLaw(stone.block());
            var solidLaw = MinecraftThermalProfiles.materialLaw(cobble.block());
            for (int pair = 0; pair < centers.length; pair++) {
                var center = centers[pair] = new BlockPos(1 + 4 * (pair % 4), 5, 1 + 4 * (pair / 4));
                geometry[packedCell(center)] = stoneSignature;
                geometry[packedCell(center.relative(sides[pair % 6]))] = pair < 6 ? air : solid;
                initial[packedCell(center)] = stoneLaw.enthalpyAtTemperature(100);
            }
            var budget = new ThermalMemoryBudget(2L << 20);
            try (var banks = new SpatialEnergyBanks(budget, 4, 4, 0); var field = field(budget, profiles, 1)) {
                helper.assertTrue(field.admit(0L, geometry, -1L, 0), "admit isolated faces");
                step(field, banks, 0);
                helper.assertTrue(field.restoreValues(0L, initial, new byte[4096]), "install hot stone");
                step(field, banks, 20);
                var sample = new TiledThermalField.Sample();
                for (int pair = 0; pair < centers.length; pair++) {
                    int face = pair % 6;
                    boolean otherSolid = pair >= 6;
                    double partner = sides[face] == Direction.UP ? 9 : 10;
                    double conductance = otherSolid ? 2 * g[face] * partner / (g[face] + partner) : g[face];
                    double capacity = otherSolid ? solidLaw.capacityJPerK() : profiles.tuning().airHeatCapacityJPerBlockK();
                    double slope = 1 / stoneLaw.capacityJPerK() + 1 / capacity;
                    double expected = 100 * -Math.expm1(-conductance * slope) / slope;
                    helper.assertTrue(field.read(centers[pair].relative(sides[face]).asLong(), otherSolid, sample), "read partner");
                    near(helper, expected, sample.enthalpyJ(), "received joules at " + sides[face] + ", solid=" + otherSolid);
                    helper.assertTrue(field.read(centers[pair].asLong(), true, sample), "read hot stone");
                    near(helper, initial[packedCell(centers[pair])] - expected, sample.enthalpyJ(), "source joules after exchange");
                }
            }
        } finally {
            cache.set(null, old);
            MinecraftThermalProfiles.invalidate();
        }
        helper.succeed();
    }

    /** Checks the shared solid-contact scale through the real registry, including the farmland recipe. */
    @GameTest(template = "phase0a_empty")
    public static void allMaterialFamiliesUseTheStoneContactScale(GameTestHelper helper) {
        var profiles = MinecraftThermalProfiles.prepare();
        Map<Block, Double> baseValues = Map.ofEntries(
                Map.entry(Blocks.WHITE_WOOL, 0.12), Map.entry(Blocks.WHEAT, 2.5), Map.entry(Blocks.SUGAR_CANE, 2.5), Map.entry(Blocks.OAK_PLANKS, 0.45),
                Map.entry(Blocks.CAMPFIRE, 1.5), Map.entry(Blocks.DIRT, 1.0), Map.entry(Blocks.STONE, 1.4),
                Map.entry(Blocks.STONE_BRICKS, 1.4), Map.entry(Blocks.GLASS, 0.7), Map.entry(Blocks.IRON_BLOCK, 6.0),
                Map.entry(Blocks.CACTUS, 1.0), Map.entry(Blocks.FARMLAND, 1.5));
        for (var entry : baseValues.entrySet()) {
            int signature = profiles.states().signatureId(entry.getKey().defaultBlockState());
            int body = profiles.signatures().materialProfileId(signature);
            double base = entry.getValue();
            var materials = profiles.materials();
            near(helper, base, materials.contactConductance(body, 0, 1, 0), "air at " + entry.getKey());
            near(helper, base * 50 / 7, materials.contactConductance(body, body, 1, 0), "solid at " + entry.getKey());
        }
        helper.succeed();
    }

    /** Checks real compiled profiles and the first second of an isolated whole-face rock contact. */
    @GameTest(template = "phase0a_empty")
    public static void stonePairTransfersHeatAtTenWattsPerKelvin(GameTestHelper helper) {
        var profiles = MinecraftThermalProfiles.prepare();
        var stone = Blocks.STONE.defaultBlockState();
        int signature = profiles.states().signatureId(stone);
        int body = profiles.signatures().materialProfileId(signature);
        int ore = profiles.signatures().materialProfileId(profiles.states().signatureId(Blocks.COPPER_ORE.defaultBlockState()));
        var materials = profiles.materials();
        double contact = materials.contactConductance(body, body, 1, 0);
        near(helper, 10, contact, "two full stone faces");
        near(helper, 10, materials.contactConductance(body, ore, 1, 0), "stone and copper ore");
        near(helper, 5, materials.contactConductance(body, ore, .5, 0), "half the contact area");
        near(helper, 1.4, materials.contactConductance(body, 0, 1, 0), "stone exposed to air");
        near(helper, 1.4, materials.contactConductance(0, body, 1, 0), "air exposed to stone");
        var hot = new BlockPos(2, 2, 2);
        var cold = hot.east();
        int[] geometry = new int[4096];
        Arrays.fill(geometry, ThermalSignatureTable.UNRESOLVED);
        geometry[packedCell(hot)] = geometry[packedCell(cold)] = signature;
        double[] initial = new double[4096];
        initial[packedCell(hot)] = 20 * 5400;
        var budget = new ThermalMemoryBudget(2L << 20);
        try (var banks = new SpatialEnergyBanks(budget, 4, 4, 0); var field = field(budget, profiles, 1)) {
            advanceSeededSection(helper, field, banks, geometry, initial);
            var sample = new TiledThermalField.Sample();
            helper.assertTrue(field.read(cold.asLong(), true, sample), "read cold stone");
            near(helper, 54000 * -Math.expm1(-20.0 / 5400), sample.enthalpyJ(), "heat reaching stone in one second");
        }
        helper.succeed();
    }

    /** A single burner/rock interface transfers 600 W initially at a 20 K difference. */
    @GameTest(template = "phase0a_empty")
    public static void steamBurnerTopTransfersHeatIntoStone(GameTestHelper helper) {
        var profiles = MinecraftThermalProfiles.prepare();
        var burner = com.teammoeg.steampowered.registrate.SPBlocks.CAST_IRON_BURNER.get().defaultBlockState();
        var stone = Blocks.STONE.defaultBlockState();
        var hot = new BlockPos(2, 2, 2);
        var cold = hot.above();
        int[] geometry = new int[4096];
        Arrays.fill(geometry, ThermalSignatureTable.UNRESOLVED);
        geometry[packedCell(hot)] = profiles.states().signatureId(burner);
        geometry[packedCell(cold)] = profiles.states().signatureId(stone);
        double[] initial = new double[4096];
        initial[packedCell(hot)] = 20 * 5400;
        var budget = new ThermalMemoryBudget(2L << 20);
        try (var banks = new SpatialEnergyBanks(budget, 4, 4, 0); var field = field(budget, profiles, 1)) {
            advanceSeededSection(helper, field, banks, geometry, initial);
            var sample = new TiledThermalField.Sample();
            helper.assertTrue(field.read(cold.asLong(), true, sample), "read heated stone");
            double stoneJ = sample.enthalpyJ();
            near(helper, 54000 * -Math.expm1(-60.0 / 5400), stoneJ, "stone heat at 30 W/K");
            helper.assertTrue(field.read(hot.asLong(), true, sample), "read cooled burner");
            near(helper, initial[packedCell(hot)], sample.enthalpyJ() + stoneJ, "conserved interface heat");
        }
        helper.succeed();
    }

    /** Publishes an isolated section, seeds its starting enthalpy, and advances it by one second. */
    private static void advanceSeededSection(GameTestHelper helper, TiledThermalField field, SpatialEnergyBanks banks,
            int[] geometry, double[] initial) {
        helper.assertTrue(field.admit(0L, geometry, -1L, 0), "admit the test section");
        step(field, banks, 0);
        helper.assertTrue(field.restoreValues(0L, initial, new byte[4096]), "restore initial enthalpy");
        step(field, banks, 20);
    }

    private static int packedCell(BlockPos pos) {
        return pos.getX() | pos.getZ() << 4 | pos.getY() << 8;
    }

    /** Reopening a previously airless Brick restores vertical air mixing, including edits made while frozen. */
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void reopeningAirlessBrickRestoresBuoyancy(GameTestHelper helper) {
        var profiles = MinecraftThermalProfiles.prepare();
        int air = profiles.states().signatureId(Blocks.AIR.defaultBlockState());
        int stone = profiles.states().signatureId(Blocks.STONE.defaultBlockState());
        BlockPos lower = new BlockPos(12, 13, 12), upper = lower.above();
        double reference = 0;
        for (var layout : new String[]{"air", "stone", "frozen stone"}) {
            var budget = new ThermalMemoryBudget(2L << 20);
            try (var banks = new SpatialEnergyBanks(budget, 4, 4, 0); var field = field(budget, profiles, 1)) {
                int[] geometry = new int[4096];
                Arrays.fill(geometry, ThermalSignatureTable.UNRESOLVED);
                int initial = layout.equals("air") ? air : stone;
                geometry[packedCell(lower)] = geometry[packedCell(upper)] = initial;
                helper.assertTrue(field.admit(0, geometry, 1L << 63, 0), "admit sparse corner Brick");
                step(field, banks, 20);
                if (initial == stone) {
                    boolean frozen = layout.equals("frozen stone");
                    if (frozen) helper.assertTrue(field.freeze(0), "freeze solid Brick");
                    for (var pos : new BlockPos[]{lower, upper}) {
                        helper.assertTrue(field.changeCell(pos.asLong(), air, TiledThermalField.Change.REPLACEMENT), "open air passage");
                    }
                    if (frozen) helper.assertTrue(field.thaw(0, 0, 10), "thaw edited Brick");
                }
                step(field, banks, 20);
                double[] heat = new double[4096];
                heat[packedCell(lower)] = 12000;
                helper.assertTrue(field.restoreValues(0, heat, new byte[4096]), "heat the lower air cell");
                step(field, banks, 40);
                var sample = new TiledThermalField.Sample();
                helper.assertTrue(field.read(upper.asLong(), false, sample) && sample.enthalpyJ() > 0, "upper air receives heat");
                if (initial == air) reference = sample.enthalpyJ();
                else helper.assertTrue(sample.enthalpyJ() == reference, "edited and initially open air exchange identical joules");
            }
        }
        helper.succeed();
    }

    /** Check both directions at the 1 K thresholds, including source mixing and a Section boundary. */
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void verticalAirBandsFollowTheFacingPair(GameTestHelper helper) {
        var profiles = MinecraftThermalProfiles.prepare();
        for (double difference : new double[]{-20, -1, -.99, 0, .99, 1, 20}) {
            for (int mixedEnds = 0; mixedEnds <= 2; mixedEnds++) {
                checkAirFace(helper, profiles, Direction.UP, difference, mixedEnds);
                checkAirFace(helper, profiles, Direction.EAST, difference, mixedEnds);
            }
        }
        helper.succeed();
    }

    private static void checkAirFace(GameTestHelper helper, MinecraftThermalProfiles.Snapshot profiles,
            Direction direction, double difference, int mixedEnds) {
        var budget = new ThermalMemoryBudget(2L << 20);
        double capacity = 1200, conductance = 96;
        var first = direction == Direction.UP ? new BlockPos(0, 15, 0) : new BlockPos(15, 0, 0);
        var positions = new BlockPos[]{first, first.relative(direction)};
        var outlet = mixedEnds == 1 ? first.relative(direction.getOpposite(), AirMixingRegion.RADIUS) : first;
        int air = profiles.states().signatureId(Blocks.AIR.defaultBlockState());
        double[] joules = {difference * capacity, 0};
        try (var banks = new SpatialEnergyBanks(budget, 4, 4, 0);
                var field = new TiledThermalField(budget, profiles.signatures(), profiles.materials(), capacity, conductance, 0, 2, 0)) {
            for (var pos : positions) {
                var local = new BlockPos(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
                int brick = (local.getX() >> 2) | (local.getZ() >> 2) << 2 | (local.getY() >> 2) << 4;
                int[] cells = new int[4096];
                Arrays.fill(cells, ThermalSignatureTable.UNRESOLVED);
                cells[packedCell(local)] = air;
                long section = SectionPos.asLong(pos);
                helper.assertTrue(field.admit(section, cells, 1L << brick, 0), "admit isolated face endpoint");
                var mixing = new AirMixingRegion();
                mixing.reset(pos.getX() & ~3, pos.getY() & ~3, pos.getZ() & ~3);
                if (mixedEnds > 0) mixing.include(outlet.getX(), outlet.getY(), outlet.getZ());
                helper.assertTrue(field.replaceMixing(section, brick, mixing), "install outlet coverage");
            }
            step(field, banks, 0);
            double[] energy = new double[4096];
            energy[packedCell(first)] = joules[0];
            helper.assertTrue(field.restoreValues(0, energy, new byte[4096]), "set starting temperature");
            var sample = new TiledThermalField.Sample();
            int tick = 0;
            for (int ticks : new int[]{20, 20, 4, 40}) {
                for (int half = 0; half < 2; half++) {
                    double delta = (joules[0] - joules[1]) / capacity;
                    double factor = 1;
                    if (direction == Direction.UP && delta >= 1) factor = 2;
                    if (direction == Direction.UP && delta <= -1) factor = .5;
                    double g = conductance * (1 + 1.5 * mixedEnds) * factor;
                    double transfer = capacity / 2 * -Math.expm1(-2 * g / capacity * ticks / 40.0) * delta;
                    joules[0] -= transfer;
                    joules[1] += transfer;
                }
                tick += ticks;
                step(field, banks, tick);
                for (int i = 0; i < positions.length; i++) {
                    helper.assertTrue(field.read(positions[i].asLong(), false, sample), "read air endpoint");
                    near(helper, joules[i], sample.enthalpyJ(), "air face " + direction + ", initial K=" + difference + ", mixed=" + mixedEnds);
                }
            }
        }
    }

    /** Each face transfers the expected heat between an isolated warm stove and cold stone. */
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void ironStoveHeatsStoneOnAllFacesDuringFixedStep(GameTestHelper helper) {
        var profiles = MinecraftThermalProfiles.prepare();
        var stove = FHBlocks.IRON_ROOM_STOVE.get().defaultBlockState();
        var stone = Blocks.STONE.defaultBlockState();
        int stoveSignature = profiles.states().signatureId(stove);
        int stoneSignature = profiles.states().signatureId(stone);
        var stoveLaw = MinecraftThermalProfiles.materialLaw(stove);
        var stoneLaw = MinecraftThermalProfiles.materialLaw(stone);
        var sides = Direction.values();
        var stonePositions = new BlockPos[sides.length];
        int[] geometry = new int[4096];
        Arrays.fill(geometry, ThermalSignatureTable.UNRESOLVED);
        double[] initial = new double[4096];
        for (int i = 0; i < sides.length; i++) {
            var center = new BlockPos(2 + 4 * (i % 3), 5, 2 + 4 * (i / 3));
            stonePositions[i] = center.relative(sides[i]);
            geometry[packedCell(center)] = stoveSignature;
            geometry[packedCell(stonePositions[i])] = stoneSignature;
            initial[packedCell(center)] = stoveLaw.enthalpyAtTemperature(100);
        }
        var budget = new ThermalMemoryBudget(2L << 20);
        try (var banks = new SpatialEnergyBanks(budget, 4, 4, 0); var field = field(budget, profiles, 1)) {
            advanceSeededSection(helper, field, banks, geometry, initial);
            double stoveFace = 6.0 * 50 / 7;
            double g = 2 * stoveFace * 10 / (stoveFace + 10);
            double slope = 1 / stoveLaw.capacityJPerK() + 1 / stoneLaw.capacityJPerK();
            double expected = 100 * -Math.expm1(-g * slope) / slope;
            var sample = new TiledThermalField.Sample();
            for (int i = 0; i < sides.length; i++) {
                helper.assertTrue(field.read(stonePositions[i].asLong(), true, sample), "read stone on " + sides[i]);
                near(helper, expected, sample.enthalpyJ(), "heat on " + sides[i]);
            }
        }
        helper.succeed();
    }

    /** Changing the physical duration must refresh material contact coefficients even across Tile boundaries. */
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void materialFacesMatchEachHalfStepAcrossDurationChanges(GameTestHelper helper) {
        var profiles = MinecraftThermalProfiles.prepare();
        var bottom = Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        int bottomId = profiles.states().signatureId(bottom);
        var signatures = profiles.signatures();
        int topId = profiles.states().signatureId(bottom.setValue(SlabBlock.TYPE, SlabType.TOP));
        int stone = profiles.states().signatureId(Blocks.STONE.defaultBlockState());
        int granite = profiles.states().signatureId(Blocks.GRANITE.defaultBlockState());
        helper.assertTrue(signatures.contactClass(stone) == signatures.contactClass(granite),
                "Distinct full rock states with identical thermal profiles can reuse all three coefficients");
        helper.assertTrue(signatures.contactClass(bottomId) != signatures.contactClass(topId),
                "Opposing slabs of the same material need distinct contact classes");
        int[] neighbours = {profiles.states().signatureId(Blocks.AIR.defaultBlockState()),
                profiles.states().signatureId(Blocks.STONE.defaultBlockState()), bottomId,
                profiles.states().signatureId(bottom.setValue(SlabBlock.TYPE, SlabType.TOP))};
        var first = profiles.materials().profileOrNull(profiles.signatures().materialProfileId(bottomId));
        for (int neighbour : neighbours) {
            var budget = new ThermalMemoryBudget(2L << 20);
            boolean air = profiles.signatures().isAir(neighbour);
            var second = profiles.materials().profileOrNull(profiles.signatures().materialProfileId(neighbour));
            var secondLaw = air ? MaterialThermalLaw.sensible(profiles.tuning().airHeatCapacityJPerBlockK()) : second.thermalLaw();
            double g = first.faceConductanceWPerK();
            if (!air) {
                double area = profiles.signatures().contactFraction(bottomId, neighbour, BlockFace.POSITIVE_X.ordinal());
                g = first.solidFaceConductanceWPerK();
                double otherG = second.solidFaceConductanceWPerK();
                g = area * 2 * g * otherG / (g + otherG);
            }
            int[] left = new int[4096], right = new int[4096];
            Arrays.fill(left, ThermalSignatureTable.UNRESOLVED); Arrays.fill(right, ThermalSignatureTable.UNRESOLVED);
            left[15] = bottomId; right[0] = neighbour;
            var a = new BlockPos(15, 0, 0); var b = a.east();
            long sectionA = SectionPos.asLong(a), sectionB = SectionPos.asLong(b);
            try (var banks = new SpatialEnergyBanks(budget, 4, 4, 0); var field = field(budget, profiles, 2)) {
                helper.assertTrue(field.admit(sectionA, left, 1L << 3, -11.5) && field.admit(sectionB, right, 1, 3.25), "Admit one contact");
                step(field, banks, 0);
                double firstJ = first.thermalLaw().enthalpyAtTemperature(-23.5), secondJ = secondLaw.enthalpyAtTemperature(15);
                double[] energy = new double[4096]; byte[] branches = new byte[4096];
                energy[15] = firstJ; helper.assertTrue(field.restoreValues(sectionA, energy, branches), "Restore first body");
                energy[0] = secondJ; helper.assertTrue(field.restoreValues(sectionB, energy, branches), "Restore second body");
                var pair = new ThermalExchangeKernel.MutableMaterialPairResult(); var sample = new TiledThermalField.Sample();
                long tick = 0, updates = field.pairUpdates();
                for (int duration : new int[] {1, 19, 19, 0, 1, 12}) {
                    for (int half = 0; half < 2; half++) {
                        ThermalExchangeKernel.exchangeMaterialsInto(first.thermalLaw(), firstJ, MaterialThermalLaw.SENSIBLE, false,
                                secondLaw, secondJ, MaterialThermalLaw.SENSIBLE, false, g, duration / 40.0, -14.75, pair);
                        firstJ = pair.firstJ(); secondJ = pair.secondJ(); updates += pair.updates();
                    }
                    tick += duration; step(field, banks, tick);
                    helper.assertTrue(field.read(a.asLong(), true, sample) && sample.sampleTick() == tick
                                    && Double.doubleToLongBits(firstJ) == Double.doubleToLongBits(sample.enthalpyJ()), "First face energy and sample tick");
                    helper.assertTrue(field.read(b.asLong(), !air, sample) && sample.sampleTick() == tick
                                    && Double.doubleToLongBits(secondJ) == Double.doubleToLongBits(sample.enthalpyJ())
                                    && field.pairUpdates() == updates, "Second face energy, sample tick and exchange count");
                }
                // A non-finite restored body must follow the reference kernel for its finite neighbour.
                energy[15] = Double.NaN;
                helper.assertTrue(field.restoreValues(sectionA, energy, branches), "Restore an indeterminate first body");
                ThermalExchangeKernel.exchangeMaterialsInto(first.thermalLaw(), Double.NaN, MaterialThermalLaw.SENSIBLE, false,
                        secondLaw, secondJ, MaterialThermalLaw.SENSIBLE, false, g, .25, -14.75, pair);
                step(field, banks, tick + 10);
                helper.assertTrue(field.read(b.asLong(), !air, sample)
                                && Double.doubleToLongBits(pair.secondJ()) == Double.doubleToLongBits(sample.enthalpyJ())
                                && field.pairUpdates() == updates + 2L * pair.updates(), "Finite neighbour follows the reference result");
            }
            helper.assertTrue(budget.usedBytes() == 0, "Release the two sections and directory");
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 200)
    public static void v7CellValuesRoundTripAndOldThermalVersionIsIgnored(GameTestHelper helper) {
        var capture = new AirFieldCheckpoint.Capture(10).atTick(20);
        capture.addCellBrick(0, 0, 0, 0, 1L | Long.MIN_VALUE, new double[] {35, 45});
        var field = capture.finish();
        var state = new com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.DormantChunkThermalState(0, 1);
        state.mergeAir(0, new com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.DormantChunkThermalState.SectionEntry(20, 10, field),
                1, 20, 10, 0, new com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.DormantChunkThermalState.CaptureScratch());
        var chunk = new net.minecraft.nbt.CompoundTag(); state.encode(chunk);
        helper.assertTrue(chunk.getCompound("FrostedHeartThermal").getInt("version") == 7, "Only the current thermal format is written");
        var restored = com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.DormantChunkThermalState.decode(chunk, 0, 1);
        helper.assertTrue(restored != null && restored.air(0) != null, "The current Section payload is readable");
        near(helper, 35, restored.air(0).spatialAir().blockCenterC(0, 0), "First saved cell round-trips exactly");
        near(helper, 45, restored.air(0).spatialAir().blockCenterC(0, 63), "The last cell retains its own value");
        helper.assertTrue(restored.air(0).spatialAir().sampleTickAt(.5, .5, .5, -1) == 20, "Serialization preserves the actual sampling time");
        var encoded = field.encode();
        helper.assertTrue(!encoded.contains("shapes") && !encoded.contains("components") && encoded.contains("bricks"),
                "The payload contains canonical cells without the retired field representation");
        var old = chunk.copy(); old.getCompound("FrostedHeartThermal").putInt("version", 6);
        helper.assertTrue(com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.DormantChunkThermalState.decode(old, 0, 1) == null,
                "Old thermal data is deliberately ignored under the user's compatibility decision");
        var full = new AirFieldCheckpoint.Capture(Double.NaN).atTick(20);
        full.addCellBrick(0, 0, 0, 0, 1, new double[] {0});
        helper.assertTrue(full.finish() != null, "A native accepted capture can defer residual filtering to the real environment");
        FHMain.LOGGER.info("THERMAL_V7_STORAGE,cells=2,lastCell=63,exact=true,sampleTick=20,oldVersionIgnored=true,noLegacyLayout=true");
        helper.succeed();
    }

    /** Geometry waits for equal live clocks, including the latest lifetime start even when its Tile is frozen. */
    @GameTest(template = "phase0a_empty", timeoutTicks = 200)
    public static void boundaryChecksDistinguishFrozenLifetimeFromLiveClock(GameTestHelper helper) {
        var profiles = MinecraftThermalProfiles.prepare();
        var budget = new ThermalMemoryBudget(2L << 20);
        long a = SectionPos.asLong(0, 8, 0), b = SectionPos.asLong(2, 8, 0);
        var scope = new it.unimi.dsi.fastutil.longs.LongOpenHashSet(new long[]{a, b, SectionPos.asLong(4, 8, 0)});
        int[] air = new int[4096]; Arrays.fill(air, profiles.states().signatureId(Blocks.AIR.defaultBlockState()));
        try (var banks = new SpatialEnergyBanks(budget, 8, 8, 0); var field = field(budget, profiles, 2)) {
            helper.assertTrue(field.alignedTick(scope) == Long.MAX_VALUE && field.applicationTick(scope, 7) == 7,
                    "An empty boundary admits the input at its own tick");
            helper.assertTrue(field.admit(a, air, 1L, 0) && field.admit(b, air, 1L, 0), "Install two disconnected Bricks");
            step(field, banks, 0);
            helper.assertTrue(field.begin(banks.seal(20), it.unimi.dsi.fastutil.longs.LongSets.singleton(a)), "Advance one owner");
            finish(field);
            helper.assertTrue(field.commit() && field.alignedTick(scope) == -1, "Different live sample times block geometry");
            helper.assertTrue(field.freeze(a) && field.stageThaw(a, 0, 10, 40) && field.activate(a, null) && field.freeze(a),
                    "Establish a newer frozen lifetime");
            helper.assertTrue(field.alignedTick(scope) == 0 && field.applicationTick(scope, 10) == 40,
                    "The other Tile supplies the live clock while the frozen lifetime constrains the physical event");
            helper.assertTrue(field.freeze(b) && field.alignedTick(scope) == Long.MAX_VALUE, "A fully frozen boundary has no live clock");
            helper.assertTrue(field.applicationTick(scope, 40) == 40 && field.applicationTick(scope, 50) == 50,
                    "Events at or beyond the latest lifetime apply immediately");
            helper.assertTrue(field.retire(a) && field.applicationTick(scope, 7) == 7,
                    "An early event uses its actual scope after the newest lifetime retires");
            helper.assertTrue(field.admit(a, air, 1, 0, 64, null) && field.applicationTick(scope, 7) == 64,
                    "Direct admission at a later tick also constrains earlier events");
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 200)
    public static void boundaryReconstructionCannotInventCoolingInAHeatOnlyField(GameTestHelper helper) {
        var profiles = MinecraftThermalProfiles.prepare(); var budget = new ThermalMemoryBudget(2L << 20);
        var base = aligned(helper, 4352); long section = SectionPos.asLong(base);
        int[] captured = new int[4096]; Arrays.fill(captured, ThermalSignatureTable.UNRESOLVED);
        for (int x = 1; x <= 3; x++) {
            helper.getLevel().setBlockAndUpdate(base.offset(x, 1, 1), Blocks.AIR.defaultBlockState());
            captured[x | 1 << 4 | 1 << 8] = profiles.states().signatureId(Blocks.AIR.defaultBlockState());
        }
        try (var field = field(budget, profiles, 1)) {
            helper.assertTrue(field.admit(section, captured, 1, 0), "Capture a finite Air trace ending at the edge of the known field");
            for (double sign : new double[] {1, -1}) {
                double[] h = new double[4096];
                h[1 | 1 << 4 | 1 << 8] = sign * 100 * field.airCapacityJPerK();
                h[2 | 1 << 4 | 1 << 8] = sign * 50 * field.airCapacityJPerK();
                helper.assertTrue(field.restoreValues(section, h, new byte[4096]), "Import the actual cell energies without a reference temperature curve");
                double owned = field.totalEnthalpyJ(); var sample = new TiledThermalField.Sample();
                helper.assertTrue(field.sampleAir(base.getX() + 3.875, base.getY() + 1.5, base.getZ() + 1.5, sample), "Read the real boundary position");
                helper.assertTrue(sign * sample.temperatureC() >= 0,
                        "A query cannot invent the opposite thermal effect at a one-sided boundary; sign=" + sign + ",observedC=" + sample.temperatureC());
                near(helper, owned, field.totalEnthalpyJ(), "The query changes no canonical energy");
                FHMain.LOGGER.info("THERMAL_CELL_BOUNDARY_SIGN,sign={},observedC={},energyUnchanged=true", sign, sample.temperatureC());
            }
        }
        helper.assertTrue(budget.usedBytes() == 0, "Boundary reconstruction owners release");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 200)
    public static void savedCellValuesKeepEnergyAndInteriorLinear(GameTestHelper helper) {
        var profiles = MinecraftThermalProfiles.prepare(); var budget = new ThermalMemoryBudget(2L << 20);
        var base = aligned(helper, 4096); long section = SectionPos.asLong(base);
        int[] captured = new int[4096]; Arrays.fill(captured, ThermalSignatureTable.UNRESOLVED);
        double[] values = new double[64];
        for (int cell = 0; cell < 64; cell++) {
            int x = cell & 3, y = cell >>> 4, z = cell >>> 2 & 3;
            helper.getLevel().setBlockAndUpdate(base.offset(x, y, z), Blocks.AIR.defaultBlockState());
            captured[x | z << 4 | y << 8] = profiles.states().signatureId(Blocks.AIR.defaultBlockState());
            values[cell] = 10 + 2 * (x + .5) + 3 * (y + .5) + 5 * (z + .5);
        }
        var capture = new AirFieldCheckpoint.Capture(0).atTick(20);
        capture.addCellBrick(base.getX(), base.getY(), base.getZ(), 0, -1L, values);
        try (var field = field(budget, profiles, 1)) {
            helper.assertTrue(field.admit(section, captured, 1, 0), "Capture the actual Air cells before reading their saved means");
            helper.assertTrue(field.restoreValues(section, new double[4096], new byte[4096], capture.finish(), 20, 60, 2),
                    "Saved v7 cell values are cooled once and restored as energy");
            var sample = new TiledThermalField.Sample(); double total = 0;
            for (int cell = 0; cell < 64; cell++) {
                int x = cell & 3, y = cell >>> 4, z = cell >>> 2 & 3;
                double mean = .5 * (10 + 2 * (x + .5) + 3 * (y + .5) + 5 * (z + .5));
                helper.assertTrue(field.read(base.offset(x, y, z).asLong(), false, sample), "Read canonical Air energy");
                near(helper, mean * field.airCapacityJPerK(), sample.enthalpyJ(), "Each stored mean restores its own cell energy");
                total += sample.enthalpyJ();
                for (double fraction : new double[] {.125, .5, .875}) {
                    helper.assertTrue(field.sampleAir(base.getX() + x + fraction, base.getY() + y + .3, base.getZ() + z + .7, sample), "Read reconstructed positions");
                    double expected = .5 * (10 + 2 * (x + fraction) + 3 * (y + .3) + 5 * (z + .7));
                    if (x > 0 && x < 3 && y > 0 && y < 3 && z > 0 && z < 3)
                        near(helper, expected, sample.temperatureC(), "Interior linearity does not require wall extrapolation");
                    else helper.assertTrue(Math.abs(expected - sample.temperatureC()) <= 1,
                            "The small-gradient boundary fixture remains within the user's 1C floor");
                }
            }
            near(helper, total, field.totalEnthalpyJ(), "Queries do not own or alter the imported energy");
            var saved = field.captureAir(section, 1, Double.NaN);
            for (int cell = 0; cell < 64; cell++) {
                field.read(base.offset(cell & 3, cell >>> 4, cell >>> 2 & 3).asLong(), false, sample);
                near(helper, sample.temperatureC(), saved.blockCenterC(0, cell),
                        "The next save contains canonical means, not derived query vertices");
            }
            FHMain.LOGGER.info("THERMAL_CELL_V7_RESTORE,cells=64,fractionalSamples=192,cooledOnce=true,conservedJ={},saveUsesCanonicalMeans=true", total);
        }
        helper.assertTrue(budget.usedBytes() == 0, "The imported field releases both frames");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 200)
    public static void zeroTimeGeometryDoesNotExchangeHeatOrRollBackUnrelatedSections(GameTestHelper helper) {
        var profiles = MinecraftThermalProfiles.prepare(); var budget = new ThermalMemoryBudget(4L << 20);
        var base = new BlockPos(106496, 192, 106496);
        var a = base.offset(1, 1, 1); var b = a.east(16); var c = a.east(32);
        for (var origin : new BlockPos[] {base, base.east(16), base.east(32)})
            for (int x = 0; x < 4; x++) for (int y = 0; y < 4; y++) for (int z = 0; z < 4; z++)
                helper.getLevel().setBlockAndUpdate(origin.offset(x, y, z), Blocks.AIR.defaultBlockState());
        try (var banks = new SpatialEnergyBanks(budget, 8, 32, 0); var field = field(budget, profiles, 8)) {
            for (var position : new BlockPos[] {a, b, c}) helper.assertTrue(field.admit(SectionPos.asLong(position),
                    capture(helper, profiles, SectionPos.asLong(position)), 1, 0), "Capture three independent actual Sections");
            long first = banks.retain(new SpatialEnergyBanks.Address(a.asLong(), -1));
            long untouched = banks.retain(new SpatialEnergyBanks.Address(b.asLong(), -1));
            long later = banks.retain(new SpatialEnergyBanks.Address(c.asLong(), -1));
            banks.add(first, 6400); step(field, banks, 20);
            banks.add(untouched, 3200); step(field, banks, 40);
            var sample = new TiledThermalField.Sample(); field.read(b.asLong(), false, sample); double beforeB = sample.temperatureC();
            field.read(c.asLong(), false, sample); double beforeC = sample.temperatureC();
            long pairs = field.pairUpdates(); double accounted = field.totalEnthalpyJ() + field.externalEnergyJ();
            helper.getLevel().setBlockAndUpdate(a, Blocks.STONE.defaultBlockState());
            helper.assertTrue(field.changeCell(a.asLong(), profiles.states().signatureId(Blocks.STONE.defaultBlockState()),
                    TiledThermalField.Change.REPLACEMENT), "Capture one real local geometry edit");
            banks.add(later, 800); step(field, banks, 40);
            helper.assertTrue(field.pairUpdates() == pairs && field.read(b.asLong(), false, sample)
                            && sample.temperatureC() == beforeB && sample.sampleTick() == 40,
                    "A zero-time publication never scans exchange pairs or exposes an unrelated older buffer");
            helper.assertTrue(field.read(c.asLong(), false, sample) && sample.temperatureC() > beforeC,
                    "Input prepares a separate touched Section before injecting into it");
            near(helper, accounted + 800, field.totalEnthalpyJ() + field.externalEnergyJ(),
                    "Geometry projection and deferred input conserve J at the same numerical time");
            step(field, banks, 60);
            helper.assertTrue(field.read(b.asLong(), false, sample) && sample.sampleTick() == 60,
                    "The next ordinary interval uses each Section's correct accepted buffer");
        }
        helper.assertTrue(budget.usedBytes() == 0, "Local zero-time publication releases all field/input ownership");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 200)
    public static void windAffectsEnvironmentExchangeWithoutChangingClosedInteriorMixing(GameTestHelper helper) {
        var profiles = MinecraftThermalProfiles.prepare();
        var base = aligned(helper, 3072);
        int air = profiles.states().signatureId(Blocks.AIR.defaultBlockState());
        long section = SectionPos.asLong(base), position = base.offset(1, 1, 1).asLong();
        for (double boundary : new double[] {0, 32}) {
            var calmBudget = new ThermalMemoryBudget(1 << 20);
            var windyBudget = new ThermalMemoryBudget(1 << 20);
            try (var calmBank = new SpatialEnergyBanks(calmBudget, 8, 8, 0);
                    var windyBank = new SpatialEnergyBanks(windyBudget, 8, 8, 0);
                    var calm = new TiledThermalField(calmBudget, profiles.signatures(), profiles.materials(),
                            1200, 96, boundary, 1, 0);
                    var windy = new TiledThermalField(windyBudget, profiles.signatures(), profiles.materials(),
                            1200, 96, boundary, 1, 0)) {
                int[] captured = new int[4096]; Arrays.fill(captured, air);
                helper.assertTrue(calm.admit(section, captured, 1, 0) && windy.admit(section, captured, 1, 0)
                                && windy.windScale(1.75), "Capture identical closed/open numerical volumes");
                long calmInput = calmBank.retain(new SpatialEnergyBanks.Address(position, -1));
                long windyInput = windyBank.retain(new SpatialEnergyBanks.Address(position, -1));
                calmBank.add(calmInput, 6400); windyBank.add(windyInput, 6400);
                for (int tick = 20; tick <= 120; tick += 20) { step(calm, calmBank, tick); step(windy, windyBank, tick); }
                var a = new TiledThermalField.Sample(); var b = new TiledThermalField.Sample();
                if (boundary == 0) {
                    for (int x = 0; x < 4; x++) for (int y = 0; y < 4; y++) for (int z = 0; z < 4; z++) {
                        long probe = base.offset(x, y, z).asLong();
                        helper.assertTrue(calm.read(probe, false, a) && windy.read(probe, false, b)
                                        && a.temperatureC() == b.temperatureC(),
                                "Wind must not alter an interior whose environment exchange is closed");
                    }
                } else {
                    helper.assertTrue(windy.totalEnthalpyJ() < calm.totalEnthalpyJ(),
                            "Wind accelerates actual environment exchange; calmJ=" + calm.totalEnthalpyJ() + ",windyJ=" + windy.totalEnthalpyJ());
                }
            }
            helper.assertTrue(calmBudget.usedBytes() == 0 && windyBudget.usedBytes() == 0, "Wind checks release numerical storage");
        }
        helper.succeed();
    }

    /** Air-to-crop placement preserves local temperature through projection and publication at the same tick. */
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void plantedCaneStartsAtRoomAirTemperature(GameTestHelper helper) {
        var profiles = MinecraftThermalProfiles.prepare();
        var cane = Blocks.SUGAR_CANE.defaultBlockState();
        var caneLaw = MinecraftThermalProfiles.materialLaw(cane);
        near(helper, 720, caneLaw.capacityJPerK(), "cane uses the crop capacity");
        int[] cells = new int[4096];
        Arrays.fill(cells, ThermalSignatureTable.UNRESOLVED);
        cells[0] = profiles.states().signatureId(Blocks.AIR.defaultBlockState());
        var budget = new ThermalMemoryBudget(1 << 20);
        try (var banks = new SpatialEnergyBanks(budget, 4, 4, 0); var field = field(budget, profiles, 1)) {
            helper.assertTrue(field.admit(0, cells, 1, -12), "admit cold section");
            step(field, banks, 0);
            double[] heat = new double[4096];
            heat[0] = profiles.tuning().airHeatCapacityJPerBlockK() * 25;
            helper.assertTrue(field.restoreValues(0, heat, new byte[4096]), "seed 25°C room air");
            helper.assertTrue(field.changeCell(0, profiles.states().signatureId(cane), TiledThermalField.Change.REPLACEMENT), "plant cane");
            var saved = new TiledThermalField.SectionSnapshot();
            helper.assertTrue(field.snapshot(0, saved), "pending placement is checkpoint-readable");
            near(helper, caneLaw.enthalpyAtTemperature(25), saved.enthalpyJ[0], "checkpointed crop heat");
            step(field, banks, 0);
            var sample = new TiledThermalField.Sample();
            helper.assertTrue(field.read(0, true, sample), "first published plant reading");
            near(helper, 25, sample.temperatureC(), "first temperature after planting");
        }
        helper.succeed();
    }

    /** Layout metadata must survive cancelled trials, buffered edits, frozen edits and repeated frame swaps. */
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void layoutIdentitySurvivesFramePublication(GameTestHelper helper) {
        var profiles = MinecraftThermalProfiles.prepare();
        var budget = new ThermalMemoryBudget(1 << 20);
        int stone = profiles.states().signatureId(Blocks.STONE.defaultBlockState());
        int wood = profiles.states().signatureId(Blocks.OAK_PLANKS.defaultBlockState());
        int[] cells = new int[4096];
        Arrays.fill(cells, ThermalSignatureTable.UNRESOLVED);
        cells[0] = stone;
        cells[4] = wood;
        var saved = new TiledThermalField.SectionSnapshot();
        try (var banks = new SpatialEnergyBanks(budget, 4, 4, 0); var field = field(budget, profiles, 1)) {
            helper.assertTrue(field.admit(0, cells, 1, 0), "admit first Brick");
            step(field, banks, 0);
            helper.assertTrue(field.snapshotAccepted(0, saved), "read initial layout");
            int initial = saved.materialGenerations[0];
            helper.assertTrue(field.changeCell(0, stone, TiledThermalField.Change.REPLACEMENT) && field.grow(0, cells, 2),
                    "stage same-state replacement and grow a second Brick");
            helper.assertTrue(field.snapshot(0, saved), "read staged edit");
            int replacement = saved.materialGenerations[0];
            helper.assertTrue(replacement > initial && field.begin(banks.seal(20)), "begin replacement trial");
            finish(field);
            field.cancel();
            helper.assertTrue(field.snapshotAccepted(0, saved) && saved.materialGenerations[0] == initial
                    && saved.activeBricks == 1, "cancel preserves the previous accepted identity and coverage");
            step(field, banks, 20);
            for (int tick = 40; tick <= 80; tick += 20) {
                step(field, banks, tick);
                helper.assertTrue(field.snapshotAccepted(0, saved) && saved.materialGenerations[0] == replacement
                        && saved.signatures[4] == wood, "stable frame swaps retain the replacement and grown geometry");
            }
            helper.assertTrue(field.changeCell(0, wood, TiledThermalField.Change.REPLACEMENT) && field.freeze(0),
                    "freeze publishes a pending replacement");
            helper.assertTrue(field.snapshotAccepted(0, saved) && saved.signatures[0] == wood, "freeze accepted new state");
            int beforeFrozenEdit = saved.materialGenerations[0];
            helper.assertTrue(field.changeCell(0, wood, TiledThermalField.Change.REPLACEMENT)
                    && field.snapshotAccepted(0, saved), "same-state replacement while frozen");
            int frozenGeneration = saved.materialGenerations[0];
            helper.assertTrue(frozenGeneration > beforeFrozenEdit && field.thaw(0, 0, 10), "thaw the new generation");
            step(field, banks, 100);
            helper.assertTrue(field.snapshotAccepted(0, saved) && saved.materialGenerations[0] == frozenGeneration,
                    "first stable swap after thaw keeps the frozen edit");
            helper.assertTrue(field.changeCell(BlockPos.asLong(4, 0, 0), ThermalSignatureTable.UNRESOLVED,
                    TiledThermalField.Change.PHYSICAL), "release last cell in second Brick");
            step(field, banks, 120);
            helper.assertTrue(field.compact(0) && field.sectionCellCount(0) == 64, "shrink to one Brick");
            step(field, banks, 140);
            helper.assertTrue(field.snapshotAccepted(0, saved) && saved.signatures[0] == wood
                    && saved.materialGenerations[0] == frozenGeneration, "compact layout keeps the surviving identity");
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 200)
    public static void localGrowthPreservesHeatInputAddressesAndPendingReplacement(GameTestHelper helper) {
        var profiles = MinecraftThermalProfiles.prepare(); var budget = new ThermalMemoryBudget(1024 * 1024);
        var base = aligned(helper, 2048); long section = SectionPos.asLong(base);
        for (int x = 0; x < 8; x++) for (int y = 0; y < 4; y++) for (int z = 0; z < 4; z++)
            helper.getLevel().setBlockAndUpdate(base.offset(x, y, z), Blocks.AIR.defaultBlockState());
        var target = base.offset(1, 1, 1); var ice = base.offset(2, 1, 1);
        helper.getLevel().setBlockAndUpdate(ice, Blocks.ICE.defaultBlockState());
        try (var banks = new SpatialEnergyBanks(budget, 8, 32, 0); var field = field(budget, profiles, 8)) {
            helper.assertTrue(field.admit(section, capture(helper, profiles, section), 1, 0), "Capture one initial Brick");
            long source = banks.retain(new SpatialEnergyBanks.Address(target.asLong(), -1));
            banks.add(source, 6400); step(field, banks, 20);
            double before = field.totalEnthalpyJ() + field.externalEnergyJ();
            var old = new TiledThermalField.Sample(); field.read(target.asLong(), false, old);
            double temperature = old.temperatureC();
            int iceSignature = profiles.states().signatureId(helper.getLevel().getBlockState(ice));
            helper.assertTrue(field.changeCell(ice.asLong(), iceSignature, TiledThermalField.Change.REPLACEMENT), "Capture a same-state physical replacement before growth");
            helper.assertTrue(field.grow(section, capture(helper, profiles, section), 2), "Grow only this Section with overlap pre-admitted");
            var acceptedSave = new TiledThermalField.SectionSnapshot();
            helper.assertTrue(field.snapshotAccepted(section, acceptedSave) && acceptedSave.activeBricks == 1,
                    "An Accepted save cannot mark the newly prepared Brick as captured before publication");
            helper.assertTrue(field.read(target.asLong(), false, old) && old.temperatureC() == temperature && old.sampleTick() == 20,
                    "Growth preserves the exact Accepted temperature and its clock");
            helper.assertTrue(field.tileCount() == 1 && field.sectionCellCount(section) == 128, "Growth installs sparse Bricks in one owner");
            banks.add(source, 1600); step(field, banks, 40);
            // The ice replacement transfers its previous matter to the external
            // ledger, independently of the unchanged world-address source handle.
            near(helper, before + 1600, field.totalEnthalpyJ() + field.externalEnergyJ(), "Growth retains both source J and replacement ownership");
            long available = budget.limitBytes() - budget.usedBytes();
            try (var pressure = budget.tryReserve(available - 1024)) {
                helper.assertTrue(pressure != null && !field.grow(section, capture(helper, profiles, section), -1L), "Refuse full replacement before modifying the live Tile");
                helper.assertTrue(field.tileCount() == 1 && field.sectionCellCount(section) == 128, "A refused growth leaves current coverage usable");
            }
            step(field, banks, 60);
            helper.assertTrue(field.read(target.asLong(), false, old) && old.sampleTick() == 60, "The original field still advances after growth refusal");
        }
        helper.assertTrue(budget.usedBytes() == 0, "Growth releases old/new reservations and retained directories");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 200)
    public static void actualSectionBoundaryConservesHeatAndKeepsAcceptedSaveDuringSolve(GameTestHelper helper) {
        var profiles = MinecraftThermalProfiles.prepare();
        var budget = new ThermalMemoryBudget(4 * 1024 * 1024);
        var base = aligned(helper, 512);
        var first = base.offset(15, 1, 1); var second = first.east();
        for (int x = 12; x < 20; x++) for (int y = 0; y < 4; y++) for (int z = 0; z < 4; z++)
            helper.getLevel().setBlockAndUpdate(base.offset(x, y, z), Blocks.AIR.defaultBlockState());
        long a = SectionPos.asLong(first), b = SectionPos.asLong(second);
        try (var banks = new SpatialEnergyBanks(budget, 8, 128, 0);
                var field = field(budget, profiles, 16)) {
            helper.assertTrue(field.admit(a, capture(helper, profiles, a), 1L << 3, 0)
                            && field.admit(b, capture(helper, profiles, b), 1L, 0), "Admit the two actual Section captures");
            long receiver = banks.retain(new SpatialEnergyBanks.Address(first.asLong(), -1));
            double inputJ = profiles.tuning().campfire().ratedPowerW() * profiles.tuning().campfire().port(0).powerShare();
            banks.add(receiver, inputJ);
            var batch = banks.seal(20);
            helper.assertTrue(field.begin(batch), "Begin the first physical second");
            var sample = new TiledThermalField.Sample();
            helper.assertTrue(field.read(second.asLong(), false, sample) && sample.sampleTick() == 0 && sample.temperatureC() == 0,
                    "Readers keep the completed initial field while the writer works");
            finish(field);
            var snapshot = new TiledThermalField.SectionSnapshot();
            helper.assertTrue(field.snapshot(a, snapshot) && snapshot.sampleTick == 0,
                    "Saving a finished but uncommitted trial still takes Accepted");
            double[] pending = {0}; banks.pendingInChunk(new net.minecraft.world.level.ChunkPos(first).toLong(), (address, joules) -> pending[0] += joules);
            helper.assertTrue(pending[0] == inputJ, "The claimed input is still included in the same save prefix");
            helper.assertTrue(field.commit(), "Commit state and bank together");
            helper.assertTrue(field.read(second.asLong(), false, sample) && sample.sampleTick() == 20 && sample.temperatureC() > 0,
                    "Heat crosses a real Section boundary");
            near(helper, inputJ, field.totalEnthalpyJ(), "Every cross-boundary subtraction has an equal addition");
            step(field, banks, 40);
            near(helper, inputJ, field.totalEnthalpyJ(), "A later passive step does not inject the source energy again");
            long changedBefore = field.changedCells();
            helper.getLevel().setBlockAndUpdate(first, Blocks.STONE.defaultBlockState());
            helper.assertTrue(field.changeCell(first.asLong(), profiles.states().signatureId(helper.getLevel().getBlockState(first)),
                    TiledThermalField.Change.REPLACEMENT), "Capture one actual replacement");
            double before = field.totalEnthalpyJ() + field.externalEnergyJ();
            step(field, banks, 60);
            helper.assertTrue(field.changedCells() == changedBefore + 1 && field.tileCount() == 2,
                    "One replacement updates one geometry cell without joining or rebuilding the neighbour");
            near(helper, before, field.totalEnthalpyJ() + field.externalEnergyJ(), "Removed matter is settled to the explicit world boundary");
            FHMain.LOGGER.info("THERMAL_TILED_BOUNDARY_RESULT,tiles={},pairs={},changedCells={},inputJ={},reservedBytes={},scope=numerical_candidate",
                    field.tileCount(), field.pairUpdates(), field.changedCells(), inputJ, budget.usedBytes());
        }
        helper.assertTrue(budget.usedBytes() == 0, "Both frames and inputs release");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 200)
    public static void actualIceKeepsLatentHeatAndExcessAcrossItsPhaseIdentity(GameTestHelper helper) {
        var profiles = MinecraftThermalProfiles.prepare();
        var budget = new ThermalMemoryBudget(4 * 1024 * 1024);
        var ice = aligned(helper, 768);
        helper.getLevel().setBlockAndUpdate(ice, Blocks.ICE.defaultBlockState());
        int signature = profiles.states().signatureId(helper.getLevel().getBlockState(ice));
        var law = profiles.materials().profileOrNull(profiles.signatures().materialProfileId(signature)).thermalLaw();
        helper.assertTrue(law.heating() != null, "The real configured ice has a latent melting edge");
        var edge = law.heating();
        int[] captured = new int[4096]; Arrays.fill(captured, ThermalSignatureTable.UNRESOLVED); captured[0] = signature;
        try (var banks = new SpatialEnergyBanks(budget, 4, 32, 0);
                var field = field(budget, profiles, 4)) {
            helper.assertTrue(field.admit(SectionPos.asLong(ice), captured, 1, edge.transitionTemperatureC() - 1), "Admit one isolated actual ice body");
            var sample = new TiledThermalField.Sample();
            helper.assertTrue(field.read(ice.asLong(), true, sample), "Read its initial identity");
            int generation = sample.materialGeneration();
            double initial = field.totalEnthalpyJ(), excess = 1000;
            double energy = edge.targetEnthalpyJ() - sample.enthalpyJ() + excess;
            long receiver = banks.retain(new SpatialEnergyBanks.Address(ice.asLong(), generation));
            banks.add(receiver, energy);
            step(field, banks, 20);
            helper.assertTrue(field.read(ice.asLong(), true, sample), "The completed ice still waits for its world transition");
            near(helper, edge.targetEnthalpyJ(), sample.enthalpyJ(), "Energy stops at the phase acknowledgement boundary");
            near(helper, edge.transitionTemperatureC(), sample.temperatureC(), "Latent energy does not overheat ice");
            near(helper, excess, banks.acceptedPendingJoules(), "Excess input remains accepted and saveable");
            banks.release(receiver);
            helper.assertTrue(banks.receiverCount() == 1, "The pending balance survives producer retirement");
            var next = Block.BLOCK_STATE_REGISTRY.byId(edge.targetStateId());
            helper.getLevel().setBlockAndUpdate(ice, next);
            helper.assertTrue(field.changeCell(ice.asLong(), profiles.states().signatureId(next), TiledThermalField.Change.PHASE),
                    "Install the actual configured next phase");
            step(field, banks, 40);
            helper.assertTrue(field.read(ice.asLong(), true, sample) && sample.materialGeneration() == generation,
                    "A phase change preserves material incarnation, unlike replacement");
            near(helper, initial + energy, field.totalEnthalpyJ() + banks.acceptedPendingJoules() + field.externalEnergyJ(),
                    "The phase handoff retains both latent heat and once-only excess");
            helper.assertTrue(banks.acceptedPendingJoules() < excess, "The next phase can consume the retained excess");
            FHMain.LOGGER.info("THERMAL_TILED_PHASE_RESULT,generation={},pendingJ={},scope=numerical_prototype", generation, banks.acceptedPendingJoules());
        }
        helper.assertTrue(budget.usedBytes() == 0, "Phase states and retired input release");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 200)
    public static void tileSaturationRejectsBeforeAllocationAndRetirementReleasesNeighbours(GameTestHelper helper) throws ReflectiveOperationException {
        var profiles = MinecraftThermalProfiles.prepare();
        var budget = new ThermalMemoryBudget(4 * 1024 * 1024);
        int[] air = new int[4096]; Arrays.fill(air, profiles.states().signatureId(Blocks.AIR.defaultBlockState()));
        long a = SectionPos.asLong(0, 4, 0), b = SectionPos.asLong(1, 4, 0), c = SectionPos.asLong(2, 4, 0);
        try (var field = field(budget, profiles, 8); var banks = new SpatialEnergyBanks(budget, 4, 16, 0)) {
            helper.assertTrue(field.admit(a, air, 1, 0) && field.admit(b, air, 1, 0), "Admit adjacent owners");
            try (var pressure = budget.tryReserve(budget.limitBytes() - budget.usedBytes())) {
                helper.assertTrue(pressure != null && !field.admit(c, air, 1, 0) && field.tileCount() == 2,
                        "A rejected tile allocates neither state buffers nor a pending construction");
                step(field, banks, 20);
                helper.assertTrue(field.acceptedTick() == 20 && budget.peakUsedBytes() == budget.limitBytes(),
                        "Already owned fields can finish at a full budget");
            }
            var data = TiledThermalField.class.getDeclaredField("bySection"); data.setAccessible(true);
            var tiles = (it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<?>) data.get(field);
            Object retired = tiles.get(a), neighbour = tiles.get(b);
            var links = retired.getClass().getDeclaredField("neighbours"); links.setAccessible(true);
            helper.assertTrue(field.retire(a) && field.tileCount() == 1, "Remove the durably handed-off tile");
            for (Object link : (Object[]) links.get(neighbour)) helper.assertTrue(link != retired, "A live neighbour must not retain the retired tile");
            helper.assertTrue(field.admit(c, air, 1, 0), "Real retirement capacity can admit another tile");
        }
        helper.assertTrue(budget.usedBytes() == 0, "Tile directories and both state banks release");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 200)
    public static void bulkMixingCoverageMatchesCellCenters(GameTestHelper helper) {
        int x0 = -20, y0 = 72, z0 = -4;
        var region = new AirMixingRegion();
        for (int y = -4; y < 8; y++) for (int z = -4; z < 8; z++) for (int x = -4; x < 8; x++) {
            region.reset(x0, y0, z0);
            region.include(x0 + x, y0 + y, z0 + z);
            helper.assertTrue(region.cellMask() == referenceMixing(region, x0, y0, z0), "Every outlet offset matches the cell-center sphere");
        }
        // The same empty, partial and overlapping outlet sets feed both timed paths.
        var cases = new AirMixingRegion[64];
        for (int i = 0; i < cases.length; i++) {
            var sample = cases[i] = new AirMixingRegion(); sample.reset(x0, y0, z0);
            for (int port = 0; port < i % 9; port++) {
                sample.include(x0 - 4 + (i + 7 * port) % 12, y0 - 4 + (3 * i + port) % 12, z0 - 4 + (i + 5 * port) % 12);
            }
            helper.assertTrue(sample.cellMask() == referenceMixing(sample, x0, y0, z0), "Overlapping and empty outlet unions match");
        }
        var cpu = java.lang.management.ManagementFactory.getThreadMXBean();
        boolean timed = cpu.isCurrentThreadCpuTimeSupported() && cpu.isThreadCpuTimeEnabled();
        long[] cpuNs = new long[2];
        for (int pass = 0; pass < 6; pass++) {
            long[] sums = new long[2];
            for (int arm = 0; arm < 2; arm++) {
                int mode = (pass + arm) & 1, count = pass < 2 ? 4096 : 65536;
                long start = timed ? cpu.getCurrentThreadCpuTime() : 0;
                for (int i = 0; i < count; i++) {
                    var sample = cases[(i + pass) & 63];
                    sums[mode] += mode == 0 ? referenceMixing(sample, x0, y0, z0) : sample.cellMask();
                }
                if (pass >= 2 && timed) cpuNs[mode] += cpu.getCurrentThreadCpuTime() - start;
            }
            helper.assertTrue(sums[0] == sums[1], "Both arms produced the same coverage for all Brick updates");
        }
        FHMain.LOGGER.info("THERMAL_BRICK_MIXING_CPU,bricksPerArm=262144,offsets=1728,referenceCpuNs={},bulkCpuNs={}",
                timed ? cpuNs[0] : -1, timed ? cpuNs[1] : -1);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 200)
    public static void packedMixingSurvivesBrickReindexAndOverlappingSourceRemoval(GameTestHelper helper) throws ReflectiveOperationException {
        var profiles = MinecraftThermalProfiles.prepare(); var budget = new ThermalMemoryBudget(2L << 20);
        var base = aligned(helper, 4528); long section = SectionPos.asLong(base);
        int x = base.getX() + 12, y = base.getY() + 12, z = base.getZ() + 12;
        int[] captured = new int[4096]; Arrays.fill(captured, profiles.states().signatureId(Blocks.AIR.defaultBlockState()));
        var both = new AirMixingRegion(); both.reset(x, y, z);
        both.include(x + 3, y + 3, z + 4); both.include(x - 2, y + 1, z + 1);
        var remaining = new AirMixingRegion(); remaining.reset(x, y, z); remaining.include(x - 2, y + 1, z + 1);
        long union = referenceMixing(both, x, y, z), one = referenceMixing(remaining, x, y, z);
        helper.assertTrue(union < 0 && (one & union) == one && one != union && one != 0, "Include the high bit and partially overlapping outlets");
        try (var field = field(budget, profiles, 1)) {
            helper.assertTrue(field.admit(section, captured, 1L << 63, 0) && field.replaceMixing(section, 63, both), "Admit the far Brick and apply two outlets");
            helper.assertTrue(Arrays.equals(mixingWords(field, section), new long[] {union}), "One stored word matches 64 independent cell decisions");
            helper.assertTrue(field.grow(section, captured, 1L), "Insert a lower Brick so the retained Brick changes array slot");
            helper.assertTrue(Arrays.equals(mixingWords(field, section), new long[] {0, union}), "Grow preserves the retained mask in its new slot");
            helper.assertTrue(field.replaceMixing(section, 63, remaining) && mixingWords(field, section)[1] == one,
                    "Turning off one outlet preserves cells covered by the other");
            remaining.reset(x, y, z);
            helper.assertTrue(field.replaceMixing(section, 63, remaining) && mixingWords(field, section)[1] == 0,
                    "Turning off the last outlet clears all 64 bits");
        }
        helper.assertTrue(budget.usedBytes() == 0, "Mask and Tile reservations release together");
        helper.succeed();
    }

    private static long[] mixingWords(TiledThermalField field, long section) throws ReflectiveOperationException {
        var lookup = TiledThermalField.class.getDeclaredField("bySection"); lookup.setAccessible(true);
        var tile = ((it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<?>) lookup.get(field)).get(section);
        var words = tile.getClass().getDeclaredField("mixingMasks"); words.setAccessible(true);
        return (long[]) words.get(tile);
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 200)
    public static void residencyTracksTheAcceptedTileAndOutOfBandValueChanges(GameTestHelper helper) {
        var profiles = MinecraftThermalProfiles.prepare(); var budget = new ThermalMemoryBudget(4L << 20);
        var changes = new it.unimi.dsi.fastutil.longs.LongArrayList();
        long active = SectionPos.asLong(0, 8, 0), remote = SectionPos.asLong(2, 8, 0);
        int[] captured = new int[4096]; Arrays.fill(captured, profiles.states().signatureId(Blocks.AIR.defaultBlockState()));
        try (var banks = new SpatialEnergyBanks(budget, 8, 8, 0); var field = field(budget, profiles, 64)) {
            field.onResidencyChanged(changes::add);
            for (int i = 0; i < 64; i++)
                helper.assertTrue(field.admit(SectionPos.asLong(i * 2, 8, 0), captured, 1L, 0), "Admit an independent Brick");
            step(field, banks, 0);
            helper.assertTrue(changes.size() == 64, "Every newly published Tile initializes residency");
            changes.clear();
            var only = it.unimi.dsi.fastutil.longs.LongSets.singleton(active);
            helper.assertTrue(field.begin(banks.seal(20), only), "Start a local trial");
            finish(field); field.cancel();
            helper.assertTrue(changes.isEmpty(), "Private and cancelled values do not dirty residency");
            for (int i = 1; i <= 64; i++) {
                helper.assertTrue(field.begin(banks.seal(20L * i), only), "Advance only the local Tile");
                finish(field);
                helper.assertTrue(field.commit() && changes.size() == i && changes.getLong(i - 1) == active,
                        "Each local acceptance queues precisely its own Section");
            }
            changes.clear(); step(field, banks, 1280);
            helper.assertTrue(changes.isEmpty() && field.sectionSampleTick(remote) == 0, "A zero-time step leaves untouched Tiles off the maintenance queue");
            helper.assertTrue(field.ambient(remote, 2) && changes.size() == 1 && changes.getLong(0) == remote,
                    "A changed natural background wakes its own Section");
            changes.clear();
            helper.assertTrue(field.freeze(remote) && field.stageThaw(remote, 2, 10, 1280) && changes.isEmpty()
                    && field.activate(remote, null) && changes.size() == 1 && changes.getLong(0) == remote,
                    "Only completed thaw wakes the frozen Section");
            changes.clear();
            helper.assertTrue(field.restoreValues(remote, new double[4096], new byte[4096])
                    && changes.size() == 1 && changes.getLong(0) == remote, "Direct restore wakes its Accepted Section");
            FHMain.LOGGER.info("THERMAL_SCOPED_RESIDENCY,tiles=64,localCommits=64,queuedByLocalCommits=64,fullScanVisits=4096,remoteClockBeforeThaw=0");
        }
        helper.assertTrue(budget.usedBytes() == 0, "All local publication storage releases");
        helper.succeed();
    }

    /** Reference calculation at each block center, in Brick storage order. */
    private static long referenceMixing(AirMixingRegion region, int x, int y, int z) {
        long result = 0;
        for (int i = 0; i < 64; i++) if (region.volumeScale(x + (i & 3) + .5, y + (i >> 4) + .5, z + (i >> 2 & 3) + .5) > 1)
            result |= 1L << i;
        return result;
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 200)
    public static void faceRetentionMatchesIndividualAcceptedAirSamples(GameTestHelper helper) {
        var profiles = MinecraftThermalProfiles.prepare(); var budget = new ThermalMemoryBudget(2L << 20);
        var base = aligned(helper, 4480); long section = SectionPos.asLong(base);
        int[] captured = new int[4096]; Arrays.fill(captured, ThermalSignatureTable.UNRESOLVED);
        int brick = 39;
        int air = profiles.states().signatureId(Blocks.AIR.defaultBlockState());
        int solid = profiles.states().signatureId(Blocks.STONE.defaultBlockState());
        try (var field = field(budget, profiles, 1)) {
            double[] h = new double[4096];
            for (int i = 0; i < 64; i++) {
                int cell = BlockBrickLayout.pageBlock(brick, i);
                if (i % 11 != 0) captured[cell] = i % 5 == 0 ? solid : air;
                h[cell] = field.airCapacityJPerK() * ((i % 7) - 3) * .5;
            }
            helper.assertTrue(field.admit(section, captured, 1L << brick, 0)
                    && field.restoreValues(section, h, new byte[4096]), "Install one sparse Brick with Air, material and unobserved cells");
            var sample = new TiledThermalField.Sample(); int positive = 0, negative = 0;
            for (var face : BlockFace.values()) for (double threshold : new double[] {.5, 1, 1.01}) {
                int matches = 0;
                for (int patch = 0; patch < 16; patch++) {
                    int block = BlockBrickLayout.faceBlock(face.ordinal() / 2, (face.ordinal() & 1) * 3, patch);
                    int cell = BlockBrickLayout.pageBlock(brick, block);
                    long pos = base.offset(cell & 15, cell >>> 8, cell >>> 4 & 15).asLong();
                    if (field.read(pos, false, sample) && Math.abs(sample.temperatureC() - sample.naturalC()) >= threshold)
                        matches |= 1 << patch;
                }
                for (int eligible : new int[] {0, 0xffff, 0x5555, 0xaa00, 1, 1 << 15, matches, ~matches & 0xffff}) {
                    boolean expected = (matches & eligible) != 0;
                    helper.assertTrue(field.airFaceAtThreshold(section, brick, face, eligible, threshold) == expected,
                            "Face decisions follow Accepted air samples and the supplied sky exclusions");
                    if (expected) positive++; else negative++;
                }
            }
            helper.assertTrue(positive > 0 && negative > 0 && !field.airFaceAtThreshold(section, brick - 1, BlockFace.POSITIVE_X, 0xffff, .5),
                    "Both threshold outcomes and a missing Brick are covered");
        }
        helper.assertTrue(budget.usedBytes() == 0, "Face test released the field");
        helper.succeed();
    }

    private static TiledThermalField field(ThermalMemoryBudget budget, MinecraftThermalProfiles.Snapshot profiles, int maximumTiles) {
        return new TiledThermalField(budget, profiles.signatures(), profiles.materials(),
                profiles.tuning().airHeatCapacityJPerBlockK(), profiles.tuning().airMixingWPerBlockK(), 0, maximumTiles, 0);
    }

    private static BlockPos aligned(GameTestHelper helper, int offset) {
        var position = helper.absolutePos(new BlockPos(offset, 192, 0));
        return new BlockPos(position.getX() & ~15, position.getY() & ~15, position.getZ() & ~15);
    }

    private static int[] capture(GameTestHelper helper, MinecraftThermalProfiles.Snapshot profiles, long section) {
        int[] result = new int[4096]; var position = new BlockPos.MutableBlockPos();
        int x = SectionPos.x(section) << 4, y = SectionPos.y(section) << 4, z = SectionPos.z(section) << 4;
        for (int cell = 0; cell < result.length; cell++) {
            position.set(x + (cell & 15), y + (cell >>> 8), z + (cell >>> 4 & 15));
            result[cell] = profiles.states().signatureId(helper.getLevel().getBlockState(position));
        }
        return result;
    }

    private static void step(TiledThermalField field, SpatialEnergyBanks banks, long tick) {
        if (!field.begin(banks.seal(tick))) throw new AssertionError("Could not start tiled step");
        finish(field);
        if (!field.commit()) throw new AssertionError("Could not commit tiled step");
    }

    private static void finish(TiledThermalField field) {
        long limit = System.nanoTime() + 5_000_000_000L;
        while (!field.advance(System.nanoTime() + 1_000_000L))
            if (System.nanoTime() > limit) throw new AssertionError("Tiled numerical step did not finish");
    }

    private static void near(GameTestHelper helper, double expected, double actual, String message) {
        helper.assertTrue(Math.abs(expected - actual) <= Math.max(1e-6, Math.abs(expected) * 1e-12),
                message + ": expected=" + expected + ", actual=" + actual);
    }
}
