# 作物温度研究

- 状态 `Current`
- 核对日期 `2026-12-28`（按 TWR 数据与 `CropTemperatureResearchGameTests` 核对，两档都在整合包客户端里从想法做到完成）
- 范围为 TWR 的作物耐寒 → 植物耐寒谱两档研究、土壤温度计配方的门控与旧研究承接。
- 源码锚点为 `KnowledgeViews#isCropTemperatureUnlocked`、`PlantTempStats`、`CultivatedTreeTempStats` 与 `LegacyResearchBridge`。

作物与植物提示框里的精确生长温度由两个 Finding 的视野决定：`the_winter_rescue:field_crop_tolerance` 给 `frostedheart:crop_temperature/tag/minecraft/crops`（只含田间作物），`plant_hardiness` 给通配的 `frostedheart:crop_temperature`。因为声明了通配视野，两个都没掌握时所有植物都只显示粗略描述；规则见[成果与权限](../research/results-and-access.md#projection-and-default-open-rule)。研究页的成果卡片上，`field_crop_tolerance` 显示小麦，`plant_hardiness` 显示橡树树苗（成果定义的 `icon`）。

1. **作物耐寒（单人可做）。** 观察任一 `#minecraft:crops` 方块，必定（`chance` 1）得到想法「同一袋种子」。项目分三阶段：
   - 证据「冷暖对照」：同一种作物，一株在 10°C 以上，一株在 0°C 以下（`compare object eq`）。
   - 实验「暖房育苗」：5×5×5 封闭场地，不低于 10°C，场内要有 4 株作物和 4 格耕地（`the_winter_rescue:research/farmland`，施过肥的 `frostedheart:fertilized_farmland` 也算），6000 tick，完成时耗骨粉×4。
   - 演算 2 局，每局 4 张罗马数字牌。
   学会 Finding「田间作物温区」后，小麦、胡萝卜等田间作物显示精确温区，树苗、花、蘑菇仍是粗略描述。
2. **植物耐寒谱。** 想法「山坡上的花」在学会第一档 Finding 时以 `knowledge_learned` 必定出现，早于定义拿到 Finding 的队伍在下一次观察时补得。项目分三阶段：
   - 证据「植物普查」：三条 `the_winter_rescue:research/surveyed_plants` 方块观察，植物两两不同、群系两两不同。
     - 这个标签引用模组的 `frostedheart:plant_temperature`，即所有有植物温度数据的方块，与耐寒谱 Finding 解锁的范围一致。
     - 树苗、花、草、蕨、苔藓、藤蔓、洞穴藤蔓、海带、蘑菇、菌类和作物都算。
     - 玩家种下的树苗会变成 `frostedheart:cultivated_*_sapling`，温度数据另放在 `data/frostedheart/cultivated_trees`，同样在标签里。整合包另外并入 `#minecraft:saplings` 和刚种下的竹笋 `minecraft:bamboo_sapling`。
     - 草方块、下界岩、菌岩、缠根泥土与蜗牛方块虽有数据，但不算植物。
     - 标签由 `Scripts/derived_tags.py` 生成，`PlantTemperatureTagGameTests` 检查它与数据一致。
     - 早先的标签是手写清单，漏了草、苔藓、洞穴藤蔓等，玩家观察了三种「植物」却仍显示缺少记录，2026-12-13 改为按数据生成。2026-12-28 实测温室时又发现手种的树苗不算数，补上了栽培树苗。
   - 实验「温室对照」：7×7×5 封闭场地，5–25°C，场内 6 株受调查植物，1 名学历 1 的研究员守着，24000 tick（只在工作时段推进），完成时耗骨粉×8、纸×4。
   - 演算 3 局，每局 5 张罗马数字牌，外加必需的居民协作：1 人 × 3 天，学历 1，每个满工日从仓库取纸×2。
   成果为 Finding「植物耐寒谱」（全部植物显示精确温区）和 Design「土壤温度计」。

## 土壤温度计

配方 ID 原本由 `kubejs/server_scripts/src/recipes/shaped/new.js` 按数组下标生成，会随增删漂移。现在在特例链里固定为 `the_winter_rescue:research/soil_thermometer`，由 Design `soil_thermometer_design` 门控。

旧研究 `soil_thermometer` 由 `plant_hardiness` 项目的 `legacy_replacement` 承接：配方效果 nonce `4b7f02c44a714ea8` 映射到 Design，`completion_findings` 含 `plant_hardiness`。已完成旧研究的队伍保留配方，并直接得到耐寒谱 Finding。

农夫任务章节 `config/ftbquests/quests/chapters/a_day_of_farmer.snbt` 有提交土壤温度计的任务，新档玩家要先做完植物耐寒谱才能完成它。

参见[想法](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/ideas/crop_cold_tolerance.json)、[第一档项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/crop_cold_tolerance.json)与[第二档项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/plant_hardiness.json)。`src/gametest/resources/twr-crop-fixtures` 是这些定义的逐字副本，`surveyed_plants` 标签的副本在 `src/gametest/resources/data/the_winter_rescue/tags/blocks/research/`。修改 TWR 数据时同步更新，`./gradlew runGameTestServer -PgameTestNamespaces=frostedheart_knowledge_views` 会校验加载、可达性、旧研究承接与整条研究链。配方 ID 是否存在只能在整合包里检查：桥接在运行时核对 Design 配方，GameTest 里没有这条 TWR 配方。
