# Thermal Runtime: Passive Cold Blocks No Longer Start A Freezing Front

- Time: `2026-12-23 15:28:00 +0200`
- Author: `Claude Opus 5.6, supervised by empireu (outside contributor)`
- Status: `done` (implemented and GameTest-verified, not checked in `runClient`)
- Scope:
  - Added: this diary entry
  - Modified: `MaterialThermalLaw`, `MaterialSectionState`, `TiledThermalField`, `ThermalHeadlessValidationMain`, `docs/climate/thermal-runtime-control.md`

## Problem

In `aFuelledTowerMustNotStartASelfPropagatingRiverHeatFront`, a campfire that burned for ten seconds started a front of simulated blocks that moved more than `96` blocks along a frozen river. The water along the way froze at `-5 C` while its surroundings were at `-10.8 C`, and its latent heat woke the next blocks.

Blocks that are already colder than their freezing point when they are admitted are passive (`Frame.ambientPassive`) and release no latent heat. When their brick was released, they were written to chunk storage. Stored records below freezing are projected along the freezing plateau, so the same blocks came back as actively freezing.

## Completed

- `MaterialSectionState.captureCells` skips passive cold blocks. They match terrain that was never admitted, which has no record either. A passive block that was a few degrees warmer than natural air, but still below freezing, returns to the natural temperature when its brick is released or its chunk is saved.
- `MaterialThermalLaw.isPassiveCold` holds the definition, and `TiledThermalField.isAmbientColdRestore` uses it as well.
- Records of blocks that are freezing or above freezing are stored as before.

## Validation

- `validateThermalInvariants`: `ambientPassiveColdAdmissionAndWakeup` now checks the capture. It fails without the change and passes with it, and all other checks pass.
- River test: the largest temperature rise at `96` blocks or more fell from `5.8 C` to `0.0 C`. The solver held `14` tiles at the end instead of `49` and used `465 ms` instead of `2,815 ms` in total.
- `frostedheart_thermal_behavior` `48 / 48`, `frostedheart` with `frostedheart_server_tick` `55 / 55`, and thermal integration, thin ice, crop temperature, ice cave, river, section cache, and stoves together `49 / 49`.
