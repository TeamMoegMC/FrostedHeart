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

package com.teammoeg.frostedheart.content.climate;

import com.sun.management.ThreadMXBean;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.climate.block.IcicleBlock;
import com.teammoeg.frostedheart.content.climate.data.PlantTempData;
import com.teammoeg.frostedheart.content.climate.data.StateTransitionData;
import com.teammoeg.frostedheart.content.climate.snowyleaves.SnowyLeaves;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.DormantChunkThermalState;
import com.teammoeg.frostedheart.content.climate.thermal.persistence.minecraft.MinecraftThermalChunkAttachment;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftThermalEvents;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftThermalInput;
import com.teammoeg.frostedheart.infrastructure.data.FHRecipeCachingReloadListener;
import com.teammoeg.frostedheart.util.mixin.ChunkSaveSweep;
import com.teammoeg.frostedheart.util.mixin.PendingBroadcastHolder;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import java.lang.management.ManagementFactory;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.LevelTicks;
import net.minecraft.world.ticks.ScheduledTick;
import net.minecraft.world.ticks.TickPriority;
import net.minecraftforge.common.world.ForgeChunkManager;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** The cheaper climate pass and chunk loops must keep every gameplay rule of the full scans they replace. */
@GameTestHolder("frostedheart_server_tick")
@PrefixGameTestTemplate(false)
public final class ServerTickCostGameTests {
    private static final int LATEST_OVERDUE_TICK_DELAY = 25;

    private ServerTickCostGameTests() {
    }

    @GameTest(template = "phase0a_empty", batch = "tick_section_flags", timeoutTicks = 40)
    public static void sectionFlagsFollowEveryBlockChange(GameTestHelper helper) {
        BlockState[] states = {
                Blocks.AIR.defaultBlockState(), Blocks.STONE.defaultBlockState(), Blocks.WATER.defaultBlockState(),
                Blocks.DIRT.defaultBlockState(), Blocks.PACKED_ICE.defaultBlockState(), Blocks.WHEAT.defaultBlockState(),
                Blocks.OAK_LEAVES.defaultBlockState(), Blocks.SNOW.defaultBlockState(), Blocks.LAVA.defaultBlockState()
        };
        Random random = new Random(20261223L);
        for (int round = 0; round < 40; round++) {
            LevelChunkSection section = emptySection(helper.getLevel());
            boolean expected = false;
            helper.assertTrue(!isEligible(section), "An empty section must not be eligible");
            for (int change = 0; change < 12; change++) {
                BlockState state = states[random.nextInt(states.length)];
                section.setBlockState(random.nextInt(16), random.nextInt(16), random.nextInt(16), state);
                expected |= needsClimateTick(state);
                helper.assertTrue(isEligible(section) == expected,
                        "Cached section flags must match the placed states after " + state + ": expected=" + expected);
            }
            section.recalcBlockCounts();
            boolean listed = section.getStates().maybeHas(ServerTickCostGameTests::needsClimateTick);
            helper.assertTrue(isEligible(section) == listed,
                    "Flags computed from scratch must match a palette scan: scan=" + listed);
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "tick_section_global_palette", timeoutTicks = 40)
    public static void sectionWithGlobalPaletteStaysEligible(GameTestHelper helper) {
        LevelChunkSection section = emptySection(helper.getLevel());
        int placed = 0;
        for (BlockState state : Block.BLOCK_STATE_REGISTRY) {
            if (placed == 400) {
                break;
            }
            if (!needsClimateTick(state)) {
                section.setBlockState(placed & 15, placed >> 8, placed >> 4 & 15, state);
                placed++;
            }
        }
        section.setBlockState(15, 15, 15, Blocks.DIRT.defaultBlockState());
        helper.assertTrue(isEligible(section), "Dirt placed into a section with many states must be seen");
        section.recalcBlockCounts();
        helper.assertTrue(isEligible(section), "A section whose palette lists no states must stay eligible");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "tick_flags_reload", timeoutTicks = 100)
    public static void reloadedRecipesAndTagsReplaceCachedFlags(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockState bricks = Blocks.BRICKS.defaultBlockState();
        Map<Block, PlantTempData> original = PlantTempData.cacheList;
        Map<Block, PlantTempData> extended = new HashMap<>(original);
        extended.put(Blocks.BRICKS, new PlantTempData(Blocks.BRICKS));
        try {
            helper.assertTrue(!hasPlantFlag(bricks), "Bricks must start without plant data");
            PlantTempData.cacheList = extended;
            MinecraftThermalEvents.onTagsUpdated(new TagsUpdatedEvent(level.registryAccess(), false, false));
            helper.assertTrue(hasPlantFlag(bricks), "A tag reload must drop cached state flags");
            FHRecipeCachingReloadListener.buildRecipeLists(level.getRecipeManager());
            helper.assertTrue(!hasPlantFlag(bricks), "A recipe reload must drop cached state flags");
        } finally {
            PlantTempData.cacheList = original;
            ClimateTickFlags.invalidate();
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "tick_buried_dirt", timeoutTicks = 100)
    public static void buriedDirtFreezesInSectionWithoutVanillaTicks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftThermalInput.closeActiveLevel(level);
        LevelChunk chunk = level.getChunkAt(helper.absolutePos(new BlockPos(2, 2, 2)));
        MinecraftThermalChunkAttachment attachment = (MinecraftThermalChunkAttachment) (Object) chunk;
        DormantChunkThermalState previousDormant = attachment.frostedheart$getDormantThermalState();
        BlockPos origin = new BlockPos(chunk.getPos().getMinBlockX(), 224, chunk.getPos().getMinBlockZ());
        LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(origin.getY()));
        boolean hadWorldTemperature = WorldTemperature.worldCache.containsKey(level);
        Float previousWorldTemperature = WorldTemperature.worldCache.get(level);
        try {
            attachment.frostedheart$setDormantThermalState(null);
            fillLayer(level, origin, 0, Blocks.STONE.defaultBlockState());
            fillLayer(level, origin, 1, Blocks.DIRT.defaultBlockState());
            fillLayer(level, origin, 2, Blocks.STONE.defaultBlockState());
            float baseTemperature = WorldTemperature.dimension(level);
            float naturalC = WorldTemperature.naturalAir(level, origin.above());
            WorldTemperature.worldCache.put(level, baseTemperature - 30.0F - naturalC);
            helper.assertTrue(!section.isRandomlyTicking(), "Fixture section must have no vanilla random ticks");

            int frozen = 0;
            for (int pass = 0; pass < 40 && frozen == 0; pass++) {
                ClimateBlockUpdates.tickAfterThunder(level, chunk, 256);
                frozen = countInLayer(level, origin, 1, FHBlocks.DIRT_PERMAFROST.get());
            }
            helper.assertTrue(frozen > 0, "Cold buried dirt must still freeze without vanilla ticking blocks nearby");
        } finally {
            if (hadWorldTemperature) {
                WorldTemperature.worldCache.put(level, previousWorldTemperature);
            } else {
                WorldTemperature.worldCache.remove(level);
            }
            for (int layer = 2; layer >= 0; layer--) {
                fillLayer(level, origin, layer, Blocks.AIR.defaultBlockState());
            }
            attachment.frostedheart$setDormantThermalState(previousDormant);
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "tick_context_refresh", timeoutTicks = 40)
    public static void sharedContextFollowsTheNextTick(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ClimatePassContext context = new ClimatePassContext();
        context.refreshOncePerTick(level);
        int interval = context.surfaceIntervalTicks;
        context.surfaceIntervalTicks = -1;
        context.refreshOncePerTick(level);
        helper.assertTrue(context.surfaceIntervalTicks == -1, "The context must be read once per tick");
        helper.runAfterDelay(1, () -> {
            context.refreshOncePerTick(level);
            helper.assertTrue(context.surfaceIntervalTicks == interval, "The context must be read again in the next tick");
            helper.succeed();
        });
    }

    @GameTest(template = "phase0a_empty", batch = "tick_flags_allocation", timeoutTicks = 100)
    public static void cachedFlagsDoNotAllocate(GameTestHelper helper) {
        if (!(ManagementFactory.getThreadMXBean() instanceof ThreadMXBean counter)
                || !counter.isThreadAllocatedMemorySupported()) {
            helper.succeed();
            return;
        }
        LevelChunkSection section = emptySection(helper.getLevel());
        BlockState dirt = Blocks.DIRT.defaultBlockState();
        section.setBlockState(1, 1, 1, dirt);
        int seen = ClimateTickFlags.of(section) | ClimateTickFlags.of(dirt);
        for (int warmup = 0; warmup < 64; warmup++) {
            counter.getCurrentThreadAllocatedBytes();
        }
        long before = counter.getCurrentThreadAllocatedBytes();
        for (int call = 0; call < 10_000; call++) {
            seen |= ClimateTickFlags.of(section) | ClimateTickFlags.of(dirt);
        }
        long allocated = counter.getCurrentThreadAllocatedBytes() - before;
        helper.assertTrue(allocated == 0L && seen != 0, "Reading cached flags must not allocate: bytes=" + allocated);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "tick_idle_chunk_broadcast", timeoutTicks = 40)
    public static void changesInIdleChunkAreStillSent(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos position = helper.absolutePos(new BlockPos(2, 3, 2));
        ChunkHolder holder = findHolder(level, new ChunkPos(position));
        helper.assertTrue(holder != null && holder.getTickingChunk() != null, "Fixture chunk must be ticking");
        level.setBlockAndUpdate(position, Blocks.STONE.defaultBlockState());
        helper.assertTrue(((PendingBroadcastHolder) holder).frostedheart$hasPendingBroadcast(),
                "A block change must mark its chunk for a broadcast");
        helper.runAfterDelay(20, () -> {
            boolean pending = ((PendingBroadcastHolder) holder).frostedheart$hasPendingBroadcast();
            level.setBlockAndUpdate(position, Blocks.AIR.defaultBlockState());
            helper.assertTrue(!pending, "A chunk without players nearby must still send its changes");
            helper.succeed();
        });
    }

    @GameTest(template = "phase0a_empty", batch = "tick_forced_chunk", timeoutTicks = 100)
    public static void forcedChunkWithoutPlayersKeepsTicking(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos owner = helper.absolutePos(new BlockPos(2, 2, 2));
        LevelChunk chunk = level.getChunkAt(owner);
        ChunkPos chunkPos = chunk.getPos();
        long inhabitedBefore = chunk.getInhabitedTime();
        helper.runAfterDelay(5, () -> {
            helper.assertTrue(chunk.getInhabitedTime() == inhabitedBefore,
                    "A chunk without players or a ticking ticket must not tick");
            ForgeChunkManager.forceChunk(level, FHMain.MODID, owner, chunkPos.x, chunkPos.z, true, true);
            helper.runAfterDelay(10, () -> {
                long inhabited = chunk.getInhabitedTime() - inhabitedBefore;
                ForgeChunkManager.forceChunk(level, FHMain.MODID, owner, chunkPos.x, chunkPos.z, false, true);
                helper.assertTrue(inhabited > 0L, "A chunk with a ticking ticket must tick without players nearby");
                helper.succeed();
            });
        });
    }

    @GameTest(template = "phase0a_empty", batch = "tick_overdue_scheduled", timeoutTicks = 40)
    public static void overdueTicksRunSoonAfterTheirChunkComesIntoRange(GameTestHelper helper) {
        for (int chunkX = 0; chunkX < 32; chunkX++) {
            AtomicBoolean inRange = new AtomicBoolean(true);
            AtomicInteger runs = new AtomicInteger();
            LevelTicks<String> ticks = new LevelTicks<>(position -> inRange.get(), () -> InactiveProfiler.INSTANCE);
            ChunkPos chunkPos = new ChunkPos(chunkX, 7);
            BlockPos position = chunkPos.getWorldPosition();
            ticks.addContainer(chunkPos, new LevelChunkTicks<>());

            ticks.schedule(new ScheduledTick<>("in range", position, 5L, TickPriority.NORMAL, 0L));
            for (long gameTime = 0L; gameTime < 5L; gameTime++) {
                ticks.tick(gameTime, 100, (ticked, type) -> runs.incrementAndGet());
            }
            helper.assertTrue(runs.get() == 0, "A scheduled tick must not run early");
            ticks.tick(5L, 100, (ticked, type) -> runs.incrementAndGet());
            helper.assertTrue(runs.get() == 1, "A scheduled tick in range must run on time");

            inRange.set(false);
            ticks.schedule(new ScheduledTick<>("out of range", position, 10L, TickPriority.NORMAL, 1L));
            long gameTime = 6L;
            for (; gameTime < 100L + chunkX; gameTime++) {
                ticks.tick(gameTime, 100, (ticked, type) -> runs.incrementAndGet());
            }
            helper.assertTrue(runs.get() == 1, "A scheduled tick out of range must wait");
            inRange.set(true);
            long enteredAt = gameTime;
            while (runs.get() == 1 && gameTime <= enteredAt + LATEST_OVERDUE_TICK_DELAY) {
                ticks.tick(gameTime, 100, (ticked, type) -> runs.incrementAndGet());
                gameTime++;
            }
            helper.assertTrue(runs.get() == 2, "An overdue tick must run within " + LATEST_OVERDUE_TICK_DELAY
                    + " ticks after its chunk comes into range");
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "tick_overdue_new_schedule", timeoutTicks = 40)
    public static void newTicksRunOnTimeInChunkWithDeferredTicks(GameTestHelper helper) {
        for (int chunkX = 0; chunkX < 32; chunkX++) {
            AtomicBoolean inRange = new AtomicBoolean(false);
            AtomicInteger runs = new AtomicInteger();
            LevelTicks<String> ticks = new LevelTicks<>(position -> inRange.get(), () -> InactiveProfiler.INSTANCE);
            ChunkPos chunkPos = new ChunkPos(chunkX, 7);
            BlockPos position = chunkPos.getWorldPosition();
            ticks.addContainer(chunkPos, new LevelChunkTicks<>());
            ticks.schedule(new ScheduledTick<>("overdue", position, 5L, TickPriority.NORMAL, 0L));
            for (long gameTime = 0L; gameTime <= 5L; gameTime++) {
                ticks.tick(gameTime, 100, (ticked, type) -> runs.incrementAndGet());
            }
            helper.assertTrue(runs.get() == 0, "A scheduled tick out of range must wait");

            inRange.set(true);
            ticks.schedule(new ScheduledTick<>("new", position.above(), 7L, TickPriority.NORMAL, 1L));
            ticks.tick(6L, 100, (ticked, type) -> runs.incrementAndGet());
            ticks.tick(7L, 100, (ticked, type) -> runs.incrementAndGet());
            helper.assertTrue(runs.get() == 2,
                    "A tick scheduled in range must run on time behind an overdue one, ticks run: " + runs.get());
        }
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", batch = "tick_save_sweep", timeoutTicks = 40)
    public static void saveSweepVisitsEveryChunkOncePerCycle(GameTestHelper helper) {
        Long2ObjectLinkedOpenHashMap<ChunkHolder> holders = new Long2ObjectLinkedOpenHashMap<>();
        for (ChunkHolder holder : helper.getLevel().getChunkSource().chunkMap.getChunks()) {
            holders.put(holder.getPos().toLong(), holder);
        }
        helper.assertTrue(holders.size() > ChunkSaveSweep.SWEEPS_PER_CYCLE, "Fixture must have many loaded chunks");
        Long2IntOpenHashMap visits = new Long2IntOpenHashMap();
        ChunkSaveSweep sweep = new ChunkSaveSweep();
        for (int call = 0; call < ChunkSaveSweep.SWEEPS_PER_CYCLE; call++) {
            sweep.begin(holders);
            while (sweep.hasNext()) {
                visits.addTo(sweep.next().getPos().toLong(), 1);
            }
        }
        helper.assertTrue(visits.size() == holders.size(), "Every chunk must be visited in one cycle: visited="
                + visits.size() + ", loaded=" + holders.size());
        for (int count : visits.values()) {
            helper.assertTrue(count == 1, "A chunk must be visited once per cycle, got " + count);
        }
        helper.succeed();
    }

    /** The rule that decided section eligibility before the flags were cached. */
    private static boolean needsClimateTick(BlockState state) {
        StateTransitionData transition = StateTransitionData.getData(state);
        return transition != null && transition.hasRandomTransitions()
                || IcicleBlock.canGrowRootFrom(state)
                || SnowyLeaves.isSnowableLeaf(state);
    }

    private static boolean isEligible(LevelChunkSection section) {
        return (ClimateTickFlags.of(section) & ClimateTickFlags.SECTION_ELIGIBLE) != 0;
    }

    private static boolean hasPlantFlag(BlockState state) {
        return (ClimateTickFlags.of(state) & ClimateTickFlags.PLANT) != 0;
    }

    private static LevelChunkSection emptySection(ServerLevel level) {
        return new LevelChunkSection(level.registryAccess().registryOrThrow(Registries.BIOME));
    }

    private static ChunkHolder findHolder(ServerLevel level, ChunkPos chunkPos) {
        for (ChunkHolder holder : level.getChunkSource().chunkMap.getChunks()) {
            if (holder.getPos().equals(chunkPos)) {
                return holder;
            }
        }
        return null;
    }

    private static void fillLayer(ServerLevel level, BlockPos origin, int layer, BlockState state) {
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                level.setBlock(origin.offset(x, layer, z), state, Block.UPDATE_CLIENTS);
            }
        }
    }

    private static int countInLayer(ServerLevel level, BlockPos origin, int layer, Block block) {
        int count = 0;
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                if (level.getBlockState(origin.offset(x, layer, z)).is(block)) {
                    count++;
                }
            }
        }
        return count;
    }
}
