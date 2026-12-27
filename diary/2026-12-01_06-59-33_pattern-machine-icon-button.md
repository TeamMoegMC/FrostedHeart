# Pattern machine icon button

- Author: Codex
- Created: 2026-12-01T06:59:33.801494+00:00
- Status: implemented; compile validation pending
- Scope: pattern type selector presentation only.

## Changes

Replaced the wide text selector with a 22×22 button at the top-right of `PatternWorkbenchScreen`. Reused the town paper-button theme and vanilla crafting table/furnace/blast furnace item models. Unknown extension types show paper. Hover tooltip and keyboard narration retain the selected type name. Existing type-switch packets and recording behavior are unchanged. Updated `docs/town/production-patterns.md`.

## Validation

Java compilation pending. No new tests for this visual-only change; no graphical client run performed.

Final validation: `./gradlew --offline compileJava` BUILD SUCCESSFUL; `git diff --check` passed. The initial compile found protected access on `Button.DEFAULT_NARRATION`; replaced it with the equivalent supplied narration callback and recompiled successfully.
