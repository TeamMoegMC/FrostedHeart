# Workshop output thresholds

- Author: Codex
- Time: 2026-12-24 06:42 UTC
- Status: completed

Check current warehouse quantity before selecting ingredients. Only stock above a finite pattern maximum stops the next batch. Equality allows one batch, including at zero. Removed projected output checks from selection. Warehouse storage rules remain unchanged. Updated docs/town/workshops.md.

All 59 required GameTests passed, including repeated crafts within a tick, zero threshold, mixed planks and bucket remainders. Log in build/current-stock-limit-tests.log.
