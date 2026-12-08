# Town production patterns

- Author: Codex
- Created: 2026-12-01 06:03 UTC
- Status: implemented; server GameTests and final Java/resource compilation passed
- Scope: town pattern recording only; no automatic production executor or pack recipes.

## Changes and decisions

- Added `pattern_workbench` and `town_pattern`, server-owned ghost recipe grid, blank/result slots, mode switching, and returned real contents on close.
- Reused vanilla `CraftingMenu`, `ResultSlot`, `FurnaceResultSlot`, Forge crafting/smelting events, recipe manager and ItemStack NBT. Disposable fake players collect outputs without consuming the real player's materials. Outputs include taken result, remaining grid contents, simulated player inventory and dropped stacks.
- Added extensible `PatternTypes.Recorder` registry for crafting/smelting/blasting and versioned `PatternData` reader for future consumers.
- Empty-hand left-click cycles every tag of a ghost item and exact matching; right-click clears it. Vanilla data slots synchronize the choice, with a `#` marker and full-tag tooltip.
- Reused town `NoticeBoardTheme` and town grid paper artwork; workbench model reuses cartography/spruce textures. Added English and Chinese texts using the repository's language fragment layout.
- No companion modpack repository is attached to this workspace; no pack files or acquisition recipes were changed. Both registered items are accessible through creative inventory or `/give`.
- Updated `docs/town/production-patterns.md` and linked it from the town README. The repository references `diary/README.md`, but that file is absent; followed the format of the existing relevant diary instead.

## Validation

- Initial `compileJava`: passed.
- Initial GameTest launch: failed before assertions because the test template used an incorrectly qualified `forge:empty3x3`; fixed to existing `phase0a_empty`.
- Final functional run: `./gradlew --offline runGameTestServer -PgameTestNamespaces=frostedheart_patterns -PgameTestDirectory=build/pattern-gametest`: all four required tests passed. Covers cake/buckets, unchanged caller inputs, furnace/blast furnace, rejected extra furnace inputs, tag persistence, blank consumption, close return, and crafting event inventory/drop gifts.
- Final `./gradlew --offline compileJava processResources`: BUILD SUCCESSFUL. Existing deprecation and duplicate-resource warnings remain; no changes outside this feature were made. All seven feature JSON resources parse, and `git diff --check` passed.
- Client appearance and real mouse interaction were not run. Asynchronous or direct world-spawning third-party callbacks are outside the captured inventory/drop contract.
