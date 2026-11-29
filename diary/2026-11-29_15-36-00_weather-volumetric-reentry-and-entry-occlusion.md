# Volumetric Box Re-entry and Three-Zone Entry Occlusion for Near Snowfall

- Time: `2026-11-29 15:45:00 +0200`
- Author: `Google Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done`, checked in game.
- Scope:
  - Changed: `SnowFlakes`, `SnowLee`, `SnowfallRenderer`, `assets/frostedheart/shaders/snow_flake_update.fsh`, `SnowFlakesGameTests`, `SnowLeeGameTests`, `docs/climate/calculated-sky.md`

## Completed

**Why.** Two structural near-box snowfall issues showed up in caves, skylights, and sheltered areas:
1. Box re-entry and stopped-flake motion in `snow_flake_update.fsh` previously sampled the camera's own column (`vec3(0.0)`), coupling a volumetric particle field to a single column. Standing under a cave roof skylight gave vertical flakes, while stepping a few blocks away under the roof flipped the camera column from braked cavity to unbraked roof height, diverting re-entries onto the upwind side face and starving the skylight.
2. On spawn and box-face re-entry, `snow_flake_update.fsh` only tested `snowHitId(drawn, flake)` at the single spawn point. Whenever a cave roof or upwind wall lay farther than `halfSide` from the camera (including when the adaptive flake box shrank from `40` to `28` or `20` blocks in a cold blizzard), flakes spawned below the ceiling or behind the wall and fell out of roofs or into open cave mouths.

**What changed.**
- **Volumetric six-face box re-entry and per-flake stopped motion (`SnowLee.java`, `snow_flake_update.fsh`, `SnowLeeGameTests.java`):**
  - Removed all camera-column reads (`centerColumn`, `centerCavity`, `centerBrakeHeight`, `centerLee`, `centerSmooth`) from `snow_flake_update.fsh` along with the single-column vertical side-ramp re-entry code.
  - Added `SnowLee.reenterBoxVolumetric` and `snowReenterBoxVolumetric`: stratified per-face weighted reservoir sampling across all six box faces using local inward velocity `max(0, (v_target(p) - v_camera) . n_in)` at each candidate point. Active inflow faces take `4` stratified samples (`REENTRY_INFLOW_FACE_SAMPLES`) and turbulence-only faces take `2` (`REENTRY_TURB_FACE_SAMPLES`), weighted by `effectiveInward / faceSampleCount`, keeping uniform moving-camera flows exact. Horizontal face probes step inward by `REENTRY_FACE_INSET` (`1e-3`) and cross-check interior inward velocity so flakes cannot step across a vertical braking wall into a sheltered shaft; re-entry also checks `snowHitId(entryFacePoint, flake)` to stop entries from inside solid walls.
  - Added `SnowLee.stoppedVelocity` and `snowStoppedVelocity`: stopped falling flakes drift using their own column's cavity braking height, cavity downdraft, and local divergence-free turbulence so stopped placeholders conserve boundary flux across all six faces without piling up on crosswind walls or depressing live snow density.
- **Three-zone backward entry occlusion under `snowCollision` (`SnowFlakes.java`, `SnowfallRenderer.java`, `snow_flake_update.fsh`, `SnowFlakesGameTests.java`):**
  - Bound `ClientSnowField.fieldTexture()` (3D `GL_R8`) on motion-pass unit `10` (`SNOW_FIELD_UNIT`, raising motion samplers from `10` to `11`, within OpenGL 4.1's `16`-sampler limit, with explicit `GL_TEXTURE_BINDING_3D` save/restore), ensured `noLeavesHeights` binds whenever `snowCollision` is on, and uploaded `hasSnowField`, `fieldMask`, `shownMin`, `shownMax`, and `highestSurface` (`ClientSnowField.highestSurface()`) to `MotionProgram` with zero per-frame allocations.
  - Added `SnowFlakes.isEntryOccluded` and `snowEntryOccluded` in `snow_flake_update.fsh`, invoked only for falling flakes on `fillState != 0`, `roleChanged`, or box-face re-entry while `collides != 0`. Starting from the drawn entry point, the ray traces backward along the turbulence-free mean incoming trajectory `(-meanWind, +meanDown)` (always strictly upward, with terrain-following hill lift from `leeMap.g` so rounded snowy hills are not falsely shadowed):
    - Step-0 early-out: skips the march immediately when `worldY >= highestSurface` (strictly above all loaded terrain).
    - Zone 1 (`SnowShapeVolume`, `+-32` blocks, up to `96` steps): exact 3D block DDA testing `snowHitId` (preserving slabs, stairs, glass, and deterministic per-flake `leafPorosity`).
    - Zone 2 (`SnowField`, `32..64` blocks inside `shownBox`, up to `80` steps at `<= 0.95` blocks per axis): stops on `SHELTERED` (`254`), clears immediately on `0` for near-vertical rays (`horizSpeed <= 0.05 * downSpeed`, since byte `0` guarantees an unobstructed vertical air shaft to open sky), and falls through on `UNREAD` (`255`) or outside `shownBox`.
    - Zone 3 (beyond `+-64` blocks): compares `ray.y` against `noLeavesHeights(ray.xz)`.

**Gameplay effect.** Client rendering only, with no new config toggle (entry occlusion follows `snowCollision`) and no server, packet, or save changes.

## Validation

- Shader validation (`glslangValidator`): all 7 snowfall stages (`motion.frag`, `look.frag`, `draw.vert/geom/frag`, `compact.vert/geom`) passed cleanly.
- GameTests (`agent-tools/gametest.sh frostedheart_weather,frostedheart_calculated_sky`): all `304` required tests passed (`192` in `frostedheart_weather`, `112` in `frostedheart_calculated_sky`), including:
  - `SnowFlakesGameTests.entryOcclusionStopsTallCaveRoofsWallsAndSlabsAcrossAllThreeZones` (Zone 1 `28`-block roof, open upwind cave mouth, `0.5`-block top slab, `25`-block canopy `leafPorosity`; Zone 2 `50`-block roof, near-vertical skylight byte-`0` shortcut, `45`-block upwind wall, `40`-block rounded hill lift, `UNREAD` fallback; Zone 3 `80`-block cavern roof and skylight; `highestSurface` early-out);
  - `SnowLeeGameTests.volumetricReentryKeepsSkylightInvariantAcrossCameraPositions` (`4x4` skylight across under/upwind/downwind/crosswind/near-boundary, wide `8x8` boundary-straddling skylight, and deep ravine floor with `42%` underground, at `turbRatio = 0.0` and `0.5`);
  - `SnowLeeGameTests.volumetricReentryConservesOpenPlainAndMovingCameraDensity` (moving-camera open plain at `turbRatio = 0.0` and `0.5`);
  - `SnowLeeGameTests.sharedShaderConstantsMatchJavaDefinitions` (all new re-entry and entry-occlusion constants verified).

- Checked in game (`runClient`) by the user across cave skylights and roofs.

## Documentation

- `docs/climate/calculated-sky.md`: updated motion-pass sampler count (`11`), volumetric six-face stratified re-entry, per-flake turbulent stopped motion, three-zone backward entry occlusion under `snowCollision`, and GameTest coverage.

## Remaining

- None for this change (GPU timing check deferred to wrap-up).
