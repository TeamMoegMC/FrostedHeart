# Thermal Saves: Natural Freezing Without Dormant Records And A 64 KiB Compaction Budget

- Time: `2026-12-22 10:57:00 +0200`
- Author: `Claude Opus 5.6, supervised by empireu (outside contributor)`
- Status: `done` (implemented, GameTest-verified, and checked in a fresh `runClient` world)
- Scope:
  - Added: `overBudgetChunkSaveKeepsWarmRoomAir`, `untrackedColdSoilConvertsWithoutDormantRecord`, `untrackedShoreWaterFreezesWithoutDormantRecord`, and `untrackedThinIceStillFreezesThroughItsPlateau` in `ThermalPhaseAndPersistenceBehaviorGameTests`, this diary entry
  - Modified: `MinecraftPhaseController`, `DormantChunkThermalState`, `ThermalStage2CritiqueRegressionGameTests`, `docs/climate/thermal-residual-lifecycle.md`, `docs/climate/thermal-runtime-control.md`, `docs/climate/thermal-runtime-architecture-and-optimization.md`, `docs/climate/heat-production-and-network.md`, `docs/climate/data-lifecycle-and-integration.md`
  - Removed: `DormantChunkThermalState.SectionEntry.maxAbsResidual`

## Problem

Chunk saves logged `Thermal chunk NBT still exceeds 16384 byte budget after compaction` hundreds of times per session, and each such chunk had already lost all of its dormant air, which is the saved heat of its rooms. Random ticks on cold `dirt`, `gravel`, and similar terrain, mostly buried, each started a dormant `COOLING` record, and those records alone filled most chunks.

## Completed

- **Natural freezing writes no record:** in `MinecraftPhaseController.tryAtRandomTick`, a block without a record that is at or below its cooling transition temperature converts on that random tick at ambient, with `CAUSE_GAMEPLAY_TRANSITION` and no injected energy. This is the rule resident `ambientPassive` cells already follow. The fluid boundary, minimum height, biome exclusion, and analytic floor conditions still apply.
- **Air is never dropped from a save:** `DormantChunkThermalState.encodeWithinBudget` no longer removes air sections. If partial transitions, fresh lava, crops, and air alone exceed the budget, the chunk is saved over budget with a debug message.
- **Compaction budget:** `MAX_CHUNK_NBT_BYTES` is `65,536` instead of `16,384`. The format is unchanged and older saves load as before.

## Gameplay Effects

- Soil and shore water without a record freeze on the first eligible random tick instead of after a latent plateau of a few minutes (about `2.5` minutes at `-20 C` for `dirt` and shore water).
- New permafrost reads natural temperature instead of starting at `-10 C` and cooling over hours. Terrain that was never simulated no longer releases stored latent heat when its chunk is admitted.
- `thin_ice` without a record keeps its latent plateau before it becomes `ice` (about `11` minutes at `-25 C`). Converting it on one random tick would leave fresh ice thin for only about a minute in cold weather.
- Heating transitions, source `lava`, and blocks that already have a record are unchanged.

## Validation

- **New GameTests:** the three tests of changed behavior failed on the previous code (room air dropped, `water` and `dirt` not converted) and pass now. The `thin_ice` test passes on both.
- **Changed GameTest:** `overBudgetMaterialOnlySectionUsesCachedNaturalNotZero` uses two full sections, because one full section of stone fits in the new budget.
- **Headless invariants (`ThermalHeadlessValidationMain`):** `22 / 22` pass.
- **GameTests:** `frostedheart_thermal_behavior`, `frostedheart_thermal_integration`, `frostedheart`, `frostedheart_thin_ice`, `frostedheart_snow_accumulation`, `frostedheart_stoves`, and `frostedheart_icicle` (`143` tests) logged one budget message in `debug.log`, from `overBudgetChunkSaveKeepsWarmRoomAir`, which overflows on purpose. A run of `101` tests on the previous code logged `25`. `dormantMeltingPaysForEachTipAndKeepsWarning` fails as it did before. `structureDriftThawAndThermalBoundary`, `coveredBricksNeverLoseHeatToSky`, `chunkBoundarySafetyAndZeroWarmAllocation`, and `vetoedBlocksRearmOnEpochChangeAndClearOnEdit` each failed in at least one run and passed in another, and all of them also fail intermittently on earlier code.
- **Fresh `runClient` worlds with the same terrain, snow at a fixed climate time, one player, `208` ticked chunks:** after about `4` minutes on this code, `61.5%` of the dirt in ticked chunks was permafrost and `38` chunks carried thermal data, `0.13 MB` estimated in total, median `1.1 KB`, largest `16.5 KB`, with no budget message. The previous code after about `7` minutes had `11.3%` permafrost, `209` chunks with thermal data, `2.49 MB`, median `13.2 KB`, largest `26.8 KB`, and `1,321` budget warnings. Dirt records in a freezing phase went from `109,456` to `16`. No water had frozen in either world, so shore water is covered only by the GameTest.

## Remaining

- The server tick cost of the change in snow was not profiled.
- Chunks saved by earlier builds keep their terrain records until those complete or decay.
- `structureDriftThawAndThermalBoundary` expects exactly one melted layer after `1,440` random picks in the section that holds the heated snow, so a pick that melts it earlier fails the test.
