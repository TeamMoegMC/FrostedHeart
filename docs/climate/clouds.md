# Volumetric Clouds

- Status: `current` (source, automated tests, and the Overworld edge-case matrix in `runClient` verified; Nether/End, *Fabulous!*, and Oculus shader pack toggling not yet checked in game)
- Last verified: `2026-12-03`
- Scope: Client-only volumetric cloud deck integrated into the calculated sky, weather-driven coverage and daylight/horizon coupling, double-buffered cubemap amortization, sky visibility pausing, blizzard opaque-fog skip, configuration, commands, and GameTests.
- Code anchors:
  - Pure Java (`com.teammoeg.frostedheart.content.climate.render.cloud`): `CloudGeometry`, `CloudNoiseGenerator`, `CloudMotion`, `CloudLighting`, `CloudWeatherLaw`, `CloudQuality`, `CloudCycleScheduler`
  - Client rendering and hooks: `CloudRenderer`, `CalculatedSkyRenderer`, `CalculatedSkyEffects`, `LevelRendererMixin`, `LightPillarRenderer`, `SkyViewSet`, `SkyTables`, `WeatherFogRenderer`, `WorldEntryWait`, `FHShaders`, `BiomeManagerAccessor`
  - Config and dev tools: `SkySetting` (`CLOUDS_ENABLED` through `CLOUD_LIGHT_STEPS`), `CalculatedSkyClientCommand`, `CalculatedSkyScreenshots`
  - Shaders (`assets/frostedheart/shaders/`): `cloud_march.fsh`, `cloud_visibility.vsh`, `cloud_visibility.fsh`, `cloud_moon.glsl`, `cloud_stars.glsl`, `calculated_sky.fsh`
  - Tests (`frostedheart_calculated_sky`): `CloudGeometryGameTests`, `CloudStage2GameTests`, `CloudStage3GameTests`, `CloudStage4GameTests`, `CloudStage5GameTests`

## 1. Pipeline And Altitude

Volumetric clouds render strictly above world build height (`cloudBaseAltitude >= 320` blocks above sea level, default `800`, thickness `550`) at sky depth inside `CalculatedSkyRenderer.render`. Keeping the shell above build height prevents terrain/structure intersection, heated-room cloud leaks, and upsampling halos on trees and windows.

Activation gate (`CloudRenderer.isActive(ClientLevel)`):
- `FHConfig.CLIENT.calculatedSky` is `true`,
- `SkySetting.CLOUDS_ENABLED` is `true`,
- vanilla's *Clouds* option is not `OFF` and the effective render distance is at least `4` (`CloudRenderer.isCloudsOptionOn`, the rule of `Options.getCloudsType` read from `Options.cloudStatus()` directly, because Oculus injects into `getCloudsType` and allocates `40 B` per call),
- `CalculatedSkyRenderer.isAllowed(level)` is `true` (Overworld, no active Iris/Oculus shader pack),
- async noise generation has completed (`noiseBuilt`), and no runtime error has quarantined the renderer.

Integration points:
- **Linear-HDR sky composition (`calculated_sky.fsh`):** `CloudRenderer.prepareForSky` binds `frontCube` (or a `1x1` transparent dummy cubemap `(0, 0, 0, 1)` when inactive or skipped) on raw OpenGL texture unit `12` (`CloudRenderer.CLOUD_CUBE_UNIT`), outside `GlStateManager`'s 12-unit 2D cache. `cloud_march.fsh` writes unscaled linear radiance in `rgb` (omitting `lightScale` so daytime and moonlight both stay in normal FP16 range without night banding) and linear transmittance `T_cloud` in `a`. Before tone mapping, `calculated_sky.fsh` composites `radiance = radiance * cloudT + cloud.rgb * lightScale * horizonFade` and attenuates the sun disc with `sunCloudTransmittance(cloudT) = cloudT * smoothstep(6.5e-5, 2.5e-4, cloudT)` to avoid FP16 flush-to-zero pops.
- **Moon and stars (`LevelRendererMixin`, `cloud_moon.glsl`, `cloud_stars.glsl`):** When `CloudRenderer.isDrawnThisFrame()` is `true`, the vanilla moon quad (preserving `MOON_LOCATION` for resource packs) and `starBuffer` draw through cloud-occlusion shaders that transform sky-sphere directions by `R_Y(-90 deg) * R_X(timeOfDay * 360 deg)` and multiply color/alpha by `cloudT * horizonFade`.
- **Vanilla/Embeddium cloud suppression (`CalculatedSkyEffects.renderClouds`):** Returns `true` whenever `CloudRenderer.isActive(level)` is `true`.
- **Light pillar mountain occlusion (`LightPillarRenderer`):** Passes `NO_CLOUD_HEIGHT` instead of `level.effects().getCloudHeight()` when `CloudRenderer.isActive(level)` is `true` so terrain above `Y = 192` continues to occlude light pillars.
- **Weather fog fallback cooperation (`weatherFogHandlesSky`):** `calculated_sky.fsh` skips legacy `rainLevel`/`thunderLevel` sky graying only when `WeatherFogRenderer.willCoverSky(level)` is `true`; when weather fog is disabled or not ready, legacy sky graying still applies after cloud composition so clouds fade cleanly into storm fog.

## 2. Geometry, Noise, And Motion

- **Curved shell (`CloudGeometry`):** Camera-XZ-centered sphere `(0, -R, 0)` relative to sea level (`R = cloudCurvatureRadius`, default `40000` blocks), `R_inner = R + baseAltitude`, `R_outer = R_inner + thickness`. Observer altitude is clamped to `<= baseAltitude - 64` blocks. Rays with `dir.y <= 0` return `(0, 0, 0, 1)`. Cubemap faces follow OpenGL Table 8.19; `+Y` uses full `N x N`, side faces use `N x (N/2 + 2)` (including a 2-row transparent horizon skirt below `y = 0`), and `-Y` is cleared once to `(0, 0, 0, 1)`.
- **Procedural noise (`CloudNoiseGenerator`):** Built asynchronously on a daemon thread and awaited during `WorldEntryWait` (without waiting for a cubemap flush):
  - `64^3` `RG8` tileable 3D volume (`512 KB`): `.r` Perlin-Worley base shape, `.g` 3-octave inverted Worley erosion detail.
  - `256^2` `RG8` tileable 2D weather map (`128 KB`): `.r` mesoscale footprints, `.g` local cloud-type variation.
- **World-seeded drift (`CloudMotion`, `BiomeManagerAccessor`):** Hashes `BiomeManager.biomeZoomSeed` via SplitMix64 for a deterministic wrap-safe origin (period `65536` blocks). Drift speed is `4.0 + cloudWindSpeedScale * WeatherLaw.windSpeed()` blocks/s along `WeatherLaw.windDirection()`, with slow 3D `morphPhase` evolution and vertical wind shear in `cloud_march.fsh`. Pauses on `Minecraft.isPaused()`, catches up on large `dayTime` jumps (`> 100` ticks), and holds deterministically from `(worldSeed, dayTicks)` during screenshot runs (`CalculatedSkyScreenshots.isRunning() || isWeatherHeld()`) or `/calculatedSky clouds freeze`.
- **Storm-front seam:** Horizontal coverage, cloud type, and density queries in `cloud_march.fsh` route through `sampleCloudWeather(vec2 worldXZ, out float coverage, out float cloudType, out float densityScale)`.

## 3. Scattering And Calculated-Sky Lighting

`CloudLighting` computes four unscaled linear radiance probes per frame from `SkyViewSet` and `SkyTables.sampleTransmittance(altitudeKm, sunSine, result)` (no `SkyFrame` dependency, zero allocations):
- `L_direct`: atmospheric transmittance at cloud mid-altitude (`(baseAltitude + 0.5 * thickness) * 0.001` km), catching post-sunset alpenglow below `0 deg` sun elevation.
- `L_skyTop`: blended `SkyView.adaptationRadiance()`.
- `L_skyHorizon`: blended `SkyView.meanHorizonRadiance()`.
- `L_groundBounce`: blended `SkyView.groundRadiance() * groundBounceAttenuation` (arctic snow-pack bounce, dimmed under overcast cover).

Because `SkyLight` switches to the moon at night and `calculated_sky.fsh` multiplies by `lightScale`, the same path lights daytime, twilight, and moonlit clouds. Inside `cloud_march.fsh`, each occupied sample evaluates:
- Energy-conserving analytical step integration (`L_scat * (1 - stepT)`), marching until `T_accum < 6.0e-5`.
- Progressive light march (`cloudLightSteps` taps, default `4`) jittered by interleaved gradient noise.
- Dual-lobe Henyey-Greenstein phase (`cloudForwardScatter` `g0 = 0.80`, `cloudBackScatter` `g1 = -0.25`, `cloudBackScatterWeight` `w = 0.35`).
- 3-octave normalized multi-scattering (`tau' = tau * b^n`, `g' = g * c^n`) and Nubis in-scattering crevice darkening (`cloudPowderStrength = 0.55`).
- Directional aerial perspective: attenuates both `L_cloud` and `1 - T_cloud` by `T_aerial` over the transmittance-weighted mean cloud distance so distant banks blend into the per-pixel directional sky.

## 4. Weather-Driven Deck And Daylight/Horizon Coupling

`CloudWeatherLaw` (updated inside `ClimateWeather` with zero allocations) drives `(coverage, cloudType, densityScale, overcastFactor, daylightAttenuation, horizonOvercast)` from synced client climate state:
- **Clear spells (`> 8 h` before snow):** Low dry-cold coverage (`0.08..0.30`), shifting toward thin polar stratus between `-35 C` and `-55 C`. High humidity (`28..48`) combined with a slow synoptic wave produces non-snow overcast days (`0.60..0.85`). `ClimateType.CLOUDY` is also supported if emitted by the server.
- **Halo forecast window (`24 h -> 8 h` before snow):** Caps low-deck coverage at `<= 0.38` so `IceWeatherLaw`'s 22-degree halos and sun dogs remain visible.
- **Storm approach (`8 h -> 0 h` before snow):** Smoothly closes from altostratus into heavy nimbostratus (`0.40 -> 0.97+`), reaching `0.96..1.0` during snow and blizzards, then breaking up over `6 h` post-snow.
- **Clear weather pin:** `PinnedWeather.CLEAR` suppresses pre-snow, post-snow, and cloudy ramps.
- **Continuous daylight and horizon coupling:** `SkyViewSet.daylightColor` dims terrain daylight smoothly by `daylightAttenuation` (up to `cloudDaylightDimming = 0.60`), replacing the 1-tick `rainLevel` snap when clouds are active. `SkyViewSet.horizonDisplayColor` and `WeatherFogRenderer.applyFogColor` blend horizon fog smoothly toward overcast luminance (`cloudHorizonOvercast = 0.75`) over snowfall onset. `SkyAdaptation` stays anchored to clear-sky luminance so auto-exposure preserves overcast gloom.

## 5. Amortization, Visibility Probe, Blizzard Skip, And Quality

- **Double-buffered cycle-locked cubemap (`CloudCycleScheduler`, `CloudRenderer`):** Maintains `frontCube` and `backCube` (`RGBA16F`, `N x N`). Each cycle locks one immutable snapshot and marches `1` spatial row-band slice per frame into `backCube` via `glViewport` + `glScissor` (`CloudQuality` partitions `+Y` and the 4 side faces into `K` non-overlapping slices, default `K = 12`), swapping atomically on slice `K - 1`. At fast travel speeds (`> 15 blocks/s`), cadence doubles to `2` slices/frame. Between swaps, `calculated_sky.fsh`, `cloud_moon.glsl`, and `cloud_stars.glsl` apply continuous horizontal ray reprojection (`cloudReprojParams`) using `CloudGeometry.wrappedDelta`.
- **Synchronous 1-frame flush:** Triggers on first sky frame, level switch, teleport (`> 128` blocks), sun jump (`> 1 deg`), setting/quality/pin change, shader reload (`F3 + T`), resume after prolonged pause (`> 1 s`), or screenshot mismatch.
- **Sky visibility probe (`CloudRenderer.onRenderLevelStage`, `cloud_visibility.vsh/.fsh`):** At `AFTER_CUTOUT_BLOCKS`, draws one `z = 1.0` triangle with `GL_EQUAL` depth test and color/depth writes disabled inside a 3-slot non-blocking `GL_ANY_SAMPLES_PASSED` query. After `2` consecutive occluded frames, cubemap marching pauses (`0.000 ms` GPU) without freezing views out of dark tunnels or blocking `WorldEntryWait`.
- **Blizzard opaque-fog skip (`WeatherFogRenderer.minSkyFogOpticalDepth`):** When `weatherFogHandlesSky` is `true` and overhead fog optical depth exceeds `CloudRenderer.OPAQUE_FOG_OPTICAL_DEPTH` (`5.3`, `< 0.5%` sky transmittance), `CloudRenderer` skips cubemap marching and the visibility probe and binds the dummy cubemap (`+0.000 ms` GPU in dense blizzards).
- **Runtime presets (`CloudQuality.Preset`):**

| Preset | `cloudFaceSize` | `cloudSliceCount` | `cloudViewSteps` | `cloudLightSteps` |
|---|---:|---:|---:|---:|
| `low` | `192` | `12` | `32` | `3` |
| `medium` | `256` | `12` | `40` | `4` |
| `high` (default) | `384` | `12` | `48` | `4` |
| `ultra` | `512` | `12` | `64` | `5` |

## 6. Configuration

All settings live in `CalculatedSky` client config via `SkySetting` and rebuild `Rebuilds.NOTHING` (live-updated per frame):

| Key | Java anchor | Default | Range |
|---|---|---:|---|
| `cloudsEnabled` | `SkySetting.CLOUDS_ENABLED` | `true` | boolean |
| `cloudBaseAltitude` | `SkySetting.CLOUD_BASE_ALTITUDE` | `800` | `320..2500` blocks above sea level |
| `cloudThickness` | `SkySetting.CLOUD_THICKNESS` | `550` | `120..1500` blocks |
| `cloudCurvatureRadius` | `SkySetting.CLOUD_CURVATURE_RADIUS` | `40000` | `10000..100000` blocks |
| `cloudParallaxScale` | `SkySetting.CLOUD_PARALLAX_SCALE` | `1.0` | `0..1` |
| `cloudWindSpeedScale` | `SkySetting.CLOUD_WIND_SPEED_SCALE` | `2.5` | `0..10` |
| `cloudForwardScatter` | `SkySetting.CLOUD_FORWARD_SCATTER` | `0.80` | `0..0.95` |
| `cloudBackScatter` | `SkySetting.CLOUD_BACK_SCATTER` | `-0.25` | `-0.8..0` |
| `cloudBackScatterWeight` | `SkySetting.CLOUD_BACK_SCATTER_WEIGHT` | `0.35` | `0..1` |
| `cloudPowderStrength` | `SkySetting.CLOUD_POWDER_STRENGTH` | `0.55` | `0..1` |
| `cloudGroundBounceWeight` | `SkySetting.CLOUD_GROUND_BOUNCE_WEIGHT` | `0.45` | `0..1` |
| `cloudDaylightDimming` | `SkySetting.CLOUD_DAYLIGHT_DIMMING` | `0.60` | `0..0.85` |
| `cloudHorizonOvercast` | `SkySetting.CLOUD_HORIZON_OVERCAST` | `0.75` | `0..1` |
| `cloudFaceSize` | `SkySetting.CLOUD_FACE_SIZE` | `384` | `192..512` (snapped to `192, 256, 384, 512`) |
| `cloudSliceCount` | `SkySetting.CLOUD_SLICE_COUNT` | `12` | `1..16` (snapped to `1, 6, 12, 16`) |
| `cloudViewSteps` | `SkySetting.CLOUD_VIEW_STEPS` | `48` | `24..64` |
| `cloudLightSteps` | `SkySetting.CLOUD_LIGHT_STEPS` | `4` | `3..5` |

## 7. Command And Screenshot Harness

Under `/calculatedSky` (while `CalculatedSkyClientCommand.ENABLED` is `true`):
- `/calculatedSky clouds`: prints status, preset, face resolution, slice cadence, fast-travel state, visibility probe state, `skyFogTau`, last flush reason, GPU/CPU timing, per-frame allocations, weather-law outputs, and active pins.
- `/calculatedSky clouds pin <coverage|type|density|overcast> <value>` and `pin off`: pins or releases `CloudWeatherLaw` outputs (not saved).
- `/calculatedSky clouds quality <low|medium|high|ultra>`: applies a `CloudQuality.Preset` to config.
- `/calculatedSky clouds freeze`: toggles deterministic cloud drift hold.
- `/calculatedSky clouds flush`: requests a synchronous full cubemap flush on the next sky frame.

In `CalculatedSkyScreenshots` JSON sets and groups:
- `cloudCoverages` (`0..1`), `cloudTypes` (`0..1`), `cloudDensities` (`0.1..3.0`), and `cloudOvercasts` (`0..1`) pin `CloudWeatherLaw` per shot and restore initial pins when the run finishes.
- `variants` accept any cloud `SkySetting` key plus an optional `"cloudQuality": "low"|"medium"|"high"|"ultra"` shorthand (applied before per-setting overrides).
- Each shot waits for `CloudRenderer.isSettled(level, partialTick)` and records `cloudCoverage`, `cloudType`, `cloudDensity`, `cloudOvercast`, `drawnCloudCoverage`, and `drawnCloudOvercast` in `manifest.tsv`.
- `isSettled` needs the noise built, the four cloud programs warm (`shadersWarmed`), the cubemap prepared this frame, a valid front cube with no back cycle in progress, and a front snapshot that matches the shot. Rebuilding any cloud program (after `F3 + T`) and `CloudRenderer.clearFailure` (which every run with a sky variant calls) clear `shadersWarmed`. `prepareWorldEntry` and the next `prepareForSky` warm all four programs again through `warmShaders`.
- A shot that times out names the pending checks in its `status` column, and for clouds the conditions from `CloudRenderer.describeUnsettled`.

## 8. Validation

Pure-Java GameTests in namespace `frostedheart_calculated_sky` (no client imports):
- `CloudGeometryGameTests`: curved-shell intersections, `baseAltitude >= 320` clamp, Table 8.19 face directions, and continuity across all 8 upper face edges.
- `CloudStage2GameTests`: `CloudNoiseGenerator` determinism, range/mean sanity, and 3-axis periodic wrap; `CloudMotion` pause, wind drift, `dayTime` jump catch-up, and held determinism.
- `CloudStage3GameTests`: `CloudLighting` energy bounds, post-sunset alpenglow at `-0.5 deg`, unscaled magnitude above FP16 subnormal floor, and zero allocations.
- `CloudStage4GameTests`: `CloudWeatherLaw` humidity-driven overcast, extreme-cold stratus shift, `24 h..8 h` halo window cap, `8 h..0 h` storm close, `CLOUDY`, snow/blizzard, post-snow recovery, `PinnedWeather.CLEAR` override, and continuous `SkyViewSet` daylight/horizon modulation.
- `CloudStage5GameTests`: `CloudQuality` presets and exact non-overlapping slice coverage for all `(faceSize, sliceCount)` pairs, `CloudCycleScheduler` double-buffered swaps, fast-travel cadence, flush triggers, screenshot settle, zero allocations, and `CloudGeometry.wrappedDelta` reprojection math.

Checked in `runClient` in the Overworld on `2026-12-03`: joining a world outdoors and deep underground, underwater, lava, powder snow, Blindness, Darkness, and Wither fog, `F3 + T`, window resize and fullscreen, *Fast* and *Fancy* graphics, `Clouds: Off / Fast / Fancy`, `0 B` per frame in `/calculatedSky clouds`, `fog`, and `snow`, and a cloud screenshot set that settles without timing out.
