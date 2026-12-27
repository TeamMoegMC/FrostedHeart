# Climate Wind Builds Up Hour by Hour, With the Blizzard Core the Windiest

- Time: `2026-11-28 18:30:00 +0200`
- Author: `Anthropic Claude Opus 5.5, supervised by empireu (outside contributor)`
- Status: `done` on `feature/weather` after `a48ded6e5`, not yet checked in game. Piece 0 of `WEATHER_LAW_PLAN.md` (workspace root, not in this repository).
- Scope:
  - Added: `ClimateWindGameTests`
  - Changed: `WorldClimate`, `docs/climate/world-climate-and-temperature.md`, `docs/climate/continuous-air-large-base-optimization.md`

## Completed

**Why.**
- `WorldClimate.generateDay` gave every hour of a day half its base wind plus half of the previous day's 23:00 wind, so the wind could not build up within a day and jumped at every midnight.
- The snowy shoulders of a blizzard event (`SNOW_BLIZZARD`, base 90) blew harder than its core (`BLIZZARD`, base 70).
- The noise came from an unseeded `new Random()` on every call, so the same climate clock gave different winds.

**What changed.**
- Each hour carries from the previous hour, `wind(h) = clamp((int) (0.5 * base(h) + 0.5 * wind(h - 1)) + noise, 0, 100)`, and hour 0 carries from the day before's hour 23. The gap to the base halves every climate hour.
- Base winds are `BLIZZARD` 90 and `SNOW_BLIZZARD` 65. `SNOW` 50, `CLOUDY` 40, `SUN` 30 and `NONE` 0 are unchanged.
- The noise keeps its spread (a Gaussian times 3, truncated) and comes from a fork of the day's seeded random source. The fork is taken after the hourly temperatures and types, so they are exactly as before.

**Gameplay effect.** This is a deliberate balance change.
- In the scripted opening blizzard of a new world (climate hours 71 to 99), the core used to blow 51 to 66 (mean 57.1 over 20 hours) and the shoulders 43 to 75 (mean 65.3 over 9 hours). Now the core blows 75 in its first hour and 84 to 91 after that (mean 87.7), and the shoulders rise from 34 to 67 before it and fall from 80 to 74 after it (mean 61.9).
- Calm hours after the storm now settle at 0 to 16, where they used to hold 25 to 34 for the whole next day.
- The outdoor forced convection of a player is `12.1 * sqrt(v * (1 - windProof))` W/(m2 K) (`PlayerThermalModel`), with `v = level / 100 * 19.444` m/s. At the core's mean wind it rises about 1.24 times, so blizzards chill more in the open. Players who cannot see the sky are unaffected.
- Buildings lose heat to the far field with the scale `1 + WIND_GAIN * level / 100` (`MinecraftEnvironmentCapture`), so heated rooms lose more in a blizzard core and less on calm days.
- The client's fog and snowfall read the synced level, so they move faster in a blizzard core.
- Saved worlds keep the days they have already generated (the current day and 8 days ahead), so they get the new winds after about 9 in-game days. The save format is unchanged.

## Validation

- `ClimateWindGameTests` (namespace `frostedheart_climate_wind`) builds the opening climate of a new world with the clock at 0:
  - `openingBlizzardCoreIsTheWindiest`: from the fifth blizzard hour in a row on, the wind is at least 75, and the core's mean wind is at least 10 above the shoulders'.
  - `windRepeatsForTheSameClock`: two climates built at the same clock agree hour by hour in type, temperature and wind.
  - Before the change both failed (the core's fifth hour blew 61, and the winds differed at hour 1 of day 0). After it both pass.
- The hourly types and temperatures of the opening days 0 to 7 are identical before and after the change (216 hours compared).
- `agent-tools/gametest.sh frostedheart_climate_wind,frostedheart_calculated_sky,frostedheart_thermal_baseline,frostedheart_precision_room,frostedheart_player_release`: 130 of 131 required tests passed. `realRoomsRecordHeatingVentilationWallsAndCooling` failed once because a campfire was already out when the shovel came at tick 1400, with the wind at level 1 throughout, and it passed on a rerun of `frostedheart_thermal_baseline`.
- In game: not yet.

## Documentation

- `docs/climate/world-climate-and-temperature.md` section 3 gives the new base winds, the hourly carry and the seeded noise.
- `docs/climate/continuous-air-large-base-optimization.md` notes that the wind noise is now seeded.

## Remaining

- The in-game check of `WEATHER_LAW_PLAN.md` piece 0: the wind level through the opening blizzard (`/time add`), read from `/temperature get` (outdoor wind in m/s, divided by 0.194 for the level).
