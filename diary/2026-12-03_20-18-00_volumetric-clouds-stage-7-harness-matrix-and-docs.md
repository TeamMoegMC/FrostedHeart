
# Volumetric Clouds Stage 7: Screenshot Harness, Overworld Edge-Case Matrix, Allocation Fixes, and Docs

- Time: `2026-12-03 20:18:00 +0200`
- Author: `Claude Opus 5.5, supervised by empireu (outside contributor)`
- Status: `done` for the Overworld, checked in game. Nether/End, *Fabulous!*, and Oculus shader pack toggling were not checked.
- Scope:
  - Added: `docs/climate/clouds.md`
  - Changed: `CloudRenderer`, `CalculatedSkyScreenshots`, `docs/climate/README.md`, `docs/climate/calculated-sky.md`

## Completed

**Why.** The clouds needed regression tooling, an in-game pass over the situations that break sky rendering, and a living document before the cloud work merges with the rest of the weather branch. The in-game pass found that cloud screenshot shots never settled and that the cloud passes still allocated every frame.

**What changed.**
- **Cloud screenshot sets (`CalculatedSkyScreenshots`):**
  - Sets and groups accept `cloudCoverages`, `cloudTypes`, `cloudDensities`, and `cloudOvercasts`, which pin `CloudWeatherLaw` per shot and restore the pins the run started with.
  - Variants accept every cloud `SkySetting` key and a `"cloudQuality"` shorthand (`low`, `medium`, `high`, `ultra`) applied before per-setting overrides.
  - `manifest.tsv` records the pinned cloud inputs and the drawn coverage and overcast, and file names carry `_cc`, `_ct`, `_cd`, and `_co` while those pins are set.
  - A shot that times out names what it waited for (the move, the terrain, the sky build, the clouds, the dust, or the lamps), and for clouds the conditions from the new `CloudRenderer.describeUnsettled`.
- **Screenshot settling (`CloudRenderer`):** Every run with a sky variant calls `CloudRenderer.clearFailure`, which clears `shadersWarmed`, and only `prepareWorldEntry` set it again. `isSettled` requires the flag, so every cloud shot waited the full `20 s` timeout. `shadersWarmed` now tracks whether all four cloud programs are built and linked for the loaded shaders. Rebuilding any program (after `F3 + T`) clears it, and `warmShaders` sets it again from `prepareWorldEntry` or from the next `prepareForSky`. Cloud shots now settle in a few seconds.
- **Per-frame allocations (`CloudRenderer`):**
  - `isEnabled` called `Options.getCloudsType()`, which Oculus injects into (`iris$overrideCloudsType`). Every call allocated a `CallbackInfoReturnable` and an `Optional`, `40 B` in total, and `isEnabled` runs several times per frame through the sky, the fog color, the light pillars, and the vanilla cloud hook. A JFR allocation recording showed the stacks. `isCloudsOptionOn` now applies vanilla's rule to `Options.cloudStatus()` and the effective render distance directly. The Oculus override only applies with a shader pack, which turns these clouds off anyway.
  - The visibility probe read the depth write mask with LWJGL's `GL11.glGetBoolean`, which wraps stack memory in a new `64 B` `DirectByteBuffer` unless escape analysis removes it. The probe's call site kept it. The probe and the march now read the mask with `glGetBooleanv` into a preallocated buffer, as the color mask already was.
  - `/calculatedSky clouds` reads `0 B` per frame again.
- **Docs:** Added `docs/climate/clouds.md` (pipeline, geometry and motion, lighting, weather law, amortization, configuration, commands, harness, and validation), linked it from `docs/climate/README.md` and `calculated-sky.md`, and documented the cloud set keys, `cloudQuality`, the manifest columns, and the new timeout status in the harness section of `calculated-sky.md`.

**Gameplay effect.** Client rendering only; no gameplay, save, or network changes. Clouds behave as before, without per-frame garbage, and the screenshot harness no longer stalls on cloud shots.

## Validation

- Shader checks: all `8` checks passed.
- Build (`compileJava`): succeeded after the final changes.
- GameTests (`frostedheart_weather` and `frostedheart_calculated_sky`): `331` of `331` passed before the settling and allocation fixes. Those fixes are in client-only classes that the pure-Java tests do not load.
- In game (`runClient`, Overworld, *Fast* and *Fancy*): joining a world outdoors and deep underground; underwater, lava, powder snow, Blindness, Darkness, and Wither fog; `F3 + T`; window resize and fullscreen; `Clouds: Off / Fast / Fancy`; `0 B` per frame in `/calculatedSky clouds`, `fog`, and `snow`; and a cloud screenshot set that settles without timing out.

## Remaining

- Nether/End round trips, *Fabulous!* graphics, Embeddium off, and toggling an Oculus shader pack on and off were not checked in game.
