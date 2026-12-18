# Lamp Froxels and Lamp March Optimization (Option A)

- Time: `2026-12-01 21:25:00 +0200`
- Author: `Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done`, checked in game.
- Scope:
  - Changed: `LampFogMarch`, `LampFogPass`, `SnowFlakes`, `SnowfallRenderer`, `WeatherFogRenderer`, `weather_fog_lamp_froxels.glsl`, `weather_fog_lamp_froxels.comp`, `weather_fog_lamp_froxels.fsh`, `weather_fog_lamp.fsh`, `weather_fog_excess.glsl`, `LampLightGameTests`, `docs/climate/calculated-sky.md`

## Completed

**Why.** After Stage C (`1.299 ms` worst-case 1080p night blizzard), `lamp glow` took `0.198 ms`, of which `Lamp froxel builds` accounted for `0.109 ms` on `32,400` columns (`240 x 135`) - slower than `weather_fog_lamp.fsh` on `4x` more pixels. The froxel shader recomputed `pow()` on every boundary flush, disabled dark `8x8x8` coarse-block skipping whenever a slab crossed a slice boundary, re-evaluated optical depth and `exp()` at lit slice boundaries and in `scaleLampLight`, marched all the way out to `rangeDistance` (`192` blocks) even though snowflakes only draw within a tighter active reach, and dispatched every screen column even when lit coarse blocks covered only part of the screen.

**What changed.**
- **Iterative boundary stepping and direct excess lookup (`weather_fog_lamp_froxels.glsl`, `LampFogMarch.froxelStepRatio`):**
  - Replaced per-boundary `pow()` calls in `lampFroxelBoundary` with a single `froxelStepRatio` multiplication per boundary step (`0` `pow()` calls per column in steady state).
  - Added `lampFroxelBoundaryOpticalDepth` reading boundary excess directly by integer boundary index (`selfTest == 0` guarded so self-test analytic fog remains exact), avoiding `log()` and slice-position inversion at exact froxel boundaries.
- **Dark `8x8x8` coarse-block skipping across slice boundaries (`weather_fog_lamp_froxels.glsl`, `LampFogMarch.walkFroxels`):**
  - Removed the `!splitsSlice` block on dark coarse skips in `part == 0`, allowing a ray inside a single dark coarse block to jump across multiple slabs and slice boundaries in one step and flush all passed boundaries with unchanged light (`spanEnd > exit` guarded in both GLSL and the Java twin).
- **Distance-keyed optical depth and synced transmittance caching (`weather_fog_lamp_froxels.glsl`, `weather_fog_lamp.fsh`):**
  - Tracked `(lampFroxelDepthDistance, lampFroxelDepthAtDistance)` and synced `lampFroxelRunningTransmittance` across march starts, lit-piece starts/exits, and OpenGL 4.1 carry handoffs so `lampFroxelShownLight` reuses the already-evaluated boundary optical depth without redundant `exp()` or excess lookups.
  - Applied the same hoisted cascade sizes/origins, synced `runningTransmittance`, and distance-keyed depth caching (`endDepthDistance`/`endDepthValue` and `splitDepthDistance`/`splitDepthValue`) to `scaleLampLight` in `weather_fog_lamp.fsh`.
- **Active snow reach cap and unified frame sizing (`SnowFlakes`, `SnowfallRenderer`, `WeatherFogRenderer`, `LampFogMarch`, `LampFogPass`):**
  - Extracted zero-allocation `SnowFlakes.computeFrameSizing` (`FrameSizing` struct) shared by `SnowfallRenderer.renderPass` and `SnowfallRenderer.activeFroxelSnowReach`, using conservative `min(baseTier, predictedTier)` plus near flutter/swirl margin (`(SNOW_FLUTTER + SNOW_CAVITY_SWIRL) * LARGEST_FLUTTER_RADIUS_SHARE`) and `WeatherFogRenderer.eyeOffset` padding.
  - Added `LampFogMarch.froxelColumnSnowLimit` (per-column Euclidean/directional Chebyshev cap with `1.12` bilinear neighbor margin and `stepRatio` guard) and `LampFogMarch.activeFroxelSliceCount`, capping both compute slice loops and OpenGL 4.1 7-slice fallback pass counts (`activeSliceCount`), and returning `0.0` on calm fog days with no snowflakes.
- **Lit-column dispatch/scissor bounds and snow read gate (`LampFogMarch.litFroxelBounds`, `LampFogPass`, `weather_fog_lamp_froxels.{comp,fsh}`, `weather_fog_excess.glsl`, `SnowfallRenderer`):**
  - Computed inclusive `litFroxelBounds` from `litScreenNdcBounds` and padded writes by `FROXEL_WRITE_BORDER_COLUMNS = 2` columns for both compute dispatch (`froxelWriteOrigin`/`froxelWriteLimit`) and OpenGL 4.1 scissor (`drawFroxels`), fast-zeroing border columns without ray setup or marching (setting `lampFroxelColumn` in compute and writing all 7 outputs + `carryOut` in fallback).
  - Reset all new uniforms in both `FroxelUniforms.setGrid` and `FroxelUniforms.setSelfTest`.
  - Wired `lampFroxelBounds` (`litFroxelBounds`) and `lampFroxelActiveSlices` to all four snow programs (`LookProgram`, `NearComputeLookProgram`, `FarGenerateProgram`, `FarComputeGenerateProgram`), gating all lamp froxel reads once in `froxelExcessAndLampAtDistance` (including near-eye and past-range branches) and clamping boundary reads to `lampFroxelActiveSlices`.

**Gameplay effect.** Client rendering only. No change to gameplay, saves, networking, or configs. All visual output stays within self-test tolerance across both OpenGL 4.3 compute and OpenGL 4.1 fallback builds.

## Validation

- Shader checks (`glslangValidator` with `FHShaders` defines and prepend order): `27` of `27` checks passed with zero errors or warnings.
- Build (`agent-tools/build.sh`): `compileJava` and `compileGameTestJava` succeeded.
- GameTests (`agent-tools/gametest.sh frostedheart_weather`): `211` of `211` passed, including new tests:
  - `LampLightGameTests.lampFroxelDarkCoarseSkipAcrossSliceBoundariesReducesStepsAndMatches`: verifies dark coarse skips across near-eye slice boundaries reduce twin step count and match unclipped/pass-split marches within `1e-4`.
  - `LampLightGameTests.lampFroxelBoundsAndSnowReachCoverAllLitColumnsAndFlakes`: verifies `activeFroxelSliceCount`, `froxelColumnSnowLimit`, `litFroxelBounds`, and `SnowFlakes.computeFrameSizing` / `froxelSnowReach` invariants (including tier lag and radius-change reset).
  - Updated shader constant and uniform contract checks across `weather_fog_lamp_froxels.{glsl,comp,fsh}`, `weather_fog_lamp.fsh`, and `weather_fog_excess.glsl`.
- Independent design review before implementation: all findings (clamping `spanEnd > exit` on dark skips, keeping `selfTest == 0` in `lampFroxelBoundaryOpticalDepth`, sharing `SnowFlakes.computeFrameSizing` with conservative tier and flutter/swirl margin, clamping boundary reads to `lampFroxelActiveSlices`, gating on `litFroxelBounds`, safe compute/fallback border zero-writes, and resetting all uniforms in both `setGrid` and `setSelfTest`) were folded in.
- In-game timing (`runClient`, 1080p fullscreen worst-case night blizzard over river ice, max GPU clocks, means over `120` frames):
  - Spot 1 (full-screen lit lamps): `Lamp froxel builds` `0.109 -> 0.079 ms` GPU (`-28%`); `lamp glow` `0.198 -> 0.174 ms` GPU (median `0.171 ms`, `-0.024 ms`); Fog total `0.639 -> 0.611 ms` GPU (median `0.608 ms`, `-0.028 ms`); Snowfall `look` `0.063 -> 0.058 ms`, Snowfall total `0.660 ms` (`0 B` alloc); combined worst-case weather **`1.271 ms`** (`-0.028 ms` vs Stage C `1.299 ms`).
  - Spot 2 (partial-screen lamps): `Lamp froxel builds` `0.083 -> 0.078 ms` GPU; Snowfall `look` `0.063 -> 0.059 ms`.
  - OpenGL 4.1 fallback (`/calculatedSky lamps froxels fallback`): `0.158 ms` GPU / `0.063 ms` CPU.
  - Self-test (`/calculatedSky lamps selftest`): `64/64` lamp march rays and `2048/2048` froxel boundaries matched the Java twin with `0` errors; `/calculatedSky lamps verify` reported `0` differing cells across all `5` cascades.

## Documentation

- `docs/climate/calculated-sky.md`: updated `Last verified`, lamp froxels description (active snow reach cap, iterative stepping, dark coarse skip across slice boundaries, lit-column write bounds and snow read gate), and `LampLightGameTests` summary.

## Remaining

- Pre-existing visual artifact identified during in-game check: a faint camera-centered box seam along major-axis switch planes (`|dx| = |dy| = |dz|`) from the `2026-11-28` `LAMP_STEP_CELLS = 2.0` slab march, amplified by the `FOG_FROXEL_NEAR = 1.0` optical-depth ramp when blowing snow or fog structures pass through the camera; scheduled as the immediate next fix.
- `0.271 ms` remains to the `1.000 ms` worst-case 1080p weather budget, with Fog `inject` (`0.238 ms`) next after the seam fix.
