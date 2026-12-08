# 镇长印章菜单距离豁免

- Author: Codex
- Date: 2026-12-03 UTC
- Status: implemented; compilation passed

## Changes

Mark CBlockEntityMenu instances in the seal MenuProvider before menu initialization. Skip only the common validator distance and WorkshopMenu distance for marked menus. Preserve level and block existence checks. Direct core interaction remains unchanged. Updated docs/town/building-data.md.

## Validation

`./gradlew compileJava --offline`: BUILD SUCCESSFUL (29 warnings). `git diff --check`: passed. Gameplay checks: open from a room more than eight blocks from its core, walk farther, close and reopen directly at the core to confirm normal distance closure. No client gameplay test performed.
