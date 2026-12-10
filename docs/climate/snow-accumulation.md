# Surface Snow Accumulation And Thawing

- Status: `current` (source and GameTests verified; Overworld `runClient` visual check pending)
- Last verified: `2026-12-11`
- Scope: Stateless two-phase wind-drift and cohesion rules for surface `minecraft:snow` accumulation during snow weather, ambient warm-weather thawing, and block-light melting (including direct light melting for custom `SnowLayerBlock` variants), together with their boundary against the thermal phase solver.
- Code anchors:
  - Rules and scratch workspace (`com.teammoeg.frostedheart.content.climate`): `SnowAccumulationRules` (`tryAccumulateBaseSnow`, `tryAccumulateExtraSnow`, `tryAmbientThaw`, `tryScheduledAmbientThaw`, `ambientThawChance`, `tryBlockLightThaw`, `samplePhaseWind`, `isOpenSkySurfaceSnow`, `windDirection`)
  - Chunk tick entry points (`com.teammoeg.frostedheart.content.climate`): `ClimateBlockUpdates` (`tickAfterThunder`, `updateWeatherSnow`, `tickSnowLayer`)
  - Climate temperature lookup (`com.teammoeg.frostedheart.content.climate.gamedata.climate`): `WorldClimate` (`getTemp`, `getCoveredTemp`)
  - Thermal ownership predicate (`com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft`): `MinecraftThermalInput.isThermallyManagedSnow`
  - Wind direction law (`com.teammoeg.frostedheart.content.climate.render.fog`): `ClientMockWeather.windDirectionAt`
  - Config (`com.teammoeg.frostedheart.infrastructure.config`): `FHConfig.SERVER.WORLDGEN.enableSnowAccumulationDuringWeather`, `FHConfig.SERVER.WORLDGEN.snowAccumulationDifficulty`
  - Tests (`frostedheart_snow_accumulation`, `frostedheart_thermal_integration`): `SnowAccumulationGameTests`, `ThermalIntegrationGameTests`

## 1. Overview And Constants

Surface snow uses a stateless two-phase selection rule (`SnowAccumulationRules`) with no persistent blockstates, chunk attachments, or network packets. Each weather pick slides along a deterministic wind-aligned phase field and then polishes within a small connected neighborhood so snow accumulates and thaws in coherent sheets and wind-sculpted drifts rather than isolated single-column spikes or holes.

Source defaults in `SnowAccumulationRules` (in-code constants unless noted as runtime config):

| Symbol | Value | Unit / Meaning |
|---|---|---|
| `MAX_EXTRA_SNOW_LAYERS` | `5` | Maximum snow layer depth produced by weather accumulation (leaves 6-8 layer worldgen ramps untouched) |
| `WALK_STEPS` | `8` | Maximum single-column 8-way slide steps in Phase 1 |
| `POLISH_RADIUS` | `2` | Connected 4-neighbor BFS disk radius (blocks, `dx^2 + dz^2 <= 4`) for Phase 2 cohesive polish |
| `MAX_STEP_DELTA_Y` | `1` | Maximum vertical height difference (blocks) between adjacent connected surface columns |
| `MAX_TOTAL_DELTA_Y` | `2` | Maximum vertical height difference (blocks) from the starting column's surface elevation |
| `LEE_MAX_DISTANCE` | `12` | Maximum upwind obstacle lookback distance (blocks) for lee snowdrifts |
| `BANK_MAX_DISTANCE` | `2` | Maximum downwind obstacle lookahead distance (blocks) for windward snowbanks |
| `MAX_PHASE_LEAD` | `2.2` | Upper clamp on the phase-wind lead (in snow layers) |
| `ELEVATION_WEIGHT` | `1.0` | Score weight per block of elevation difference (`y - referenceY`) |
| `COHESION_WEIGHT` | `0.14` | Score weight on the 8-neighbor cohesion (accumulation) or exposure (thaw) term |
| `EXTRA_SNOW_MAX_BLOCK_LIGHT` | `10` | Exclusive upper block-light bound for extra snow accumulation (`blockLight < 10`) |
| `BLOCK_LIGHT_MELT_THRESHOLD` | `11` | Exclusive lower block-light bound for light-driven melting (`blockLight > 11`) |
| `AMBIENT_THAW_CHECK_INTERVAL` | `4` | Inverse per-chunk-tick probe probability (`1 / 4`) for scheduled ambient warm thaw (independent of accumulation config) |
| `AMBIENT_THAW_MIN_CHANCE` | `0.25` | Acceptance probability at `WorldTemperature.WATER_ICE_MELTS` (`2.0 C`), yielding `1 / 16` per chunk tick |
| `AMBIENT_THAW_FULL_RATE_DELTA_C` | `15.0` | Degrees Celsius above `WATER_ICE_MELTS` (`17.0 C`) where scheduled ambient thaw reaches acceptance `1.0` (`1 / 4` per chunk tick) |
| `FHConfig.SERVER.WORLDGEN.enableSnowAccumulationDuringWeather` | `true` (runtime config) | Enables `tryAccumulateExtraSnow` during rain/snow weather |
| `FHConfig.SERVER.WORLDGEN.snowAccumulationDifficulty` | `16` (runtime config, `>= 1`) | Inverse per-chunk-tick probability (`1 / difficulty`) for `tryAccumulateExtraSnow` only |

## 2. Phase Wind-Drift Field

Wind direction `theta` (radians, `0` along `+X`, `pi/2` along `+Z`) is computed directly from `level.getDayTime()` via `ClientMockWeather.windDirectionAt(dayTime)`, matching the client snowfall and snow-lee direction. Let `windX = cos(theta)` and `windZ = sin(theta)`.

For a surface column `(x, z)` with `surface = motionTopY(x, z)`:

1. **Wind-aligned fractal noise (`base`, range `[0, 1.3]`):**
   - `along = x * windX + z * windZ`, `across = -x * windZ + z * windX`.
   - Domain warp `warp = (fractalNoise(seed, x / 14 + 11.3, z / 14 - 4.7, 2) - 0.5) * 3.5`, where `seed = level.getSeed() ^ 0x5C0197L` (cached per `ServerLevel` via `WeakReference`).
   - `wave = fractalNoise(seed, (along + warp) / 22, (across + 0.5 * warp) / 10, 2)`.
   - `base = 1.3 * smoothstep(0.2, 0.8, wave)`.
2. **Solid-obstacle lee (`lee`, range `[0, 1]`):**
   - Obstacle height uses `shelterTop(ox, oz) = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, lx, lz) + 1` (minus `1` if `top > minPossibleSurfaceY` and the top block is `minecraft:snow`), so porous tree canopies (`LeavesBlock`) do not cast solid-wall drifts.
   - For `d = 1 .. 12` upwind (`x - windX * d`, `z - windZ * d`), a 3-wide cross-wind average with `sideWeight = max(0.25, 0.85 - 0.04 * d)` and per-column obstacle height clamped to `[0, 3.5]` gives `obstacle(d)`.
   - `lee = max_d clamp01(obstacle(d) - 0.30 * d)` (terminates early when `3.5 - 0.30 * d <= lee` or `lee >= 1.0`).
3. **Windward banking (`bank`, range `[0, 1]`):**
   - For `d = 1 .. 2` downwind (`x + windX * d`, `z + windZ * d`), an equal-weight 3-wide cross-wind average with obstacle height clamped to `[0, 3]` gives `obstacle(d)` (skipped when `base + 1.1 * lee >= 2.2`).
   - `bank = max_d clamp01(obstacle(d) - (d - 1))`.
4. **Total phase lead:**
   - `phaseWind = clamp(base + 1.1 * lee + 0.5 * bank, 0.0, 2.2)`.

Because `phaseWind` acts only as a phase lead in the score rather than a per-column cap, lee hollows and ridges deepen earlier in a storm while long storms still fill every open column up to `5` layers.

## 3. Two-Phase Selection Algorithm

Both accumulation and thawing share the same two-phase structure over traversable columns (snow or snow-survivable bare air for accumulation; snow only for thawing) that satisfy the mode's eligibility predicate:

1. **Phase 1 - Single-column guided slide (`slideAlongPhase`):**
   - Starting at `(startX, startY, startZ)`, slides up to `8` steps across eligible 8-neighbors (`|dy_step| <= 1`, `|y - startY| <= 2`) using single-column score `S_slide = layers + (y - startY) - phaseWind(x, z)`.
   - Accumulation minimizes `S_slide`; thawing maximizes `S_slide`.
   - Exact phase-bound pruning (`0.0 <= phaseWind <= 2.2`) skips neighbors that cannot improve on `bestNextScore` before evaluating `phaseWind`, and column eligibility is checked lazily only for score-improving neighbors.
2. **Phase 2 - Connected `r = 2` cohesive polish (`collectConnectedDisk` + `selectBest*Candidate`):**
   - Runs a 4-neighbor BFS from the slide endpoint within radius `2` (`|dy_step| <= 1`, `|y - startY| <= 2`, eligible columns only).
   - **Accumulation** minimizes `S_acc = layers + (y - centerY) - phaseWind - 0.14 * cohesion`, where `cohesion` sums `1.0` for each of the 8 same-Y neighbors with strictly more snow layers and `0.6` (cardinal) / `0.35` (diagonal) for adjacent opaque solid walls (`neighborY > y`). Prefers candidates with no eligible lower same-Y 4-neighbor (`!hasLowerSameYNeighbor`), falling back to the lowest score if none pass.
   - **Thawing** maximizes `S_melt = layers + (y - centerY) - phaseWind + 0.14 * exposure`, where `exposure` sums `1.0` for same-Y traversable neighbors with strictly fewer layers, `+0.6/+0.35` for drop-offs (`neighborY < y`), and `-0.6/-0.35` for adjacent opaque solid walls. Prefers candidates with no higher same-Y snow 4-neighbor (`!hasHigherSameYNeighbor`), falling back to the highest score if none pass.

## 4. Runtime Entry Points And Thermal Boundary

- **Base weather snowfall (`ClimateBlockUpdates.tickAfterThunder`):** On the `tempBlockstateUpdateIntervalTicks` weather tick while `isSnowing` and `RULE_SNOW_ACCUMULATION_HEIGHT > 0`, calls `SnowAccumulationRules.tryAccumulateBaseSnow` (capped at `min(snowAccumulationHeight, 8)`, requiring `temp < WorldTemperature.SNOW_REACHES_GROUND`, with an early exit when the picked column is already at `cap`).
- **Extra weather snow (`ClimateBlockUpdates.updateWeatherSnow`):** When `enableSnowAccumulationDuringWeather` is true and `level.isRaining()`, rolls `1 / snowAccumulationDifficulty` once per chunk tick and calls `tryAccumulateExtraSnow` (gates: `Blocks.SNOW` at picked column, `blockLight < 10`, `biome.coldEnoughToSnow`, `temp <= WorldTemperature.SNOW_REACHES_GROUND`, cap `5`):
  - Columns already at `>= 5` layers exit early without running the walk or polish; if the block directly underneath still needs a `FHBlocks.SNOWY_TERRAIN_BLOCKS` or `BlockStateProperties.SNOWY` update, only the single picked column is checked and updated.
  - Otherwise, after placing a layer via `Block.pushEntitiesUp` and `setBlockAndUpdate`, updates the terrain block under the chosen column.
- **Scheduled ambient warm thaw (`ClimateBlockUpdates.updateWeatherSnow`):** Runs independently of `enableSnowAccumulationDuringWeather` and `snowAccumulationDifficulty`. Whenever `randomTickSpeed > 0`, probes one random column at `1 / AMBIENT_THAW_CHECK_INTERVAL` (`1 / 4`) per chunk tick via `tryScheduledAmbientThaw`:
  - Exits early if the column is not `Blocks.SNOW`, is below `WorldTemperature.WATER_ICE_MELTS` (`2.0 C`), or is thermally managed (`MinecraftThermalInput.isThermallyManagedSnow`).
  - Accepts with probability `ambientThawChance(tempC) = clamp(0.25 + 0.75 * (tempC - 2.0) / 15.0, 0.25, 1.0)`: effective per-chunk-tick thaw rate scales linearly from `1 / 16` at `2 C` (~17.1 minutes for a 5-layer chunk) to `1 / 4` at `>= 17 C` (~4.3 minutes for a 5-layer chunk), removing `1` layer per accepted pick without dropping snowball items.
- **Thermal engine and light-melt boundary (`ClimateBlockUpdates.tickAfterThunder` & `tickSnowLayer`):**
  - `MinecraftThermalInput.isThermallyManagedSnow` returns `true` when the block is owned by an active thermal worker (`ownsMaterialPosition`), already carries a `DormantChunkThermalState` record, or sits inside a `MinecraftGameplayFields.guaranteedFloor >= WorldTemperature.WATER_ICE_MELTS` (e.g. generators).
  - In `tickBlocks`, open-sky surface `minecraft:snow` (`isOpenSkySurfaceSnow`, sitting at `MOTION_BLOCKING`) that is not thermally managed skips random-tick whole-stack thermal deletion (preventing random 5-to-0 holes and dormant-state churn during warm weather) and instead checks `tryBlockLightThaw`.
  - Sheltered snow below `MOTION_BLOCKING`, thermally managed snow around heat sources, and direct `SnowLayerBlock.randomTick` calls (`ClimateBlockUpdates.tickSnowLayer`) retain full thermal phase ownership. When `tryMaterialPhaseAtRandomTick` returns `GAMEPLAY`, `tickSnowLayer` delegates to `tryBlockLightThaw` (`blockLight > 11`):
    - Open-sky `minecraft:snow` slides and polishes within connected lit snow columns.
    - Sheltered `minecraft:snow` and all non-`minecraft:snow` `SnowLayerBlock` variants (`besnowed_debris`, `besnowed_twigs`, `condensed_*_ore`, `*_sludge`) melt directly in place (`1` layer per tick, calling `Block.dropResources` when clearing the last layer).

## 5. Chunk Safety, Allocation Budget, And Measured Cost

- All neighbor column and obstacle reads use a `ThreadLocal` `Workspace` with stamped `25x25` snow-column, `53x53` shelter-height, `8`-slot 4x4x4 biome-brick, precomputed wind-ray offset, and `5x5` loaded-chunk caches backed strictly by `ServerChunkCache.getChunkNow`. Unloaded chunks are treated as out of bounds and are never loaded.
- `Workspace.releaseChunks()` clears all cached `LevelChunk` and `WorldClimate` references in a `finally` block after every call so no chunk reference is retained across ticks.
- `WorldClimate.getTemp` and `WorldClimate.getCoveredTemp` read `getCapability(world).orElse(null)` directly instead of `LazyOptional.map`, eliminating per-query lambda and boxed `Float` allocations across `WorldTemperature.getTempAtBlock`.
- Measured warm-cache costs on the GameTest server (`SnowAccumulationGameTests.chunkBoundarySafetyAndZeroWarmAllocation`, 12x12 walled snowfield):
  - `samplePhaseWind`: `2.81 us/call`, `0 B` over `1,000` calls.
  - `WorldTemperature.getTempAtBlock(SURROUNDINGS)`: `1.65 us/call`, `0 B` over `1,000` calls.
  - Saturated 5-layer `tryAccumulateExtraSnow`: `0.38 us/pick`, `0 B` over `1,000` picks (~`0.01 ms/tick` across 441 ticking chunks).
  - Cold no-op `tryScheduledAmbientThaw`: `2.47 us/pick`, `0 B` over `1,000` picks (~`0.27 ms/tick` across 441 ticking chunks).
  - Active mid-storm 2-layer `tryAccumulateExtraSnow`: `78.03 us/pick`, `2,939 B/pick` (includes Minecraft `setBlockAndUpdate` at `7.61 us` / `1,216 B` and `Block.pushEntitiesUp`).
  - Active warm 3-layer `tryAmbientThaw`: `57.51 us/pick`, `1,272 B/pick` (includes `setBlockAndUpdate` at `1,216 B`).
