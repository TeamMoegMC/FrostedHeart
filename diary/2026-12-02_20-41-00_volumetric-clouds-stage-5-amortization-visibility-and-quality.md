# Volumetric Clouds Stage 5: Double-Buffered Amortization, Visibility Probe, Blizzard Skip, and Quality Presets

- Time: `2026-12-02 20:41:00 +0200`
- Author: `Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done`, checked in game.
- Scope:
  - Added: `CloudQuality`, `CloudCycleScheduler`, `cloud_visibility.vsh`, `cloud_visibility.fsh`, `CloudStage5GameTests`
  - Changed: `CloudRenderer`, `CloudGeometry`, `SkySetting`, `WeatherFogRenderer`, `FHShaders`, `CalculatedSkyRenderer`, `CalculatedSkyScreenshots`, `CalculatedSkyClientCommand`, `cloud_march.fsh`, `calculated_sky.fsh`, `cloud_moon.glsl`, `cloud_stars.glsl`

## Completed

**Why.** Updating all five active cubemap faces every frame does unnecessary GPU work in steady play, indoors, and inside opaque blizzards, while naive temporal re-use creates face-seam shear or comb artifacts during fast travel. Double-buffered cycle-locked slice updates with continuous ray reprojection keep frame cost low and motion smooth at any speed, an exact GPU sky visibility probe eliminates indoor cost without freezing views out of dark tunnels, and skipping marching behind opaque blizzard fog adds zero GPU cost in worst-case storms.

**What changed.**
- **Runtime quality presets and slice partitioning (`CloudQuality`, `SkySetting`, `cloud_march.fsh`):**
  - Added `SkySetting.CLOUD_FACE_SIZE` (default `384`, snapped to `192`, `256`, `384`, `512`), `CLOUD_SLICE_COUNT` (default `12`, snapped to `1`, `6`, `12`, `16`), `CLOUD_VIEW_STEPS` (default `48`, range `24..64`), and `CLOUD_LIGHT_STEPS` (default `4`, range `3..5`) before `SNOW_ENABLED`.
  - Added pure-Java `CloudQuality` defining `low`, `medium`, `high` (default), and `ultra` presets along with exact zero-overlap row-band slice partitioning across `+Y` and the four side faces (including the 2-row horizon skirt).
  - Updated `cloud_march.fsh` to accept dynamic `stepCounts` (`viewSteps`, `lightSteps`), preserving exact 4-tap light-march spacing at the default setting.
- **Double-buffered cycle-locked scheduler and ray reprojection (`CloudCycleScheduler`, `CloudGeometry`, `CloudRenderer`, `CalculatedSkyRenderer`, `calculated_sky.fsh`, `cloud_moon.glsl`, `cloud_stars.glsl`):**
  - Added pure-Java, zero-allocation `CloudCycleScheduler` managing `frontCube`/`backCube` indices, cycle-locked snapshots, 1-slice/frame normal cadence, adaptive 2-slice/frame cadence during fast travel (`> 15 blocks/s`), atomic front/back swaps on cycle completion, and synchronous 1-frame flushes on first sky frame, teleport (`> 128` blocks), sun jump (`> 1 deg`), setting/quality/pin change, resume after prolonged pause (`> 1 s`), or screenshot mismatch.
  - Added `CloudGeometry.wrappedDelta` for wrap-safe scroll differences across the `65536`-block period, and wired continuous horizontal ray reprojection (`cloudReprojParams`) into `calculated_sky.fsh`, `cloud_moon.glsl`, and `cloud_stars.glsl`.
  - Upgraded `CloudRenderer` to allocate two `RGBA16F` cubemaps, march slices via `glViewport` + `glScissor`, and clean up old textures/FBOs before reallocating on resolution changes.
- **GPU sky visibility probe and blizzard opaque-fog skip (`CloudRenderer`, `WeatherFogRenderer`, `FHShaders`, `cloud_visibility.vsh`, `cloud_visibility.fsh`):**
  - Added a 3-slot non-blocking `GL_ANY_SAMPLES_PASSED` visibility probe at `RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS` drawing a single `z = 1.0` triangle with `GL_EQUAL` depth testing and color/depth writes masked off. Two consecutive occluded frames pause cubemap marching (`0.000 ms` GPU) without freezing views out of dark tunnels or stalling `WorldEntryWait`.
  - Added `WeatherFogRenderer.minSkyFogOpticalDepth(level, eyeY)` using `HeightFog` and conservative `FogDayLaw` overhead depth; whenever `minSkyFogOpticalDepth > 5.3`, `CloudRenderer` skips cubemap marching and the visibility probe and binds the transparent dummy cubemap (`+0.000 ms` GPU in dense blizzards).
- **Screenshot settle and client commands (`CalculatedSkyScreenshots`, `CalculatedSkyClientCommand`):**
  - Wired `CloudRenderer.isSettled(level, partialTick)` into `CalculatedSkyScreenshots` (returning `true` immediately when disabled, underwater, occluded indoors, or skipped behind opaque blizzard fog).
  - Added `/calculatedSky clouds quality <low|medium|high|ultra>`, `/calculatedSky clouds flush`, and expanded `/calculatedSky clouds` to report preset, slice cadence, fast-travel state, visibility probe status, `skyFogTau`, last flush reason, and explicit `0.000 ms` skip/pause state.

**Gameplay effect.** Client rendering only; no gameplay, save, or network changes. Volumetric clouds now amortize across frames with smooth continuous reprojection, scale across four runtime quality presets, pause to zero GPU cost when occluded indoors, and add zero GPU cost during dense blizzards.

## Validation

- Shader checks: all 8 checks passed (`cloud_march.fsh`, `calculated_sky.fsh`, `cloud_visibility.vsh`, `cloud_visibility.fsh`, `cloud_moon.glsl` vertex/fragment, `cloud_stars.glsl` vertex/fragment).
- Build (`compileJava compileGameTestJava`): succeeded.
- GameTests (`frostedheart_calculated_sky` and `frostedheart_weather`): `331` of `331` passed, including `4` new Stage 5 tests in `CloudStage5GameTests` (presets and exact slice coverage for all `(faceSize, sliceCount)` pairs, double-buffered swap/adaptive fast-travel/zero-allocation scheduling, flush triggers and screenshot settle, and wrap-safe reprojection math).
- In-game verification: checked open-sky GPU timing and `0 B` allocations, runtime quality preset switching, blizzard opaque-fog skip, fast-travel/camera-flick smoothness, and cave/tunnel visibility probe behavior.
