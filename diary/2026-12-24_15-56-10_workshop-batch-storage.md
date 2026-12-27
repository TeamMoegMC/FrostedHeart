# Workshop batch storage

- Author: Codex
- Time: 2026-12-24 15:56 UTC
- Status: completed

Supersedes completion-time selection. Allocated slots withdraw a batch at start, including fuel when ignition is needed. The installation saves the actual input grid until completion and then holds verified outputs until delivery. No warehouse transaction spans ticks. Pattern removal returns held items through the shared block entity before core removal. Return overflow drops locally without applying disposal. Spent fuel stays consumed. Updated docs/town/workshops.md.

All 62 required GameTests passed across workshops, crafting workshops, blacksmiths and patterns. Includes reload, paused work, core and pattern refunds, full warehouse delivery and overflow drops. Log in build/workshop-batch-tests.log. No client test.
