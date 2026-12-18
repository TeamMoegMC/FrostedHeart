# Far-Field Snowfall Density Parity and Dual-Advection Vertical Cavity Stream

- Time: `2026-11-29 19:37:00 +0200`
- Author: `Google Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done`, checked in game.
- Scope:
  - Changed: `SnowFarField`, `SnowfallRenderer`, `assets/frostedheart/shaders/snow_far_cull.glsl`, `assets/frostedheart/shaders/snow_far_generate.glsl`, `assets/frostedheart/shaders/snow_far_draw.glsl`, `SnowFarFieldGameTests`, `docs/climate/calculated-sky.md`

## Completed

**Why.** In-game testing of the initial GPU far-field snowfall shells surfaced two remaining visual discrepancies:
1. Far-field snow density dropped below near-field snow in heavy snow and blizzards (most noticeable when walking toward a cave mouth as near snow replaced Shell 1 and Shell 0).
2. All far-field flakes rode a single globally wind-advected drift grid, so far snow slid diagonally across braked cavities and cave openings while near snow braked to vertical fall via `FogCavityMap`.

**What changed.**
- **Far-field density parity and sub-pixel opacity cap (`SnowFarField.java`, `snow_far_generate.glsl`, `snow_far_draw.glsl`):**
  - Raised `MAX_BATCHES_PER_CELL` from `16` to `32` (`1024` flakes/cell, packed in 5 bits `26..30`), `CELL_TF_CAPACITY` to `32768`, `VISIBLE_TF_CAPACITY` to `262144`, and `SHELL_FLAKE_BUDGETS` to `{196608, 114688, 65536}`, bringing Shell 0 to near-1:1 physical flake density even at the blizzard cap and raising outer-shell real flake counts by roughly `2.7x..2.8x`.
  - Kept `radiusScale = 1.0` across all shells, raised outer-shell `MAX_CLUSTER_ENERGIES` to `{1.5, 4.5, 6.0}`, and applied `CLUSTER_ALPHA_CAP = 0.60` only to the cluster-boosted sub-pixel peak alpha (`max(baseAlpha, min(0.60, 1 - (1 - baseAlpha)^clusterEnergy))`), restoring distant curtain density without brightening resolved clumps or turning distant specks opaque.
- **Dual-advection vertical cavity stream (`SnowFarField.java`, `SnowfallRenderer.java`, `snow_far_cull.glsl`, `snow_far_generate.glsl`):**
  - Added a second purely vertical `DriftTracker` (`farVerticalDrift`) in `SnowfallRenderer` advancing downward at `SnowFarField.cavityVerticalFallSpeed(...)` with zero per-frame allocations, packed as a 1-bit `driftStream` flag in bit `31` of Pass 1's cell-batch key (`0` = open-air wind grid, `1` = vertical braked-cavity grid).
  - Updated Pass 1 (`snow_far_cull.glsl`) to bind `cavityMap` (unit `9`) and `noLeavesHeights` (unit `7`) and emit vertical-stream batches only for frustum-visible cells whose footprint intersects a `FogCavityMap` braking ceiling above `cellMin.y` (`6x6` early-out sample grid using exact `cameraBlock` integer math), emitting `0` vertical batches in open plains and high sky.
  - Updated Pass 2 (`snow_far_generate.glsl`) to crossfade wind-stream (`cavityOpen`, full wind advection + aligned streak) and vertical-stream (`1 - cavityOpen`, zero horizontal drift/wind/turbulence + strictly vertical cavity downdraft/sink streak) with exact partition of unity and distinct stream hash salts, keeping Pass 2 at `14` texture units.

**Gameplay effect.** Client rendering only; no server, packet, or save changes.

## Validation

- Shader validation (`glslangValidator`): all `7` far-field GLSL 1.50 stages (`snow_far_cull` vert/geom, `snow_far_generate` vert/geom, `snow_far_draw` vert/geom/frag) passed cleanly.
- GameTests (`agent-tools/gametest.sh frostedheart_weather,frostedheart_calculated_sky`): all `311` required tests passed (`199` in `frostedheart_weather`, `112` in `frostedheart_calculated_sky`), including updated `SnowFarFieldGameTests` checks for 5-bit batch + 1-bit stream packing, `cavityOpen` / `1 - cavityOpen` partition of unity, `cavityVerticalFallSpeed`, Shell 0 near-1:1 physical density, `CLUSTER_ALPHA_CAP = 0.60`, and all new shared shader constants.
- Checked in game (`runClient`) by the user.

## Documentation

- `docs/climate/calculated-sky.md`: updated far-field snowfall architecture and `SnowFarFieldGameTests` summary for dual-advection cavity streams, `32`-batch cells, `262144` visible capacity, and `CLUSTER_ALPHA_CAP = 0.60`.

## Remaining

- Investigate near/far discrepancy at overhanging cave mouths when `snowCollision` is enabled (far field renders vertical snow under/at overhanging cave mouths while colliding near field clears it).
- GPU timing check deferred to wrap-up.
