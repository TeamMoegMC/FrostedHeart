# Weather Blowing Snow Grains

- Time: `2026-11-29 01:10:00 +0200`
- Author: `Google Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done`, checked in game (refined for 3D divergence-free boundary-layer turbulence in `2026-11-29_12-55-00_weather-blowing-grains-3d-and-async-warmup.md`).
- Scope:
  - Changed: `SkySetting`, `WeatherFogRenderer`, `SnowFlakes`, `SnowfallRenderer`, `assets/frostedheart/shaders/snow_flakes.glsl`, `assets/frostedheart/shaders/snow_flake_update.fsh`, `assets/frostedheart/shaders/snow_flake_look.fsh`, `assets/frostedheart/shaders/snow_flakes_compact.glsl`, `assets/frostedheart/shaders/snow_flakes_draw.glsl`, `SnowFlakesGameTests`, `SnowLeeGameTests`, `FogSettingsGameTests`, `docs/climate/calculated-sky.md`

## Completed

**Why.** Strong winds pick up snow grains near the ground both during blizzards and on clear windy days, pairing the blowing snow fog layer (`BlowingSnowLaw`) with visible near-ground `FRAGMENT` snow grains while keeping falling snowflakes counted first inside the shared particle budget.

**What changed.**
- **Setting and weather state (`SkySetting.java`, `WeatherFogRenderer.java`):**
  - Added `SkySetting.WEATHER_BLOWING_GRAINS` (`weatherBlowingGrains`, default `true`), disabling only blowing grains while leaving the blowing fog layer intact.
  - Added package-private `WeatherFogRenderer.blowingExtinction()` and `WeatherFogRenderer.blowingHeightScale()` getters.
- **Plain-Java twin (`SnowFlakes.java`):**
  - Added `CATEGORY_FRAGMENT` (`2`), `BLOWING_CATEGORY_OFFSET` (`8.0`), `BLOWING_ENTRY_HEIGHT_MULTIPLES` (`3.0`), `BLOWING_GRAIN_GROUND_CLEARANCE` (`0.08`), `BLOWING_GRAIN_MINIMUM_SIZE` (`0.03`), and `BLOWING_GRAIN_MINIMUM_DIAMETER` (`0.02`).
  - Added `blowingGrainSize` and `blowingGrainDiameter` (keeping grains at `FRAGMENT` crystal size while staying above the drawing floor even when `snowFlakeSize` is lowered), `blowingGrainAskedCount` (integrating `BlowingSnowLaw` vertically: `flakeShare * blowingExtinction * blowingHeightScale * boxSide^2 / meanArea(grainSize)`), `blowingGrainDrawnCount` (counting falling flakes first inside `CAPACITY`), `blowingGrainStartIndex` (allocating disjoint blowing indices counting down from `CAPACITY - 1`), `blowingGrainCountWeight`, `blowingGrainEntryHeight` (exact inverse CDF of truncated exponential `exp(-h / Hb)` on `[0, 3 * Hb]`), and `blowingGrainReenterOffset` (4-face horizontal inflow flux reading `noLeavesHeights` at the chosen entry column rather than camera ground).
- **Shaders and renderer (`snow_flakes.glsl`, `snow_flake_update.fsh`, `snow_flake_look.fsh`, `snow_flakes_compact.glsl`, `snow_flakes_draw.glsl`, `SnowfallRenderer.java`):**
  - Partitioned texel indices into `[0, fallingInstances)` for falling flakes and `[blowingGrainStart, CAPACITY)` for blowing grains, tagging blowing grains with `category + 8.0` in `velocity.w` so any role switch immediately places texels cleanly into their new role.
  - Extended `snow_flakes_compact.glsl` with `groupStart`, `startIndex`, and `endIndex` so `SnowfallRenderer.compact` emits disjoint falling and blowing ranges (all splats ahead of all flakes) with zero overlap even when the boundary splits a 32-texel group.
  - Wired `wantsNoLeaves`, `NO_LEAVES_HEIGHT_UNIT`, and `farHeightsMin` whenever blowing grains are active, even when `snowLee` and `FogCavityMap` are off, and gated blowing grains on placed `noLeavesHeights`.
  - Updated `SnowfallRenderer.describe()` to report falling and blowing counts separately.

**Gameplay effect.** Client rendering only, with no server, packet, or save changes.

## Validation

- Shader validation (`glslangValidator`): all 7 snowfall stages (`motion.frag`, `look.frag`, `draw.vert/geom/frag`, `compact.vert/geom`) passed cleanly.
- Added `SnowFlakesGameTests.blowingGrainCountFollowsExtinctionAndLeavesFallingFlakesFirst` and `SnowFlakesGameTests.blowingGrainEntryHeightUsesLocalGroundNotCameraGround`, updated `SnowLeeGameTests.sharedShaderConstantsMatchJavaDefinitions`, and updated `FogSettingsGameTests`.

## Documentation

- `docs/climate/calculated-sky.md`: documented blowing snow grains, shared capacity allocation behind falling flakes, local `noLeavesHeights` entry heights, `weatherBlowingGrains`, and the new GameTests.

## Remaining

- Follow-up 3D divergence-free blowing-grain turbulence and async weather startup recorded in `2026-11-29_12-55-00_weather-blowing-grains-3d-and-async-warmup.md`.
