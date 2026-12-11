# Volumetric Clouds Stage 3: Physically Grounded Scattering and Calculated-Sky Lighting

- Time: `2026-12-02 19:18:00 +0200`
- Author: `Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done`, checked in game.
- Scope:
  - Added: `CloudLighting`, `CloudStage3GameTests`
  - Changed: `SkyTables`, `SkySetting`, `CloudRenderer`, `CalculatedSkyRenderer`, `cloud_march.fsh`, `calculated_sky.fsh`, `cloud_moon.glsl`, `cloud_stars.glsl`

## Completed

**Why.** Replacing Stage 2's flat height shading with physically grounded Hillaire/Nubis scattering driven by `CalculatedSkyRenderer`'s linear radiance tables gives clouds 3D volumetric self-shadowing, HDR forward-scattering silver linings, arctic snow-pack underside bounce, twilight alpenglow, unbanded moonlight illumination, and accurate sun and ice-halo filtering.

**What changed.**
- **Atmospheric transmittance and pure-Java cloud light probes (`SkyTables`, `CloudLighting`):**
  - Exposed `SkyTables.sampleTransmittance(double altitudeKm, double sunSine, double[] result)` to sample atmospheric transmittance from cloud altitude without allocating.
  - Added pure-Java, zero-allocation `CloudLighting` taking plain `SkyViewSet`, low/high `SkyTables`, blend weights, light elevation, cloud mid-altitude, and `groundBounceAttenuation`.
  - Computes four unscaled linear RGB probes unified across day and night (`lightScale` is applied later in `calculated_sky.fsh` to avoid FP16 night subnormal banding): `directLight` at cloud mid-altitude with a smooth solar penumbra across Earth's geometric shadow horizon (catching post-sunset alpenglow after ground shadow), `skyTopLight` from `SkyView.adaptationRadiance()`, `skyHorizonLight` from `SkyView.meanHorizonRadiance()`, and `groundBounceLight` from `SkyView.groundRadiance() * groundBounceAttenuation`.
- **Volumetric scattering ray-march (`cloud_march.fsh`):**
  - Implemented energy-conserving analytical slab integration (`sampleRadiance * (1.0 - stepTransmittance)`) with physical stratus extinction (`0.045`) and early-out at `6.0e-5`.
  - Added a 4-tap progressive light march toward the active light (`sunDirection`, skipped when Earth shadows the deck) with midpoint-centered golden-ratio jitter and low-sun stretch on the far tap.
  - Added dual-lobe Henyey-Greenstein phase (`g0 = 0.80`, `g1 = -0.25`, `w = 0.35`) and normalized 3-octave multi-scattering (`sum(w_n) = 1`, `b = 0.45`, `c = 0.50`) precomputed once per ray, Nubis in-scattering crevice darkening relaxed toward the sun and cloud tops, and 3-part sky, horizon, and snow-bounce ambient with local coarse-density ambient occlusion.
- **Directional aerial perspective and halo/sun occlusion (`calculated_sky.fsh`, `cloud_moon.glsl`, `cloud_stars.glsl`):**
  - Kept `cloudCube.a` as pure linear cloud transmittance so the setting sun, rising moon, stars, and 11 km stratospheric ice halos (22-degree halo, sun dogs, sun pillar, and diffraction aureole) are cleanly attenuated behind opaque clouds instead of leaking through aerial haze.
  - Applied curved-shell directional aerial perspective in `calculated_sky.fsh` to `cloudRadiance` and `skyCloudTransmittance`, blending distant cloud banks smoothly into the exact per-pixel sunrise and sunset sky.
- **Renderer wiring and live tuning (`CloudRenderer`, `CalculatedSkyRenderer`, `SkySetting`):**
  - Wired `CloudLighting`, scattering parameters, and `cloudAerialParams` into `CloudRenderer` and `CalculatedSkyRenderer` with zero per-frame allocations.
  - Added `CLOUD_FORWARD_SCATTER`, `CLOUD_BACK_SCATTER`, `CLOUD_BACK_SCATTER_WEIGHT`, `CLOUD_POWDER_STRENGTH`, and `CLOUD_GROUND_BOUNCE_WEIGHT` in `SkySetting` before `SNOW_ENABLED`.

**Gameplay effect.** Client rendering only; no gameplay, save, or network changes. Volumetric clouds now exhibit sculpted 3D self-shadowing, HDR silver linings, twilight alpenglow, arctic snow-bounce undersides, smooth moonlit rims, and clean occlusion of the sun, moon, stars, and stratospheric ice halos.

## Validation

- Shader validation (`glslangValidator` with `FHShaders` stage defines): `6` of `6` passed (`cloud_march.fsh`, `calculated_sky.fsh`, `cloud_moon.glsl` vert/frag, `cloud_stars.glsl` vert/frag) with zero warnings.
- Build (`compileJava compileGameTestJava`): succeeded.
- GameTests (`runGameTestServer` for `frostedheart_calculated_sky` and `frostedheart_weather`): `323` of `323` passed, including 3 new tests in `CloudStage3GameTests` verifying energy bounds, unscaled FP16 subnormal safety, ground-bounce attenuation scaling, warm post-sunset alpenglow at `-0.5` degrees with smooth shadow cutoff, and zero bytes allocated across 256 updates.
- In-game verification (`runClient`): noon broken stratocumulus self-shadowing and silver linings, sun filtering across thin/medium/thick decks, sunset and post-sunset twilight alpenglow, full/quarter/new moon occlusion and rims, and stratospheric ice-halo occlusion behind opaque clouds all checked out cleanly.

## Documentation

- Living documentation under `docs/` was not updated yet; living docs will be updated once weather coupling, amortization, and stylization settle.

## Remaining

- Stage 4: Weather-driven deck (`CloudWeatherLaw`) preserving the ice-halo forecast window, plus continuous daylight and horizon fog modulation without 1-tick snowfall-onset jumps.
- Stages 5-7: Double-buffered amortized cubemap with ray reprojection, `GL_ANY_SAMPLES_PASSED` visibility probe, blizzard opaque-fog skip, runtime quality presets, sky-texel quantization (`cloudTexelDegrees`), full compatibility matrix, and living docs.
