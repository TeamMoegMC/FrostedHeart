# Near Snow Overhang Lee Ownership And Hit-Frozen Splat Visibility

- Time: `2026-12-09 17:30:00 +0200`
- Author: `Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done` (implemented, shader-validated, GameTest-verified, and visually verified in `runClient`).
- Scope:
  - Added: `diary/2026-12-09_17-30-00_near-snow-overhang-lee-and-splat-visibility.md`
  - Modified: `snow_lee.glsl`, `snow_flakes.glsl`, `snow_flake_update.comp`, `snow_flake_update.fsh`, `snow_flake_look.comp`, `snow_flake_look.fsh`, `snow_flakes_draw.glsl`, `snow_debug_flakes.glsl`, `SnowLee`, `SnowFlakes`, `SnowfallRenderer`, `SnowDebugView`, `SnowLeeGameTests`, `SnowCollisionGameTests`, `docs/climate/calculated-sky.md`

## Completed

**Why.** In blizzards near roofed shelters, near snowflakes entering beneath an overhang and splats resting on walls under roof edges appeared and disappeared sharply with small player movements or standing still. Two interacting mechanisms caused this:
- The 2D wind-aligned `SnowLeeMap` hid near flakes and splats under overhangs (`worldY < columnHeight - 1.0` and `worldY < leeHeight`), even though the near box already resolves overhangs physically via `SnowShapeVolume` collision and backward entry occlusion. Because the lee map is rasterized on a rotated 1-block grid that shifts phase on 16-block anchor jumps and 0.25-degree wind-turn rebuilds, texels under roof edges alternated between sampling roof top and open ground.
- Both near look passes re-evaluated shelter and lee visibility for every splat on every frame, causing splats that had already visibly landed to vanish mid-life in patches when the lee map rebuilt.

**What changed.**
- **Near colliding overhangs owned by collision (`snow_lee.glsl`, `snow_flake_look.comp`, `snow_flake_look.fsh`, `snow_debug_flakes.glsl`, `snow_flake_update.comp`, `snow_flake_update.fsh`, `SnowLee`, `SnowfallRenderer`, `SnowDebugView`):**
  - Added `snowCollisionOwnsOverhang(worldY, columnHeight, flakesCollide)` in `snow_lee.glsl` and Java twins `SnowLee.collisionOwnsOverhang`, `SnowLee.nearLeeShare`, and `SnowLee.nearVerticalVelocity`.
  - Renamed `snowLeeWeight` to `snowSplatLeeWeight`, returning `1.0` under colliding overhangs without sampling the lee or cavity maps and dropping the unused `snowSmoothHeightAt` fetch on open-sky columns.
  - Added `uniform int collides;` to both near look shaders and `snow_debug_flakes.glsl`, skipping lee and smooth-height fetches under colliding overhangs and restricting overhang `smoothHeight` fetches to `collides == 0`.
  - Updated `snowTargetVelocity` and `snowFaceLocalInward` in both near update shaders to pass `SNOW_LEE_NO_HEIGHT` as the lee height under colliding overhangs, dropping the lee sink while keeping terrain-following vertical velocity.
  - Resolved `SnowShapeVolume` unconditionally before `if (advance)` in `SnowfallRenderer` (keeping `SnowShapeTextures.upload` inside advance guards) so paused frames keep `collides == 1`, and resolved `collides` consistently in `SnowDebugView.drawFlakes`.
  - Kept far snow and near snow with `snowCollision` disabled on the existing overhang lee rule.
- **Hit-frozen splat visibility (`snow_flakes.glsl`, `snow_flake_update.comp`, `snow_flake_update.fsh`, `snow_flake_look.comp`, `snow_flake_look.fsh`, `snow_flakes_draw.glsl`, `SnowFlakes`, `SnowfallRenderer`):**
  - Added `SNOW_SPLAT_FACE_COUNT = 6`, `SNOW_SPLAT_VISIBILITY_STEPS = 31`, `snowNewSplatW`, `snowSplatCode`, `snowSplatFace`, `snowSplatVisibility`, and shared `snowFaceNormal` to `snow_flakes.glsl` (removing the three duplicate `snowFaceNormal` definitions), with Java twins in `SnowFlakes`.
  - Encoded splat visibility at impact into `splat.w = (level * 6 + face) * 16.0 + age` (maximum `w < 4096` for float32 aging precision, `-1` when absent).
  - Bound `shareVolume` on 2D texture unit `11` (`MOTION_SHARE_VOLUME_UNIT`, raising `UPDATE_2D_TEXTURE_UNITS` to `12` while keeping 3D `FIRST_LAMP_UNIT = 11`) and supplied `shareLayout`, `fogEye`, `fogEyeFraction`, `hasShareVolume`, and `leeBand` to both `MotionProgram` and `NearComputeUpdateProgram`.
  - Evaluated `snowSplatVisibilityAtHit` once on falling-flake and blowing-grain hits in both update shaders, skipping hits that round to level `0` (preserving any older visible splat and skipping the SSBO write), and replaced per-frame shelter and lee evaluation in `evaluateNearSplat` and `prepareSplatDraw` with `snowSplatVisibility(code)`.
- **GameTests (`SnowLeeGameTests`, `SnowCollisionGameTests`):**
  - Added `nearLeeLeavesCollidingOverhangsAlone`, `splatVisibilityFrozenAtHitInShaders`, `splatsKeepTheirFaceVisibilityAndAge`, and `SNOW_SPLAT_FACE_COUNT` / `SNOW_SPLAT_VISIBILITY_STEPS` constant checks, and switched near simulations (`simulateHillSubBoxes`, `simulateCollidingEyeLevelVisible`, `simulateRavineSnow`) to `SnowLee.nearLeeShare` and `SnowLee.nearVerticalVelocity`.

**Decisions.**
- Bound the 2D `shareVolume` in the motion passes on unit `11` (`MOTION_SHARE_VOLUME_UNIT`) rather than unit `2` (`SHARE_VOLUME_UNIT`), because motion already binds the 3D `turbulenceField` on unit `2` and unit `11` is the last slot within vanilla `GlStateManager`'s 12-unit 2D texture cache while remaining target-disjoint from 3D lamp cascades starting at `FIRST_LAMP_UNIT = 11`.
- Quantized hit visibility to `31` steps (`0..31`) so the maximum packed `splat.w` stays below `4096` (`3066`), keeping float32 aging rounding error well within `3%` at `240 Hz` without expanding the `vec4` splat record.

**Gameplay effect.** Client-only snowfall rendering fix: eliminates snow flakes and splats popping under roofs across chunk crossings, wind-direction turns, and pauses, and prevents splats from vanishing mid-life after landing. No save, block, config, or network changes.

**Documentation impact.** Updated [docs/climate/calculated-sky.md](../docs/climate/calculated-sky.md) with the near colliding-overhang lee rule, smooth-height fetch condition, packed hit-frozen splat visibility contract, fallback motion sampler count (`12`), and far-snow roof-edge limitation.

## Validation

- Build (`compileJava`, `compileGameTestJava`): succeeded (`0` errors).
- Shaders (`glslangValidator -l`): all vertex, geometry, fragment, and compute stages across every `snow_flakes.glsl` and `snow_lee.glsl` consumer (`snow_flake_update.fsh`, `snow_flake_update.comp`, `snow_flake_look.fsh`, `snow_flake_look.comp`, `snow_flakes_draw.glsl`, `snow_flakes_compact.glsl`, `snow_flakes_draw_indirect.glsl`, `snow_far_generate.comp`, `snow_far_generate.glsl`, `snow_far_draw.glsl`, `snow_far_draw_indirect.glsl`, `snow_debug_flakes.glsl` GL 150 and GL 430 `SNOW_DEBUG_COMPUTE_STATE`, and `snow_debug_surface.fsh`) passed with `0` errors.
- GameTests (`frostedheart_weather`): `224` of `224` passed.
- Client (`runClient`): visually verified in blizzards around roofed shelters.
