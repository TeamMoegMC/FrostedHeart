# Pattern workbench client capture

- Author: Codex
- Created: 2026-12-01 UTC
- Status: client capture in progress
- Scope: real client screenshots requested after implementation.

## Changes

The first real client launch exposed a missing item texture: generated item models only receive the item/block atlas, while the pattern referenced `gui/town/paper_grid` directly. Reused that existing artwork as `textures/item/town_pattern.png` and changed the item model reference to `frostedheart:item/town_pattern`. No gameplay code changed.

## Validation

- `./gradlew --offline processResources`: passed.
- Started the existing client with `Scripts/dev_client_bridge.init.gradle` on DISPLAY :10.0, using Mesa llvmpipe.
- Created isolated creative world `PatternScreenshots_20261201`, opened the actual `PatternWorkbenchScreen`, and switched to Chinese.
- Screenshot paths and final capture checks: pending.
- Documentation impact: acquisition, simulation and storage contracts unchanged. The existing production pattern guide remains accurate; real visual coverage will be appended when captured.

## Capture outcome

Completed real 1280×720 client screenshots under `run/agent/screenshots/`:

- `01796106547522186900-pattern-crafting-tag-output.png`: crafting screen and selected-tag marker; despite the filename, recording did not produce an output.
- `01796106840845346700-pattern-furnace-final.png`: successfully recorded iron ore smelting, tooltip includes one iron ingot.
- `01796106852776348900-pattern-blast-furnace-final.png`: successfully recorded blasting with `minecraft:iron_ores` input tag and one iron ingot output.

The original client exhausted its default heap during resource reload and did not exit on SIGTERM; terminated only that test process and relaunched with `JAVA_TOOL_OPTIONS=-Xmx3G -XX:+UseG1GC`. Entered the same saved world after releasing the old world lock. The copied item texture now renders correctly.

Remaining observations: oak log crafting recording returned the invalid-recipe message in this actual development client, although the corresponding real server GameTest passed; cause has not been established. Hovering a tagged ghost input draws overlapping item and tag tooltips. Neither issue was hidden by fabricating an output screenshot. Gameplay code was not changed during this capture task.
