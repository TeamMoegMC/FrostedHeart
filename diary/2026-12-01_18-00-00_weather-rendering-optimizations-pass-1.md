# Weather Rendering Optimization Pass 1: Lean Fog Composite, Single-Fetch Froxel Excesses, Lamp Scissor, and Far-Snow Culling

- Time: `2026-12-01 18:00:00 +0200`
- Author: `Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done`, checked in game.
- Scope:
  - Changed: `SnowFarField`, `LampFogMarch`, `LampFogPass`, `WeatherFogRenderer`, `FHShaders`, `snow_far_generate.comp`, `snow_far_generate.glsl`, `weather_fog_excess.glsl`, `weather_fog_composite.fsh`, `weather_fog_translucent_composite.fsh`, `SnowFarFieldGameTests`, `LampLightGameTests`, `docs/climate/calculated-sky.md`

## Completed

**Why.** After lamp froxels were added, worst-case night-blizzard weather rendering at 1080p ran at `1.700 ms` GPU (`0.656 ms` weather fog + `1.044 ms` snowfall). Four straightforward inefficiencies spanned both the OpenGL 4.3+ and OpenGL 4.1 paths:
1. The production full-screen `weather_fog_composite.fsh` pass compiled `snow_walk.glsl` (775 lines) plus all four debug views and DDA loops, and uploaded ~25 unused walk/field/structure uniforms every frame through `FogProgramBase`.
2. `weather_fog_excess.glsl` issued two separate `textureLod(excesses, ...)` fetches for every distance between slice boundaries even though 4 boundaries pack into each RGBA layer (75% of intervals live in the same texel).
3. `LampFogPass` marched and both composites bilinearly upsampled the lamp glow across the whole screen even when visible lit coarse blocks only covered part of the viewport.
4. Both far-snow generators (`snow_far_generate.comp` and `snow_far_generate.glsl`) ran `farLampLitColor` on every flake before evaluating fog transmittance, and re-fetched `depthTiles` in a late loop even when the early Hi-Z check had already fit in a single tile.

**What changed.**
- **Lean production `opaque composite` (`weather_fog_composite.fsh`, `FHShaders`, `WeatherFogRenderer`):**
  - Guarded all debug and self-test uniforms (`debugMode`, `partMask`, `selfTest`, `selfTestOffsets`), constants (`DEBUG_*`), helper functions (`fogFroxelBoundaryDistance`, `fogFroxelColumnDirection`, `debugField`, `debugFroxel`, `debugStructureDepth`, `debugStructure`), and branches behind `#ifdef WEATHER_FOG_COMPOSITE_DEBUG`. Production builds declare `eyeExtinction` and `heightScale` directly without prepending `snow_walk.glsl`.
  - Added lazy `FHShaders.getWeatherFogCompositeDebug()` (compiled only when `debugMode != 0` or `/calculatedSky fog selftest` runs) with reload cleanup.
  - Turned `WeatherFogRenderer.CompositeProgram` into a lean standalone wrapper (matching `IntegrateProgram` and `TranslucentCompositeProgram`) binding only `sceneDepth`, `excesses`, `lampFog`, and production uniforms; moved the `FogProgramBase`-backed variant into `CompositeDebugProgram` (`compositeDebugPass`).
- **Deduplicated `excesses` lookup (`weather_fog_excess.glsl`):**
  - Added `froxelInterpolatedExcess(vec2 uv, int lowBoundary, float frac)`, which fetches `textureLod(excesses, ...)` once whenever `((lowBoundary - 1) >> 2) == (lowBoundary >> 2)` (75% of slice intervals) and twice only across RGBA layer boundaries. Used by both `froxelExcessAtDistance` and `froxelExcessAndLampAtDistance` with zero uniform changes (preserving Embeddium `TranslucentFogShader` compatibility).
- **Lit-box screen-space AABB scissor + composite early-out (`LampFogMarch`, `LampFogPass`, `WeatherFogRenderer`, `weather_fog_composite.fsh`, `weather_fog_translucent_composite.fsh`):**
  - Added zero-allocation 7-arg `LampFogMarch.clipLitBoxesToFrustum(..., @Nullable float[] screenNdcBounds)` (keeping the 6-arg delegating wrapper) that projects every surviving lit coarse block's padded AABB into NDC `[minX, minY, maxX, maxY]`, conservatively falling back to full screen `[-1, -1, 1, 1]` whenever any corner reaches `clip.w <= 1e-3` or the matrix is non-finite.
  - Added `LampFogMarch.litTexelBounds(...)` converting NDC bounds to conservative inclusive coarse lamp texel bounds `[txMin, tyMin, txMax, tyMax]` matching `weather_fog_lamp.fsh` texel centers (`tx * lampDivisor + lampDivisor / 2 + 0.5`).
  - `LampFogPass.draw` enables `GL_SCISSOR_TEST` on a 1-texel padded rectangle `[max(0, txMin - 1), min(w - 1, txMax + 1)] x [max(0, tyMin - 1), min(h - 1, tyMax + 1)]` around the `weather_fog_lamp.fsh` quad draw when strictly smaller than the target, saving and restoring raw `GL_SCISSOR_TEST` and `GL_SCISSOR_BOX` inside `finally` before `buildFrameFroxels` runs.
  - Added `uniform ivec4 lampFogBounds` to both composites so pixels whose 2x2 bilateral footprint misses `[txMin, txMax] x [tyMin, tyMax]` early-out before reading `lampFog` (and before unprojecting depth in `weather_fog_translucent_composite.fsh`). Every non-culled pixel reads strictly inside the freshly rendered 1-texel padded scissor rect with zero stale texels and zero `glClear`.
- **Far-snow transmittance culling and single-tile early `.g` reuse (`SnowFarField`, `snow_far_generate.comp`, `snow_far_generate.glsl`):**
  - Added `SnowFarField.VISIBLE_CONTRAST_THRESHOLD = 0.25 * LEAST_ALPHA` (`1 / 2048`, `0.00048828125`) matching `FAR_VISIBLE_CONTRAST_THRESHOLD` in both generators.
  - Moved `froxelExcessAndLampAtDistance`, `tau`, and `transmittance` ahead of `farLampLitColor(offset)` and culled flakes with `!(transmittance > FAR_LEAST_ALPHA)` or `!(peakAlpha * transmittance * contrastBound > FAR_VISIBLE_CONTRAST_THRESHOLD)` where `contrastBound = max((snowMax + 1.0) * relativeBrightness, max(snowMax, 1.0) + maxLampLift)` bounds the worst-case per-channel delta against the already-fogged background to under `1/8` of an 8-bit step.
  - When the early Hi-Z box fits in one tile (`tilesX == 1 && tilesY == 1`), performs a single `.rg` fetch to record both opaque occlusion and `earlyAnyTranslucent` and skips the late `depthTiles` loop; multi-tile early boxes keep the immediate opaque `break` to avoid extra pre-shelter fetches.

**Gameplay effect.** Client rendering only. No change to gameplay, saves, networking, or configs. Visuals match before across open blizzards, cave mouths, lit areas, translucent ice, and fog debug views.

## Validation

- Shader checks (`glslangValidator` with `FHShaders` defines and prepend order): `13` of `13` checks passed with zero errors or warnings across both builds of `weather_fog_composite.fsh`, `weather_fog_translucent_composite.fsh`, `snow_far_generate.comp`, all three stages of `snow_far_generate.glsl`, `snow_flake_look.fsh`, `weather_fog_lamp.fsh`, `weather_fog_lamp_froxels.comp/.fsh`, and both stages of `diamond_dust.glsl`.
- Build (`agent-tools/build.sh`): `compileJava` and `compileGameTestJava` succeeded.
- GameTests (`agent-tools/gametest.sh`): `308` of `308` passed across `frostedheart_weather,frostedheart_calculated_sky` on the initial pass, and `207` of `207` passed in `frostedheart_weather` after the single-tile early-loop refinement.
- New / updated GameTests:
  - `SnowFarFieldGameTests`: verifies `FAR_VISIBLE_CONTRAST_THRESHOLD` parity against `SnowFarField.VISIBLE_CONTRAST_THRESHOLD` in both `snow_far_generate.glsl` and `snow_far_generate.comp`.
  - `LampLightGameTests.screenBoundsTightlyEncloseDistantLampsAndFallbackNearEye`: verifies tight distant NDC bounds, zero marched glow outside `litTexelBounds`, 1-texel padded scissor coverage for every non-culled screen pixel's 4 bilateral taps, full-screen fallback for a near-eye torch crossing `clip.w <= 1e-3`, odd-sized target mapping (`1001x603`), and `0 B` warm allocations.
- Independent code review: verified screen/texel bounds, 1-texel scissor stale-texel safety (including post-resize), GL scissor restoration, production/debug composite split, `froxelInterpolatedExcess` layer/channel math, and far-snow early translucent and contrast bounds with no issues found.
- In-game timing (`runClient`, 1080p fullscreen worst-case night blizzard over river ice, `eye extinction 0.04829`, `blowing 0.07124/0.12225`, `fitted fog end 32.7`, `131072` near cap, far 3 shells to `80` blocks `[compute]`, means over `120` frames):
  - `opaque composite`: `0.081 -> 0.068 ms` GPU (`-16%`, max `0.088 -> 0.070 ms`), `0.025 -> 0.018 ms` CPU.
  - `translucent composite`: `0.053 -> 0.052 ms` GPU, `0.011 -> 0.008 ms` CPU.
  - Weather fog total: `0.656 -> 0.643 ms` GPU (median `0.655 -> 0.640 ms`), `0.263 -> 0.239 ms` CPU; `fog selftest` passed with `0` failed rays at `32` and `64` slices.
  - Far snow total: `0.275 -> 0.274 ms` (`far update` `0.123 -> 0.126 ms`, `far behind + draw` `0.152 -> 0.148 ms`; `vis 81` leaves `tau(80) ~ 3.86` above the 3-block blowing layer, so transmittance culling mainly activates in denser fog and ground blowing snow).
  - `lamp glow`: `0.201 -> 0.202 ms` in the full-screen-lamp worst-case spot (scissor savings apply to partial-lamp views).
  - Snowfall allocations: `0 B` in the last frame; world exploration looked clean.

## Documentation

- `docs/climate/calculated-sky.md`: updated `Last verified`, `FHShaders.getWeatherFogCompositeDebug` anchor, and `SnowFarFieldGameTests` / `LampLightGameTests` summaries.

## Remaining

- Biggest remaining worst-case GPU costs are near-field snowfall (`0.384` update + `0.082` behind + `0.274` draw = `0.740 ms`, ~44% of total), fog `inject` (`0.239 ms`), and `lamp glow` (`0.202 ms` including `~0.12 ms` lamp froxel build).
