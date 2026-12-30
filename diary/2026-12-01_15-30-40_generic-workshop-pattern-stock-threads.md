# Generic town workshop template and validation

- Author: Codex
- Created: 2026-12-01T15:30:40.864035+00:00
- Status: implemented; 16 server GameTests passed; configuration UI not exercised in a graphical client
- Scope: reusable workshop building base, per-pattern inventory thresholds, logical work allocation and town-stock production.

## Repository update and pattern recovery

Initial pull was blocked by the existing uncommitted `FHItems.java`. Saved the full feature work including untracked files in `stash@{0}` (`codex-before-workshop-pull`), fast-forwarded from `1d2ec7f16` to `d57299cea`, then applied the stash successfully. Kept the stash as a backup; no conflicting changes were discarded. Subsequently compared all 16 stashed pattern source/resource/test/document files against the restored workspace: identical before the reader fix. Compact-layout screen/menu remain byte-identical to that backup: height 188, labels removed, preview above pattern slots and machine icon to preview's right. Upstream firearm changes and local pattern registration both remain present.

## Implementation

- Added `AbstractWorkshopBlockEntity<T>` on the existing town-building lifecycle. Child classes supply their building scan/type, logical thread count, and optionally work-per-craft, allowed pattern types or stock adapter. This is a base template, not a newly registered concrete building.
- `WorkshopEngine` accepts 1–9 installed recorded patterns, stores independent thresholds/progress, checks simultaneous input minima/projected output maxima and net warehouse capacity, then allocates integer quotient/remainder shares in fixed slot order. No load balancing or OS worker threads.
- `TownWorkshopStock` reuses shared town stock, exact item/NBT keys, capacity and `TownResourceManager` mutations. Tag inputs select actual inventory materials; exact inputs are selected first, with backtracking for overlapping tags. Each completion rechecks shared stocks, runs the existing full pattern simulation and commits only matching actual recipe/output batches.
- Added common CUI workshop menu/configuration sheet, paged per-input/per-output controls, existing-text-box subclass and `-1`/`∞` formatting. Reused Chorda menu operations/data slots and town notice-board theme. Added English and Chinese text fragments.
- Configuration and progress persist under block NBT `Workshop`; removing/replacing an installed pattern resets that installation's settings. Default `-1` disables its threshold but never material cost. Input minima are checked before payment; projected output stock must stay at or below every configured maximum.
- Added `docs/town/workshops.md` and its town README link. Existing pattern-workbench layout was not changed.

## Failure and correction

The first combined 15-test run had 8 failures. `PatternData.read` parsed a missing `Tag` field through `ResourceLocation.tryParse("")`, which produced an empty-path resource ID rather than no tag. Ordinary exact ingredients therefore matched no stock; explicitly tagged inputs still worked. Fixed the reader to treat an absent/empty field as `Optional.empty`, and added `missingTagRetainsExactItemMatching`. This corrects persisted pattern consumption without changing compact UI code; it does not establish a fix for the older original-log recording issue in the full client.

## Validation

- `./gradlew --offline runGameTestServer -PgameTestNamespaces=frostedheart_workshops,frostedheart_patterns -PgameTestDirectory=build/workshop-gametest`: all 16 required tests passed (10 workshop + 6 existing pattern tests); BUILD SUCCESSFUL in 3m 38s. Log: `build/workshop-tests-fixed.log`. The task also compiled Java/test sources and processed resources.
- Workshop coverage: exact matching without tag, simultaneous thresholds/unlimited values, projected batch ceilings, deterministic thread shares, shared-input contention, full-warehouse net capacity, actual tag substitutes, overlapping exact/tag requirements, aggregated cake bucket remainders, independent limits/progress persistence and pattern replacement.
- Both workshop language JSON files parse; `git diff --check` passed.
- No new graphical-client verification of `WorkshopScreen` or real multi-process restart was performed. Concrete child-building registration and structure/staffing rules remain the child implementation's responsibility.
