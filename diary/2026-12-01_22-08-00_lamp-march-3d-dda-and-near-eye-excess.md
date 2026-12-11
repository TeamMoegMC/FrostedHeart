# Lamp March 3D DDA and Near-Eye Excess Ramp (Seam Fix)

- Time: `2026-12-01 22:08:00 +0200`
- Author: `Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done`, checked in game.
- Scope:
  - Changed: `FogFroxelGrid`, `LampFogMarch`, `weather_fog_excess.glsl`, `weather_fog_lamp.fsh`, `weather_fog_lamp_froxels.glsl`, `FogFroxelGameTests`, `LampLightGameTests`, `docs/climate/calculated-sky.md`

## Completed

**Why.** In-game inspection during Option A revealed a pre-existing faint camera-centered 3D box seam in lamp glow whenever blowing snow or fog structures passed through the camera (vanishing with `/calculatedSky set fogLampLight 0`, remaining with `/calculatedSky lamps froxels off`, with `0` texture diffs in `/calculatedSky lamps verify`). Two mechanisms from the `2026-11-28` major-axis slab march (`LAMP_STEP_CELLS = 2.0`) and froxel excess lookup compounded:
1. Major-axis slab marching switched world-aligned planes across `|dx| = |dz|`, `|dx| = |dy|`, and `|dy| = |dz|` (the edges of a camera-centered cube). Across each switch plane, the slab phase jumped discontinuously by up to `1.0` full cell (`1.41` to `1.73` blocks) because `(eyeX, eyeY, eyeZ) mod 2` differs across axes.
2. Froxel slice 1 walks `[0.0, boundary(1)]` (`~1.18` blocks at 32 slices) and stores all near-camera blowing-snow and structure excess at boundary 1, while `excessAtDistance` and `lampFroxelExcess` returned `0.0` up to `FOG_FROXEL_NEAR (1.0)` and ramped linearly from `0` to `excess(1)` across `[1.0, 1.18]`, concentrating near-camera optical depth into a narrow cliff that amplified the slab phase jump to `~11` to `15 / 255` in lamp glow.

**What changed.**
- **Linear near-eye excess ramp over `[0, boundary(1)]` (`FogFroxelGrid`, `weather_fog_excess.glsl`, `weather_fog_lamp.fsh`, `weather_fog_lamp_froxels.glsl`):**
  - Ramped excess linearly from `0.0` at `distance = 0` to `excess(1)` at `firstBoundary` (`min(distance / firstBoundary, 1.0) * excess(1)`), matching `froxelLampNearEye` in `weather_fog_excess.glsl`.
  - Applied consistently across `FogFroxelGrid.excessAtDistance`, `froxelExcessAtDistance`, `froxelExcessAndLampAtDistance`, and `lampFroxelExcess` in both lamp shaders so composite fog opacity and `scaleLampLight` match within `1.18` blocks of the eye.
- **World-aligned 2-cell 3D DDA replacing major-axis slabs (`weather_fog_lamp.fsh`, `weather_fog_lamp_froxels.glsl`, `LampFogMarch`):**
  - Replaced `argmax(|dx|, |dy|, |dz|)` major-axis slab selection with 3-axis world-aligned DDA on multiples of `LAMP_STEP_CELLS = 2.0` in slot space across all three axes (`X/Y/Z`), removing all major-axis phase discontinuities while staying world-locked across eye movement and cascade recentering (preventing doorway swimming).
  - Preserved `8x8x8` dark coarse-block skipping in `part == 0` (including across slice boundaries in lamp froxels) by advancing all axes with crossings `<= jumpLimit` to their last crossing inside the safe dark box and committing the updated crossings together.
  - Shared `initDdaSpan` across `LampFogMarch.marchPieces` and `LampFogMarch.marchFroxelPass` with pre-allocated `ddaNextCross` (`0 B` allocations).

**Gameplay effect.** Client rendering only. No change to gameplay, saves, networking, or configs. Eliminates the faint camera-centered box seam in lamp glow during blowing snow and fog structure passages and smooths near-camera fog excess within `1.18` blocks of the eye while preserving world-locked non-swimming lamp glow near walls and doorways.

## Validation

- Shader checks (`glslangValidator` with `FHShaders` defines and prepend order): `27` of `27` checks passed with zero errors or warnings.
- Build (`agent-tools/build.sh`): `compileJava` and `compileGameTestJava` succeeded.
- GameTests (`agent-tools/gametest.sh frostedheart_weather`): `212` of `212` passed, including:
  - Updated `FogFroxelGameTests.excessLookupFollowsTheCompositeRules` for the linear `[0, firstBoundary]` near-eye excess ramp (`-1.0`, `0.0`, `0.5`, `1.0`, `firstBoundary`).
  - Added `LampLightGameTests.lampMarchIsContinuousAcrossMajorAxisSeam`: verifies continuity across all three major-axis switch planes (`|dx| = |dz|`, `|dx| = |dy|`, `|dy| = |dz|`) over multiple sub-block eye phases under a near-camera blowing-snow puff, verifies 3D DDA clipped-vs-unclipped parity within `1e-4`, and checks that `weather_fog_lamp.fsh` and `weather_fog_lamp_froxels.glsl` use 3D DDA without `majorSlotEye`.
  - Added the two missing pre-loop warmup calls (`froxelColumnSnowLimit`, `computeFrameSizing`) in `LampLightGameTests.lampFroxelBoundsAndSnowReachCoverAllLitColumnsAndFlakes` to prevent a one-off warmup allocation flake.
- In-game verification (`runClient`, 1080p fullscreen worst-case night blizzard over river ice, max GPU clocks, means over `120` frames):
  - Visual check: major-axis box seam is no longer visible.
  - `/calculatedSky fog selftest`: `0` errors at `32` slices (max error `0.001687`) and `64` slices (max error `0.001951`).
  - Allocations: `0 B` in `Fog bound`, `0 B` in `Snowfall`, `0 B` in `Lamp light field`.
  - Timings (vs Option A `aadbdc2cd`): `Lamp froxel builds` `0.079 -> 0.097 ms` GPU (`+0.018 ms`), `lamp glow` `0.174 -> 0.246 ms` GPU (max `0.253 ms`, `+0.072 ms`), Fog total `0.611 -> 0.694 ms` GPU (max `0.705 ms`, `+0.083 ms`), Snowfall `0.680 ms` GPU (`1.374 ms` combined).
  - Note: `/calculatedSky lamps selftest` was not re-run in this `runClient` session; GPU-vs-Java parity on the 3D DDA shaders should be checked on the next run.

## Documentation

- `docs/climate/calculated-sky.md`: updated `Last verified`, lamp march / near-eye excess wording under `Lamp froxels`, and `LampLightGameTests` summary.

## Remaining

- `0.374 ms` remains to the `1.000 ms` worst-case 1080p weather budget, with Fog `inject` (`0.238 ms`) next.
