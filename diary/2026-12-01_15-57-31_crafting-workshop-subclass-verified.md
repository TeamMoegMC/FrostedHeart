# Crafting workshop subclass — final verification

- Author: Codex
- Created: 2026-12-01T15:57:31.661876+00:00
- Status: completed; compile and all 42 server GameTests passed
- Scope: first concrete child of the generic town workshop; crafting-table seats and crafting patterns.

## Implementation

- Added registered `frostedheart:crafting_workshop` core block and block entity, with stable town building identity `craftingWorkshop` in both native and management codecs.
- `CraftingWorkshopBuilding` uses the existing resident workplace base. Enclosed-room scanning counts actual crafting tables with the existing full-cube furniture convention (`RoomData.countAllBlock`). One table supplies one seat; the core and separated outdoor tables do not count. Empty rooms cannot work.
- Town staffing supplies residents through its existing queue. One qualified occupied seat supplies exactly one logical work thread, capped by current table count. Removing tables, losing resident eligibility or road eligibility reduces/stops work. No new area/temperature/decor requirement was added.
- The child reuses all generic workshop production/configuration logic. Added an engine insertion-filter overload, and connected it to the existing virtual `acceptsPattern` hook: crafting patterns are accepted, furnace/blast patterns rejected. Tick-time filtering also prevents injected cooking records from executing. Daily settlement does not repeat production.
- Added town management cards, model/loot/language/tag resources, concrete-child screen title, and installed-pattern return on core removal. The workspace has no attached companion pack; no acquisition recipe or pack script was changed.
- Fixed compile issues encountered during implementation: a town-presenter local variable duplicated its parameter name (renamed `workshopStatus`); model generation now uses a locally inferred resource-location type. Final main and test sources compile without errors.
- The earlier compact pattern-workbench screen/menu remain byte-identical to the saved stash copies. No unrelated files were deleted, no commit was created, and the stash backup remains.

## Verification in small steps

1. Resumed the previous background run and read its successful 42-test result.
2. Confirmed the latest sources separately with `./gradlew --offline compileJava compileGameTestJava`: BUILD SUCCESSFUL in 27s. Log: `build/crafting-workshop-compile-confirmed.log`.
3. Only after compilation passed, launched `./gradlew --offline runGameTestServer -PgameTestNamespaces=frostedheart_crafting_workshop,frostedheart_workshops,frostedheart_patterns,frostedheart_buildings -PgameTestDirectory=build/crafting-workshop-gametest`, yielding immediately and checking progress in short intervals.
4. Final run: all 42 required tests passed, process exit 0, BUILD SUCCESSFUL in 3m 38s. Counts: crafting workshop 6; generic workshop 10; patterns 6; town buildings 20. Log: `build/crafting-workshop-tests-final.log`.
5. Eight relevant JSON resources parse; `git diff --check` passed. Existing duplicate-resource/deprecation warnings remain.

Concrete-child coverage includes room table count/removal, native staffing, actual block-entity tick crafting, empty-seat and road stop behavior, cooking-pattern rejection, injected-pattern inactivity, building/management codec round trips, town card inclusion, and installed-pattern return/unregistration on removal.

No graphical client run or screenshot of this new workshop configuration UI was performed; server-world tests and compilation do not establish its visual appearance.

## Changed files for this subclass

This list separates the subclass work from earlier uncommitted generic-workshop and pattern-workbench work already present in the workspace.

- [src/main/java/com/teammoeg/frostedheart/content/town/buildings/workshop/CraftingWorkshopBuilding.java](/home/aiagent/project/khjxiaogu/FrostedHeart/src/main/java/com/teammoeg/frostedheart/content/town/buildings/workshop/CraftingWorkshopBuilding.java)
- [src/main/java/com/teammoeg/frostedheart/content/town/buildings/workshop/CraftingWorkshopBlockEntity.java](/home/aiagent/project/khjxiaogu/FrostedHeart/src/main/java/com/teammoeg/frostedheart/content/town/buildings/workshop/CraftingWorkshopBlockEntity.java)
- [src/main/java/com/teammoeg/frostedheart/content/town/buildings/workshop/CraftingWorkshopBlock.java](/home/aiagent/project/khjxiaogu/FrostedHeart/src/main/java/com/teammoeg/frostedheart/content/town/buildings/workshop/CraftingWorkshopBlock.java)
- [src/main/java/com/teammoeg/frostedheart/content/town/buildings/workshop/AbstractWorkshopBlockEntity.java](/home/aiagent/project/khjxiaogu/FrostedHeart/src/main/java/com/teammoeg/frostedheart/content/town/buildings/workshop/AbstractWorkshopBlockEntity.java)
- [src/main/java/com/teammoeg/frostedheart/content/town/buildings/workshop/WorkshopEngine.java](/home/aiagent/project/khjxiaogu/FrostedHeart/src/main/java/com/teammoeg/frostedheart/content/town/buildings/workshop/WorkshopEngine.java)
- [src/main/java/com/teammoeg/frostedheart/content/town/buildings/workshop/WorkshopScreen.java](/home/aiagent/project/khjxiaogu/FrostedHeart/src/main/java/com/teammoeg/frostedheart/content/town/buildings/workshop/WorkshopScreen.java)
- [src/main/java/com/teammoeg/frostedheart/bootstrap/common/FHBlocks.java](/home/aiagent/project/khjxiaogu/FrostedHeart/src/main/java/com/teammoeg/frostedheart/bootstrap/common/FHBlocks.java)
- [src/main/java/com/teammoeg/frostedheart/bootstrap/common/FHBlockEntityTypes.java](/home/aiagent/project/khjxiaogu/FrostedHeart/src/main/java/com/teammoeg/frostedheart/bootstrap/common/FHBlockEntityTypes.java)
- [src/main/java/com/teammoeg/frostedheart/content/town/building/ITownBuilding.java](/home/aiagent/project/khjxiaogu/FrostedHeart/src/main/java/com/teammoeg/frostedheart/content/town/building/ITownBuilding.java)
- [src/main/java/com/teammoeg/frostedheart/content/town/building/TownBuildingTypes.java](/home/aiagent/project/khjxiaogu/FrostedHeart/src/main/java/com/teammoeg/frostedheart/content/town/building/TownBuildingTypes.java)
- [src/main/java/com/teammoeg/frostedheart/item/townmanager/view/TownHallPresenter.java](/home/aiagent/project/khjxiaogu/FrostedHeart/src/main/java/com/teammoeg/frostedheart/item/townmanager/view/TownHallPresenter.java)
- [src/gametest/suites/town/com/teammoeg/frostedheart/content/town/CraftingWorkshopGameTests.java](/home/aiagent/project/khjxiaogu/FrostedHeart/src/gametest/suites/town/com/teammoeg/frostedheart/content/town/CraftingWorkshopGameTests.java)
- [src/main/resources/assets/frostedheart/blockstates/crafting_workshop.json](/home/aiagent/project/khjxiaogu/FrostedHeart/src/main/resources/assets/frostedheart/blockstates/crafting_workshop.json)
- [src/main/resources/assets/frostedheart/models/block/crafting_workshop.json](/home/aiagent/project/khjxiaogu/FrostedHeart/src/main/resources/assets/frostedheart/models/block/crafting_workshop.json)
- [src/main/resources/assets/frostedheart/models/item/crafting_workshop.json](/home/aiagent/project/khjxiaogu/FrostedHeart/src/main/resources/assets/frostedheart/models/item/crafting_workshop.json)
- [src/main/resources/assets/frostedheart/lang/en_us/crafting_workshop.json](/home/aiagent/project/khjxiaogu/FrostedHeart/src/main/resources/assets/frostedheart/lang/en_us/crafting_workshop.json)
- [src/main/resources/assets/frostedheart/lang/zh_cn/crafting_workshop.json](/home/aiagent/project/khjxiaogu/FrostedHeart/src/main/resources/assets/frostedheart/lang/zh_cn/crafting_workshop.json)
- [src/main/resources/data/frostedheart/loot_tables/blocks/crafting_workshop.json](/home/aiagent/project/khjxiaogu/FrostedHeart/src/main/resources/data/frostedheart/loot_tables/blocks/crafting_workshop.json)
- [src/generated/resources/data/frostedheart/tags/blocks/town/blocks.json](/home/aiagent/project/khjxiaogu/FrostedHeart/src/generated/resources/data/frostedheart/tags/blocks/town/blocks.json)
- [src/generated/resources/data/minecraft/tags/blocks/mineable/axe.json](/home/aiagent/project/khjxiaogu/FrostedHeart/src/generated/resources/data/minecraft/tags/blocks/mineable/axe.json)
- [docs/town/workshops.md](/home/aiagent/project/khjxiaogu/FrostedHeart/docs/town/workshops.md)
- [docs/town/README.md](/home/aiagent/project/khjxiaogu/FrostedHeart/docs/town/README.md)
- [diary/2026-12-01_15-57-31_crafting-workshop-subclass-verified.md](/home/aiagent/project/khjxiaogu/FrostedHeart/diary/2026-12-01_15-57-31_crafting-workshop-subclass-verified.md)
