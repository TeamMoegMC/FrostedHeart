# 自然生成中继站和废弃灯塔的锈蚀金属板

- 时间 `2026-12-26 21:52:25 +08:00`
- 作者 OpenAI Codex，开发与验证
- 状态 已完成模板替换和服务端放置验证
- 范围 FH 的 `relic/wireless_power_relay_station.nbt` 和 TWR 的 `lighthouse/lighthouse_abd_l.nbt`、`lighthouse/lighthouse_abd_m.nbt`

## 完成与决策

- 通过 TWR 的 `structure_set`、`structure`、`template_pool` 核对 7 个起始池的 24 份模板。中继站 160 格、大废弃灯塔 427 格、中废弃灯塔 246 格，合计替换 833 格 IE 彩色金属板整块。未接入自然生成的 `destroyed_generator` 和 `lighthouse_l` 保留原状。未改台阶（含双层）、Ponder 或多方块模板。
- 制作模板时以 `rusted-sheetmetal/<文件名去扩展名>` 为 Python `random.Random` 种子，按原始 blocks 顺序对每格目标抽取一位。0 为 `frostedheart:rusted_sheetmetal`，1 为 `frostedheart:heavily_rusted_sheetmetal`。第二套调色板互换两级，复用 `StructurePlaceSettings.getRandomPalette` 按原点选取，未增加生成处理器。
- 自然建筑材料和跨仓库依赖已更新在整合包 `docs/worldgen/structures.md`。FH 的世界生成文档未单列这些建筑，沿用整合包文档作为说明入口。

## 验证

- 复用 `Scripts/structure_material_inventory.py` 的 NBT 读取器逐格对比两库原文件。其余 23,261 个位置、方块实体、实体、尺寸和数据版本均不变。两库本次改动的 `git diff --check` 通过。
- 在独立测试世界运行临时 Forge GameTest，三个模板均实际放置两次，覆盖原向和旋转 180°，核对两套调色板共 1,666 个金属板位置。通过记录见 `build/tmp/rusted-structures/test.log`。
- 离线 `jar` 和 `reobfJar` 成功，回读产物确认中继站 NBT、两种方块注册、材质、模型和掉落表。

## 剩余

- 本地整合包原有的 FH 0.7.19 缺少两种方块。新构建保留在 `build/libs`，未覆盖已安装模组。未在完整整合包中实测自然生成。
