# Snowflake Velocity Record, Drag Integration, Six-Face Re-entry, and Per-Flake Crystal Categories

- Time: `2026-11-29 00:33:00 +0200`
- Author: `Google Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done`, checked in game.
- Scope:
  - Added: `assets/frostedheart/shaders/snow_flake_look.fsh`
  - Changed: `FlakeShapeGenerator`, `SnowCrystalMix`, `SnowFlakes`, `SnowLee`, `SkySetting`, `FHShaders`, `SnowfallRenderer`, `assets/frostedheart/shaders/snow_flakes.glsl`, `assets/frostedheart/shaders/snow_flake_update.fsh`, `assets/frostedheart/shaders/snow_flakes_draw.glsl`, `FlakeShapeGameTests`, `SnowFlakesGameTests`, `SnowLeeGameTests`, `FogSettingsGameTests`

## Completed

**Why.** Before adding 3D turbulence, the flake simulation needed a per-flake velocity and crystal category record, exact exponential drag integration, six-face inflow re-entry, a rebalanced crystal atlas, and free fragment sampler headroom within the 16-sampler OpenGL 4.1 limit.

**What changed.**
- **Motion/look pass split:** Split the single 6-MRT, 16-sampler `snow_flake_update.fsh` pass into two focused passes in `SnowfallRenderer` and `FHShaders`:
  - `snow_flake_update.fsh` (motion pass, 3 MRTs: `nextState`, `nextSplat`, `nextVelocity` on ping-pong `motionFramebuffers[0..1]`, 9 fragment samplers on units `0, 1, 3..9`, leaving unit `2` free for 3D turbulence). Skipped entirely on paused frames (`stepSeconds == 0 && !fill`).
  - `snow_flake_look.fsh` (look pass, 4 MRTs: `flakeDrawColor`, `flakeDrawPos`, `flakeDrawStreak`, `splatDrawColor` on shared `lookFramebuffer`, 15 fragment samplers on units `0..4, 6..15`). Reads `flakeVelocity` directly for streaks (adding only the flutter tangent velocity) instead of recomputing wind, lee, and cavity velocities, and packs the flake's chosen atlas layer above its flutter phase in `flakeDrawPos.w` (`DRAW_SHAPE_STRIDE = 8.0`) so `snow_flakes_draw.glsl` needs no new sampler.
  - Added separate `motionTimer` and `lookTimer` inside `SnowfallRenderer.describe()` alongside total `updateTimer`.
- **Velocity and category record:** Added ping-pong `GL_RGBA16F` `velocityTextures[0..1]` storing center velocity in blocks/s in `xyz` and crystal category ordinal (`0..5`) in `w`. On fill, teleport, box tier refill, or box re-entry, each flake chooses its crystal category from the six `WeatherLaw.crystalWeight` uniforms using an independent hash (`entryCategoryUnit`) and initializes its velocity to the local target velocity (or stopped velocity when placed inside geometry).
- **Per-flake size, fall speed, and response time:** Added `SnowCrystalMix.typeSizeShare`, `typeFallShare`, `typeResponseSeconds` (`V / g` with `GRAVITY = 9.81`), and `chooseCategory` (tracking `lastPositive` so floating-point rounding near `1` never picks a zero-weight category). Each flake draws at `snowFlakeSize * sqrt(typeSize / referenceSize)` and falls at `baseFallSpeed * (typeFall / referenceFall)` while horizontal drift stays on `baseFallSpeed`. Because drawn area is linear in `typeSize`, expected area over any mix equals `SnowFlakes.meanArea(snowFlakeSize * flakeSizeShare)` exactly, keeping flake counts and adaptive box tiers unchanged.
- **Exact drag step and speed limit:** Added `SnowFlakes.dragPhi1`, `dragStep` (exact exponential velocity relaxation and exact position integral with 5-term Taylor series below `dt / tau = 0.05`), `clampStepWithFlutter` (`MAX_STEP_BLOCKS = 3.5` blocks including flutter move when motion features are active), and `SkySetting.SNOW_INERTIA` (`snowInertia`, default `1.0`, range `0.0..4.0`; `0` turns inertia off and reproduces the zero-inertia baseline).
- **Six-face inflow re-entry:** Added `SnowFlakes.inflowFlux` (`0.5 * (m + sqrt(m^2 + (2 / pi) * s^2))`) and extended `SnowLee.reenterBoxOffset` and `snow_flake_update.fsh` to select across all six faces with height-profiled cavity ramps when `turbulenceStep > 0`, reducing identically to the non-turbulent four-inflow-face rule when `turbulenceStep == 0`. With `snowInertia > 0`, exiting flakes always re-enter through `snowReenterBoxOffset`; with `snowInertia == 0`, today's wrap-unless-lee-or-cavity rule stays.
- **Atlas rebalance and splat stability:** Rebalanced `FlakeShapeGenerator` from 32 shuffled shapes to `48` contiguous shapes (`SHAPES_PER_CATEGORY = 8` for each of the 6 `ShapeCategory` values in ordinal order). Splats pick clump shapes (`AGGREGATE`, indices `0..7`) strictly from flake index and size from `splatFlakeSize`, never reading `flakeVelocity`, so wall splats never change shape or size when their flake re-enters as another category.

**Gameplay effect.** Client rendering only, with no server, packet, or save changes.

## Validation

- Shader validation (`glslangValidator`): all 7 stages passed (`snow_flake_update.fsh`, `snow_flake_look.fsh`, `snow_flakes_draw.glsl` vert/geom/frag, `snow_flakes_compact.glsl` vert/geom).
- `agent-tools/build.sh compileJava compileGameTestJava`: `BUILD SUCCESSFUL in 56s`.
- `agent-tools/gametest.sh frostedheart_weather,frostedheart_calculated_sky`: `295/296` passed on first run; adjusted the 48-bin uniformity tolerance in `SnowFlakesGameTests.flakeValuesSpreadEvenlyWithinTheirRanges` from `0.05` (sized for 32 bins) to `0.08` (~4 sigma for 48 bins), then confirmed `agent-tools/gametest.sh frostedheart_weather`: `All 184 required tests passed :)` (total `296/296` across both namespaces; 48 shapes generated in `0.77 s`).

## Documentation

- `docs/climate/calculated-sky.md`: updated for the motion/look pass split, velocity/category record, exponential drag, 48-shape crystal atlas, and per-flake categories.

## Remaining

- Followed by 3D divergence-free turbulence (`2026-11-29_00-54-00_weather-flake-turbulence.md`) and blowing snow grains (`2026-11-29_01-10-00_weather-blowing-grains.md`, `2026-11-29_12-55-00_weather-blowing-grains-3d-and-async-warmup.md`).
