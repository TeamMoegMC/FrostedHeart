# Volumetric Clouds Stage 1: Integrated Sky-Cloud Cubemap Pipeline

- Time: `2026-12-02 18:02:00 +0200`
- Author: `Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done`, checked in game.
- Scope:
  - Added: `CloudGeometry`, `CloudRenderer`, `cloud_march.fsh`, `cloud_moon.glsl`, `cloud_stars.glsl`, `CloudGeometryGameTests`
  - Changed: `CalculatedSkyRenderer`, `calculated_sky.fsh`, `LevelRendererMixin`, `CalculatedSkyEffects`, `LightPillarRenderer`, `ClientSnowField`, `WeatherFogRenderer`, `SkySetting`, `FHShaders`, `WorldEntryWait`, `CalculatedSkyClientCommand`

## Completed

**Why.** Establishing the end-to-end volumetric cloud rendering pipeline directly inside the calculated sky pass avoids extra fullscreen compositing passes, avoids tone-map inversion, preserves unclamped linear-HDR radiance and sun filtering across the sun square, and uses hardware depth naturally against terrain, leaves, structures, windows, entities, snowfall, weather fog, and light pillars. Keeping the cloud deck strictly above world build height (`>= 320` blocks above sea level, default `800`) eliminates indoor cloud leaks, shelter-map coupling, and parallax inversion.

**What changed.**
- **Pure-Java curved shell and cubemap geometry (`CloudGeometry`):**
  - Cancellation-free spherical shell ray intersection above the horizon (`dirY > 0`), clamped `baseAltitude >= 320` and observer clearance (`baseAltitude - 64`), normalized curved height fraction, OpenGL Table 8.19 cubemap face basis with 2-row horizon skirts on side faces, celestial `skyToWorld` transform (`R_Y(-90 deg) * R_X(timeOfDayAngle)`), and horizontal ray reprojection helper.
- **Upper-hemisphere `RGBA16F` cubemap renderer (`CloudRenderer`, `cloud_march.fsh`):**
  - Renders the 5 active cubemap faces (`+X`, `-X`, `+Y`, `+Z`, `-Z`, with `N/2 + 2` rows on side faces and `-Y` cleared once to `(0, 0, 0, 1)`) at `256 x 256` per face with a Stage 1 smooth world-anchored analytic placeholder field outputting unscaled linear radiance and linear transmittance (early-out at `T < 6e-5`).
  - Binds the cloud cubemap (or a `1 x 1` transparent dummy cubemap when inactive) on raw OpenGL unit `12` with `GL_TEXTURE_CUBE_MAP_SEAMLESS`, saving and restoring unit `12` cubemap binding, active texture unit, and seamless state without touching `GlStateManager`'s 12-unit 2D cache.
  - Tracks GPU/CPU time via `SkyDrawTimer` and per-frame allocations via `LightPillarSources.allocatedBytes()`, with automatic error quarantine falling back to vanilla clouds.
- **Integrated linear-HDR sky composition and weather fog cooperation (`CalculatedSkyRenderer`, `calculated_sky.fsh`, `ClientSnowField`, `WeatherFogRenderer`):**
  - Integrates `radiance = radiance * cloudTransmittance + cloudRadiance * lightScale` before tone mapping so day and night share full FP16 precision without night subnormal banding, and filters `sunRadiance` via an FTZ-safe transmittance curve over `[6.5e-5, 2.5e-4]`.
  - Added `ClientSnowField.isReady(ClientLevel)` and `WeatherFogRenderer.willCoverSky(ClientLevel)`; skips legacy `rainLevel`/`thunderLevel` sky graying only when `weatherFogHandlesSky` is active so fallback modes (Fabulous graphics, `fogEnabled = false`, warm rain, fog error, pre-ready snow field) continue to fog sky and clouds together.
- **Cloud-occluded moon and stars (`LevelRendererMixin`, `cloud_moon.glsl`, `cloud_stars.glsl`):**
  - Routes vanilla's moon quad (keeping `MOON_LOCATION` for resource pack compatibility) and `starBuffer` through cloud-occlusion shaders multiplying additive brightness by `cloudTransmittance * horizonFade` when `CloudRenderer.isDrawnThisFrame()` is true, leaving vanilla untouched when clouds are off.
- **Vanilla/Embeddium cloud suppression, light pillars, config, warmup, and command (`CalculatedSkyEffects`, `LightPillarRenderer`, `SkySetting`, `FHShaders`, `WorldEntryWait`, `CalculatedSkyClientCommand`):**
  - Overrode `CalculatedSkyEffects.renderClouds` returning `CloudRenderer.isActive(level)`, respecting `calculatedSky`, `cloudsEnabled`, Minecraft's `Clouds: Off` video setting, Oculus shader packs, and dimension.
  - Updated `LightPillarRenderer` to pass `NO_CLOUD_HEIGHT` when volumetric clouds are active so terrain above `Y = 192` occludes light pillars properly.
  - Added `SkySetting.CLOUDS_ENABLED`, `CLOUD_BASE_ALTITUDE`, `CLOUD_THICKNESS`, and `CLOUD_CURVATURE_RADIUS` right after `TEXEL_DEGREES`, reload-safe shader loaders in `FHShaders`, non-blocking shader warmup in `WorldEntryWait`, and `/calculatedSky clouds` status output.

**Gameplay effect.** Client rendering only; no gameplay, save, or network changes. Replaces vanilla clouds with the Stage 1 smooth curved placeholder deck above build height while preserving vanilla fallback when disabled or under shader packs.

## Validation

- Shader validation (`glslangValidator` with `FHShaders` stage defines): `6` of `6` checks passed (`calculated_sky.fsh`, `cloud_march.fsh`, `cloud_moon.glsl` vert/frag, `cloud_stars.glsl` vert/frag) with zero warnings.
- Build (`compileJava compileGameTestJava`): succeeded.
- GameTests (`runGameTestServer` for `frostedheart_calculated_sky` and `frostedheart_weather`): `317` of `317` passed, including 4 new tests in `CloudGeometryGameTests` covering shell intersection above/at/below horizon, `baseAltitude >= 320` and observer clamps, OpenGL Table 8.19 cubemap face continuity across all 8 upper edges plus horizon skirt rows, and `skyToWorld` / reprojection math.
- In-game verification (`runClient`): smooth curved placeholder deck spans cleanly to the horizon with no cubemap seams, crisp full-resolution terrain/tree/mountain occlusion, smooth horizon fade, and smooth partial sun filtering across cloud edges.

## Documentation

- Living documentation under `docs/` was not updated yet because Stage 1 renders a temporary analytic placeholder slab; living docs will be updated once cloud morphology, scattering, weather coupling, and final settings settle.

## Remaining

- Stage 2: 3D Perlin-Worley morphology (`CloudNoiseGenerator`), 2D weather map, world-seed deterministic wind drift (`CloudMotion`), vertical height profiles, and wind shear.
- Stages 3-7: Hillaire/Nubis scattering and calculated-sky lighting, weather-driven deck (`CloudWeatherLaw`) and continuous daylight/horizon modulation, double-buffered amortized cubemap with visibility probe and blizzard skip, sky-texel quantization, full compatibility matrix, and living docs.
