# Large-Scale Terrain Fog Cavity and Snow Lee Refinement

- Time: `2026-12-06 17:25:00 +0200`
- Author: `Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done` (implemented, shader-validated, GameTest-verified, and visually verified in `runClient`).
- Scope:
  - Modified: `FogCavity`, `FogCavityMap`, `fog_cavity_build.fsh`, `SnowLee`, `SnowLeeMap`, `snow_lee_build.fsh`, `snow_lee.glsl`, `FogCavityGameTests`, `SnowLeeGameTests`, `docs/climate/calculated-sky.md`, `docs/climate/weather-sound.md`

## Completed

**Why.** On large-scale terrain such as a 70-block mountain ridge bordering an open frozen lake with an isolated lakeside shelter, two sets of visual artifacts appeared:
- `FogCavity` allowed the distant tall mountain to subsidize the small shelter across open ground in `combineAxis`, producing a sharp axis-aligned 90-degree cavity cutout on the lake, unfeathered 1-texel drops at street mouths, and a diagonal parity split on 45-degree ravines.
- `SnowLee` projected an unbounded macro-terrain wake from tall ridges across the entire lake, pinched the open-sky visibility band to zero thickness at `leeDepth == 0` (leaving a sharp splat cutoff on the ground), and propagated voxel stair-step sawteeth across oblique lee contours.

**What changed.**
- **Multi-scale lip-capped `FogCavity` and bilateral feathering (`FogCavity`, `FogCavityMap`, `fog_cavity_build.fsh`, `snow_lee.glsl`):**
  - Expanded the GPU cavity rebuild from 12 to 14 passes (`0..5` cardinal, `6..11` diagonal, `12..13` separable height-matched bilateral Gaussian) while keeping the published `512x512` `RG32F` `(cavityHeight, cavityLip)` contract unchanged for all downstream fog and snowfall consumers.
  - Replaced the cardinal staging target with a third `RG32F` MRT attachment (`outBest`) carrying the running best lip-capped mutual-enclosure `(surfaceLift, brakeLift)` pair (`MUTUAL_RAMP = 0.75`), moved 3-texel perpendicular wall erosion into passes `0` and `6`, and evaluated `combineAxisLifts` at every doubling scale so tall slopes cannot subsidize distant isolated structures across open ground while narrow streets at a mountain foot stay enclosed wall-to-wall.
  - Added height-matched separable bilateral Gaussian feathering (`BLUR_RADIUS = 5`, `BLUR_SIGMA = 2.2`, `BLUR_HEIGHT_TOLERANCE = 2.5`, `MINIMUM_LIFT = 1.0e-4`) in passes `12..13` and replaced point-sampled `snowCavitySampleAt` in `snow_lee.glsl` with a height-matched `2x2` bilinear sample (`SNOW_CAVITY_BILINEAR_HEIGHT_TOLERANCE = 2.5`).
  - Updated `FogCavity.scan`, `bruteForceTexelPair`, and zero-allocation `NearCavityQuery` to match the 14-pass GPU pipeline.
- **Bounded `SnowLee` macro wake, across-wind opening/smoothing, and `C^1` open-sky ground band (`SnowLee`, `SnowLeeMap`, `snow_lee_build.fsh`, `snow_lee.glsl`):**
  - Updated open-sky `snowLeeShare` / `SnowLee.leeShare` to a `C^1` smoothstep across `[leeHeight - min(leeBand, 1.25), leeHeight + min(leeBand, leeDepth)]`, removing the ground-level splat step while keeping overhangs (`worldY < columnHeight - 1.0`) strictly dry below `leeHeight` and keeping flake motion braking driven solely by `FogCavityMap`.
  - Split `SnowLeeMap` into ping-pong `RGBA32F` (`GL_NEAREST`) work targets for passes `0..8` and double-buffered `RG32F` (`GL_LINEAR`) published targets for pass `9` (`TOTAL_PASSES = 10`).
  - Added soft-capped positive relief (`RELIEF_CAP_KNEE = 10.0`, `RELIEF_CAP_TAIL = 4.0`) and a steep bluff wake channel (`BLUFF_WAKE_SLOPE = 1.5`) so tall mountain ridges remain anchored at the rim while reattaching near the shoreline instead of blanketing open lakes.
  - Added pass `9` (`SNOW_LEE_SMOOTH_ACROSS_PASS = 9`) performing a 3-texel across-wind max dilation (completing the 3-texel morphological opening after pass `8` erosion so thin 1- and 2-wide posts stay erased while 3+-wide walls keep their width) followed by an across-wind Gaussian filter (`ACROSS_SMOOTH_RADIUS = 4`, `ACROSS_SMOOTH_SIGMA = 1.8`) to eliminate voxel sawteeth on oblique lee contours.
  - Mirrored all 10 passes in `SnowLee.scan` and `SnowLee.bruteForceLeeTexel`.
- **GameTests and living documentation (`FogCavityGameTests`, `SnowLeeGameTests`, `docs/climate/calculated-sky.md`, `docs/climate/weather-sound.md`):**
  - Updated existing expectations where the new formulas intentionally refine values (lopsided ravine lip-capped surface, 3-wide wall across-wind feathering, open-sky `leeShare` checkpoints, shared GLSL constant checks) and added regression coverage for cardinal/diagonal lakeside shelters opposite 70-block mountains, 8-wide streets at a 70-block stepped mountain foot, open street mouth continuity, 45-degree ravine parity split, 70-block mountain lake reattachment, ground-level `leeShare` continuity across `leeDepth == 0`, and diagonal/oblique cliff contour smoothness.
  - Updated `docs/climate/calculated-sky.md` with the refined `FogCavity` and `SnowLee` pipelines and GameTest coverage, and corrected `WeatherSoundOutputGameTests` to `WeatherSoundPlumbingGameTests` in `docs/climate/weather-sound.md`. (`docs/climate/weather-rendering.md` covers V1 spatial weather and required no formula changes.)

**Decisions.**
- Kept flake motion braking (`snowCavityBrakeHeight`, `snowCavityWindScale`, downdraft, sink, and swirl) driven exclusively by `FogCavityMap` rather than `SnowLeeMap`, so flakes in open-sky lees retain full horizontal wind and normal impacts/splats on windward and side walls.
- Kept the published `FogCavityMap` (`512x512` `RG32F`) and `SnowLeeMap` (`1024x1024` `RG32F`) texture contracts unchanged so downstream fog and snowfall shaders required no contract changes.

**Gameplay effect.** Client-only weather rendering refinement: eliminates false cavity cutouts on open plains/lakes near tall mountains, feathers street-mouth fog and braking transitions smoothly, bounds tall-mountain snow lees to the slope and foot, and smooths ground-level snow transitions and oblique lee contours while preserving ravine/street snow settling and dry overhangs. No save, block, or network changes.

## Validation

- Shaders (`glslangValidator`): `fog_cavity_build.fsh`, `snow_lee_build.fsh`, `snow_smooth_build.fsh`, `snow_lee.glsl`, `snow_debug_surface.fsh`, `snow_debug_flakes.glsl` (GL 150 and GL 430 `SNOW_DEBUG_COMPUTE_STATE`), `snow_flake_update.fsh`, and `snow_flake_update.comp` all passed with 0 errors.
- Build (`compileJava`, `compileGameTestJava`): succeeded.
- GameTests (`frostedheart_weather`, `frostedheart_calculated_sky`): `340` of `340` passed (`0` bytes warm allocation across `NearCavityQuery`, `SnowFogWalk`, `FogStructure`, `SnowField`, and `FarHeights`).
- Client (`runClient`): verified visually across the lakeside shelter corner, mountain-edge frozen lake, and ravine/overhang regressions.
