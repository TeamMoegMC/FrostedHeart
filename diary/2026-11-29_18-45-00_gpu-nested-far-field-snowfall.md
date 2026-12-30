# GPU Nested Far-Field Snowfall Shells

- Time: `2026-11-29 18:45:00 +0200`
- Author: `Google Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done`, checked in game (follow-up density and cavity-motion polish noted below).
- Scope:
  - Added: `SnowFarField`, `assets/frostedheart/shaders/snow_far_cull.glsl`, `assets/frostedheart/shaders/snow_far_generate.glsl`, `assets/frostedheart/shaders/snow_far_draw.glsl`, `SnowFarFieldGameTests`
  - Changed: `SkySetting`, `FHShaders`, `WeatherFogRenderer`, `SnowfallRenderer`, `FogSettingsGameTests`, `docs/climate/calculated-sky.md`

## Completed

**Why.** The near periodic flake box ends at `halfSide = 20` blocks in normal snow and shrinks to `14` or `10` blocks in cold blizzards (`edgeFade = min(4, 0.15 * boxSide)`), leaving an abrupt drop into smooth fog across open terrain, down streets, and outside cave mouths, archways, and windows.

**What changed.**
- **Setting and plain-Java math twin (`SkySetting.java`, `SnowFarField.java`):**
  - Added client boolean setting `SkySetting.SNOW_FAR_FIELD` (`snowFarField`, default `true`) after `SNOW_ADAPTIVE_BOX`.
  - Added `SnowFarField` (plain Java, no client types) defining three nested world-anchored cubic shells spanning `[halfSide - edgeFade, 2 * halfSide]`, `[1.7 * halfSide, 4 * halfSide]`, and `[3.4 * halfSide, 8 * halfSide]` clamped by `fogFroxelRange` and fog optical-depth visibility cutoff (`6.24 / eyeExtinction`, extended by `+64` blocks while the eye stands under shelter so snow outside distant cave mouths stays visible through clear interior air).
  - Kept true physical flake size (`radiusScale = 1.0`) across all three shells so far flakes match near snow 1:1 at the seam and shrink naturally with perspective down to crisp `0.75 px` anti-aliased streaks, with adaptive cell sizes (`4`/`8`/`16` blocks for `boxSide <= 28` and `8`/`16`/`32` blocks for `boxSide > 28`), gentle per-shell `clusterEnergy` caps (`1.35`, `1.6`, `2.0`), and continuous overlapping-flake peak alpha `1 - (1 - baseAlpha)^clusterEnergy`.
  - Added `SnowFarField.DriftTracker` wrapping global wind and fall advection in double precision modulo `32` blocks (an exact multiple of every cell size `4`, `8`, `16`, `32`) with integer cell carries so permanent cell IDs and world positions remain exact across wraps and far from the origin, plus a `6.0 s` harmonic flutter cycle (harmonics `2`, `3`, `4`).
- **Three-pass OpenGL 4.0/4.1 `#version 150` GPU pipeline (`snow_far_cull.glsl`, `snow_far_generate.glsl`, `snow_far_draw.glsl`, `FHShaders.java`, `WeatherFogRenderer.java`, `SnowfallRenderer.java`):**
  - Pass 1 (`snow_far_cull.glsl`): tests every grid cell of each active shell against world bottom, padded shell annulus, and view frustum, emitting packed 32-bit unsigned cell-batch keys into `farCellTransformFeedback` (`16384` uints).
  - Pass 2 (`snow_far_generate.glsl`): expands surviving cell batches (up to `32` hashed flakes per batch, `384` geometry output components) using `14` distinct texture units (within OpenGL 4.1's `16`-sampler limit), evaluating partition-of-unity shell weights, Shell 0 1-tap `SnowTurbulence`, harmonic flutter, analytic 3D `SnowField` shelter crossfading over `56..64` blocks and `shownBox` edges into 2D `FarHeights` (`MOTION_BLOCKING`), `SnowLeeMap` overhang and terrain-following slope, `FogCavityMap` streak braking and swirl, `ClientLampLight`, and froxel fog transmittance into `farVisibleTransformFeedback` (`131072` flakes).
  - Pass 3 (`snow_far_draw.glsl`): draws `farVisibleTransformFeedback` ahead of near snow in both the behind-translucent and main `AFTER_WEATHER` passes using `FlakeShapeTexture` 4-tap streak shapes for seam clumps above `2.0 px` radius and pure-ALU soft streaks for all sub-`2.0 px` distant flakes.
  - Added `WeatherFogRenderer` package-private helpers (`decayLength`, `fieldFade`, `isEyeSheltered`), extended shader warmup from `14` to `17` steps for the three far programs, added per-pass GPU timers (`farUpdateTimer`, `farBehindDrawTimer`, `farDrawTimer`) reported in `/calculatedSky snow`, and maintained zero per-frame CPU heap allocations.

**Gameplay effect.** Client rendering only; no server, packet, or save changes.

## Validation

- Shader validation (`glslangValidator`): all `7` far-field GLSL 1.50 stages (`snow_far_cull` vert/geom, `snow_far_generate` vert/geom, `snow_far_draw` vert/geom/frag) passed cleanly.
- GameTests (`agent-tools/gametest.sh frostedheart_weather,frostedheart_calculated_sky`): all `311` required tests passed (`199` in `frostedheart_weather`, `112` in `frostedheart_calculated_sky`), including `SnowFarFieldGameTests` (shell bounds and sheltered visibility range, partition-of-unity blend weights, `10,000,000`-block double-precision drift wrapping across cell sizes `4`/`8`/`16`/`32` and harmonic flutter continuity, cell-batch packing and conservative annulus culling, true-perspective LOD and continuous cluster alpha, analytic `SnowField` decoding and `56..64` / `shownBox`-edge crossfade into `FarHeights`, and shared shader constant sync) and `FogSettingsGameTests` coverage for `snowFarField`.
- Checked in game (`runClient`) by the user.

## Documentation

- `docs/climate/calculated-sky.md`: added `SnowFarField`, `snowFarField`, far-field shader anchors, the GPU nested far-field snowfall architecture, and `SnowFarFieldGameTests` coverage.

## Remaining

- Follow-up polish noted during the in-game check:
  1. Far-field snow density is still lower than near-field density in heavy weather (noticeable when walking toward a cave mouth as near snow takes over).
  2. Far-field flakes still drift horizontally across braked cavities/openings because all shells share one wind-advected drift grid, whereas near-field snow brakes wind to fall vertically inside cavities.
- GPU timing check deferred to wrap-up.
