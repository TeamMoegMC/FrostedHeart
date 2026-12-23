# Thermal Runtime: Stored Heat Admission Race, Brick Release, And Random Tick Coverage

- Time: `2026-12-23 04:15:00 +0200`
- Author: `Claude Opus 5.6, supervised by empireu (outside contributor)`
- Status: `done` (implemented and GameTest-verified, not checked in `runClient`)
- Scope:
  - Added: `ThermalDormantAdmissionGameTests`, `ThermalWorkerLockstep`, `NaturalClimatePin`, `BiomeFill`, this diary entry
  - Modified: `MinecraftThermalInput`, `SectionResidencyManager`, `ClimateBlockUpdates`, `ThermalBehaviorSupport`, `ThermalTransitionDataGameTests`, `ThermalStage2CritiqueRegressionGameTests`, `ThermalStage3PhaseVetoGameTests`, `ThermalStage3DormantHalfLifeGameTests`, `ThermalCampfireSnowBehaviorGameTests`, `ThermalEnclosureSpillBehaviorGameTests`, `SnowAccumulationGameTests`, `docs/climate/heat-production-and-network.md`, `docs/climate/snow-accumulation.md`

## Problem

Nine thermal and snow GameTests failed in some runs and passed in others. Looking for the cause of each one showed three errors in the mod. The rest were assumptions in the tests about timing, climate, terrain, or the world seed.

## Completed

- **Stored heat is no longer lost when a chunk loads during a thermal step:** `drainPendingSources` handled a loaded chunk once and admitted its stored heat only when no worker step was running. Otherwise the heat of that chunk stayed in storage and was never simulated again until the next load. Such chunks now wait in `pendingDormantAdmissions`, and `admitPendingDormantChunks` admits up to `16` per tick between steps.
- **A held back brick release no longer restarts its cooldown:** `SectionResidencyManager.maintain` cleared the finished cooldown before it knew whether the brick could be released. A block edit in the same section, or the limit of `16` released sections per cut, then cost three more cuts each time. The cooldown now stays finished until the brick is really released.
- **Random ticks reach every column of a chunk:** `Level.getBlockRandomPos` uses a simple generator (`value * 3 + 1013904223`) that all chunks share. `ServerLevelMixin_TemperatureUpdate` replaces the rest of the vanilla chunk tick, including the random ice and snow roll that used to vary the number of picks. With a constant number of picks per tick the generator repeats, and some columns are never picked. Computed for `180` to `460` ticked chunks and `500` to `2,600` ticked sections with constant counts, about a quarter of the combinations reach at most half of the columns. This affects crops, freezing, snow, and every other random tick. `ClimateBlockUpdates.tickAfterThunder` now makes one additional pick with a chance of `1/2` on each surface tick.

## Test Changes

- `ThermalWorkerLockstep` lets the game test server wait for a running worker step at the end of each tick. The server does not sleep between ticks, so a step could otherwise span any number of them. `-Dfrostedheart.gametest.freeRunningWorker=true` turns it off.
- `NaturalClimatePin` fixes the natural temperature and stops the daylight cycle for one test. `BiomeFill` sets the biome around a test. Both restore the previous state, also after a failed test.
- `ThermalBehaviorSupport.clearAir` closes the surroundings of a test box underground, because lava, water, and gravel from the terrain could enter it. Open sky stays open.
- `SnowAccumulationGameTests` compares drifts with the cap measured at the same place, because the cap depends on the world seed.

## Validation

- `ThermalDormantAdmissionGameTests` failed in `3` of `3` runs without the change to `MinecraftThermalInput` and passed in all `26` with it.
- `editDuringMaintainShrinkKeepsTrackerAndFieldAligned` failed in `16` of `16` runs with the old cooldown rule and passed in `32` of `32` with the new one.
- `realChunkTicksFreezeOnlyTheScheduledSurfaceSample` now requires water in even and in odd columns to freeze.
- `structureDriftThawAndThermalBoundary` and `structureDriftStackedLeeAndCleanCrossWind` passed `30` times each on different positions and seeds.
- `frostedheart_thermal_behavior` passed `48 / 48`, and `frostedheart`, `frostedheart_snow_accumulation`, and `frostedheart_thermal_integration` passed `59 / 59` together.

## Remaining

- With a free running worker, `vetoedBlocksRearmOnEpochChangeAndClearOnEdit` can still see two cuts where it expects one. The normal test run is not affected.
- After a worker failure all heat goes to chunk storage and is only admitted again when a chunk loads.
