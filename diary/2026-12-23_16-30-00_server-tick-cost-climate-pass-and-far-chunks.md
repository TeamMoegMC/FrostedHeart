# Server Tick Cost: Climate Random Ticks And Far Chunks

- Time: `2026-12-23 16:30:00 +0200`
- Author: `Claude Opus 5.6, supervised by empireu (outside contributor)`
- Status: `done` (implemented, GameTest-verified, and measured on a dedicated server, not checked in `runClient`)
- Scope:
  - Added: `ClimatePassContext`, `ClimateTickFlags`, `ClimateTickCache`, `BlockStateBaseMixin_ClimateTick`, `LevelChunkSectionMixin_ClimateTick`, `ServerChunkCacheMixin_IdleChunks`, `ChunkHolderMixin_PendingBroadcast`, `LevelTicksMixin_DistantChunks`, `ChunkMapMixin_SaveSweep`, `ChunkSaveSweep`, `PendingBroadcastHolder`, `ServerTickCostGameTests`, `docs/climate/server-tick-cost.md`, this diary entry
  - Modified: `ClimateBlockUpdates`, `ServerLevelMixin_TemperatureUpdate`, `MinecraftThermalEvents`, `FHRecipeCachingReloadListener`, `frostedheart.mixins.json`, `docs/climate/README.md`, `docs/climate/snow-accumulation.md`, `docs/climate/snowy-leaves.md`

## Problem

With one player and view distance `24`, about `5,900` chunks are loaded and `208` of them get random ticks. The server still walked all loaded chunks several times per tick, and the climate pass looked up its rules again for every random block.

## Completed

- **Climate pass:** `ClimateTickFlags` caches which rules a block state can trigger and which of them occur in a section. Most random picks now end after reading the block. The rules, their order, and their odds are unchanged. Recipe and tag reloads invalidate the cache.
- **Chunk ticks:** chunks without players nearby, without a ticket that forces ticks, and without changes to send are left out of `ServerChunkCache.tickChunks`.
- **Scheduled ticks:** a chunk whose ticks are due but out of range is checked again after `10` to `25` ticks instead of every tick. A tick that is scheduled in it later runs on time and takes the overdue ones along.
- **Autosave:** each tick checks a twentieth of the loaded chunks.

## Gameplay Effects

- Scheduled ticks that became due while a chunk was out of range can run up to `25` ticks after it comes into range.
- A chunk can be saved up to one second later than before. Closing the world and unloading chunks are not affected.

## Validation

- **Dedicated server, one simulated player, view distance `24`, simulation distance `12`, same world, four alternating runs per version, mean over one minute each.** Whole tick, with the climate pass in brackets:

  | Weather | Before | After |
  |---|---|---|
  | Clear | `16.3 ms` (`4.4 ms`) | `9.3 ms` (`1.9 ms`) |
  | Snow | `17.5 ms` (`6.4 ms`) | `11.1 ms` (`3.8 ms`) |

  The runs ranged from `15.2` to `17.5 ms` before and from `7.3` to `10.3 ms` after in clear weather, and from `15.7` to `20.4 ms` before and from `10.8` to `11.7 ms` after in snow.
- `frostedheart_server_tick` passed `11 / 11`. It covers the cached flags against a full palette scan, reloads, buried dirt, forced chunks, changes in idle chunks, overdue and new scheduled ticks, and the save sweep.
- `frostedheart_thermal_behavior`, `frostedheart`, and the thermal integration, thin ice, crop temperature, ice cave, river, section cache, and stove suites passed. In the snow, leaf, icicle, and climate cover suites, only three icicle tests failed, which also fail without this change.
- `chunkBoundarySafetyAndZeroWarmAllocation` now measures five blocks of calls and uses the lowest. A single allocation by the JVM used to fail it in about one of ten runs (`4 / 40` before, `0 / 40` after). An allocation on every call still fails it.

## Remaining

- Not tested with several players or the full pack.
- A mod that writes to a section's palette without `setBlockState` or `recalcBlockCounts` would leave the cached flags stale.
