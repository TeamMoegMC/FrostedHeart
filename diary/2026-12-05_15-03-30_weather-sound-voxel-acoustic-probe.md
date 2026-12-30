# Procedural Weather Sound Voxel Acoustic Probe

- Time: `2026-12-05 15:03:30 +0200`
- Author: `Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done` (pure-Java voxel probe, live chunk-section reader, and GameTests; not yet wired to client ticks or heard in game).
- Scope:
  - Added: `AcousticMaterial`, `AcousticBlockReader`, `ClientAcousticBlockReader`, `AcousticProbe`, `WeatherSoundProbeGameTests`

## Completed

**Why.** The procedural storm synthesizer needs real-time spatial geometry read from the surrounding voxel world on the main client thread without per-tick allocation or a dependency on Weather Fog. Separating the probe behind a pure-Java `AcousticBlockReader` interface lets GameTests validate every acoustic scenario deterministically alongside a fast chunk-section reader for live worlds.

**What changed.**
- **`AcousticMaterial`:**
  - Eight material categories (`AIR_POROUS`, `LEAVES`, `GLASS_ICE`, `WOOD`, `STONE_BRICK`, `SNOW_WOOL`, `DIRT`, `WATER`) with per-block 3-band energy transmission (`tLow`, `tMid`, `tHigh`), reflection absorption (`absorption`), and glass-window flagging.
  - `AcousticMaterial.Cache` maps `Block.BLOCK_STATE_REGISTRY` ids into a single byte storing both material ordinal and a porous-grate flag (`BlockTags.FENCES`, `BlockTags.FENCE_GATES`, `Blocks.IRON_BARS`, excluding glass panes), with `clearStateCache()` for tag reloads and zero allocations on warm lookups.
- **`AcousticBlockReader` and `ClientAcousticBlockReader`:**
  - Zero-allocation primitive-coordinate interface exposing `SnowFaces` mask sets, face masks, leaves status, `AcousticMaterial`, and `noLeavesHeightAt(x, z)`.
  - Includes `AcousticBlockReader.Grid` for deterministic pure-Java GameTests (supporting both custom face masks and real `BlockState`s via `SnowFaces`).
  - `ClientAcousticBlockReader` wraps `Level` or `SnowFieldReader.ChunkLookup` with a lazy 5x5 per-probe chunk grid, single-voxel `BlockState` caching, a `51x51` O(1) stamp-cleared per-probe column-height cache, and `endProbe()` cleanup so chunk references are never retained between ticks. `noLeavesHeightAt(x, z)` always computes the leaf-free height from `MOTION_BLOCKING` by peeling leaf blocks downward while skipping empty sections.
  - Fences, fence gates, and iron bars use reserved mask set id `0xFFFF` with `openShare = 10/16` (`0.625`) on horizontal faces so sound passes through them without changing `SnowFaces`.
- **`AcousticProbe`:**
  - 32-ray world-locked Fibonacci-sphere integer DDA (`R_max = 20`, up to 4 solid blocks penetrated, leaves checked before face porosity and capped at 3 leaf hits), normalized by exact static flat-plain `OPEN_PLAIN_NORM = 19.0` with `max(0, r . a_k)^2` octahedral projection and `<= 1.0` band-sum clamping.
  - Handles stacked thin barriers (such as multi-block glass pane windows) without double-charging transmission when a ray climbs between adjacent panes, and applies a wall-slope sky-clearance check on exterior-air wall hits so horizontal rays inside deep ravines do not receive false open-horizon credit.
  - Capped 2048-cell isotropic 3D BFS (`41x41x41` O(1) stamp-cleared flat arrays, triggered only when `directOpenShare < 0.35` and under a roof, 5 Hz throttled during stationary ticks and immediate on voxel jump or forced re-probe). Finishes the first Manhattan layer that hits open sky and picks the nearest Euclidean mouth to avoid cardinal-direction tie bias, then runs greedy porous-DDA string-pulling (with exact XZ diagonal corner tie handling) to compute Euclidean bend polylines, `delta`, and Maekawa cutoff `fc_diff(delta)`.
  - Upwind heightmap lee check at `3, 6, 12, 18, 24` blocks using a 3-point lateral median at each distance (rejecting isolated 1x1 tree trunks and posts while responding immediately to real walls and cliffs), combined with horizontal ravine contrast, `edgeFactor`, `enclosure`, `meanFreePath`, `meanAbsorption`, foliage and glass-window directional accumulators, smooth portal/BFS fade across `directOpenShare = 0.20..0.35` and smooth direct-vs-BFS blending, and narrow-aperture spot clustering partitioned with `AcousticFrame.spotShare()` (`spotHiss = portalGain * spotShare`).
- **Docs:** No living documentation updated, because the probe is not wired into client gameplay audio yet.

**Decisions.**
- Every `LevelChunk` initializes an empty `MOTION_BLOCKING_NO_LEAVES` heightmap in its constructor, and client chunk packets populate only `MOTION_BLOCKING` and `WORLD_SURFACE`. Reading `MOTION_BLOCKING_NO_LEAVES` directly on a client chunk would therefore return `minBuildHeight` and mark every interior cell as open sky. Always peeling leaf blocks downward from `MOTION_BLOCKING` with a `51x51` stamp-cleared per-probe column cache makes server and client behavior identical at one lookup per non-leaf column.
- Taking the 3-point lateral median at each upwind lee distance prevents single tree trunks, fence posts, and lamp posts from cutting out outdoor snow hiss and ear buffeting while keeping full lee shelter behind walls, cabins, and cliffs.
- Fading BFS and portal contributions smoothly across `directOpenShare = 0.20..0.35` and blending direct-ray and BFS portal parameters over `directOpenShare = 0.0..0.08` avoids sudden doorway threshold jumps when stepping indoors or outdoors.
- Minecraft's outline `VoxelShape` for connected fences and iron bars is a solid 16x16 box, so `SnowFaces` marks them closed. Mapping fences, fence gates, and iron bars to reserved mask set `0xFFFF` (`openShare = 0.625`) keeps them acoustically porous without altering `SnowFaces` for weather fog.
- Finishing the first sky-open BFS Manhattan layer and choosing the closest Euclidean cell removes neighbor-order bias on diagonal caves and produces exact `delta = 0.0` on straight 45-degree tunnels.
- Requiring an overhead roof (`eyeUnderRoof`) for narrow-aperture spot clustering keeps open-sky ravines rendered cleanly in FOA `+Y` without anchoring a low mono point source above the player.

**Gameplay effect.** None yet. Nothing invokes `AcousticProbe` or `ClientAcousticBlockReader` outside GameTests until client tick wiring lands. No save or network changes.

## Validation

- Build (`compileJava` + `compileGameTestJava`): succeeded.
- GameTests (`frostedheart_weather_sound`): `29` of `29` passed (`7` plumbing + `11` DSP + `11` probe tests in `WeatherSoundProbeGameTests`). Measured values:
  - Flat snow plain: `OPEN_PLAIN_NORM = 19.0`, `sum(octLow) = sum(octMid) = sum(octHigh) = 1.0`, `lee = 1.0`, `edge = 0.0`, `enclosure = 0.0`, `alpha = 0.78`, `portalCutoffHz = 12000`, BFS skipped.
  - Upwind wall lee: `lee = 0.0` behind 5-block wall vs `1.0` upwind, `wallEdge = 0.753`; isolated 1x1 upwind trunks at `3, 6, 12, 18, 24` blocks keep `lee = 1.0`. Deep 12-block ravine: `lee = 0.0`, overhead `octHigh[+Y] = 0.087 > horizontal 0.070`, `spotWeight = 0.0`.
  - Spruce leaf canopy: `foliageGain = 1.0`, `foliageDirY = 1.000`, `directOpenShare = 0.968`, `enclosure = 0.0`, `octLow = 0.968`, `octHigh = 0.733`, BFS skipped.
  - 1x1 oak trapdoor window: closed `eastHigh = 0.00135` (`spotWeight = 0.0`, BFS blocked); open `eastHigh + spotHigh = 0.1683`, `spotWeight = 1.0`, `spotMid = spotHigh = spotHiss = 0.0757`, `spotX = 4.0`, `spotRadius = 0.82`, `portalDirX = 1.0`, `delta = 0.0`; opposite windows cancel to `spotWeight = 0.0`.
  - Doorway threshold walk across `directOpenShare = 0.20..0.35..0.50`: `portalGain` fades to `0.042` near `0.30..0.35` and `0.0` outdoors (`maxThresholdJump = 0.135`).
  - Straight 45-degree diagonal stone cave: `found = true`, `visited = 81`, `pathLen = 11.314`, `delta = 0.0`, `cutoff = 12000 Hz`, `portalDir = (0.7071, 0.0, 0.7071)`.
  - 20-block 3x3 90-degree bent stone cave: `found = true`, `visited = 192` (< `2048` cap), `pathLen = 19.06`, `delta = 4.64`, `cutoff = 180 Hz`, `portalDir = (0.992, 0.0, 0.124)`, `eastLow = 0.0537` vs `eastHigh = 0.00012`, `alpha = 0.06`. Sealed deep cave: `0.0` across all bands.
  - Materials: wood cabin `octLow = 0.214`, `eastHigh = 0.00135`, `windowHiss = 0.0`; connected glass pane window `eastHigh = 0.00728`, `windowHiss = 0.342`, `windowDirX = 0.966`; 3-block stone bunker `0.0` across all bands.
  - Connected fences and iron bars: `eastHigh = 0.141` vs solid wood `0.00135`.
  - `ClientAcousticBlockReader` leaf-peeling height lookup matches `MOTION_BLOCKING_NO_LEAVES` beneath placed spruce leaves and beneath spruce leaves over an oak roof on live `ServerLevel` chunks.
  - Performance and allocation: `197.3 us` average per forced-BFS bent-cave probe, `0 B` allocated in `AcousticProbe`, `0 B` allocated in `ClientAcousticBlockReader + AcousticProbe`.

## Remaining Work

- Wire `AcousticProbe`, `ClientAcousticBlockReader`, `StormSynthesizer`, and `StormOpenAlOutput` into `ClientWeatherSound` on client ticks, hook block changes via `LightPillarWorldChanges`, guard legacy wind playback, extend `/weatherSound` telemetry, and audition in game.
