# Pattern layout client verification

- Author: Codex
- Created: 2026-12-01T07:13:40.050290+00:00
- Status: complete
- Scope: real-client verification and screenshots of the updated pattern workbench.

## Verification

Started the client with the existing agent bridge, 3GB heap and G1GC. Opened saved world `PatternScreenshots_20261201` and the actual `PatternWorkbenchScreen`. At 1280×720 and GUI scale 3, real mouse clicks confirmed the smelting/blasting layouts each show one input cell, iron ore previews one iron ingot without a blank pattern, and the 22×22 top-right button renders the corresponding machine item with a correct hover label. Clicking the preview did not pick up an item.

Screenshots in `run/agent/screenshots/`:

- 01796108977157808300-pattern-layout-furnace-icon.png
- 01796109098003337500-pattern-layout-blast-icon.png

No production code changed. Appended visual verification evidence to `docs/town/production-patterns.md`. This check does not resolve the older oak-log recording or overlapping tag-tooltip observations.
