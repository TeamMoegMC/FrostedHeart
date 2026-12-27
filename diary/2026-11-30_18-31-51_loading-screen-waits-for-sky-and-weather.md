# The Loading Screen Waits for the Sky and the Weather

- Time: `2026-11-30 18:31:51 +0200`
- Author: `Claude Opus 5.5, supervised by empireu (outside contributor)`
- Status: `done`, checked in game on a world entry.
- Scope:
  - Added: `content/climate/render/WorldEntryWait`, `mixin/client/ReceivingLevelScreenMixin`
  - Changed: `WeatherFogRenderer`, `FlakeShapeTexture`, `SnowTurbulenceTexture`, `frostedheart.mixins.json`, `docs/climate/calculated-sky.md`

## Completed

**Why.** Vanilla's `ReceivingLevelScreen` closes as soon as the player's chunk is compiled. The calculated sky's first build, the weather shader warmup (one program per frame), and the background textures of the fog and the snowfall were still running then, so the sky and the weather appeared after the screen closed.

**What changed.**
- The world already draws behind `ReceivingLevelScreen` (`Minecraft.runTick` renders the level under any screen), so the work progresses there. Only the close had to wait.
- `WorldEntryWait`, at the end of each frame behind the screen:
  - calls `WeatherFogRenderer.prepareWorldEntry`, which starts the fog structure texels and, where `SnowfallRenderer.ownsPrecipitation`, `FlakeShapeTexture` and `SnowTurbulenceTexture`, whatever the weather, and compiles all `SHADER_WARMUP_STEPS` weather programs in one frame;
  - checks `CalculatedSkyRenderer.isSettled` with the frame's own partial tick, as the screenshot harness does, so `SkyFrame` is not filled again outside the frame, and `WeatherFogRenderer.isReadyForWorldEntry`.
- `ReceivingLevelScreenMixin` injects at the second `onClose` of `tick` (ready chunk, spectator, dead player) and cancels it while `WorldEntryWait.holdsLoadingScreen` holds. It never holds for a dead player, holds at most `MAXIMUM_HOLD_NANOS` (`10 s`) from vanilla's first close, and vanilla's `30 s` limit (the first `onClose`) is untouched.
- The log gets `The loading screen waited N ms ...`, or a warning naming the pending parts when the `10 s` run out. An exception while preparing logs once and stops all holds for the session.
- `FlakeShapeTexture.isSettled` and `SnowTurbulenceTexture.isSettled`: uploaded or failed.
- Not waited for, by empireu's choice: data read from loaded chunks (lamp light, dust columns, lee and cavity maps), which keeps arriving after the screen closes as the terrain does.

**Gameplay effect.** Client only. Entering a world, changing dimension into the overworld, or respawning there keeps "Loading terrain" up a little longer, until the sky and the weather can draw. A singleplayer world keeps running during the wait, as during vanilla's. No server, packet, config, or save change. Where the calculated sky is not allowed, nothing changes.

## Validation

- Build (`agent-tools/build.sh`): `compileJava` succeeded with no warning in a changed file. The refmap maps `tick` to `m_86600_` and `onClose` to `m_7379_`.
- No GameTest: the change is a screen hook and readiness checks with no logic to model outside the client.
- In game (`runClient`, empireu): on a world entry the loading screen stayed up until the sky and the weather were ready, and they no longer appeared after it closed.

## Documentation

- `docs/climate/calculated-sky.md`, section 2 Runtime: a paragraph on the world entry wait.

## Remaining

- Not checked in game: a dimension change back to the overworld, a respawn, and a world with `calculatedSky` off. The log line gives the wait.
