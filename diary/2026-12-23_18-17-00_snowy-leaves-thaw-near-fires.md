# Snowy Leaves Thaw When A Fire Warms Them

- Time: `2026-12-23 18:17:00 +0200`
- Author: `Claude Opus 5.6, supervised by empireu (outside contributor)`
- Status: `done` (existing GameTests pass, and leaves next to a campfire were checked in `runClient`)
- Scope:
  - Added: this diary entry
  - Modified: `SnowyLeafRules`, `docs/climate/snowy-leaves.md`

## Problem

Leaves next to a campfire stayed snowy although the infrared view showed them at about `10 C`. `SnowyLeafRules` only read the surrounding air, which can stay below freezing while the radiation of the fire warms the leaves.

## Completed

- Losing and collecting snow both use the warmer of the leaf's own temperature and the surrounding air. A leaf without a thermal record uses the air as before.

## Gameplay Effects

- Leaves warmed to `2 C` or more by a fire lose their snow, one level per random tick, and collect no new snow while they stay warm.

## Validation

- `frostedheart_snowy_leaves`, `frostedheart_server_tick`, and `frostedheart_climate_cover` passed `33 / 33`, and `frostedheart_thermal_behavior` passed `48 / 48`. In `frostedheart_snow_accumulation` and `frostedheart_icicle`, only the three icicle tests that failed before still fail.
- There is no GameTest for leaves next to a fire.
