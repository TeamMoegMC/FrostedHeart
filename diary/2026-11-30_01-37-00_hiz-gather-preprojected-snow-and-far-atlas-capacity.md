# Hi-Z Gather Depth Tiles, Pre-Projected Snow Quads, and Far-Field Cell Padding

- Time: `2026-11-30 01:37:00 +0200`
- Author: `Google Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done`, checked in game.
- Scope:
  - Changed: `FHShaders`, `SnowFarField`, `SnowfallRenderer`, `WeatherFogRenderer`, `assets/frostedheart/shaders/snow_depth_tiles.fsh`, `assets/frostedheart/shaders/snow_walk.glsl`, `assets/frostedheart/shaders/weather_fog_inject.fsh`, `assets/frostedheart/shaders/snow_far_cull.glsl`, `assets/frostedheart/shaders/snow_far_generate.glsl`, `assets/frostedheart/shaders/snow_far_compact.glsl`, `assets/frostedheart/shaders/snow_far_draw.glsl`, `assets/frostedheart/shaders/snow_flake_look.fsh`, `assets/frostedheart/shaders/snow_flakes_compact.glsl`, `assets/frostedheart/shaders/snow_flakes_draw.glsl`, `SnowFarFieldGameTests`, `SnowLeeGameTests`, `docs/climate/calculated-sky.md`

## Completed

**Why.** After adding coarse `64 x 64` Hi-Z cell culling (`1.703 ms` total weather GPU time), several inefficiencies and one ravine-boundary overflow remained on the OpenGL 4.0/4.1 path:
1. `snow_depth_tiles.fsh` ran 16 scalar `texelFetch` reads per output texel (`0.065 ms`), and `weather_fog_inject.fsh` did not skip froxel slices strictly behind opaque terrain or open-sky slices above all loaded terrain.
2. `snow_far_generate.glsl` rasterized `32 x 1` horizontal strips (50% wasted `2 x 2` pixel-quad helper lanes), and both `snow_far_draw.glsl` and `snow_flakes_draw.glsl` repeated camera matrix projection and `16 x 16` Hi-Z depth tile loops in the vertex stage on both the behind-translucent and foreground draw passes.
3. Applying Shell 0's `4.5x` peak turbulence pad uniformly across outer Shell 0 cells (where `turbFade == 0`) and the turbulence-free vertical cavity stream inflated `4`-block compact blizzard cells to `20.2`-block cubes, saturating `farCellTransformFeedback`'s `32,768`-batch limit in steep ravines and clipping trailing vertical-cavity cliff slabs whenever cells crossed a grid boundary.

**What changed.**
- **Shared OpenGL 4.0 `textureGather` Hi-Z pyramid and fog inject early-outs (`snow_depth_tiles.fsh`, `FHShaders.java`, `SnowfallRenderer.java`, `WeatherFogRenderer.java`, `weather_fog_inject.fsh`, `snow_walk.glsl`):**
  - Enabled `#version 400` + `USE_TEXTURE_GATHER` on `getSnowDepthTiles()` when `OpenGL40` is available (keeping the GL 1.50 `texelFetch` path as fallback and border path), plus an opaque-only `reductionPass == 2` mode.
  - Built the opaque-only `1/4`, `1/16`, and `1/64` Hi-Z pyramid once ahead of fog injection via `SnowfallRenderer.updateOpaqueDepthTiles` so `weather_fog_inject.fsh` skips slices strictly behind all opaque pixels in each column's bilinear neighborhood, and `SnowfallRenderer.updateDepthTiles` reuses the opaque pyramid (and skips rebuilding the `1/64` coarse level when translucent depth is present). Added step 18 to `WeatherFogRenderer.warmupWeatherShaders()`.
  - Added `aboveAllTerrain` and closed-form `openSkyUnstructured` fast paths in `snow_walk.glsl`.
- **Exact per-cell turbulence padding, nearest-first Pass 1, and doubled far-atlas headroom (`SnowFarField.java`, `SnowfallRenderer.java`, `snow_far_cull.glsl`, `snow_far_generate.glsl`, `snow_far_compact.glsl`):**
  - Split `SnowFarField.cellFlutterPad`, `cellTurbulenceMaxPad`, and monotone `cellPadAtDistance`, passing `cellTurbMaxPad = 0.0` for the vertical cavity stream and scaling Wind Shell 0's cell pad by `1.0 - smoothstep(halfSide, 2.0 * halfSide, minUnpaddedBoxDist)` in Pass 1 and `baseTurbFade` in Pass 2A.
  - Emitted Pass 1 shells nearest-first (Wind + Vertical per shell), raised `CULL_DEPTH_TILE_MAX_COUNT` from `36` to `128` so close cells buried behind steep cliffs stay occluded, doubled `STRIP_ATLAS_HEIGHT` to `2048` (`CELL_TF_CAPACITY = STRIP_ATLAS_STRIPS = 65536`, `TEXEL_Y_MASK = 2047`), and raised `VISIBLE_TF_CAPACITY` to `524288`.
- **`8 x 4` far batch tiles, pre-projected screen-space draw attributes, sign-bit `behindTranslucent`, and lossless dot cutoff (`snow_far_generate.glsl`, `snow_far_compact.glsl`, `snow_far_draw.glsl`, `snow_flake_look.fsh`, `snow_flakes_compact.glsl`, `snow_flakes_draw.glsl`, `SnowfallRenderer.java`):**
  - Switched Pass 2A to `8 x 4` tiles (100% `2 x 2` quad utilization), skipped `farHeights` reads when `fieldWeight >= 1.0`, shrank `farDrawGeom1` to `RGBA16F`, and packed `shapeIndex * 2.0 + dotAlpha` in `farDrawGeom0.w`.
  - Moved exact-box `16 x 16` Hi-Z opaque/translucent culling and screen-space streak projection into `snow_far_generate.glsl` and `snow_flake_look.fsh` (ahead of lamp and froxel fog fetches), encoding `behindTranslucent` in the alpha sign bit. Both draw passes drop `depthTiles` and check the sign bit before geometry quad expansion.
  - Added a strictly conservative analytical dot quad reach (`max(0.5, 1.5 - 0.98 * sqrt((LEAST_ALPHA / peakDotAlpha) / 3.0))`) and squared-distance early discard before `sqrt` in both draw fragment shaders.
- **Tests (`SnowFarFieldGameTests.java`, `SnowLeeGameTests.java`):**
  - Added unit checks for monotone per-cell turbulence padding across wind/vertical streams and shells, `65536`-tile `8 x 4` atlas packing up to `y = 2047`, `FAR_CELL_BASE_PAD`, `FAR_CULL_DEPTH_TILE_MAX_COUNT`, `SNOW_DEPTH_TILE_*`, `FOG_DEPTH_TILE_SHIFT`, and `SNOW_LONGEST_SHAPE_STREAK` in `snow_flake_look.fsh`.

**Gameplay effect.** Client rendering only; no gameplay, server, packet, or save changes. Eliminates steep-cliff vertical-cavity slab flickering caused by Pass 1 transform-feedback truncation while preserving identical visuals.

## Validation

- Shader validation (`glslangValidator -l`): all 14 GLSL programs (including both OpenGL 4.0 `textureGather` and GL 1.50 fallback `snow_depth_tiles` variants) compiled and linked cleanly.
- Build and GameTests (`agent-tools/gametest.sh frostedheart_weather,frostedheart_calculated_sky`): all `312` required tests passed (`200` in `frostedheart_weather`, `112` in `frostedheart_calculated_sky`).
- Checked in game (`runClient`) at the steep ravine/cliff spot (flickering gone) and the open river-ice worst-case blizzard spot (1080p fullscreen):
  - Fog total: `0.568 ms` (`inject 0.266 ms` including opaque Hi-Z build, `lamp glow 0.099 ms`, `0 bytes/frame` allocated, `selftest` `0` errors at 32 and 64 slices).
  - Snowfall total: `1.143 ms -> 1.047 ms` (`depth 0.065 -> 0.022 ms`, `motion 0.160 -> 0.158 ms`, `look 0.037 -> 0.049 ms`, `near compact 0.038 -> 0.030 ms`, `far update 0.336 -> 0.324 ms`, `behind 0.130 -> 0.112 ms`, `draw 0.377 -> 0.352 ms`; `0 bytes/frame` allocated).
  - Grand total weather GPU time: `1.703 ms -> 1.615 ms` (`-0.088 ms` over Pass 2, `2.61x` faster than the `4.222 ms` pre-optimization baseline).

## Documentation

- `docs/climate/calculated-sky.md`: updated shared `textureGather` Hi-Z depth pyramid, monotone per-cell turbulence padding, nearest-first Pass 1 with `128` coarse tiles, `8 x 4` tiles in `1024 x 2048` (`65536` batches, `524288` visible flakes), pre-projected draw targets, sign-bit `behindTranslucent`, and analytical dot-quad cutoff.

## Remaining

- Add an optional OpenGL 4.3+ compute shader fast path (Windows/Linux, keeping this OpenGL 4.0/4.1 pipeline as fallback) to bring worst-case 1080p blizzard weather GPU time below `1.000 ms`.
