# Weather Law Wind Response, Precipitation Ownership, and Adaptive Flake Box Tiers

- Time: `2026-11-28 21:45:00 +0200`
- Author: `Google Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done`, waiting for the in-game check.
- Scope:
  - Changed: `SnowCrystalMix`, `SnowFlakes`, `SkySetting`, `WeatherLaw`, `ClientClimateData`, `FHClimatePacket`, `FHClientEvents`, `ClimateWeather`, `WeatherFogRenderer`, `SnowfallRenderer`, `LevelRendererMixin`, `SpatialWeatherRenderer`, `CalculatedSkyScreenshots`, `WeatherLawGameTests`, `SnowFlakesGameTests`, `FogSettingsGameTests`, `docs/climate/calculated-sky.md`
  - Added: `run/sky-shots/law-stage-a.json`

## Completed

**Why.** Flake drift needed to rise visibly and monotonically across wind levels `10` to `100` without making ordinary snowfall look horizontal, fine cold blizzards needed near density comparable to `-30 C` blizzards without hitting the capacity ceiling too early, and vanilla precipitation curtains, ground particles, and rain sounds needed to stay off whenever the weather fog owns the level.

**What changed.**
- `SnowCrystalMix.fragmentShare` now ramps across wind levels `50` to `90` (`0.4 * clamp((level - 50) / 40, 0, 1)`), so wind `60` gives `0.1`, wind `70` gives `0.2`, wind `80` gives `0.3`, and wind `90` reaches `0.4`.
- `SnowFlakes.driftSpeed` now uses a smooth rational curve `wind / (1 + wind / limit)` where `limit = maxDrift * baseFallSpeed` and `maxDrift` blends from `snowMaxDrift` (`4.0`, range `0..10`) to `snowBlizzardMaxDrift` (`10.0`, range `0..20`) by storm intensity. Decoupling the drift limit from `flakeFallShare` keeps flake speed strictly increasing as wind rises from `10` to `100` at every temperature, keeps plain snow steeper than horizontal (`2.22:1` at wind `50`), and lets blizzards blow flatter (`2.31:1` to `2.50:1` at winds `90` to `100`).
- Added discrete adaptive flake box tiers (`snowAdaptiveBox`, default `true`) in `SnowFlakes` and `SnowfallRenderer`: scales `{1.0, 0.7, 0.5}` of `2 * snowNearRadius` floored at `16` blocks (giving `40`, `28`, and `20` blocks at the default radius), stepping down when asked count exceeds `SnowFlakes.CAPACITY` and stepping back up only below `75%` of capacity on the larger box to avoid popping. `boxFadeWidth` is now updated per frame as `min(4.0, 0.15 * boxSide)`.
- Split precipitation ownership (`SnowfallRenderer.ownsPrecipitation(level)`, backed by `WeatherFogRenderer.isActive(level)`) from per-frame drawing (`canDrawThisFrame`). While our weather owns the level, `LevelRendererMixin.renderSnowAndRain`, `SpatialWeatherRenderer`, `FHClientEvents` (`WeatherSoundLoop`), and `LevelRendererMixin.tickRain` suppress vanilla and spatial curtains, ground snow particles, and rain sounds across join, fluids, Blindness or Darkness, closed cold gate, and pinned clear weather. `LevelRendererMixin.tickRain` plays `FHSoundEvents.WIND` driven by `ClimateWeather.law()`.
- Added `ClientClimateData.synced`, set on non-empty `FHClimatePacket` and cleared on login and client world unload, so `ClimateWeather` passes `NaN` until the first climate packet arrives.
- Updated `WeatherLaw.reset()` to clear smoothed temperature and wind to `NaN` and restore default crystal weights, flake shares, and the open cold gate.
- Guarded `WeatherFogRenderer.applyFogColor` with `CalculatedSkyRenderer.isDrawing(level)` and both `applyFogColor` and `applyFogBound` against `MobEffects.BLINDNESS` and `MobEffects.DARKNESS`.
- Updated `CalculatedSkyScreenshots` to save, clear on non-`world` shots, and restore `pinnedWeather`, and to give weather settle time when turning `sky` from `false` to `true` on non-clear shots.
- Added screenshot set `run/sky-shots/law-stage-a.json` covering `-30 C` snowfall at winds `10`, `50`, and `100`, `-30 C` blizzard at winds `50`, `90`, and `100`, and `-50 C` blizzard at wind `90` with `snowAdaptiveBox` off and on.

**Gameplay effect.** Client rendering and sound only, with no server, packet, or save changes. Saved `snowMaxDrift` entries in `run/config/frostedheart-client.toml` keep their previous value until reset or edited.

## Validation

- `agent-tools/build.sh compileJava compileGameTestJava`: `BUILD SUCCESSFUL`.
- Updated `WeatherLawGameTests`, `SnowFlakesGameTests`, and `FogSettingsGameTests` for the `50..90` fragment ramp, `WeatherLaw.reset()`, monotonic drift and total speed across winds `10..100`, adaptive box tier hysteresis, and the new settings (`snowBlizzardMaxDrift`, `snowAdaptiveBox`, `snowMaxDrift` default `4.0`).
- `agent-tools/gametest.sh frostedheart_weather,frostedheart_calculated_sky`: all `288` required tests passed.

## Documentation

- `docs/climate/calculated-sky.md`: updated the weather law, flake drift, adaptive box, precipitation ownership, fog guards, screenshot harness, and GameTests sections.

## Remaining

- In game: run `/calculatedSky screenshots law-stage-a` and check wind progression (`10`, `50`, `100` in snow; `50`, `90`, `100` in blizzard), cold blizzard near density (`-50 C` with `snowAdaptiveBox` on vs off), and vanilla suppression underwater, under Blindness/Darkness, on join, and with clear weather pinned.
