# Fog and Snow Quality Presets and Compact Weather Timings

- Time: `2026-12-04 17:40:00 +0200`
- Author: `Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done`, checked in game on both OpenGL 4.3+ compute and OpenGL 4.1 fallback.
- Scope:
  - Added: `FogQuality`, `SnowQuality`, `WeatherTimingSummary`, `FogQualityGameTests`, `SnowQualityGameTests`, `WeatherTimingGameTests`
  - Changed: `SkySetting`, `FogFroxelGrid`, `LampFogMarch`, `LampFogPass`, `WeatherFogRenderer`, `SnowFlakes`, `SnowFarField`, `SnowfallRenderer`, `CloudRenderer`, `CalculatedSkyRenderer`, `SkyDrawTimer`, `FogPassTiming`, `FogPassTimer`, `CalculatedSkyClientCommand`, `CalculatedSkyScreenshots`, `weather_fog_lamp.fsh`, `weather_fog_lamp_froxels.glsl`, `snow_flake_update.comp`, `snow_flake_look.comp`, `snow_flake_look.fsh`, `snow_far_generate.comp`, `snow_far_generate.glsl`, `FogSettingsGameTests`, `LampLightGameTests`, `docs/climate/calculated-sky.md`

## Completed

**Why.** Weather fog and snowfall needed runtime quality tiers matching `CloudQuality` (`low`, `medium`, `high`, `ultra`) so players on slower GPUs can scale rendering cost down while keeping every weather feature enabled, along with a compact timing readout that resets cleanly when quality settings change.

**What changed.**
- **Fog quality presets (`FogQuality`, `SkySetting`, `LampFogPass`, `LampFogMarch`, `WeatherFogRenderer`):**
  - Added `FogQuality` with `low`, `medium`, `high` (new default), and `ultra` (prior default) presets across `fogFroxelDivisor`, `fogFroxelRange`, `fogFieldRadius`, `fogStructureRange`, `fogStructureErosion`, `fogLampDivisor`, and the new `fogLampStepCells` (`1..4`, snapped to `{1, 2, 4}`).
  - Promoted the lamp 3D DDA stride from a constant to `uniform float lampStepCells` in `weather_fog_lamp.fsh` and `weather_fog_lamp_froxels.glsl`, bound from `LampFogPass` and mirrored in `LampFogMarch` for both screen-space and froxel self-tests.
  - Added `/calculatedSky fog quality <low|medium|high|ultra>`, `"fogQuality"` screenshot variant support, and active preset reporting in `/calculatedSky fog`.
- **Snow quality presets (`SnowQuality`, `SkySetting`, `SnowFlakes`, `SnowFarField`, `SnowfallRenderer`):**
  - Added `SnowQuality` with `low`, `medium`, `high` (new default), and `ultra` (prior default) presets across `snowMaxFlakes` (`16384..131072`, snapped to multiples of `512`), `snowNearRadius`, `snowFarShells` (`1..3`, using `2` shells on `low`/`medium` and `3` on `high`/`ultra`), and `snowFarBudgetScale` (`0.25..1.5`).
  - Added active-capacity scaling (`uniform int activeCapacity`) across `snow_flake_update.comp`, `snow_flake_look.comp`, `snow_flake_look.fsh`, and `SnowfallRenderer` so both OpenGL 4.3+ compute and OpenGL 4.1 fallback scale work linearly inside the fixed `131072`-slot buffers without buffer reallocation, packing blowing grains at the top of the active range and refilling cleanly when capacity changes.
  - Added active far-shell count (`uniform int activeShellCount`) and budget scaling in `SnowFarField`, `snow_far_generate.comp`, and `snow_far_generate.glsl`, preserving partition of unity with a single smooth outer fade for 1, 2, or 3 shells and tightening `froxelSnowReach` for `LampFogPass`.
  - Added `/calculatedSky snow quality <low|medium|high|ultra>`, `"snowQuality"` screenshot variant support, and active preset and capacity reporting in `/calculatedSky snow`.
- **Compact timings and automatic timer resets (`WeatherTimingSummary`, `SkyDrawTimer`, `FogPassTiming`, `FogPassTimer`, `CalculatedSkyClientCommand`):**
  - Added `/calculatedSky timings` (two-line summary of active presets, combined weather GPU/CPU time, per-system breakdown with fog `integrate`, and sky draw time) and `/calculatedSky timings reset`.
  - Added `reset()` with in-flight query discard to `SkyDrawTimer`, automatic timer resets on quality/setting/backend changes across fog, lamp froxels, snow, and clouds, and stale `behind`-pass suppression when no translucent pass ran on the last frame.
- **Docs:** Updated `docs/climate/calculated-sky.md` with the new commands, screenshot variant keys, code anchors, and verification summary.

**Gameplay effect.** Client rendering only; no gameplay, save, or network changes. Gameplay visibility, shelter decay, and snow physics are unchanged across all quality tiers. New installs default to `high` for fog and snow, matching `CloudQuality`.

## Validation

- Shader checks (`glslangValidator`): all `10` modified shader stages passed (`weather_fog_lamp.fsh`, `weather_fog_lamp_froxels.comp`/`.fsh`, `snow_flake_update.comp`, `snow_flake_look.comp`/`.fsh`, `snow_far_generate.comp`, and `snow_far_generate.glsl` vert/geom/frag).
- Build (`compileJava` + `compileGameTestJava`): succeeded.
- GameTests (`frostedheart_weather`, `frostedheart_calculated_sky`): `339` of `339` passed, including `FogQualityGameTests`, `SnowQualityGameTests`, and `WeatherTimingGameTests`.
- In game (`runClient`, 1080p fullscreen worst-case night blizzard with full-screen lamps, unthrottled clocks confirmed by `int = 0.027 ms` on `ultra`):
  - OpenGL 4.3+ compute: `ultra` `1.370 ms` GPU (`Fog 0.690`, `Snow 0.680`), `high` `1.110 ms` (`Fog 0.540`, `Snow 0.569`), `medium` `0.871 ms` (`Fog 0.422`, `Snow 0.449`), `low` `0.687 ms` (`Fog 0.371`, `Snow 0.316`).
  - OpenGL 4.1 fallback (`snow compute off`, `lamps froxels fallback`): `ultra` `1.689 ms` GPU (`Fog 0.787`, `Snow 0.902`), `high` `1.379 ms` (`Fog 0.603`, `Snow 0.776`), `low` `0.834 ms` (`Fog 0.401`, `Snow 0.433`).
  - `/calculatedSky fog selftest`: `0` errors at 32 and 64 slices on `high` and `ultra`.
  - `/calculatedSky lamps selftest`: `64/64` screen rays and `2048/2048` froxel boundaries matched on `high` (step 4) and `ultra` (step 2).
  - OpenGL debug log: `0` errors; per-frame allocations: `0 B` in `/calculatedSky fog`, `/calculatedSky snow`, snow field, and `/calculatedSky clouds`.
