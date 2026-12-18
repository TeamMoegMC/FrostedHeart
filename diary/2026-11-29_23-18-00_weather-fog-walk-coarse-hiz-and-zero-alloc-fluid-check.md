# Weather Fog Walk Caching, Zero-Alloc Camera Fluid Check, and Coarse Hi-Z Snow Culling

- Time: `2026-11-29 23:18:00 +0200`
- Author: `Google Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done`, checked in game.
- Scope:
  - Changed: `SnowFogWalk`, `WeatherFogRenderer`, `SnowFarField`, `SnowfallRenderer`, `assets/frostedheart/shaders/snow_walk.glsl`, `assets/frostedheart/shaders/snow_far_cull.glsl`, `assets/frostedheart/shaders/snow_far_generate.glsl`, `assets/frostedheart/shaders/snow_far_draw.glsl`, `assets/frostedheart/shaders/snow_flakes_draw.glsl`, `assets/frostedheart/shaders/snow_flake_update.fsh`, `SnowFarFieldGameTests`, `SnowLeeGameTests`, `docs/climate/calculated-sky.md`

## Completed

**Why.** After moving far-field snowfall generation to fragment strips (`1.717 ms` total weather GPU time), three follow-up issues remained:
1. `WeatherFogRenderer` allocated `1,248 bytes/frame` on the CPU because `applyFogBound`, `applyFogColor`, and `prepareFrame` each called vanilla `Camera.getFluidInCamera()` (`416 bytes` per call from `NearPlane`, `Vec3`, and `BlockPos` allocations).
2. `snow_walk.glsl` re-fetched `noLeavesHeights` and `cavityMap` on vertical Y steps within the same column, projected structure vectors twice per cell, and evaluated two extra 3D `fogStructure` fetches for negligible blowing-snow depths far above ground.
3. Pass 1 (`snow_far_cull.glsl`) still emitted batches for cells completely occluded behind walls, hills, or underground; Pass 2A (`snow_far_generate.glsl`) ran terrain/shelter/lee fetches before depth culling; and near/far snow shaders ran unused `smoothHeights` fetches and shape trig/`pow`/`log2` on non-shaped flakes.

**What changed.**
- **Zero-allocation camera fluid check (`WeatherFogRenderer.java`):**
  - Replaced the three `camera.getFluidInCamera()` calls with `fluidInCamera(ClientLevel, Camera)` using a reusable `BlockPos.MutableBlockPos` cached per `(SkyFrame.frameNumber(), level, camera, position)`, matching vanilla 1.20.1 `Camera.getFluidInCamera()` and `Camera.getNearPlane()` exactly.
- **Fog walk column caching and blowing structure floor (`snow_walk.glsl`, `SnowFogWalk.java`, `WeatherFogRenderer.java`):**
  - Added `relativeHighestSurface` to skip `noLeavesHeights` reads on rays above the highest loaded surface plus the blowing-snow cutoff, cached `noLeavesHeights` and `cavityMap` per `(columnX, columnZ)` along each ray, hoisted `cavityOn`, `blowingMaxRelY`, `structureCoverageClamped`, and `structureStep` out of both DDA loops, and skipped blowing-snow 3D structure fetches below `SNOW_WALK_BLOWING_STRUCTURE_MIN_DEPTH = 5.0e-4` (mirrored identically in `SnowFogWalk.BLOWING_STRUCTURE_MIN_DEPTH`).
- **Coarse `64 x 64` Hi-Z Pass 1 culling and snow shader ALU/fetch trims (`SnowFarField.java`, `SnowfallRenderer.java`, `snow_far_cull.glsl`, `snow_far_generate.glsl`, `snow_far_draw.glsl`, `snow_flakes_draw.glsl`, `snow_flake_update.fsh`):**
  - Added a 3rd `4 x 4` Hi-Z reduction pass (`1/16 -> 1/64`, `RG32F` `depthTileCoarseTexture`) reusing `snow_depth_tiles.fsh` and bound it on unit `4` ahead of Pass 1 (`snow_far_cull.glsl`) for conservative 8-corner AABB occlusion culling (padded with consistent `SnowFarField.TURBULENCE_PEAK_FACTOR = 4.5` across `cellPad`, `maxHalfStreak`, and Pass 2A bounds).
  - Added conservative early `16 x 16` Hi-Z opaque depth culling in `snow_far_generate.glsl` ahead of shelter, lee, and lighting fetches (using `ownFallSpeed + 2.0 * baseWindSpeed` for vertical cavity streaks), skipped unused `snowSmoothHeightAt` fetches in `snow_far_generate.glsl` and `snow_flake_update.fsh`, replaced double `mat4 * vec4` streak projections with single `clipHalfStreak` multiplies, gated near-flake Hi-Z culling to behind-translucent only, and moved shape trig/`pow`/`log2` inside `if (shapeWeight > 0.0)`.
- **Tests (`SnowFarFieldGameTests.java`, `SnowLeeGameTests.java`):**
  - Extended `stripAtlasTexelPackingAndDepthTileDimensions` to verify three-step `4 x 4` reduction against `depthCoarseDimension`, and added shader constant checks for `FAR_COARSE_DEPTH_TILE_SHIFT`, `FAR_CULL_DEPTH_TILE_MAX_COUNT`, `FAR_DEPTH_CULL_MARGIN`, `FAR_TURBULENCE_PEAK_FACTOR`, and `SNOW_WALK_BLOWING_STRUCTURE_MIN_DEPTH`.

**Gameplay effect.** Client rendering only; no gameplay, server, packet, or save changes. Below `5.0e-4` per-cell blowing-snow optical depth (well above the blowing layer), blowing fog structure contrast is skipped in both GPU and Java mirror walks.

## Validation

- Shader validation (`glslangValidator`): all modified GLSL 1.50 vertex, geometry, and fragment stages compiled cleanly and all multi-stage programs linked cleanly.
- Build and GameTests (`agent-tools/gametest.sh frostedheart_weather,frostedheart_calculated_sky`): all `312` required tests passed (`200` in `frostedheart_weather`, `112` in `frostedheart_calculated_sky`).
- Checked in game (`runClient`) at the open river-ice worst-case blizzard spot (1080p fullscreen max clocks):
  - Fog `inject`: `0.266 ms -> 0.255 ms`; fog total: `0.569 ms -> 0.560 ms`.
  - Snow `near look`: `0.042 ms -> 0.037 ms`; `behind`: `0.136 ms -> 0.130 ms`; `draw`: `0.386 ms -> 0.377 ms`; snowfall subtotal: `1.148 ms -> 1.143 ms` (`0 bytes/frame` allocated).
  - Grand total weather GPU time: `1.717 ms -> 1.703 ms` on open river ice (with coarse `64 x 64` Hi-Z paying off indoors, in ravines, and facing hills/walls).

## Documentation

- `docs/climate/calculated-sky.md`: updated three-step `64 x 64` Hi-Z pyramid, `fluidInCamera`, `snow_walk.glsl` column caching and blowing structure floor, and expanded GameTest coverage.

## Remaining

- Bring worst-case open river-ice total weather GPU time from `1.703 ms` down to `<= 1.000 ms` via Pass 3: `8 x 4` far-field batch tiles (eliminating `32 x 1` helper lanes), pre-projected far snow + zero-GS `GL_TRIANGLES` snow drawing with dedicated behind-translucent compaction, `textureGather` Hi-Z tiles shared with `fog inject` opaque depth culling + open-sky fast path, and compacted `near motion` re-entry.
