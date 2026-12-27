# Server Tick Cost Of Climate Random Ticks And Far Chunks

- Scope: the per-tick work of the climate pass on chunks near players, and the vanilla loops over all loaded chunks.
- Code:
  - Climate pass (`com.teammoeg.frostedheart.content.climate`): `ClimateBlockUpdates`, `ClimatePassContext`, `ClimateTickFlags`, `ClimateTickCache`
  - Mixins for the pass (`mixin.minecraft.climate`): `BlockStateBaseMixin_ClimateTick`, `LevelChunkSectionMixin_ClimateTick`; entry point `mixin.minecraft.thermal.ServerLevelMixin_TemperatureUpdate`
  - Mixins for far chunks (`mixin.minecraft.misc`): `ServerChunkCacheMixin_IdleChunks`, `ChunkHolderMixin_PendingBroadcast`, `LevelTicksMixin_DistantChunks`, `ChunkMapMixin_SaveSweep` with `util.mixin.ChunkSaveSweep`
- Tests: `ServerTickCostGameTests` (namespace `frostedheart_server_tick`)

## 1. Climate Pass

`ClimateBlockUpdates.tickAfterThunder` picks `randomTickSpeed` random blocks in each section that can have work. Most picks hit a block without any rule.

- **Flags per block state:** `ClimateTickFlags.of(BlockState)` caches which rules a state can trigger: `TRANSITION`, `SNOWABLE_LEAF`, `ICICLE_ROOT`, `PLANT`, `RANDOM_BLOCK`, `RANDOM_FLUID`. A pick with no flags ends after the block read.
- **Flags per section:** `ClimateTickFlags.of(LevelChunkSection)` caches the union over the section's palette. A section is visited when it has vanilla random ticks or one of the `SECTION_ELIGIBLE` flags.
  - `setBlockState` adds the flags of the new state. Removing a block does not remove flags, which matches a palette scan, because the palette also keeps states that are no longer used.
  - `recalcBlockCounts` clears the cached value.
  - A section with the global palette (more than `256` states) always counts as eligible.
- **Invalidation:** every cached value carries an epoch. `ClimateTickFlags.invalidate()` starts a new epoch, and each value is computed again on its next use. It runs after the recipe caches are rebuilt (`FHRecipeCachingReloadListener.buildRecipeLists`) and after tags are bound (`MinecraftThermalEvents.onTagsUpdated`). New code that changes what a rule reads must call it as well.
- **Weather and configuration:** `ClimatePassContext` holds them for one level tick. Each `ServerLevel` owns one. The overload without a context reads them on every call.
- **Order of rules for one pick:** transition or managed snow, snowable leaf, plant temperature, icicle root, vanilla block tick, fluid tick. The first three end the pick when they handle the block.

A mod that writes to a section's palette without `setBlockState` or `recalcBlockCounts` leaves the cached flags stale. Vanilla's own counters of ticking blocks have the same limit.

## 2. Far Chunks

A server with view distance `24` loads several thousand chunks, and only those near a player are ticked. These loops no longer visit every loaded chunk on every tick:

- **Chunk ticks (`ServerChunkCache.tickChunks`):** a chunk is left out when it has no pending block or light change to send, no player is nearby, and no ticket forces it to tick. Chunks forced through `ForgeChunkManager` with `ticking = true` keep their random ticks. A change that a chunk without pending changes receives during the loop itself is sent one tick later.
- **Scheduled ticks (`LevelTicks.sortContainersToTick`):** a chunk whose scheduled ticks are due but out of range is checked again after `10` to `25` ticks. Chunks in range are not delayed. After a chunk comes into range, its overdue ticks run within `25` ticks, or together with the next tick that is scheduled in it.
- **Autosave (`ChunkMap.processUnloads`):** each tick checks a twentieth of the loaded chunks, so each chunk is checked once per second. Vanilla waits at least `10` seconds between two saves of the same chunk. Unloading a chunk and closing the world do not use this loop.
