# 仓库空房容量与高度加成

- 时间 `2026-11-29 20:05:55 +08:00`
- 作者 `OpenAI Codex`

## 改动

- `WarehouseBlockEntity.scanStructure` 将净高 2 格时每个有效地板格的基础容量调整为原值的一半，约 `54.6373`。以 `sqrt(平均净高 / 2)` 计算高度倍率。每个计入的 `warehouse_storage_rack` 增加 `512` 容量。
- 更新 [城镇模型](../docs/town/town-model.md) 的仓库公式、符号、单位及已有仓库重扫后的更新时机。10 × 10、净高 3 格的空仓容量约 `6692`。

## 验证

- `TownBuildingGameTests.warehouseCapacityUsesHalfBaseAndSquareRootHeight` 在同一间真实的 5 × 5 仓库降低天花板，验证净高 2 格的容量和 2 格至 3 格的倍率。既有用例覆盖储物架的扫描与容量收益。
- Java 17 下 `gradlew.bat --offline runGameTestServer -PgameTestNamespaces=frostedheart_buildings,frostedheart_warehouse_network -PgameTestDirectory=build/warehouse-capacity-balance-gametest -PthermalTestHeap=4G -PthermalTestProcessors=8 --console=plain` 退出 `0`，21 项必需测试全部通过。日志 `build/warehouse-capacity-balance-gametest.log`。
