/* Copyright (c) 2027 TeamMoeg */
package com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.block.sensor.TemperatureSensorBlockEntity;
import com.teammoeg.frostedheart.content.climate.block.stove.IronRoomStoveBlock;
import com.teammoeg.frostedheart.content.climate.block.stove.IronRoomStoveBlockEntity;
import com.teammoeg.frostedheart.content.climate.thermal.solver.TiledThermalField;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Checks actual block ticking, thermal publication and persistence with vanilla forced chunks. */
@GameTestHolder("frostedheart_stove_chunk_ticking")
@PrefixGameTestTemplate(false)
public final class StoveChunkTickingGameTests {
    private static final String BATCH = "stove_chunk_ticking";
    private static ChunkPos tickets;

    /** A neighbour keeps the stove visible without ticking it, then both tickets are removed. */
    @GameTest(template = "phase0a_empty", batch = BATCH, timeoutTicks = 2800)
    public static void stoppedStoveKeepsItsFrameAcrossATickingBorderAndReload(GameTestHelper helper) {
        var level = helper.getLevel();
        var chunk = new ChunkPos(helper.absolutePos(BlockPos.ZERO).east(1024));
        helper.assertTrue(!level.getForcedChunks().contains(chunk.toLong())
                        && !level.getForcedChunks().contains(ChunkPos.asLong(chunk.x + 2, chunk.z)),
                "the remote fixture must own its two tickets");
        tickets = chunk;
        level.setChunkForced(chunk.x, chunk.z, true);
        level.setChunkForced(chunk.x + 2, chunk.z, true);
        var test = new Fixture(helper, chunk);
        helper.startSequence().thenIdle(240).thenWaitUntil(test::heated)
                .thenExecute(() -> level.setChunkForced(chunk.x, chunk.z, false))
                .thenWaitUntil(test::frozen).thenIdle(MinecraftThermalInput.MAX_PUBLICATION_AGE_TICKS + 80)
                .thenExecute(test::checkFrozenAndResume).thenWaitUntil(test::resumed)
                .thenExecute(() -> releaseTickets(level)).thenWaitUntil(test::unloaded)
                .thenIdle(120).thenExecute(test::reload).thenWaitUntil(test::resumed).thenSucceed();
    }

    /** Release the remote tickets even when the sequence times out. */
    @AfterBatch(batch = BATCH)
    public static void releaseTickets(ServerLevel level) {
        if (tickets != null) {
            level.setChunkForced(tickets.x, tickets.z, false);
            level.setChunkForced(tickets.x + 2, tickets.z, false);
            tickets = null;
        }
    }

    private static final class Fixture {
        final GameTestHelper helper;
        final ServerLevel level;
        final ChunkPos chunk;
        final BlockPos stovePos, air, controlPos;
        final LevelChunk original;
        final TemperatureSensorBlockEntity sensor;
        final IronRoomStoveBlockEntity control;
        IronRoomStoveBlockEntity stove;
        long frozenTick, controlTick, resumedAt;
        int fuel, controlFuel;
        double frozenAir;
        float frozenReading;

        Fixture(GameTestHelper helper, ChunkPos chunk) {
            this.helper = helper;
            this.level = helper.getLevel();
            this.chunk = chunk;
            stovePos = chunk.getBlockAt(15, 229, 6);
            air = stovePos.above();
            controlPos = stovePos.east(9);
            original = level.getChunkAt(stovePos);
            stove = room(stovePos);
            control = room(controlPos);
            level.setBlockAndUpdate(air.east(), FHBlocks.TEMPERATURE_SENSOR.get().defaultBlockState()
                    .setValue(BlockStateProperties.FACING, Direction.WEST));
            sensor = (TemperatureSensorBlockEntity) level.getBlockEntity(air.east());
            sensor.configure(1000, false);
            sensor.toggleSource();
        }

        /** The east wall is the chunk boundary, with the sensor looking at the air above the stove. */
        private IronRoomStoveBlockEntity room(BlockPos pos) {
            for (int x = -3; x <= 1; x++) for (int z = -2; z <= 2; z++) for (int y = -1; y <= 2; y++) {
                boolean wall = x == -3 || x == 1 || Math.abs(z) == 2 || y == -1 || y == 2;
                level.setBlockAndUpdate(pos.offset(x, y, z), (wall ? Blocks.STONE : Blocks.AIR).defaultBlockState());
            }
            level.setBlockAndUpdate(pos, FHBlocks.IRON_ROOM_STOVE.get().defaultBlockState());
            var block = (IronRoomStoveBlockEntity) level.getBlockEntity(pos);
            var port = block.getCapability(ForgeCapabilities.ITEM_HANDLER).orElseThrow(IllegalStateException::new);
            helper.assertTrue(port.insertItem(0, new ItemStack(Items.COAL), false).isEmpty()
                    && block.getFuelTicks() > 0, "one coal must ignite the real stove");
            return block;
        }

        private TiledThermalField.Sample sample(String phase) {
            var input = MinecraftThermalInput.active(level);
            var sample = new TiledThermalField.Sample();
            helper.assertTrue(input != null && input.fieldForTest().read(air.asLong(), false, sample),
                    phase + " needs a published air cell above the stove");
            return sample;
        }

        private double power() {
            return MinecraftThermalInput.active(level).physicalSourcesForTest().activeSourcePowerW(stovePos.asLong());
        }

        void heated() {
            var sample = sample("warmup");
            helper.assertTrue(power() > 0 && WorldTemperature.getTempAtBlock(level, air) > WorldTemperature.naturalAir(level, air) + 1,
                    "waiting for a distinctly heated air reading");
            record("release", sample);
        }

        void frozen() {
            var sample = sample("freeze");
            var field = MinecraftThermalInput.active(level).fieldForTest();
            helper.assertTrue(level.getChunkSource().getChunkNow(chunk.x, chunk.z) == original
                    && !level.shouldTickBlocksAt(stovePos) && level.shouldTickBlocksAt(air.east())
                    && !field.canAdvance(SectionPos.asLong(air)) && power() == 0,
                    "waiting for the loaded border to freeze while its neighbour still ticks");
            frozenTick = sample.sampleTick();
            frozenAir = sample.temperatureC();
            frozenReading = WorldTemperature.getTempAtBlock(level, air);
            helper.assertTrue(frozenReading > WorldTemperature.naturalAir(level, air) + 1, "lost warmth at freeze");
            controlTick = field.sectionSampleTick(SectionPos.asLong(controlPos));
            fuel = stove.getFuelTicks();
            controlFuel = control.getFuelTicks();
            record("frozen", sample);
        }

        void checkFrozenAndResume() {
            var sample = sample("old frame");
            var field = MinecraftThermalInput.active(level).fieldForTest();
            record("old frame", sample);
            helper.assertTrue(level.getChunkSource().getChunkNow(chunk.x, chunk.z) == original
                    && !field.canAdvance(SectionPos.asLong(air)) && sample.sampleTick() == frozenTick
                    && level.getGameTime() - frozenTick > MinecraftThermalInput.MAX_PUBLICATION_AGE_TICKS
                    && sample.temperatureC() == frozenAir && stove.getFuelTicks() == fuel && power() == 0,
                    "a visible stopped stove advanced its frame, cooled or spent fuel");
            helper.assertTrue(control.getFuelTicks() < controlFuel && field.sectionSampleTick(SectionPos.asLong(controlPos)) > controlTick,
                    "the neighbouring stove and its solver must keep running");
            helper.assertTrue(frozenReading > WorldTemperature.naturalAir(level, air) + 1
                    && WorldTemperature.getTempAtBlock(level, air) == frozenReading && sensor.getTemperature() == frozenReading,
                    "the live sensor must read the frozen air across the border beyond the freshness limit");
            resumedAt = level.getGameTime();
            level.setChunkForced(chunk.x, chunk.z, true);
        }

        void resumed() {
            var sample = sample("resume");
            helper.assertTrue(sample.sampleTick() > resumedAt && stove.getFuelTicks() < fuel && power() > 0
                    && MinecraftThermalInput.active(level).fieldForTest().canAdvance(SectionPos.asLong(air)),
                    "waiting for fuel use and a fresh thermal frame after resuming");
            helper.assertTrue(fuel - stove.getFuelTicks() <= level.getGameTime() - resumedAt + 1,
                    "the stove charged for paused time");
            record("resumed", sample);
        }

        void unloaded() {
            helper.assertTrue(stove.isRemoved() && level.getChunkSource().getChunkNow(chunk.x, chunk.z) == null,
                    "waiting for actual block entity removal and chunk unload");
            fuel = stove.getFuelTicks();
        }

        void reload() {
            tickets = chunk;
            resumedAt = level.getGameTime();
            level.setChunkForced(chunk.x, chunk.z, true);
            var fresh = level.getChunkAt(stovePos);
            var restored = (IronRoomStoveBlockEntity) level.getBlockEntity(stovePos);
            helper.assertTrue(fresh != original && restored != null && restored != stove && restored.getFuelTicks() == fuel
                    && restored.getBlockState().getValue(IronRoomStoveBlock.LIT), "fuel or ignition changed while unloaded");
            stove = restored;
            float reading = WorldTemperature.getTempAtBlock(level, air);
            FHMain.LOGGER.info("STOVE_CHUNK_TICKING reload tick={} fuel={} reading={}", resumedAt, fuel, reading);
            helper.assertTrue(reading > WorldTemperature.naturalAir(level, air) + 1, "reload lost the room's stored heat");
        }

        private void record(String phase, TiledThermalField.Sample sample) {
            FHMain.LOGGER.info("STOVE_CHUNK_TICKING {} tick={} fuel={} power={} air={} frame={} reading={} sensor={}",
                    phase, level.getGameTime(), stove.getFuelTicks(), power(), sample.temperatureC(), sample.sampleTick(),
                    WorldTemperature.getTempAtBlock(level, air), sensor.getTemperature());
        }
    }
}
