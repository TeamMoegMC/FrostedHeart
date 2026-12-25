# Select workshop materials at completion

- Author: Codex
- Time: 2026-12-24 15:41 UTC
- Status: completed

Scheduling checks group quantities and eligible fuel without collecting candidates. TeamTownResourceHolder.hasItems stops when the required whole-item count is reached. Each completed batch plans against current stock. Removed the per-tick selections map. Overlap can cause a shortage at completion, preserving one batch of progress. Updated docs/town/workshops.md.

All 61 required GameTests passed, including onlyCompletedPatternsSelectMaterials with a waiting pattern and stock substitution between ticks. Log in build/deferred-material-tests.log. No throughput benchmark.
