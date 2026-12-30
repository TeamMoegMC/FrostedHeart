# Standalone Snowfall Debug Views

- Time: `2026-12-06 15:25:00 +0200`
- Author: `Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done` (standalone lazy debug views implemented, shader-validated, and covered by GameTests).
- Scope:
  - Added: `SnowDebugView`, `snow_debug_flakes.glsl`, `snow_debug_surface.fsh`
  - Modified: `FHShaders`, `SnowfallRenderer`, `CalculatedSkyClientCommand`, `SnowFlakesGameTests`

## Completed

**Why.** Investigating weather fog cavity and snow lee artifacts on large-scale terrain (such as mountain ridges bordering frozen lakes and isolated structures) required inspecting the live lee heightmap, cavity braking field, near-box particle state, entry occlusion zones, and smoothed terrain slope directly in game without modifying production snowfall shaders or paying any cost when diagnostics are off.

**What changed.**
- **Lazy snowfall debug renderer (`SnowDebugView`, `FHShaders`, `SnowfallRenderer`):**
  - Added `/calculatedSky snow debug <off|flakes|lee|cavity|entry|slope>` via `CalculatedSkyClientCommand`.
  - `off` (default) skips all debug shader compilation and rendering with zero frame overhead and zero production shader changes.
  - `flakes` (`snow_debug_flakes.glsl`) draws live near-box snowflake state points directly from either the GL 4.3+ compute SSBO (`SNOW_DEBUG_COMPUTE_STATE`) or the GL 4.1 state texture, bypassing lee and shelter culling to color-code active, stopped, cavity-braked, lee-hidden, shelter-hidden, and blowing particles.
  - `lee`, `cavity`, `entry`, and `slope` (`snow_debug_surface.fsh`) project surface diagnostic overlays reconstructed from `sceneDepth` over terrain while leaving sky pixels untouched, visualizing `SnowLeeMap` depth and cavity stripes, `FogCavityMap` braking depth, entry occlusion zones (shape volume, `SnowField`, `noLeavesHeights`), and smoothed terrain slope and relief contours.
  - Hooked `SnowDebugView.reset()` into level-change resets in `SnowfallRenderer` and forwarded the last frame's wind and map state without extra allocations.
- **GameTests (`SnowFlakesGameTests`):**
  - Added `snowDebugShadersMatchConstantsAndContracts` verifying shader constants and required entry points across `snow_debug_flakes.glsl` and `snow_debug_surface.fsh`.

**Decisions.**
- Kept all diagnostic code in standalone shaders and a lazily initialized renderer (`SnowDebugView`) rather than adding branches to production snowfall shaders, so default gameplay performance and rendering remain untouched.

**Gameplay effect.** Adds a client-only `/calculatedSky snow debug` diagnostic command, off by default. No save, block, network, or normal gameplay rendering changes.

## Validation

- Shaders (`glslangValidator`): `snow_debug_flakes.glsl` (GL 150 and GL 430 `SNOW_DEBUG_COMPUTE_STATE`) and `snow_debug_surface.fsh` (GL 150) passed.
- Build (`compileJava`, `compileGameTestJava`): succeeded.
- GameTests (`frostedheart_weather`, `frostedheart_calculated_sky`): `340` of `340` passed.
