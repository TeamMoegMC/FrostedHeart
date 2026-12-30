# Volumetric Clouds Stage 2: 3D Perlin-Worley Morphology, Weather Map, and Wind Motion

- Time: `2026-12-02 18:30:00 +0200`
- Author: `Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done`, checked in game.
- Scope:
  - Added: `CloudNoiseGenerator`, `CloudMotion`, `BiomeManagerAccessor`, `CloudStage2GameTests`
  - Changed: `CloudRenderer`, `cloud_march.fsh`, `CalculatedSkyRenderer`, `SkySetting`, `CalculatedSkyClientCommand`, `frostedheart.mixins.json`

## Completed

**Why.** Replacing the Stage 1 analytic placeholder with tileable 3D Perlin-Worley/Worley morphology, a 2D mesoscale weather map, and deterministic wind-driven drift establishes realistic winter cloud silhouettes (polar stratus, winter stratocumulus, and deep nimbostratus) and natural world-anchored motion before full multi-scattering lighting is introduced in Stage 3.

**What changed.**
- **Pure-Java procedural noise builder (`CloudNoiseGenerator`):**
  - Generates a deterministic tileable `64^3` `RG8` 3D volume (`512 KB`: `.r` Perlin-Worley base shape, `.g` 3-octave inverted Worley erosion detail) and a `256^2` `RG8` 2D mesoscale weather map (`128 KB`: `.r` cloud footprints / air-mass bands, `.g` local cloud-type variation).
  - Built asynchronously on `Util.backgroundExecutor()`, awaited behind `ReceivingLevelScreen` via `WorldEntryWait`, and uploaded to `GL_TEXTURE_3D` and `GL_TEXTURE_2D` on the render thread while gating `CloudRenderer.isActive(level)` on noise readiness.
- **Deterministic world seed and wind motion (`BiomeManagerAccessor`, `CloudMotion`):**
  - Exposes `BiomeManager.biomeZoomSeed` via a 1-line `@Accessor` mixin registered in `frostedheart.mixins.json` to derive a deterministic wrap-safe SplitMix64 horizontal origin per world without new network packets.
  - Advances horizontal drift (`4.0 + cloudWindSpeedScale * WeatherLaw.windSpeed()` along `WeatherLaw.windDirection()`) and slow 3D evolution `morphPhase`, pauses cleanly when the game is paused or frozen, catches up proportionally across large `dayTime` skips (`> 100` ticks), and computes deterministic `(worldSeed, dayTicks)` positions during screenshot runs or held weather.
- **3D morphology ray-march (`cloud_march.fsh`):**
  - Routes horizontal coverage, cloud type, and density queries through `sampleCloudWeather(worldXZ, coverage, cloudType, densityScale)` as a clean seam for a future sweeping storm front, combining primary and 90-degree rotated macro weather taps at exact divisors of the wrap period (`65536` blocks).
  - Adds cold-world vertical height profiles (`0.0` thin polar stratus, `0.5` winter stratocumulus with flat condensation base, `1.0` deep nimbostratus ceiling), vertical wind shear leaning tops downwind, Nubis coverage and height-dependent erosion remaps, interleaved gradient noise jitter, and a two-stage coarse-skip / fine-erosion ray-march under simple Stage 2 height shading.
- **Settings and live testing commands (`SkySetting`, `CloudRenderer`, `CalculatedSkyClientCommand`):**
  - Added `SkySetting.CLOUD_PARALLAX_SCALE` (`0..1`, default `1.0`) and `CLOUD_WIND_SPEED_SCALE` (`0..10`, default `2.5`) in the cloud settings group before `SNOW_ENABLED`.
  - Added `/calculatedSky clouds pin coverage <0..1|off>`, `/calculatedSky clouds pin type <0..1|off>`, and `/calculatedSky clouds freeze [on|off]`, plus noise build time, coverage/type, and drift readout in `/calculatedSky clouds`.

**Gameplay effect.** Client rendering only; no gameplay, save, or network changes. Volumetric clouds now display eroded 3D winter silhouettes that drift and evolve with the weather wind.

## Validation

- Shader validation (`glslangValidator` with `FHShaders` stage defines): `1` of `1` passed (`cloud_march.fsh`) with zero warnings.
- Build (`compileJava compileGameTestJava`): succeeded.
- GameTests (`runGameTestServer` for `frostedheart_calculated_sky` and `frostedheart_weather`): `320` of `320` passed, including 3 new tests in `CloudStage2GameTests` verifying noise determinism, channel range/mean sanity, exact periodic wrap across all 3D and 2D axes, and `CloudMotion` pause/freeze, wind drift, `dayTime` skip catch-up, and deterministic held mode.
- In-game verification (`runClient`): coverage and type pins, erosion, drift, `/time add`, pause/freeze, and zero-allocation status all checked out; clouds appear flat-shaded as expected under Stage 2's height-only shading until Stage 3 adds light marching and multi-scattering.

## Documentation

- Living documentation under `docs/` was not updated yet; living docs will be updated once cloud scattering, weather coupling, and final settings settle.

## Remaining

- Stage 3: Physically grounded Hillaire/Nubis scattering (`CloudLighting`, `SkyTables.sampleTransmittance`, 4-tap light march, dual-lobe Henyey-Greenstein silver linings, 3-octave multi-scattering, powder crevice darkening, snow-bounce ambient, and directional aerial perspective).
- Stages 4-7: Weather-driven deck (`CloudWeatherLaw`) and continuous daylight/horizon modulation, double-buffered amortized cubemap with visibility probe and blizzard skip, sky-texel quantization, full compatibility matrix, and living docs.
