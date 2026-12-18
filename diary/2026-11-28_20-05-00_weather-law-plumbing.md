# The Sky and the Weather Fog Draw From One Weather Law

- Time: `2026-11-28 20:05:00 +0200`
- Author: `Anthropic Claude Opus 5.5, supervised by empireu (outside contributor)`
- Status: `done` on `feature/weather` after `b2322b55f`, checked in game by empireu. Piece 1a of `WEATHER_LAW_PLAN.md` (workspace root, not in this repository).
- Scope:
  - Added: `WeatherLaw`, `ClimateWeather`, `WeatherLawGameTests`
  - Changed: `WeatherFogRenderer`, `SkyFrame`, `CalculatedSkyClientCommand`, `CalculatedSkyScreenshots`, `WeatherConditions`, `ClientMockWeather` (javadoc only), `docs/climate/calculated-sky.md`

## Completed

**Why.** The snow's crystal habits, sizes and fall speeds will follow the air temperature and the wind (piece 1b), and blowing snow and fog days will follow the wind and the hours since snow. Those rules need one place that knows the temperature and the wind on the client and that the sky, the fog and the flakes all read. Until now the fog built its own `ClientMockWeather` from the rain and thunder levels in three places, and the sky read the level directly.

**What changed.**
- `WeatherLaw` (plain, loadable on a dedicated server) holds the weather the client draws. It gives the sky its rain and thunder levels (`skyRainLevel`, `skyThunderLevel`) and the fog its `WeatherConditions`, which it delegates to an owned `ClientMockWeather`. It also keeps a smoothed temperature (`10 s`) and a smoothed wind level (`8 s`), and maps the game's temperature to a physical one for the habits (`physicalTemperature`, `-15` to `-3 C`, `-80` to `-45 C`, held beyond).
- `ClimateWeather` (client) feeds it once per frame, keyed on `SkyFrame.frameNumber`, with its own wall clock step clamped to `0.25 s` and `0` while paused. The temperature is the natural air at the surface of the camera's column: climate plus dimension plus biome plus altitude at the `MOTION_BLOCKING` height, or at sea level when that chunk is not loaded. Biome temperatures are cached per biome and cleared on a level change or a new recipe sync, so a frame allocates nothing.
- `WeatherFogRenderer.weather()` returns the law, and its fog bound, fog color and frame call `ClimateWeather.update`. The fog color now updates before it reads, where it read the previous frame's weather before. `SkyFrame.fill` takes its rain and thunder levels from the law.
- The fog takes the climate's wind level unsmoothed, since `WeatherWind` already smooths the fog's wind speed. The law's smoothed wind level is for its own later rules.
- `/calculatedSky law` prints the law. `law temperature <celsius>|off`, `law wind <level>|off` and `law weather <clear|snow|blizzard>|off` pin its inputs. A pinned weather sets the sky to vanilla's scale (`0.8` and `0.64` for a blizzard) and does not reach vanilla's precipitation or sounds.
- `CalculatedSkyScreenshots.isWeatherHeld` reports whether the weather command or the current shot of a run holds the weather. The printout shows it, and piece 1b's cold gate will use it.

**Gameplay effect.** None intended. Unpinned, the sky and the fog get the same values as before, so a frame is identical. The three `coldEnoughToSnow` gates of the fog are unchanged.

## Validation

- `WeatherLawGameTests` (namespace `frostedheart_weather`):
  - `unpinnedLawPassesTheWeathersThrough`: for clear, snowfall, blizzard, snow and storm the sky levels equal the inputs bit for bit, and every fog value equals a `ClientMockWeather` given the rain level and the thunder level divided by it.
  - `pinnedWeatherReplacesTheLevels`: pinned snow, blizzard and clear give their levels on the sky and the fog, and letting go returns to the inputs.
  - `lawSmoothsAndSnapsItsInputs`: snaps on the first update, after a reset and on a pin change, moves by `1 - exp(-1 / 10)` and `1 - exp(-1 / 8)` of the gap in a second, holds for a step of `0` and a NaN surface, and the fog's wind speed follows the unsmoothed level.
  - `lawMapsItsTemperatures`: the surface temperature above and below the reference height, and the physical map at its ends, halfway, beyond them and for NaN.
- `agent-tools/gametest.sh frostedheart_weather,frostedheart_calculated_sky`: all 284 required tests passed, the 280 from before plus the four above.
- In game: the screenshot set `law-1a` (138 shots of clear, snowfall and blizzard by day and night, lamps, translucent blocks and light pillars) was taken before and after the change, and empireu found them the same.

## Documentation

- `docs/climate/calculated-sky.md`: a new section "Weather law" under the runtime, the frame's rain and thunder levels named as coming from it, four command rows, the GameTests, and the anchors.

## Remaining

- Piece 1b of `WEATHER_LAW_PLAN.md`: the crystal mix, sizes and fall speeds from the law's temperature and wind.
