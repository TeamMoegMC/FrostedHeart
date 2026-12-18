# Weather Sound Foliage Continuity and Living Documentation

- Time: `2026-12-05 21:00:00 +0200`
- Author: `Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done` (house-hole, glass-window, and doorway foliage continuity fixed and verified in client; living documentation written).
- Scope:
  - Added: `docs/climate/weather-sound.md`
  - Modified: `AcousticProbe`, `StormSynthesizer`, `WeatherSoundProbeGameTests`, `docs/climate/README.md`, `docs/climate/weather-rendering.md`

## Completed

**Why.** Live client testing inside a house with an opening facing a tree showed that stepping one block sideways behind the wall cut tree rustling abruptly from loud to silent. `AcousticProbe.marchRay` only accumulated `foliageWeight` when `wallDepth == 0`, terminated wall-penetrating rays on the first exterior air block before reaching nearby trees, and still used the 32-ray `FOLIAGE_NORM = 6.0` after `RAY_COUNT` doubled to `64`. In addition, the living system documentation for procedural winter storm audio had not yet been written.

**What changed.**
- **Foliage propagation across openings, walls, and windows (`AcousticProbe`):**
  - Scaled `FOLIAGE_NORM` from `6.0` to `12.0` to match `RAY_COUNT = 64`.
  - In `marchRay`, once a wall-penetrating ray exits into exterior sky with `tM >= 0.04` (glass, wood, and single-block stone/dirt/snow walls, excluding thick multi-block stone bunkers), kept its recorded transmission unchanged and continued scanning exterior air up to `14` blocks solely for `tM`-attenuated leaf hits (stopping on `MAX_LEAF_HITS` or any solid barrier).
  - In `runBfs`, when an exterior mouth is found, added a zero-allocation 32-ray `sampleMouthFoliage` probe cached alongside the BFS path and projected `cachedMouthFoliageGain * bfsBaseGain * bandLowPassPower(1400 Hz, bfsCutoffHz)` along `bfsBendDir`, combining direct/wall and diffracted foliage via `max` with weighted direction blending.
- **Sheltered foliage tone (`StormSynthesizer`):**
  - Passed `muffle` into `renderFoliage`, softening the upper `2300 Hz` foliage voice by `(1 - 0.55 * muffle)` and gently lowering voice center frequencies by `(1 - 0.25 * muffle)` indoors while leaving outdoor forests unchanged.
- **GameTests (`WeatherSoundProbeGameTests`):**
  - Added `cabinHoleGlassAndBunkerFoliageContinuity` verifying wooden cabin hole front vs one block sideways, closed glass window transmission, two-block stone wall doorway diffraction (one and two blocks sideways), and complete silence in a sealed thick stone bunker.
  - Fixed a seed-dependent terrain height offset in `bfsthrottlingandclientreaderonreallevel` so the elevated oak roof sample uses the heightmap at `roofCenter` rather than `origin`.
- **Living documentation (`docs/climate/weather-sound.md`, `docs/climate/README.md`, `docs/climate/weather-rendering.md`):**
  - Documented the procedural spatial storm audio architecture, voxel acoustic probe, DSP pipeline, OpenAL streaming/spatialization, `WeatherSound` settings, `/weatherSound` client command, and GameTest coverage, and cross-linked it from `docs/climate/README.md` and `docs/climate/weather-rendering.md`.

**Decisions.**
- Combining wall-transmitted foliage (for glass windows and thin walls) with BFS-mouth diffracted foliage (for open doorways and holes in thick walls) keeps transitions smooth across both wood cabins and thick stone structures without adding allocations or extra work outdoors or inside sealed bunkers.

**Gameplay effect.** Stepping sideways behind a wall next to an open window or doorway facing trees now softens and shifts the rustle smoothly instead of cutting out abruptly, glass windows pass faint muffled rustling from nearby trees, and sealed thick bunkers remain quiet. No save, block, or network changes.

## Validation

- Build (`compileJava`): succeeded.
- GameTests (`frostedheart_weather_sound`): `31` of `31` passed. Measured telemetry:
  - `foliageContinuity`: `woodFront=0.209`, `woodSide=0.207`, `glassFront=0.056`, `stoneHoleSide=0.194`, `stoneHoleFarSide=0.127`, `stoneSealed=0.0`.
  - Allocations and timing: `0 B` in `StormSynthesizer` (`1.27 ms` avg per `30 ms` block), `0 B` in `AcousticProbe` (`243.5 us` avg forced-BFS bent cave), `0 B` in `ClientAcousticBlockReader`.
- Client (`runClient`): verified smooth foliage transition when stepping left/right across an indoor wall opening facing trees.
