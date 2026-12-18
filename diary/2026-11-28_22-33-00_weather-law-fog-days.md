# Calm Humid Valley Fog Days and Glint Fog Transmittance

- Time: `2026-11-28 22:33:00 +0200`
- Author: `Google Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done`, waiting for the in-game check.
- Scope:
  - Added: `FogDayLaw`, `run/sky-shots/law-stage-c.json`
  - Changed: `SkySetting`, `WeatherConditions`, `WeatherLaw`, `ClimateWeather`, `FogStructure`, `SnowFogWalk`, `WeatherFogRenderer`, `LightPillarRenderer`, `FHShaders`, `DustGlitterRenderer`, `CalculatedSkyClientCommand`, `CalculatedSkyScreenshots`, `snow_walk.glsl`, `diamond_dust.glsl`, `WeatherLawGameTests`, `SnowFogWalkGameTests`, `FogSettingsGameTests`, `docs/climate/calculated-sky.md`

## Completed

**Why.** Calm, humid, non-snowy evenings and mornings should settle a smooth-topped valley fog layer into lowlands that burns off after sunrise, leaves hills above the layer clear under the sunrise sky, holds back gently at doors and eaves, and dims clouds, light pillars, and diamond dust glints seen through it.

**What changed.**
- Added `FogDayLaw` in plain Java: `targetIntensity = timeFactor * windFactor * humidityFactor * (1 - snowfallIntensity)`. `timeFactor` is `1` from one climate hour after sunset (`13000`) through three hours after sunrise (`3000`), with one-hour smooth crossfades at dusk (`12000..13000`) and dawn (`3000..4000`). `windFactor` is `1` up to smoothed wind `15` (fading smoothly across `15..22`), and `humidityFactor` ramps smoothly across `26..30` of `50`. In normal play `WeatherLaw` smooths `fogDayIntensity` over `10 s` so midnight humidity steps never pop; toggling `fogDayEnabled`, changing pins, or jumping day time by more than `100` ticks snaps it immediately.
- Added `SkySetting.FOG_DAY_ENABLED` (`fogDayEnabled`, default `true`), `SkySetting.FOG_DAY_VISIBILITY` (`fogDayVisibility`, default `48.0`, range `8.0..512.0`), and `SkySetting.FOG_DAY_TOP_ABOVE_SEA` (`fogDayTopAboveSea`, default `16.0`, range `-32.0..128.0`), setting `topY = seaLevel + fogDayTopAboveSea`.
- Defined a smooth C1 valley density profile (`TOP_FADE_HEIGHT = 8.0` blocks below `topY`, cubic smoothstep across the fade band, strictly `0` at and above `topY`) with exact closed-form segment optical depth, its own shelter decay length (`2.0` blocks), and horizontal coverage modulation (`0.7..1.3` over a `256`-block tile sampled from `FogStructure`'s base shape channel).
- Integrated the valley fog day layer in both `SnowFogWalk` and `snow_walk.glsl` (using relative top height `topY - eyeBlockY` and masked `eyeBlock.xz & 255` tile coordinates to avoid large-coordinate precision loss). Sky pixels walk up to the layer top with zero sky tail above it when falling snow is absent.
- Updated `WeatherFogRenderer`: fog days bypass the snow cold gate (`isColdEnoughToSnow` remains on falling and blowing snow alone), `applyFogBound` stays off on fog days so hills above `topY` are never culled, `applyFogColor` blends toward the fog color by `FogDayLaw.heightFactor(eyeY, topY)` on fog days without snow so cameras above the layer keep the clear sunrise horizon, `fitFogAtEye` includes the eye-level valley extinction, `fitCloudFog` fades cloud alpha by vertical valley transmittance when looking out from inside the layer, and `selfTest` passes the fog day uniforms to the CPU twin.
- Attenuated light pillars in `LightPillarRenderer` by the exact valley fog segment transmittance (`FogDayLaw.segmentOpticalDepth`), and wired `FHShaders.loadDiamondDust`, `DustGlitterRenderer`, and `diamond_dust.glsl` so diamond dust glints sample `WeatherFogRenderer.excessTexture()` on texture unit `9` and attenuate by `exp(-fogTau)` through snow, blowing snow, and valley fog days.
- Wired `ClientClimateData.getHumidity()` into `ClimateWeather`, added `/calculatedSky law humidity <value|off>`, and added screenshot harness key `lawHumidities` (filename tag `_u<humidity>`, manifest column `lawHumidity`).
- Added screenshot set `run/sky-shots/law-stage-c.json` checking valley sunrise (`time 1000`, wind `5`, humidity `40`) from inside the valley (`ground_west`, `village-house-lamp-up-close`) and above the top (`house-window-1`, `forest_edge`) with `fogDayEnabled` off vs on, midday burn-off (`time 6000`), and diamond dust glints (`dustExtinction 1.0`) in clear air vs valley fog.

**Gameplay effect.** Client rendering only, with no server, packet, or save changes.

## Validation

- `agent-tools/glsl-check.sh`: all checks passed on `weather_fog_share.fsh`, `weather_fog_inject.fsh`, `weather_fog_composite.fsh`, and `diamond_dust.glsl` (both with and without `LAMP_LIGHT_FIELD`).
- `agent-tools/build.sh compileJava compileGameTestJava`: `BUILD SUCCESSFUL`.
- Added GameTests `fogDayLawFollowsTimeWindHumidityAndProfile` and `weatherLawComputesFogDaysAndPinsHumidity` in `WeatherLawGameTests`, `fogDayValleyLayerHasSmoothTopZeroAboveAndRespectsShelter` in `SnowFogWalkGameTests`, and setting checks in `FogSettingsGameTests`.
- `agent-tools/gametest.sh frostedheart_weather,frostedheart_calculated_sky`: all `294` required tests passed.

## Documentation

- `docs/climate/calculated-sky.md`: documented `FogDayLaw`, valley fog layer behavior, glint fog transmittance, `/calculatedSky law humidity`, harness `lawHumidities`, and the new GameTests.

## Remaining

- In game: run `/calculatedSky screenshots law-stage-c` to check valley fog at sunrise from below and above the top, burn-off at noon, and diamond dust glints dimmed by fog, and fly through the top band to check smooth fog-color blending and lack of seams.
