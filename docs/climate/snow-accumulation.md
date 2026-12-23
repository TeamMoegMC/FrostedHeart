# Surface Snow Accumulation And Thawing

- Status: `current` (source and GameTests verified; Overworld `runClient` visual check pending)
- Last verified: `2026-12-23` (column choice in section 5); `2026-12-21` (surface deposition gate `canSnowDepositOnSurface` and active-emitter snow ownership in section 5); `2026-12-11`
- Scope: Stateless two-phase wind-drift, directional structure-drift, 1-block leeward eave-spill, and cohesion rules for surface `minecraft:snow` accumulation during snow weather, ambient warm-weather thawing, and block-light melting (including direct light melting for custom `SnowLayerBlock` variants), together with their boundary against the thermal phase solver.
- Code anchors:
  - Rules and scratch workspace (`com.teammoeg.frostedheart.content.climate`): `SnowAccumulationRules` (`tryAccumulateBaseSnow`, `tryAccumulateExtraSnow`, `tryAmbientThaw`, `tryScheduledAmbientThaw`, `ambientThawChance`, `tryBlockLightThaw`, `samplePhaseWind`, `sampleStructureDriftCap`, `isOpenSkySurfaceSnow`, `isManagedSurfaceSnow`, `windDirection`)
  - Chunk tick entry points (`com.teammoeg.frostedheart.content.climate`): `ClimateBlockUpdates` (`tickAfterThunder`, `updateWeatherSnow`, `tickSnowLayer`)
  - Climate temperature lookup (`com.teammoeg.frostedheart.content.climate`, `com.teammoeg.frostedheart.content.climate.gamedata.climate`): `WorldTemperature.dimension`, `WorldClimate` (`getTemp`, `getCoveredTemp`)
  - Thermal ownership predicate (`com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft`): `MinecraftThermalInput.isThermallyManagedSnow`
  - Wind direction law (`com.teammoeg.frostedheart.content.climate.render.fog`): `ClientMockWeather.windDirectionAt`
  - Config (`com.teammoeg.frostedheart.infrastructure.config`): `FHConfig.SERVER.WORLDGEN.enableSnowAccumulationDuringWeather`, `FHConfig.SERVER.WORLDGEN.snowAccumulationDifficulty`, `FHConfig.SERVER.WORLDGEN.enableSnowStructureDrifts`
  - Tests (`frostedheart_snow_accumulation`, `frostedheart_thermal_integration`): `SnowAccumulationGameTests`, `ThermalIntegrationGameTests`

## 1. Overview And Constants

Surface snow uses a stateless two-phase selection rule (`SnowAccumulationRules`) with no custom blocks, persistent blockstates, chunk attachments, or network packets. Each weather pick slides along a deterministic wind-aligned phase field with fill-ratio structure-drift ceilings against tall walls and cliffs, then polishes within a small connected neighborhood so snow accumulates and thaws in coherent sheets and wind-sculpted drifts rather than isolated single-column spikes or holes.

Open fields, 1-block terrain steps, lone 1x1 pillars/trunks, and `minecraft:snow_block` ramps remain capped at `5` layers. Against solid building walls and `>= 2`-block cliffs, directional drifts stack up to two `minecraft:snow` blocks (`baseY` and `baseY + 1`, up to `16` total layers) and spill `1` block under high leeward eaves flush against the wall.

Source defaults in `SnowAccumulationRules` (in-code constants unless noted as runtime config):

| Symbol | Value | Unit / Meaning |
|---|---|---|
| `MAX_EXTRA_SNOW_LAYERS` | `5` | Maximum snow layer depth produced on open fields, 1-block steps, and snow-block ramps (leaves 6-8 layer worldgen ramps untouched) |
| `MAX_STRUCTURE_SNOW_LAYERS` | `16` | Maximum total stacked snow layer depth against tall structure walls and cliffs (`baseY` layers `1..8` plus `baseY + 1` layers `1..8`) |
| `STRUCTURE_MAX_EXTRA` | `10` | Maximum extra drift depth (layers) emitted by a straight tall wall before concave corner boosts |
| `STRUCTURE_SLOPE` | `2.0` | Horizontal taper slope (layers per block) for leeward structure drifts |
| `STRUCTURE_SEARCH_RADIUS` | `6` | Maximum horizontal search radius (blocks) for structure wall emitters |
| `PREVAILING_WIND_RADIANS` | `1.3` | Fixed prevailing wind angle (~SSE, mean of `ClientMockWeather.windDirectionAt`) anchoring structure drift ceilings |
| `WALK_STEPS` | `8` | Maximum single-column 8-way slide steps in Phase 1 |
| `POLISH_RADIUS` | `2` | Connected 4-neighbor BFS disk radius (blocks, `dx^2 + dz^2 <= 4`) for Phase 2 cohesive polish |
| `MAX_STEP_DELTA_Y` | `1` | Maximum vertical height difference (blocks) between adjacent connected surface columns |
| `MAX_TOTAL_DELTA_Y` | `2` | Maximum vertical height difference (blocks) from the picked column's surface elevation |
| `LEE_MAX_DISTANCE` | `12` | Maximum upwind obstacle lookback distance (blocks) for lee phase lead |
| `BANK_MAX_DISTANCE` | `2` | Maximum downwind obstacle lookahead distance (blocks) for windward phase lead |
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
| `FHConfig.SERVER.WORLDGEN.enableSnowStructureDrifts` | `true` (runtime config) | Enables directional stacked structure drifts and 1-block leeward eave spill; when `false`, behavior matches the flat `5`-layer baseline |

## 2. Phase Wind-Drift Field

Live storm wind direction `theta` (radians, `0` along `+X`, `pi/2` along `+Z`) is computed directly from `level.getDayTime()` via `ClientMockWeather.windDirectionAt(dayTime)`, matching the client snowfall and snow-lee direction. Let `windX = cos(theta)` and `windZ = sin(theta)`.

For an open-sky surface column `(x, z)` with resolved `baseY` (stepping down up to `2` contiguous `minecraft:snow` blocks from `Heightmap.Types.MOTION_BLOCKING + 1` when the top state is air or snow):

1. **Wind-aligned fractal noise (`base`, range `[0, 1.3]`):**
   - `along = x * windX + z * windZ`, `across = -x * windZ + z * windX`.
   - Domain warp `warp = (fractalNoise(seed, x / 14 + 11.3, z / 14 - 4.7, 2) - 0.5) * 3.5`, where `seed = level.getSeed() ^ 0x5C0197L` (cached per `ServerLevel` via `WeakReference`).
   - `wave = fractalNoise(seed, (along + warp) / 22, (across + 0.5 * warp) / 10, 2)`.
   - `base = 1.3 * smoothstep(0.2, 0.8, wave)`.
2. **Solid-obstacle lee (`lee`, range `[0, 1]`):**
   - Obstacle height uses `shelterTop(ox, oz) = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, lx, lz) + 1` stripping up to `2` consecutive `minecraft:snow` blocks above `minPossibleSurfaceY`, so porous tree canopies (`LeavesBlock`) and stacked snowdrifts do not cast solid-wall drifts.
   - For `d = 1 .. 12` upwind (`x - windX * d`, `z - windZ * d`), a 3-wide cross-wind average with `sideWeight = max(0.25, 0.85 - 0.04 * d)` and per-column obstacle height clamped to `[0, 3.5]` gives `obstacle(d)`.
   - `lee = max_d clamp01(obstacle(d) - 0.30 * d)` (terminates early when `3.5 - 0.30 * d <= lee` or `lee >= 1.0`).
3. **Windward banking (`bank`, range `[0, 1]`):**
   - For `d = 1 .. 2` downwind (`x + windX * d`, `z + windZ * d`), an equal-weight 3-wide cross-wind average with obstacle height clamped to `[0, 3]` gives `obstacle(d)` (skipped when `base + 1.1 * lee >= 2.2`).
   - `bank = max_d clamp01(obstacle(d) - (d - 1))`.
4. **Total phase lead:**
   - `phaseWind = clamp(base + 1.1 * lee + 0.5 * bank, 0.0, 2.2)`. Eave-spill cells use a fixed `1.8` phase lead.

## 3. Structure Drift Ceilings And 1-Block Eave Spill

When `FHConfig.SERVER.WORLDGEN.enableSnowStructureDrifts` is `true`, each column's snow ceiling (`5..16` layers) is anchored to the fixed prevailing wind angle `PREVAILING_WIND_RADIANS = 1.3` (`prevWindX = cos(1.3)`, `prevWindZ = sin(1.3)`), preventing shifting storm winds from smearing drifts into a 360-degree ring around buildings.

1. **Wall detection (`isStructureWallBlock` and `structureWallHeight`):**
   - A block counts as a structure wall when `!state.isAir() && !state.is(Blocks.SNOW) && !state.is(Blocks.SNOW_BLOCK) && !state.is(Blocks.POWDER_SNOW) && state.isSolidRender(level, pos)`. This excludes snow (preventing self-stacking feedback), leaves, glass, panes, doors, fences, slabs, and stairs while including opaque solid walls and `>= 2`-block cliffs.
   - Ground-contact height counts contiguous wall blocks upward from `surface` (`0..4`), skipping any column whose `shelterTopY < surface + 2` before reading `BlockState`s. Requires `height >= 2` (excluding 1-block steps, floating overhangs, doorways, and glass windows above 1-block foundations) with height factors `2 -> 0.65`, `3 -> 0.90`, `>= 4 -> 1.0`.
   - Requires at least `1` cardinal neighbor with `height >= 2` (excluding lone 1x1 trunks/pillars). True outside wall corners get `spanFactor = 0.68`.
2. **Directional emitter envelope (`computeStructureDriftExtra`):**
   - Iterates a static precomputed table of valid directional offsets within `STRUCTURE_SEARCH_RADIUS = 6` (~41 directional offsets instead of all 168), builds the wall's outward exposed face normal toward `(x, z)`, and computes `wallWindDot`.
   - Along-wall noise wave: `wave = 0.12 + 0.88 * smoothstep(0.18, 0.82, fractalNoise(structureSeed, wx / 7.5 + 2.3, wz / 7.5 - 4.1, 2))` with `structureSeed = level.getSeed() ^ 0x7A11D8L`.
   - **Leeward lobe (`wallWindDot > 0.35 && windAlign > 0.25 && along > 0`):** `peak = 10 * heightFactor * spanFactor * wave * smoothstep(0.35, 0.80, wallWindDot) * smoothstep(0.25, 0.78, windAlign)`, `effectiveDistance = hypot(along, 1.30 * across)`, `reach = peak / 2.0`, `contribution = peak * (1 - max(0, effectiveDistance - 1) / reach)^1.25`.
   - **Windward lobe (`wallWindDot < -0.50 && windAlign < -0.45 && along < 0`):** tighter bank (`peak` scaled by `0.28`, cross-wind scale `1.65`, slope `1.55 * 2.0`, exponent `1.30`).
   - Verifies unobstructed line-of-sight (`hasOpenDriftPath`) blocking rays through solid walls and non-eave roofed interiors.
   - Applies anisotropic tail breakup (`0.82 + 0.36 * smoothstep(0.20, 0.80, tailNoise)` when `best > 0.35`), concave inside L-corner pocket boost (`+4.0 * wallX * wallZ` when `best > 0.35`, capped at `11` extra layers -> `16` total), and cardinal doorway clearance (`0.12` at distance `1`, `0.45` at distance `2` in front of an opening with non-solid `surface`/`surface + 1`, solid lintel at `surface + 2`, and `>= 2`-tall walls on both perpendicular sides).
   - Column ceiling: `clamp(5 + round(best), 5, 16)`.
3. **1-block leeward eave spill (`ensureEave`):**
   - A covered column `(x, z)` qualifies at ground level `eaveY` when: (a) a cardinal neighbor has open-sky ground `eaveY` with `openTopY(x, z) >= eaveY + 2` (within `MAX_TOTAL_DELTA_Y` of the pick's starting surface), (b) `(x, eaveY - 1, z)` supports snow and both `eaveY` and `eaveY + 1` are air or `minecraft:snow`, (c) `(x, z)` is not itself a 1-wide doorway opening, (d) at least one cardinal neighbor is a `>= 2`-tall ground-contact wall (with at least 1 cardinal wall neighbor), and (e) `computeStructureDriftExtra(x, z, eaveY) >= 0.75` (keeping cross-wind eaves dry, 2-block-deep porches/interiors snow-free, and roof snow independent and capped at `5`).

## 4. Two-Phase Selection Algorithm

Both accumulation and thawing share the same two-phase structure over traversable columns (snow or snow-survivable bare air for accumulation; snow only for thawing, including 1-step traversal into qualifying eave cells when structure drifts are enabled) that satisfy the mode's eligibility predicate.

When structure drifts are enabled (except in `MODE_BASE_ACCUMULATE`), raw layer counts are replaced by the fill-normalized height `fillHeight = columnCap > 5 ? (totalLayers * 5.0) / columnCap : totalLayers`. On open ground (`columnCap == 5`), `fillHeight == totalLayers`; on unsaturated drift columns, `fillHeight < 5.0`, allowing saturated `5`-layer picks near structures to funnel into drifts and allowing leeward drifts to linger naturally during spring thaw.

1. **Phase 1 - Single-column guided slide (`slideAlongPhase`):**
   - Starting at `(startX, startY, startZ)`, slides up to `8` steps across eligible 8-neighbors (`|dy_step| <= 1`, `|y - startY| <= 2`) using single-column score `S_slide = fillHeight + (y - startY) - phase`.
   - Accumulation minimizes `S_slide`; thawing maximizes `S_slide`.
   - Exact phase-bound pruning (`0.0 <= phase <= 2.2`) and `fillHeight` bounds prune non-improving neighbors before computing `structureCap` and `phaseWind`, and eligibility is checked lazily only for score-improving neighbors.
2. **Phase 2 - Connected `r = 2` cohesive polish (`collectConnectedDisk` + `selectBest*Candidate`):**
   - Runs a 4-neighbor BFS from the slide endpoint within radius `2` (`|dy_step| <= 1`, `|y - startY| <= 2`, eligible columns only).
   - **Accumulation** minimizes `S_acc = fillHeight + (y - centerY) - phase - 0.14 * cohesion`, where `cohesion` sums `1.0` for each of the 8 same-Y neighbors with strictly more total layers and `0.6` (cardinal) / `0.35` (diagonal) for adjacent opaque solid walls (sampled at `y + 1` when `totalLayers >= 8`). Prefers candidates with no eligible, unsaturated lower same-Y 4-neighbor (`!hasLowerSameYNeighbor`), falling back to the lowest score if none pass.
   - **Thawing** maximizes `S_melt = fillHeight + (y - centerY) - phase + 0.14 * exposure`, where `exposure` sums `1.0` for same-Y traversable neighbors with strictly fewer total layers, `+0.6/+0.35` for drop-offs (`neighborY < y`), and `-0.6/-0.35` for adjacent opaque solid walls (sampled at `y + 1` when `totalLayers >= 8`). Prefers candidates with no higher same-Y snow 4-neighbor (`!hasHigherSameYNeighbor`), falling back to the highest score if none pass.

## 5. Runtime Entry Points And Thermal Boundary

- **Column choice (`ClimateBlockUpdates.tickAfterThunder`):** Surface columns and random tick positions come from `Level.getBlockRandomPos`, whose generator is shared by the whole level. When a chunk is visited after the same number of picks every time, that generator repeats and reaches only a part of the chunk's `256` columns. Each surface tick therefore makes one additional pick with a chance of `1/2`, which keeps every column reachable for snow, freezing, crops, and all other random ticks.
- **Base weather snowfall (`ClimateBlockUpdates.tickAfterThunder`):** On the `tempBlockstateUpdateIntervalTicks` weather tick while `isSnowing` and `RULE_SNOW_ACCUMULATION_HEIGHT > 0`, calls `SnowAccumulationRules.tryAccumulateBaseSnow` (capped at `min(snowAccumulationHeight, 8)`, requiring `temp < WorldTemperature.SNOW_REACHES_GROUND` and the surface deposition gate below).
- **Extra weather snow (`ClimateBlockUpdates.updateWeatherSnow`):** When `enableSnowAccumulationDuringWeather` is true and `level.isRaining()`, rolls `1 / snowAccumulationDifficulty` once per chunk tick and calls `tryAccumulateExtraSnow` (gates: `Blocks.SNOW` at picked column, `biome.coldEnoughToSnow`, `temp <= WorldTemperature.SNOW_REACHES_GROUND`, and the surface deposition gate below, checking `baseY + 1` when `totalLayers >= 8` so full 8-layer occlusion does not mask adjacent light or heat):
  - When `startLayers >= 5`, exits early if structure drifts are disabled or if `hasNearbyTallObstacle` finds no `MOTION_BLOCKING_NO_LEAVES >= baseY + 2` along the prevailing-wind probe offsets (`0` `BlockState` reads on open terrain), running only a single-column check if the ground below still needs a `FHBlocks.SNOWY_TERRAIN_BLOCKS` or `SNOWY` update.
  - Otherwise enters `Workspace`, slides/polishes into open-sky or 1-block eave cells, stacks onto `baseY + 1` via `Block.pushEntitiesUp` and `canSurvive` once `baseY` reaches `8` layers, and updates snowy terrain below `baseY` only when placing/growing at `baseY`.
- **Scheduled ambient warm thaw (`ClimateBlockUpdates.updateWeatherSnow`):** Runs independently of `enableSnowAccumulationDuringWeather` and `snowAccumulationDifficulty`. Whenever `randomTickSpeed > 0`, probes one random column at `1 / AMBIENT_THAW_CHECK_INTERVAL` (`1 / 4`) per chunk tick via `tryScheduledAmbientThaw`:
  - If the open-sky top (e.g. a cabin roof) is bare and structure drifts are enabled, falls back to probing a ground-level snow block at a cardinal open-sky neighbor's elevation (`openY + 2 <= openBaseY`) so eave-spill snow can never be orphaned after the roof clears.
  - Checks temperature at the top snow block (`>= 2.0 C`), verifies neither `baseY` nor `baseY + 1` is thermally managed, accepts with `ambientThawChance(tempC)`, and removes `1` layer top-down (`baseY + 1` before `baseY`) without dropping snowball items.
- **Surface deposition gate (`canSnowDepositOnSurface`, used by base, extra, and single-column snow):** snow is not deposited on a column when any of these holds:
  - Block light at the top sample is `>= EXTRA_SNOW_MAX_BLOCK_LIGHT` (`10`) and the position is not thermally managed. Light from non-thermal blocks such as glowstone keeps the old cutoff, while snow near a physical heat source is judged by the thermal checks below.
  - The substrate bulk temperature is at or above `SNOW_SUBSTRATE_MELT_TEMP_C` (`0.0 C`). The substrate is the block below bare ground or the existing snow block, read with `MinecraftThermalInput.materialTemperature`.
  - The radiant power reaching the surface skin (`MinecraftThermalInput.sampleSurfaceRadiantPowerW`, backed by `ThermalSourceRegistry.radiantPowerAtSurface`) is at least the skin's cooling, `1.5 W/K * max(0, -T_air) + 0.15 W/K * max(0, -T_sub)` (`SNOW_SKIN_AIR_CONDUCTANCE_W_PER_K`, `SNOW_SKIN_SUBSTRATE_CONDUCTANCE_W_PER_K`).
  - This stops snowfall from re-covering a tile beside a campfire that the fire keeps clear, while a roof or distance still lets snow settle normally.
- **Thermal engine and light-melt boundary (`ClimateBlockUpdates.tickAfterThunder` & `tickSnowLayer`):**
  - `MinecraftThermalInput.isThermallyManagedSnow` returns `true` when the block is owned by an active thermal worker (`ownsMaterialPosition`), already carries a `DormantChunkThermalState` record, sits inside a `MinecraftGameplayFields.guaranteedFloor >= WorldTemperature.WATER_ICE_MELTS` (e.g. generators), or (on the server thread) lies within `6` blocks of an active physical emitter (`ThermalSourceRegistry.hasActiveEmitterNear`, `ACTIVE_EMITTER_SNOW_OWNERSHIP_RADIUS_BLOCKS`). The emitter check keeps snow in a not yet admitted neighboring 4x4 Brick from falling back to block-light melting, so a campfire melts layer by layer on both sides of a Brick boundary. `tickSnowLayer` skips `tryBlockLightThaw` for managed `minecraft:snow`, while custom `SnowLayerBlock` variants keep direct light melting.
  - In `tickBlocks`, `SnowAccumulationRules.isManagedSurfaceSnow(level, pChunk, pos, state)` recognizes open-sky surface snow at `baseY` and `baseY + 1` plus qualifying 1-block leeward eave-spill stacks at `eaveY` and `eaveY + 1`. Unowned managed surface snow skips random-tick whole-stack thermal deletion (preventing `layers = 8` base pops under `y + 1` snow and dormant-state churn) and instead checks `tryBlockLightThaw`.
  - Truly sheltered/indoor snow, thermally managed snow around heat sources, and direct `SnowLayerBlock.randomTick` calls (`ClimateBlockUpdates.tickSnowLayer`) retain full thermal phase ownership. When `tryMaterialPhaseAtRandomTick` returns `GAMEPLAY`, `tickSnowLayer` delegates to `tryBlockLightThaw` (`blockLight > 11`, also checking `pos.above()` when `layers == 8` so torchlight peels stacked snow cleanly past `8` layers):
    - Open-sky and 1-block eave-spill `minecraft:snow` slide and polish within connected lit snow columns, peeling top-down from `baseY + 1` first.
    - Sheltered `minecraft:snow` (still peeling top-down if stacked) and all non-`minecraft:snow` `SnowLayerBlock` variants (`besnowed_debris`, `besnowed_twigs`, `condensed_*_ore`, `*_sludge`) melt directly in place (`1` layer per tick, calling `Block.dropResources` when clearing the last layer).

## 6. Chunk Safety, Allocation Budget, And Measured Cost

- All neighbor column, wall-height, eave, and obstacle reads use a `ThreadLocal` `Workspace` with stamped `25x25` open-sky/eave/structure-cap caches, `53x53` shelter-height and wall-height caches, `8`-slot 4x4x4 biome-brick cache, precomputed wind-ray and directional wall-emitter tables, and a `5x5` loaded-chunk cache backed strictly by `ServerChunkCache.getChunkNow`. Unloaded chunks are treated as out of bounds and are never loaded.
- `Workspace.releaseChunks()` clears all cached `LevelChunk` and `WorldClimate` references in a `finally` block after every call so no chunk reference is retained across ticks.
- `WorldTemperature.dimension` uses `worldCache.get(level)` with a null check instead of `computeIfAbsent`, and `WorldClimate.getTemp`/`getCoveredTemp` read `getCapability(world).orElse(null)` directly instead of `LazyOptional.map`.
- Measured warm-cache costs on the GameTest server (`SnowAccumulationGameTests.chunkBoundarySafetyAndZeroWarmAllocation`, 12x12 walled snowfield with chunk-straddling wall/eave check):
  - `samplePhaseWind`: `2.88 us/call`, `0 B` over `1,000` calls.
  - `WorldTemperature.getTempAtBlock(SURROUNDINGS)`: `1.77 us/call`, `0 B` over `1,000` calls.
  - Saturated open-field `tryAccumulateExtraSnow`: `1.21 us/pick`, `0 B` over `1,000` picks.
  - Saturated near-wall `tryAccumulateExtraSnow`: `79.40 us/pick`, `0 B` over `1,000` picks.
  - Cold no-op `tryScheduledAmbientThaw`: `1.72 us/pick`, `0 B` over `1,000` picks.
  - Active mid-storm 2-layer `tryAccumulateExtraSnow`: `90.10 us/pick`, `2,948 B/pick` (includes Minecraft `setBlockAndUpdate` at `7.78 us` / `1,178 B` and `Block.pushEntitiesUp`).
  - Active warm 3-layer `tryAmbientThaw`: `98.04 us/pick`, `1,257 B/pick` (includes `setBlockAndUpdate` at `1,178 B`).
