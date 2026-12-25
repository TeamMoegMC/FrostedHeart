# Warehouse player reuse

- Author: Codex
- Time: 2026-12-24 06:15 UTC
- Status: completed

TeamTownResourceHolder owns a transient PatternTypes.WorkshopSimulator shared by workshop adapters. Built-in crafting, smelting and blasting borrow an idle player for the same level. Nested calls cannot borrow the active player. Standalone recordings keep separate players. Temporary menus, inventories and captured drops are cleared after copying outputs. Third-party player capabilities may persist. Updated docs/town/workshops.md.

All 56 required GameTests passed across workshops, crafting workshop, blacksmith and patterns, including warehousePlayerReuse. Gradle exited 0. Log in build/warehouse-player-tests.log. No throughput benchmark.
