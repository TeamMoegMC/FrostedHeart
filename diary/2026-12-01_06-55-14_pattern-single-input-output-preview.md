# Pattern workbench single input and output preview

- Author: Codex
- Created: 2026-12-01T06:55:14.507820+00:00
- Status: implemented; six server GameTests passed
- Scope: furnace/blast-furnace input layout and primary output preview.

## Changes

- Ran `git pull --ff-only` first: already up to date at `1d2ec7f16`; existing feature work preserved.
- `Recorder.inputSlots()` supplies shared client/server layout metadata. Smelting/blasting show one active input cell. Hidden crafting cells retain their stacks/tags and return when switching back, but are excluded from furnace matching, recorded inputs and click handling.
- Added `Recorder.preview()` with a default empty result for extensions. Built-in previews match real recipes and assemble the primary result without taking outputs or executing crafting/smelting callbacks. Actual encoding still simulates once and captures full outputs.
- Appended a synchronized, read-only preview slot while preserving all previous slot indices. Preview pickup, clone, shift-transfer and insertion are disabled. Previews refresh on ghost-input changes and type switches, including clearing invalid results.
- Updated Chinese/English mode labels and primary-result preview text, moved hint text to make room, and updated `docs/town/production-patterns.md`.

## Validation

- `./gradlew --offline compileJava`: BUILD SUCCESSFUL.
- `./gradlew --offline runGameTestServer -PgameTestNamespaces=frostedheart_patterns -PgameTestDirectory=build/pattern-preview-gametest`: all six required tests passed; log `build/pattern-preview-tests.log`.
- New tests cover inactive-input clicks, hidden-input isolation, preserved crafting layout, preview pickup/clone/shift-click rejection, no preview counted in actual output, furnace/blast-furnace previews, stale-preview clearing and no crafting callbacks from repeated previews. Previous four recording tests remain passing.
- `git diff --check`: passed. Final language resource processing is recorded below when complete.
- No new graphical-client run was performed for this layout change. Previous client observations remain documented separately.

Final resource verification: `./gradlew --offline processResources` BUILD SUCCESSFUL; both pattern language JSON files parse. Existing duplicate-resource warnings remain.
