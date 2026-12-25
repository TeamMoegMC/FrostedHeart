# Warehouse tag extraction

- Author: Codex
- Time: 2026-12-24 05:58 UTC
- Status: completed

TeamTownResourceHolder.matchingItems lists whole-item variants. The extract(TagKey<Item>, int) overload combines matching stock in the active transaction and returns concrete keys and quantities. WorkshopEngine queries only relevant keys, backtracks for overlapping ingredients and exchanges the exact simulated inputs. Tag queries still scan warehouse keys.

Updated docs/town/workshops.md. All 47 required GameTests passed across frostedheart_workshops, frostedheart_crafting_workshop and frostedheart_blacksmith, including warehouseTagExtraction. Log in build/tag-extract-tests.log. No performance benchmark.
