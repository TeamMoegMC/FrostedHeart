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

import static com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.ThermalLoadedWorldGameTests.owner;
import static com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.ThermalLoadedWorldGameTests.read;
import com.mojang.authlib.GameProfile;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.block.stove.CassetteStoveBlockEntity;
import com.teammoeg.frostedheart.content.climate.block.stove.IronRoomStoveBlock;
import com.teammoeg.frostedheart.content.climate.block.stove.IronRoomStoveBlockEntity;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.BlockFace;
import com.teammoeg.frostedheart.content.climate.thermal.mesh.MaterialSample;
import com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft.MinecraftThermalProfiles;
import com.teammoeg.frostedheart.content.climate.thermal.query.ThermalEnvironmentSample;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.input.DimensionInputAccumulator;
import com.teammoeg.frostedheart.content.climate.thermal.source.SpatialHeatInput;
import com.teammoeg.frostedheart.content.climate.thermal.source.SpatialSourceTimeline;
import com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.MinecraftPhysicalSourceProfile;
import com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.PhysicalSourceSpatialIndex;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Actual server tickers, finite producer windows and room air published by the default physical solver. */
@GameTestHolder("frostedheart_stoves")
@PrefixGameTestTemplate(false)
public final class StoveThermalGameTests {
    @GameTest(template = "phase0a_empty", batch = "stove_native_heat", timeoutTicks = 950)
    public static void nativePowerStopsAtItsPaymentAndAnOpenedRoomLosesHeat(GameTestHelper h) {
        var level = h.getLevel();
        var sealed = h.absolutePos(new BlockPos(4, 6, 4));
        var vented = sealed.east(12);
        var gas = sealed.south(12);
        var user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "stove-heat"));
        for (var pos : new BlockPos[]{sealed, vented}) {
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) for (int y = -1; y <= 2; y++) {
                boolean wall = Math.abs(x) == 2 || Math.abs(z) == 2 || y == -1 || y == 2;
                level.setBlockAndUpdate(pos.offset(x, y, z), (wall ? Blocks.STONE : Blocks.AIR).defaultBlockState());
            }
            level.setBlockAndUpdate(pos, FHBlocks.IRON_ROOM_STOVE.get().defaultBlockState());
            user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COAL));
            use(level, user, pos, Direction.SOUTH, .5, .45, .94);
        }
        level.setBlockAndUpdate(gas.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(gas, FHBlocks.CASSETTE_STOVE.get().defaultBlockState());
        var can = new ItemStack(FHItems.ALKANE_CANISTER.get());
        can.setDamageValue(2398);
        user.setItemInHand(InteractionHand.MAIN_HAND, can);
        use(level, user, gas, Direction.UP, .8, 3.8 / 16, .5);
        var cassette = (CassetteStoveBlockEntity) level.getBlockEntity(gas);
        h.assertTrue(cassette.getRemainingFuelTicks() == 2, "a real two-tick can is staged");
        var a = new ThermalEnvironmentSample();
        var b = new ThermalEnvironmentSample();
        double[] baselineGap = {0};
        long[] opened = {0};
        long started = level.getGameTime();
        h.startSequence().thenWaitUntil(() -> {
            // Both prepaid ticks and their expiry occur strictly between consecutive 20-tick transport cuts.
            h.assertTrue(level.getGameTime() % 20 == 3, "waiting for the middle of a producer interval");
        }).thenExecute(() -> use(level, user, gas, Direction.UP, .8, 3.8 / 16, .5))
        .thenIdle(1).thenExecute(() -> {
            var index = index(level, sealed);
            h.assertTrue(cassette.getRemainingFuelTicks() == 1, "real cassette ticker pays once");
            assertSource(h, level, index, gas, 7, 2_000, 2_000, 0);
            assertIronSource(h, level, index, sealed);
            assertIronSource(h, level, index, vented);
        }).thenIdle(4).thenExecute(() -> {
            h.assertTrue(cassette.getRemainingFuelTicks() == 0 && radiation(index(level, sealed), gas) == 0,
                    "the paid two-tick canister is exhausted and emitted no direct radiation");
            var joules = pulseJoules(level, sealed, gas);
            h.assertTrue(Math.abs(joules[0] - 200) < .000001 && joules[1] == 0.0D,
                    "two ticks at 2000 W end before a cut and produce exactly 200 J air + 0 J radiation; got "
                            + joules[0] + ", " + joules[1]);
        }).thenIdle(180).thenWaitUntil(() -> {
            sample(level, sealed.above(), a); sample(level, vented.above(), b);
            double da = excess(level, sealed.above(), a), db = excess(level, vented.above(), b);
            h.assertTrue(a.airSampleTick() == b.airSampleTick() && a.airSampleTick() >= started + 120
                    && da > .1 && db > .1, "both physically heated, equally enclosed rooms need a live reading: " + da + ", " + db);
            baselineGap[0] = da - db;
        }).thenExecute(() -> {
            opened[0] = level.getGameTime();
            // Only this wall changes; both stoves keep burning the same fuel at the same rate.
            for (int y = 0; y < 2; y++) for (int z = -1; z <= 1; z++)
                level.setBlockAndUpdate(vented.offset(2, y, z), Blocks.AIR.defaultBlockState());
        }).thenIdle(200).thenWaitUntil(() -> {
            sample(level, sealed.above(), a); sample(level, vented.above(), b);
            double da = excess(level, sealed.above(), a), db = excess(level, vented.above(), b);
            h.assertTrue(a.airSampleTick() == b.airSampleTick() && a.airSampleTick() >= opened[0] + 140
                    && da > db + .1 && da - db > baselineGap[0] + .1,
                    "opening one 3x2 wall must reduce its heat gain against the matched, still-sealed control: sealed="
                            + da + ", open=" + db + ", initial gap=" + baselineGap[0] + ", ticks=" + a.airSampleTick() + "/" + b.airSampleTick());
            h.assertTrue(((IronRoomStoveBlockEntity) level.getBlockEntity(sealed)).getFuelTicks()
                    == ((IronRoomStoveBlockEntity) level.getBlockEntity(vented)).getFuelTicks(), "equal paid iron ticks in both rooms");
            FHMain.LOGGER.info("STOVE_NATIVE_ROOM,sealedAirC={},openAirC={},sealedAboveNaturalC={},openAboveNaturalC={},priorGapC={},ticksSinceOpen={},cassetteAirJ=200,cassetteRadiationJ=0",
                    a.airTemperatureC(), b.airTemperatureC(), da, db, baselineGap[0], a.airSampleTick() - opened[0]);
        }).thenExecute(() -> {
            user.setShiftKeyDown(true);
            use(level, user, sealed, Direction.SOUTH, .5, .45, .94); // pause
            level.destroyBlock(vented, false); // break while emitting
        }).thenIdle(24).thenExecute(() -> {
            var index = index(level, sealed);
            Long2IntOpenHashMap slots = read(index, "slotsById");
            h.assertTrue(!slots.containsKey(gas.asLong()) && !slots.containsKey(sealed.asLong()) && !slots.containsKey(vented.asLong()),
                    "fuel exhaustion, damper pause and block removal all retire the native source identity");
            level.destroyBlock(sealed, false); level.destroyBlock(gas, false);
        }).thenSucceed();
    }

    /** Even without an upward air receiver, real paid fuel warms the stove's own material. */
    @GameTest(template = "phase0a_empty", batch = "stove_native_body", timeoutTicks = 1_150)
    public static void blockedAirOutletDoesNotPreventBodyHeatingAndTheBodyCoolsAfterPause(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(4, 6, 4));
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos.above(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos, FHBlocks.IRON_ROOM_STOVE.get().defaultBlockState());
        for (var side : Direction.Plane.HORIZONTAL)
            level.setBlockAndUpdate(pos.relative(side), Blocks.AIR.defaultBlockState());
        var table = MinecraftThermalProfiles.prepare();
        h.assertTrue(table.signatures().ventilation(table.states().signatureId(level.getBlockState(pos.above()))) == 0,
                "a full stone cap blocks the upward air port without replacing the original stove body");
        var user = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "stove-body"));
        user.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COAL));
        use(level, user, pos, Direction.SOUTH, .5, .45, .94);
        var body = new MaterialSample();
        double[] burning = {0};
        long[] paused = {0};
        long start = level.getGameTime();
        h.startSequence().thenIdle(260).thenWaitUntil(() -> {
            h.assertTrue(MinecraftThermalInput.sampleMaterialTemperature(level, pos, body)
                            && body.source() == MaterialSample.Source.LIVE && body.sampleTick() >= start + 210,
                    "a committed material reading of the original stove body is required");
            double rise = body.temperatureC() - WorldTemperature.naturalAir(level, pos);
            h.assertTrue(rise > 1.0, "the body still warms with the air outlet blocked; got " + rise + " K");
            var index = index(level, pos);
            assertIronSource(h, level, index, pos);
            h.assertTrue(!table.states().hasStaticRadiation(level.getBlockState(pos)),
                    "a lit iron stove is not a static direct radiation source either");
            burning[0] = rise;
        }).thenExecute(() -> {
            user.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            use(level, user, pos, Direction.SOUTH, .5, .45, .94);
            h.assertTrue(level.getBlockState(pos).getValue(IronRoomStoveBlock.LIT), "inspection does not extinguish");
            assertIronSource(h, level, index(level, pos), pos);
            user.setShiftKeyDown(true);
            use(level, user, pos, Direction.SOUTH, .5, .45, .94);
            paused[0] = level.getGameTime();
            h.assertTrue(!level.getBlockState(pos).getValue(IronRoomStoveBlock.LIT), "the same stove is now paused");
        }).thenIdle(300).thenWaitUntil(() -> {
            h.assertTrue(MinecraftThermalInput.sampleMaterialTemperature(level, pos, body)
                            && body.source() == MaterialSample.Source.LIVE && body.sampleTick() >= paused[0] + 260,
                    "the unlit body retains a live material record after the source stops");
            double after = body.temperatureC() - WorldTemperature.naturalAir(level, pos);
            h.assertTrue(after > .5 && after < burning[0] - .02,
                    "stored heat survives pause and leaves through ordinary exchange: burning=" + burning[0] + ", paused=" + after);
            Long2IntOpenHashMap slots = read(index(level, pos), "slotsById");
            h.assertTrue(!slots.containsKey(pos.asLong()) && !table.states().hasStaticRadiation(level.getBlockState(pos)),
                    "cooling does not require any active or static stove emitter");
            FHMain.LOGGER.info("STOVE_NATIVE_BODY,airW=9000,bodyW=1000,directRadiationW=0,bodyBurningAboveNaturalK={},bodyPausedAboveNaturalK={},ticksSincePause={}",
                    burning[0], after, body.sampleTick() - paused[0]);
        }).thenExecute(() -> {
            level.destroyBlock(pos, false);
            level.removeBlock(pos.above(), false);
            level.removeBlock(pos.below(), false);
        }).thenSucceed();
    }

    private static void sample(ServerLevel level, BlockPos pos, ThermalEnvironmentSample out) {
        MinecraftThermalInput.samplePlacedReservoirAirAndRadiation(level, pos, WorldTemperature.naturalAir(level, pos), out);
    }
    private static double excess(ServerLevel level, BlockPos pos, ThermalEnvironmentSample sample) {
        return sample.airTemperatureC() - WorldTemperature.naturalAir(level, pos);
    }
    private static void use(ServerLevel level, ServerPlayer player, BlockPos pos, Direction face, double x, double y, double z) {
        level.getBlockState(pos).use(level, player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atLowerCornerOf(pos).add(x, y, z), face, pos, false));
    }
    private static PhysicalSourceSpatialIndex index(ServerLevel level, BlockPos stove) {
        return read(owner(level, stove).input(), "physicalSources");
    }
    private static double radiation(PhysicalSourceSpatialIndex index, BlockPos pos) {
        double[] watts = {0};
        index.visitSection(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getY()),
                SectionPos.blockToSectionCoord(pos.getZ()), (id, revision, x, y, z, power, direction) -> {
                    if (id == pos.asLong()) watts[0] += power;
                    return true;
                });
        return watts[0];
    }
    private static void assertIronSource(GameTestHelper h, ServerLevel level, PhysicalSourceSpatialIndex index, BlockPos pos) {
        assertSource(h, level, index, pos, 6, 10_000, 9_000, 1_000);
    }

    private static void assertSource(
            GameTestHelper h, ServerLevel level, PhysicalSourceSpatialIndex index, BlockPos pos,
            int profileId, double watts, double airWatts, double bodyWatts
    ) {
        Long2IntOpenHashMap slots = read(index, "slotsById");
        byte[] ids = read(index, "profileIds");
        double[] reported = read(index, "offeredPowerW");
        int slot = slots.get(pos.asLong());
        h.assertTrue(slot >= 0 && ids[slot] == profileId && Math.abs(reported[slot] - watts) < .001,
                "actual producer registers the correct stove profile at " + watts + " W");
        var profile = MinecraftPhysicalSourceProfile.byId(ids[slot]);
        var air = profile.port(0);
        h.assertTrue(profile.portCount() == (bodyWatts == 0.0D ? 1 : 2)
                && air.kind() == MinecraftPhysicalSourceProfile.PortKind.AIR_FACE
                && air.offsetX() == 0 && air.offsetY() == 1 && air.offsetZ() == 0 && air.targetFace() == BlockFace.NEGATIVE_Y
                && Math.abs(watts * air.powerShare() - airWatts) < .001
                && profile.radiativePowerW(watts) == 0.0D && radiation(index, pos) == 0.0D,
                "the native stove allocates " + airWatts + " W upward with no direct radiation");
        if (bodyWatts > 0.0D) {
            var body = profile.port(1);
            h.assertTrue(body.kind() == MinecraftPhysicalSourceProfile.PortKind.SOURCE_MATERIAL
                    && body.offsetX() == 0 && body.offsetY() == 0 && body.offsetZ() == 0
                    && Math.abs(watts * body.powerShare() - bodyWatts) < .001,
                    "the remaining " + bodyWatts + " W is allocated to the source material at the stove position");
        }
        h.assertTrue(MinecraftThermalInput.analyticFieldsAt(level, pos.above()).isEmpty(), "stove heat has no synthetic regional floor");
    }

    /**
     * Read each port of the actual producer's unsealed terminal window. Test-only addresses label the two
     * output channels for observation; unlike Pending.export this does not claim their joules.
     */
    private static double[] pulseJoules(ServerLevel level, BlockPos activeIron, BlockPos stove) {
        DimensionInputAccumulator source = read(owner(level, activeIron).input(), "accumulator");
        long chunk = new ChunkPos(stove).toLong();
        double[] joules = {0, 0};
        try (var snapshot = source.sourceTimeline().captureChunk(level.getGameTime(), chunk, (d, port, unused) ->
                d.sourceId() != stove.asLong() ? null : SpatialSourceTimeline.PortDestination.thermal(
                        new SpatialHeatInput.Target(stove.asLong(), (byte)port, -1, 0, 0, 0, d.sourceId(), d.generation())))) {
            snapshot.pending(chunk, (d, port) -> null, (target, from, to, j) -> joules[target.face()] += j);
        }
        return joules;
    }
}
