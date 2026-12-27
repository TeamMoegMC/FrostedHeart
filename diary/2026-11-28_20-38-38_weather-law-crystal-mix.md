# The Falling Snow Follows the Temperature and the Wind

- Time: `2026-11-28 20:38:38 +0200`
- Author: `Anthropic Claude Opus 5.5, supervised by empireu (outside contributor)`
- Status: `done` in the working tree on `feature/weather` after `f39ead3c0`, not committed, waiting for the in-game check. Piece 1b of `WEATHER_LAW_PLAN.md` (workspace root, not in this repository).
- Scope:
  - Added: `SnowCrystalMix`
  - Changed: `WeatherLaw`, `ClimateWeather`, `WeatherFogRenderer`, `SnowfallRenderer`, `WeatherWind`, `CalculatedSkyScreenshots`, `CalculatedSkyClientCommand`, `SkySetting` (descriptions only), `WeatherLawGameTests`, `docs/climate/calculated-sky.md`

## Completed

**Why.** Colder snow should look finer and fall slower, snow near its warm end should fall in heavier clumps, and strong wind should break crystals. The law from piece 1a already keeps the smoothed temperature and wind level on the client, so the flakes take their size and fall speed from it.

**What changed.**
- `SnowCrystalMix` gives the shares of the six crystal types of `FlakeShapeSet.ShapeCategory` from the game's temperature and the wind level. Five rows follow the habits of Bailey and Hallett 2009 at `-4`, `-8`, `-21`, and `-40 C` physical, placed on the game's scale by the map of `WeatherLaw.physicalTemperature` run backward (`-16.5`, `-22.7`, `-42.9`, `-72.3 C`). Neighboring rows blend over `2` degrees on each side of a boundary, and fragments take `clamp((level - 50) / 40, 0, 0.4)` of the mix.
- Each type has a typical size and fall speed from Locatelli and Hobbs 1974 and Rasmussen et al. 1999. The size share is `sqrt(mean size / 3.0 mm)` and the fall share `mean fall / 0.54 m/s`, against the calm mix at `-30 C`, the snow the flake settings were tuned in, so that snow gives exactly `1`.
- `WeatherLaw` keeps the mix, both shares, and a cold gate from its smoothed values every update, without allocating. `SnowfallRenderer` multiplies `snowFlakeSize` and the median fall speed by the shares. The flake count already follows the drawn mean area, so finer snow asks for more flakes, up to the capacity.
- The cold gate replaces vanilla's `Biome.coldEnoughToSnow` in the three places of `WeatherFogRenderer` (fog bound, fog color, frame). It is open while the smoothed temperature is at most `0 C` or unknown, or while a weather is pinned or held by the harness and the temperature is not pinned. The fog bound now updates the law before it tests the gate.
- `/calculatedSky law` prints the mix, the shares, and the gate.
- The screenshot harness takes `lawTemperatures` and `lawWinds` in a set or a group, pins them per shot, waits the weather's settle time after a pin change, names them in the file name (`_t-45_w50`), writes them to the manifest (`lawTemperature`, `lawWind`), and restores the pins at the end. The pin ranges are shared constants of `WeatherLaw`.
- A changed wind pin also snaps the fog's wind speed (`WeatherWind.snapSpeed`, called from `ClimateWeather.pinWindLevel`), since the fog smooths its wind over `8 s` and a shot waits only `4 s`.

**Gameplay effect.** Client rendering only, with no server, packet, save, or setting change. At `-30 C` and wind level `50` or less the flakes are as before. With the default settings over `snowy_plains`:

| Weather | Temperature | Size | Fall | Near flakes |
|---|---|---|---|---|
| Snow starts | `-23` | `0.97` | `1.19` | about as before |
| Cold snow, wind 50 | `-45` | `0.65` | `0.80` | asks `2.4` times as many, capped |
| Blizzard, wind 90 | `-40` | `0.82` | `0.82` | capped as before, covering `0.67` of the area |
| Blizzard, wind 90 | `-50` | `0.56` | `0.70` | capped, covering `0.32` of the area |

The drift cap follows the fall speed, so in strong wind slow cold flakes also drift slower. The cold gate closes naturally only over hot biomes at the surface, since snow falls only at a climate of `-13 C` or colder. Where it closes, vanilla's precipitation takes over, as it did where the old gate was false.

**Decisions.**
- The mix lives in its own plain class, so `WeatherLaw` stays the place that holds state, and GameTests reach the table directly.
- The blends work on the game's scale, unclamped, so the warm row is reached fully above `-14.5 C`, which the physical map, clamped at `-3 C`, would not allow.
- The reference is computed from the table at class load, so a tuned table keeps `-30 C` at exactly `1`.

## Validation

- `agent-tools/build.sh compileJava compileGameTestJava`: `BUILD SUCCESSFUL`.
- New GameTests in `WeatherLawGameTests`: `crystalMixFollowsTheTable`, `flakeSharesFollowTheMix`, and `coldGateFollowsTheTemperatureAndThePins`, as listed in the doc.
- `agent-tools/gametest.sh frostedheart_weather,frostedheart_calculated_sky`: all 287 required tests passed, the 284 from before plus the three above.
- Before the change, empireu took the set `law-1b` (four poses, snowfall at wind `50` and blizzard at `50` and `90`, all at `-30 C`, day and night). `/calculatedSky snow` read `62032` flakes asked in snowfall at wind `50` (GPU update `0.067`, behind `0.030`, draw `0.034 ms`) and `232621` asked and `131072` drawn in the blizzard at wind `90` (`0.083`, `0.053`, `0.075 ms`).

## Documentation

- `docs/climate/calculated-sky.md`: the weather law section describes the mix, the shares, the flakes, and the gate, with the table. The command row, the harness keys, file names, manifest columns, the wind snap, the GameTests, and the anchors are updated.

## Remaining

- In game: the set `law-1b` again, which must match the before set at wind `50`, and `law-1b-sweep` (`-15`, `-23`, `-30`, `-45`, `-60`, `-75 C` in snowfall at wind `50` and a blizzard at wind `90`), the fall and drift seen live, `/calculatedSky snow` at `-45 C` in snowfall and `-50 C` in a blizzard, and the gate with `law temperature 5`.
