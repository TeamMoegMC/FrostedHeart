# Disable drawer controller automation

- Author — OpenAI Codex
- Time — 2026-12-20 13:53 UTC
- Status — Completed

## Decisions
Restore the controller and slave capability denial from before 4821701cb. Remove the throttle and cooldown settings. No existing system documentation covers this integration.

## Validation
The drawer Mixin directory matches the parent commit. Scoped whitespace and source reference checks passed.

## Remaining
Verify startup and hopper input and output on both blocks in game.
