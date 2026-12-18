# Blowing Snow Fog Layer Above Real Ground Height

- Time: `2026-11-28 22:12:00 +0200`
- Author: `Google Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done`, waiting for the in-game check.
- Scope:
  - Added: `BlowingSnowLaw`, `run/sky-shots/law-stage-b.json`
  - Changed: `SkySetting`, `WeatherConditions`, `WeatherLaw`, `ClimateWeather`, `FogStructure`, `SnowFogWalk`, `WeatherFogRenderer`, `LightPillarRenderer`, `LevelRendererMixin`, `CalculatedSkyClientCommand`, `CalculatedSkyScreenshots`, `snow_walk.glsl`, `WeatherLawGameTests`, `SnowFogWalkGameTests`, `FogSettingsGameTests`, `docs/climate/calculated-sky.md`

## Completed

**Why.** Strong wind over snow should raise a low drifting and blowing snow layer that hugs the real snow surface, thickens on fresh snow, stays calmer behind shelter walls and in cavities, and runs even on clear windy days without spawning falling snowflakes or fogging clear sky above the layer.

**What changed.**
- Added `BlowingSnowLaw` in plain Java: `amount = smoothstep(45, 80, smoothedWindLevel) * freshness`, where `freshness = max(0.3, exp(-hoursSinceSnow / 24))` and actively falling snow counts as hour `0`. Scale height `Hb` grows from `0.5` blocks to `3.0` blocks with `amount`, and ground extinction is `HeightFog.extinctionFromVisibility(weatherBlowingVisibility) * amount` while `weatherBlowingEnabled` is on and the cold gate is open.
- Added `SkySetting.WEATHER_BLOWING_ENABLED` (`weatherBlowingEnabled`, default `true`) and `SkySetting.WEATHER_BLOWING_VISIBILITY` (`weatherBlowingVisibility`, default `32.0`, range `4.0..512.0`).
- Split blowing snow from falling snow on `WeatherConditions` (`blowingAmount`, `blowingExtinction`, `blowingHeightScale`). Falling snowflake counts (`SnowfallRenderer`), culling distance (`applyFogBound`), cloud fog (`fitCloudFog`), clear-sky horizon fog color (`applyFogColor`), and distant light pillar fade (`LightPillarRenderer`) continue reading falling snow alone, while the froxel walk, opaque and translucent composites, lamp glow march, fitted eye fog, and wind sound include blowing snow.
- Integrated `blowingExtinction * exp(-(y - H) / Hb)` in closed form above `noLeavesHeights` (`H`, bound on unit `9` with `SkyGlPass(10)`) inside both `SnowFogWalk` and `snow_walk.glsl`, multiplied by the snow-share field, cavity factor, and wind-streaked structures (`FogStructure.densityAtStreaked` with integer `2x` vertical and `3x` across-wind pattern scales so streaks wrap without seams). Updated `WeatherFogRenderer.selfTest` to pass no-leaves heights and blowing snow parameters to the CPU twin.
- Added `hoursSinceSnow` feed from `ClientClimateData.lastSnowEndHour` in `ClimateWeather`, `/calculatedSky law hoursSinceSnow <hours|off>`, and screenshot harness key `lawHoursSinceSnow` (filename tag `_h<hours>`, manifest column `lawHoursSinceSnow`).
- Added screenshot set `run/sky-shots/law-stage-b.json` comparing `weatherBlowingEnabled` off vs on in clear `-30 C` weather across winds `40`, `65`, and `90`, fresh (`0 h`) and old (`48 h`) snow, open ground and sheltered village walls, plus a night shot with a lamp.

**Gameplay effect.** Client rendering and wind sound only, with no server, packet, or save changes.

## Validation

- `agent-tools/glsl-check.sh`: all checks passed on `weather_fog_share.fsh`, `weather_fog_inject.fsh`, and `weather_fog_composite.fsh` with their prepends.
- `agent-tools/build.sh compileJava compileGameTestJava`: `BUILD SUCCESSFUL`.
- Added GameTests `blowingSnowLawFollowsWindAndFreshness` and `weatherLawSplitsBlowingSnowAndPinsHours` in `WeatherLawGameTests`, `blowingSnowLayerStaysAboveGroundAndRespectsShelter` in `SnowFogWalkGameTests`, and setting checks in `FogSettingsGameTests`.
- `agent-tools/gametest.sh frostedheart_weather,frostedheart_calculated_sky`: all `291` required tests passed.

## Documentation

- `docs/climate/calculated-sky.md`: documented `BlowingSnowLaw`, split extinction terms, wind-streaked blowing snow structures, `/calculatedSky law hoursSinceSnow`, harness `lawHoursSinceSnow`, and the new GameTests.

## Remaining

- In game: run `/calculatedSky screenshots law-stage-b` to inspect winds `40`, `65`, and `90` on fresh and old snow, shelter behind village walls, and lamp glow in blowing snow at night, and tune `weatherBlowingVisibility` if needed.
