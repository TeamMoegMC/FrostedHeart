# Compact pattern workbench layout

- Author: Codex
- Created: 2026-12-01T07:17:51.245625+00:00
- Status: implemented; Java compile pending
- Scope: requested workbench presentation and matching slot coordinates only.

## Changes

Ran `git pull --ff-only` first: already up to date. Preserved existing uncommitted feature work. Removed the bottom interaction hint and primary-preview label. Moved the preview into the upper right production row, with the type icon immediately to its right; moved blank/encoded pattern slots below the preview. Raised the production panel directly below the title and raised the player inventory; reduced window height from 222 to 188 GUI units. Kept slot indices, type selection, single-input rules and output simulation unchanged. Updated `docs/town/production-patterns.md` to describe the new layout and distinguish earlier screenshots.

## Validation

Compile pending. No new tests for coordinate-only changes; existing functional six-test pass predates this layout. No graphical client run performed yet for the compact layout.

Final validation: `./gradlew --offline compileJava` BUILD SUCCESSFUL (30s); `git diff --check` passed. Verified production cells and buttons fit within y=18..92, inventory cells within y=102..184, and overall height 188. No new real-client screenshots were taken in this change.
