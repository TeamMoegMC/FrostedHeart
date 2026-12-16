# Gate V1 Spatial White-Curtain Renderer While Weather Fog Is Active

- Time: `2026-12-01 16:24:30 +0200`
- Author: `Google Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done`, compiled (`compileJava compileGameTestJava`).
- Scope:
  - Changed: `events/FHClientEvents`, `mixin/client/LevelRendererMixin`, `docs/climate/calculated-sky.md`

## Completed

**Why.** After merging upstream into `feature/weather`, `FogModification`, `SpatialWeatherRenderer` snow quads, and `WeatherSoundLoop` were suppressed while `WeatherFogRenderer` owned the level, but V1 white-curtain walls, `CurtainExtinction`, `ClientLevelMixin_CurtainSky`, and per-tick spatial grid updates still ran whenever a white curtain was present.

**What changed.**
- `FHClientEvents.onClientTick`: gated `spatialAvailable` with `&& !WeatherFogRenderer.isActive(mc.level)`. While `WeatherFogRenderer` is active, the client takes the existing `else` branch, keeping `ClientWeatherState.INSTANCE.tickClock(...)` running for `ClimateWeather`, `DiamondDustExtinction`, and `IceWeatherDepth` while calling `disableSpatialTick()`.
- `LevelRendererMixin.beforeRenderLever`: forces `mode = WeatherRenderingMode.COMPATIBILITY` when `WeatherFogRenderer.isActive(level)` is true (matching the existing `isQuarantined` check), so `ClientWeatherFrame.INSTANCE.begin(...)` invalidates the spatial frame and suppresses `CurtainExtinction`, `SpatialWeatherRenderer.render`, `ClientLevelMixin_CurtainSky`, and `IrisRenderingPipelineAccess.fh$drawCurtain`.

**Gameplay effect.** Client rendering only. When `WeatherFogRenderer` is active, the V1 spatial white-curtain renderer does not interfere with the volumetric fog and snowfall pipeline, while the analytic climate clock keeps running. When `WeatherFogRenderer` is inactive (shader pack active, Fabulous graphics, non-overworld, or fog disabled), upstream V1 white-curtain rendering behaves unchanged. No server, packet, config, or save change.

## Validation

- Build (`agent-tools/build.sh`): `compileJava` and `compileGameTestJava` succeeded (`BUILD SUCCESSFUL`) with zero warnings in changed files.
- No GameTest added: the change only gates two client tick/render entry points on `WeatherFogRenderer.isActive(level)`.

## Documentation

- `docs/climate/calculated-sky.md`: noted the `FHClientEvents` and `LevelRendererMixin` gates under precipitation ownership.

## Remaining

- Not checked in game yet: spawning a white curtain via `/climate white_curtain` and toggling `/calculatedSky fog off`/`on` to verify live handoff.
