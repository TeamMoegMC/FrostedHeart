# Directional Structure Snowdrifts And Leeward Eave Spill

- Time: `2026-12-11 16:35:00 +0200`
- Author: `Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done` (implemented, compiled, GameTest-verified; Overworld `runClient` visual check pending).
- Scope:
  - Added: `diary/2026-12-11_16-35-00_structure-snowdrifts-and-eave-spill.md`
  - Modified: `FHConfig`, `SnowAccumulationRules`, `ClimateBlockUpdates`, `WorldTemperature`, `SnowAccumulationGameTests`, `ThermalIntegrationGameTests`, `docs/climate/snow-accumulation.md`

## Completed

**Why.** Surface snow accumulation previously capped all terrain uniformly at `5` layers, leaving building walls and cliffs with the same flat ceiling as open fields and leaving a `1`-block bare strip under high leeward cabin eaves.

**What changed.**
- **Server config (`FHConfig.SERVER.WORLDGEN`):**
  - Added `enableSnowStructureDrifts` (default `true`). When disabled, accumulation and thawing match the flat `5`-layer baseline without eave spill.
- **Stacked surface snow, directional structure drifts, and 1-block leeward eave spill (`SnowAccumulationRules`):**
  - Added `resolveOpenSkySnowBase` (stepping down up to `2` contiguous `minecraft:snow` blocks from `Heightmap.Types.MOTION_BLOCKING + 1`), `2`-block snow stripping in `ensureShelterTop`, and top-down `addLayerAt` / `removeLayerAt` / `removeLayerDirect` so drifts stack up to two `minecraft:snow` blocks (`1..16` total layers) and peel top-down without creating floating snow or re-updating ground terrain when growing `baseY + 1`.
  - Added ground-contact solid wall detection (`isStructureWallBlock` excluding air, snow, snow block, powder snow, and non-`isSolidRender` blocks; `structureWallHeight >= 2` with `>= 1` cardinal wall neighbor and `0.68` outside-corner taper), anchored to prevailing wind `PREVAILING_WIND_RADIANS = 1.3` with a static precomputed directional emitter table (~41 valid offsets within radius `6`), exposed-face wind dot, anisotropic leeward/windward lobes, along-wall and tail fractal noise (`level.getSeed() ^ 0x7A11D8L`), line-of-sight checks (`hasOpenDriftPath`), concave inside L-corner boost, and cardinal doorway clearance (`0.12` at distance `1`, `0.45` at distance `2`).
  - Replaced raw layer counts with fill-normalized height `fillHeight = columnCap > 5 ? (totalLayers * 5.0) / columnCap : totalLayers` across `slideAlongPhase`, `selectBestAccumulateCandidate`, and `selectBestMeltCandidate`, exempted saturated neighbors in `hasLowerSameYNeighbor`, and sampled adjacent wall cohesion/exposure at `y + 1` when `totalLayers >= 8`.
  - Added `hasNearbyTallObstacle` (`MOTION_BLOCKING_NO_LEAVES >= baseY + 2` along prevailing-wind probes) so saturated `>= 5`-layer open-field picks exit early without reading `BlockState`s, while columns near tall structures funnel excess snow into drifts.
  - Added stamped eave caches (`ensureEave`, `isQualifiedEaveAt`) allowing `1`-step traversal into high leeward overhangs (`>= 2` blocks clearance, adjacent to open-sky ground and a ground-contact tall wall, excluding doorway openings, requiring `driftExtra >= 0.75`), direct bare-roof eave fallback in `tryAmbientThawInternal`, upper-block light/temperature/thermal checks when `totalLayers >= 8`, and `isManagedSurfaceSnow(ServerLevel, LevelChunk, BlockPos, BlockState)` plus `sampleStructureDriftCap`.
- **Thermal random-tick parity (`ClimateBlockUpdates`, `WorldTemperature`):**
  - Updated `ClimateBlockUpdates.tickBlocks` to guard unowned surface snow with `SnowAccumulationRules.isManagedSurfaceSnow` so thermal random ticks do not delete the bottom `layers = 8` block of a two-block stack or `1`-block eave-spill snow while keeping indoor and thermally owned snow under thermal phase rules.
  - Replaced `worldCache.computeIfAbsent(level, WorldTempData::getWorldTemp)` in `WorldTemperature.dimension` with `worldCache.get(level)` + null check to avoid lambda allocation on warm ticks.
- **GameTests (`SnowAccumulationGameTests`, `ThermalIntegrationGameTests`):**
  - Added `structureDriftStackedLeeAndCleanCrossWind`, `structureDriftWindowDipAndDoorwayClearance`, `structureDriftEaveSpillAndOverhangIsolation`, `structureDriftThawAndThermalBoundary`, and `structureDriftConfigDisabledMatchesBaseline`.
  - Extended `chunkBoundarySafetyAndZeroWarmAllocation` with chunk-straddling wall/eave load checks and `0 B` warm allocation assertions on both saturated open-field and saturated near-wall picks.
  - Updated `ThermalIntegrationGameTests.actualChunkTicksKeepExtraSnowAndGroundRules` to isolate its sampled pedestal above the `3x3` maximum heightmap so adjacent Overworld tree canopies do not absorb snow from `branch=3`.

**Decisions.**
- Anchored structure drift ceilings to the fixed prevailing wind (`1.3 rad`) while keeping live storm wind for the phase lead so shifting storm directions do not smear drifts into a 360-degree ring.
- Precomputed the valid directional emitter offsets within radius `6` at class load to cut per-column wall checks by ~4x and avoid unnecessary cross-chunk lookups while remaining mathematically identical to the full radius-6 scan.
- Checked `baseY + 1` for block light and temperature when `layers >= 8` so full-cube 8-layer snow occlusion neither allows stacking beside torches nor stalls block-light melting at `8` layers.

**Gameplay effect.** Storms build tall, directional two-block snowdrifts against leeward building walls and `>= 2`-block cliffs (peaking in concave L-corners, dipping under glass windows, staying clearer in front of doorways, and spilling `1` block under high leeward eaves) while open fields, 1-block steps, lone trunks, snow-block ramps, cross-wind walls, and roofs stay capped at `5` layers and interiors/2-block porches stay dry. Spring thaw and torchlight melt both stacked and eave-spill snow cleanly top-down to bare ground. Fully stateless with no custom blocks, chunk attachments, or network packets.

**Documentation impact.** Updated [docs/climate/snow-accumulation.md](../docs/climate/snow-accumulation.md) with the new config flag, structure-drift and eave-spill rules, stacked snow thermal/light boundaries, and updated warm timings.

## Validation

- Build (`compileJava`, `compileGameTestJava`): succeeded (`0` errors).
- GameTests (`frostedheart_snow_accumulation`, `frostedheart_thermal_integration`, `frostedheart_snowy_leaves`): `35` of `35` passed (`15` snow accumulation, `6` thermal integration, `14` snowy leaves).
- Warm server timings and allocations (`SnowAccumulationGameTests.chunkBoundarySafetyAndZeroWarmAllocation`):
  - `samplePhaseWind`: `2.88 us/call`, `0 B` over `1,000` calls.
  - `WorldTemperature.getTempAtBlock(SURROUNDINGS)`: `1.77 us/call`, `0 B` over `1,000` calls.
  - Saturated open-field `tryAccumulateExtraSnow`: `1.21 us/pick`, `0 B` over `1,000` picks.
  - Saturated near-wall `tryAccumulateExtraSnow`: `79.40 us/pick`, `0 B` over `1,000` picks.
  - Cold no-op `tryScheduledAmbientThaw`: `1.72 us/pick`, `0 B` over `1,000` picks.
  - Active mid-storm 2-layer `tryAccumulateExtraSnow`: `90.10 us/pick`, `2,948 B/pick` (includes `setBlockAndUpdate` at `7.78 us` / `1,178 B`).
  - Active warm 3-layer `tryAmbientThaw`: `98.04 us/pick`, `1,257 B/pick` (includes `setBlockAndUpdate` at `1,178 B`).
- Client (`runClient`): pending Overworld visual check.
