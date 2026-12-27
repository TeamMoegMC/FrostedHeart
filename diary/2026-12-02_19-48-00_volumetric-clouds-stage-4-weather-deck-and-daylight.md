# Volumetric Clouds Stage 4: Weather-Driven Deck and Continuous Daylight Modulation

- Time: `2026-12-02 19:48:00 +0200`
- Author: `Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done`, checked in game.
- Scope:
  - Added: `CloudWeatherLaw`, `CloudStage4GameTests`
  - Changed: `SkySetting`, `ClimateWeather`, `CloudRenderer`, `SkyViewSet`, `CalculatedSkyRenderer`, `WeatherFogRenderer`, `CalculatedSkyClientCommand`

## Completed

**Why.** Stage 3 used fixed cloud coverage, type, and density, while snowfall onset still caused a 1-tick snap in terrain daylight (`rainLevel: 0 -> 0.8`) and horizon fog (`snowfallIntensity > 0`). Driving the volumetric cloud deck from TWR's climate and forecast timeline lets clouds build naturally ahead of snowstorms while preserving the stratospheric ice-halo early-warning window, produces non-snow overcast days in humid air, and transitions terrain daylight and horizon fog smoothly with zero 1-tick pops.

**What changed.**
- **Pure-Java cloud weather law (`CloudWeatherLaw`):**
  - Computes `coverage`, `cloudType`, `densityScale`, `overcastFactor`, `daylightAttenuation`, and `horizonOvercast` from `hoursUntilSnow`, `hoursSinceSnow`, `snowfallIntensity`, `stormIntensity`, `isCloudyClimate`, smoothed `humidity`, `temperature`, `windLevel`, `dayTicks`, and `PinnedWeather.CLEAR`, with exponential smoothing, immediate snap on `dayTime` jumps or pin changes, and zero per-frame allocations.
  - Preserves `IceWeatherLaw`'s `24h..8h` pre-snow halo forecast window by keeping low cloud coverage `<= 0.38` so 22-degree halos and sun dogs stay visible as the early warning.
  - Closes smoothly and monotonically over `8h -> 0h` before snow (`0.38 -> ~0.72` at `4h` `-> 0.97` nimbostratus at `0h`), holds `0.96..1.0` dense ceiling during snow and blizzards, and breaks up raggedly over `0..6h` after snow.
  - In clear spells (`> 8h` before snow), dry cold air stays light/broken (`0.08..0.30`), extreme cold (`< -45 C`) shifts to thin polar stratus, and high humidity (`30..50`) combined with a slow synoptic wave produces natural non-snow overcast days (`0.65..0.85`), while also supporting `ClimateType.CLOUDY`.
  - `PinnedWeather.CLEAR` suppresses pre-snow, post-snow, `CLOUDY`, and snowfall ramps.
- **Continuous daylight and horizon fog modulation (`SkyViewSet`, `CalculatedSkyRenderer`, `WeatherFogRenderer`, `SkySetting`):**
  - Added `SkySetting.CLOUD_DAYLIGHT_DIMMING` (default `0.60`, range `0.0..0.85`) and `SkySetting.CLOUD_HORIZON_OVERCAST` (default `0.75`, range `0.0..1.0`) before `SNOW_ENABLED`.
  - Added cloud-aware overloads to `SkyViewSet.daylightColor` and `SkyViewSet.horizonDisplayColor` that modulate terrain daylight and flatten/desaturate horizon fog continuously with `overcastFactor`, `daylightAttenuation`, and `horizonOvercast` instead of snapping on the 1-tick `rainLevel` jump, while preserving bit-for-bit legacy behavior when clouds are off.
  - Smoothed `WeatherFogRenderer.applyFogColor`'s snowfall color blend and coupled it to `horizonOvercast` when clouds are active so `HORIZON_FADE` never flashes on snowfall onset or end.
  - Passed `daylightAttenuation` into `CloudLighting`'s `groundBounceAttenuation` so thick overcast decks darken their own undersides, while keeping `SkyAdaptation` anchored to clear-sky elevation luminance.
- **Climate wiring and client commands (`ClimateWeather`, `CloudRenderer`, `CalculatedSkyClientCommand`):**
  - Wired `CloudWeatherLaw` into `ClimateWeather.update` alongside `WeatherLaw`, including `hoursUntilSnow` and `isCloudyClimate`.
  - Extended `/calculatedSky clouds pin` with `density`, `overcast`, and `pin off`, and updated `/calculatedSky clouds` to report live coverage, type, density, overcast, daylight attenuation, and horizon overcast.

**Gameplay effect.** Client rendering only; no gameplay, save, or network changes. Cloud cover, terrain daylight, and horizon fog now evolve continuously with TWR's climate and storm forecast with zero 1-tick flashes at snowfall onset.

## Validation

- Build (`compileJava compileGameTestJava`): succeeded.
- GameTests (`frostedheart_calculated_sky` and `frostedheart_weather`): `327` of `327` passed, including `4` new Stage 4 tests in `CloudStage4GameTests` (humidity overcast, extreme-cold stratus, `24h..8h` halo window preservation, `8h..0h` monotonic storm close, snow/blizzard, post-snow recovery, `PinnedWeather.CLEAR` override, smoothing/snap/pins, zero allocations, and `SkyViewSet` continuous daylight and horizon modulation).
- In-game visual check: verified weather-driven cloud deck, daylight dimming tuned to `0.60`, and moon halo occlusion behind broken low clouds.
