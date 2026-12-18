# Phase Wind-Drift And Cohesion Surface Snow Accumulation And Thawing

- Time: `2026-12-10 22:45:00 +0200` (updated `2026-12-11 00:56:00 +0200`)
- Author: `Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done` (implemented, compiled, GameTest-verified; Overworld `runClient` visual check pending).
- Scope:
  - Added: `SnowAccumulationRules`, `SnowAccumulationGameTests`, `docs/climate/snow-accumulation.md`, `diary/2026-12-10_22-45-00_phase-wind-drift-snow-accumulation.md`
  - Modified: `ClimateBlockUpdates`, `WorldClimate`, `MinecraftThermalInput`, `ThermalIntegrationGameTests`, `docs/climate/README.md`

## Completed

**Why.** Surface snow accumulation in `ClimateBlockUpdates` previously incremented or placed snow on whichever single column a chunk random pick landed on, producing jagged multi-layer spikes across open terrain during storms. Similarly, warm-weather snow melting ran through single-block random-tick phase transitions (`minecraft:snow -> minecraft:air`), punching whole-stack holes and creating `DormantChunkThermalState` entries across open snowfields.

**What changed.**
- **Stateless two-phase wind-drift and cohesion rules (`SnowAccumulationRules`):**
  - Implemented `tryAccumulateBaseSnow`, `tryAccumulateExtraSnow`, `tryAmbientThaw`, `tryScheduledAmbientThaw`, `ambientThawChance`, `tryBlockLightThaw`, `samplePhaseWind`, `isOpenSkySurfaceSnow`, and `windDirection`.
  - Computes a deterministic wind-aligned phase lead in `[0.0, 2.2]` layers from `ClientMockWeather.windDirectionAt(level.getDayTime())`, seeded 2-octave domain-warped value noise (`level.getSeed() ^ 0x5C0197L`), 12-block upwind solid-obstacle lee (using `Heightmap.Types.MOTION_BLOCKING_NO_LEAVES` so porous leaves do not cast solid-wall drifts), and 2-block downwind windward banking.
  - Each pick runs an 8-step single-column 8-way slide (`WALK_STEPS = 8`) along `layers + elevation - phaseWind` with exact `[0.0, 2.2]` phase-bound pruning and lazy eligibility checks, followed by a connected radius-2 (`POLISH_RADIUS = 2`) cohesive polish minimizing `layers + elevation - phaseWind - 0.14 * cohesion` (accumulation, preferring columns with no eligible lower same-Y 4-neighbor, capped at `5` layers) or maximizing `layers + elevation - phaseWind + 0.14 * exposure` (thawing, preferring columns with no higher same-Y snow 4-neighbor).
  - Exits early in `tryAccumulateExtraSnow` when the picked column is already at `>= 5` layers, running only a single-column check and terrain update if the underlying block still needs permafrost or `SNOWY` conversion.
  - Keeps hot-path reads allocation-free and chunk-safe using a `ThreadLocal` `Workspace` with stamped `25x25` column, `53x53` shelter-height, `8`-slot 4x4x4 biome-brick, precomputed wind-ray offset, and `5x5` `getChunkNow` caches (releasing all `LevelChunk` and `WorldClimate` references in `finally`), plus a `WeakReference<ServerLevel>` seed cache to avoid `ServerLevelMixin_Seed`'s per-call `CallbackInfoReturnable` allocation on `level.getSeed()`.
- **Zero-allocation climate temperature lookups (`WorldClimate`):**
  - Updated `WorldClimate.getTemp` and `WorldClimate.getCoveredTemp` to read `getCapability(world).orElse(null)` directly instead of `LazyOptional.map`, eliminating per-query lambda and boxed `Float` allocations across `WorldTemperature.getTempAtBlock`.
- **Thermal ownership boundary, temperature-scaled ambient thaw, and custom `SnowLayerBlock` light melting (`MinecraftThermalInput`, `ClimateBlockUpdates`):**
  - Added `MinecraftThermalInput.isThermallyManagedSnow` returning true when a position is owned by an active thermal worker, already has a dormant thermal record, or lies inside a `MinecraftGameplayFields.guaranteedFloor >= WorldTemperature.WATER_ICE_MELTS`.
  - Updated `ClimateBlockUpdates.tickAfterThunder` to delegate base weather snowfall to `tryAccumulateBaseSnow`, skip random-tick whole-stack thermal deletion for unowned open-sky `minecraft:snow` in `tickBlocks` (still running `tryBlockLightThaw`), and run `updateWeatherSnow`.
  - Decoupled scheduled ambient warm thaw in `updateWeatherSnow` from `enableSnowAccumulationDuringWeather` and `snowAccumulationDifficulty`: extra weather snow keeps its `1 / snowAccumulationDifficulty` roll during rain/snow, while warm thaw probes independently at `1 / 4` per chunk tick (`AMBIENT_THAW_CHECK_INTERVAL = 4`) when `randomTickSpeed > 0` and accepts with probability `ambientThawChance(tempC)` scaling linearly from `0.25` at `2 C` (`1 / 16` per tick, ~17.1 minutes for 5 layers) to `1.0` at `>= 17 C` (`1 / 4` per tick, ~4.3 minutes for 5 layers).
  - Updated `ClimateBlockUpdates.tickSnowLayer` to delegate block-light melting (`blockLight > 11`) to `tryBlockLightThaw` after `tryMaterialPhaseAtRandomTick` returns `GAMEPLAY`, keeping cohesive melting for open-sky `minecraft:snow` and direct single-layer melting for sheltered `minecraft:snow` and all non-`minecraft:snow` `SnowLayerBlock` blocks (`besnowed_debris`, `besnowed_twigs`, `condensed_*_ore`, `*_sludge`).
- **GameTests (`SnowAccumulationGameTests`, `ThermalIntegrationGameTests`):**
  - Added `frostedheart_snow_accumulation` (10 tests) verifying smooth accumulation and 5-layer cap, worldgen 7-layer preservation, permafrost/`SNOWY` ground updates, base snowfall gamerule caps, paired solid-wall lee vs porous leaf walls, elevation step/roof/light/temperature bounds, smooth ambient warm thaw without dormant-state churn, config-decoupled and temperature-scaled ambient thaw rates, sheltered and thermally managed snow boundaries, connected lit-only block-light thaw, custom `SnowLayerBlock` light melting, chunk-boundary `getChunkNow` safety, and warm timing/allocation profiles.
  - Updated `ThermalIntegrationGameTests.actualChunkTicksKeepExtraSnowAndGroundRules` to place its sampled column on a temporary 4-block pedestal so the enabled/rain/temperature/layer/ground gate test isolates that column from surrounding lower Overworld terrain.

**Decisions.**
- Used the two-phase slide-plus-radius-2 polish (`WALK_STEPS = 8`, `POLISH_RADIUS = 2`) with the phase-wind field rather than a full radius-5 disk scan to reduce column, chunk, and upwind obstacle reads while keeping cohesive wind-sculpted accumulation and thawing.
- Kept `minecraft:snow` phase transitions in `MinecraftPhaseController` unchanged for active heat sources, dormant thermal entries, and sheltered snow, routing only unowned open-sky warm-weather thawing through the stateless reverse rule.
- Decoupled ambient thaw cadence from `snowAccumulationDifficulty` and scaled it with air temperature above `2 C` so accumulation tuning does not slow thawing and warmer climates clear snow faster than barely-above-freezing weather.

**Gameplay effect.** Storms build smooth, wind-aligned snowdrifts that bank against solid walls and terrain steps up to 5 layers (leaving 6-8 layer worldgen ramps intact), warm weather peels snow back smoothly layer-by-layer faster at higher temperatures with lee drifts lingering longest, and bright light sources peel connected lit snow as well as custom `SnowLayerBlock` variants. Fully stateless with no save, blockstate, config, or network changes.

**Documentation impact.** Added [docs/climate/snow-accumulation.md](../docs/climate/snow-accumulation.md) and indexed it in [docs/climate/README.md](../docs/climate/README.md).

## Validation

- Build (`compileJava`, `compileGameTestJava`): succeeded (`0` errors).
- GameTests (`frostedheart_snow_accumulation`, `frostedheart_thermal_integration`, `frostedheart_snowy_leaves`): `30` of `30` passed (`10` new snow accumulation, `6` thermal integration, `14` snowy leaves).
- Warm server timings and allocations (`SnowAccumulationGameTests.chunkBoundarySafetyAndZeroWarmAllocation`, 12x12 walled field):
  - `samplePhaseWind`: `2.81 us/call`, `0 B` over `1,000` calls.
  - `WorldTemperature.getTempAtBlock(SURROUNDINGS)`: `1.65 us/call`, `0 B` over `1,000` calls.
  - Saturated 5-layer `tryAccumulateExtraSnow`: `0.38 us/pick`, `0 B` over `1,000` picks.
  - Cold no-op `tryScheduledAmbientThaw`: `2.47 us/pick`, `0 B` over `1,000` picks.
  - Active mid-storm 2-layer `tryAccumulateExtraSnow`: `78.03 us/pick`, `2,939 B/pick` (includes `setBlockAndUpdate` at `7.61 us` / `1,216 B` and `Block.pushEntitiesUp`).
  - Active warm 3-layer `tryAmbientThaw`: `57.51 us/pick`, `1,272 B/pick` (includes `setBlockAndUpdate` at `1,216 B`).
- Client (`runClient`): pending visual check in Overworld storms and warm periods.
