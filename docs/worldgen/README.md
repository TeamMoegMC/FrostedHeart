# 世界生成

本目录解释 FH 与配套 TWR 使用的已实现世界生成系统。Java 源码、TWR 的 `kubejs/data/` 与实际生效配置是最终依据；文档状态和核对日期说明可靠性。

冰霜洞穴从[第二版当前实现](ice-caves.md)开始，查阅覆冰、地下湖、大型冰体、陷阱、晶体和冰锥的源码入口、当前参数与验证边界。[首版实现详解与实测对照](ice-caves-implementation-review.md)保留为首版快照，用于解释旧截图和旧结果，不作为第二版行为说明。其他矿物统计口径见[矿物生成量对比](../worldgen-mineral-generation-estimate.md)。

修改 feature 类型进入 FrostedHeart，修改布置、频率或群系挂载进入 TheWinterRescue。先读相关仓库的 `AGENTS.md`，对照当前文档及数据，执行所需验证；跨仓库引用变更分别检查两库。未实施目标放在 `plans/`，开放讨论放在 `discussion/`，完成和验证记录追加到 `diary/`。

硝石的生成位置、掉落和转换见 [硝石](saltpeter.md)。

按建筑查找方块数量、可回收材料候选和容器内容，见[建筑结构材料与容器清单](structure-material-inventory.md)。

## 粘土与砾石斑块

2026-12-26 核对源码和配置，并用开发服务器加 TWR 数据按同一种子生成区块统计，未在完整整合包中统计。薄冰斑块的两层放置由 GameTest 覆盖。

TWR 在 underground_ores 阶段用三个 biome modifier 添加粘土，砾石对应 `gravel_patch.json`。

| modifier 与同名群系标签 | 地物 | 每区块 | 位置 |
| --- | --- | --- | --- |
| `clay_patch` | `clay_permafrost_patch` | 概率 1/16，半径 3–6 | 任意地表 |
| `clay_patch` | `ice_covered_clay` | 概率 1/16，半径 3–8 | 任意地表，薄冰在上、`clay_permafrost` 在下 |
| `clay_bank` | `clay_bank` | 尝试 1 次，半径 3–5 | 只在水边 |
| `clay_lowland` | `clay_permafrost_patch_lowland` | 概率 1/16，半径 3–6 | 任意地表，只用于低洼湿冷群系 |

`clay_bank` 是玩家找粘土的线索，任务文本也指向河岸和湖岸。它要求中心本身不在水下，并且在四个水平方向 2 或 4 格处、地表到地表下两格之间有水。判断不区分河、湖和海，陆地群系的海岸也会有。群系标签是 `clay_patch` 加上 `frozen_river`、`frozen_forest`、`destroyed_forest`、`destroyed_birch_forest` 和 `destroyed_marsh`。

`clay_lowland` 包含 `frozen_river`、`glacial_ices`、`glacial_lakes`、`tundra`、`valley_glacier`、`tidewater_glacier`、`destroyed_marsh` 和 `snowy_shrubland`。

同一地物不能在一个群系里添加两次，否则区块生成会报 "Feature order cycle found"。需要提高某些群系的密度时，新建一个 placed_feature。

`LayeredDiskFeature` 逐列把跨度内最高的匹配方块换成上层，再把它正下方的匹配方块换成下层。`vertical_span` 只限制上层，下层可以比跨度低一格。正下方不是 `target` 时只有上层。

`clay_permafrost` 挖掘后掉落 2–4 个粘土球和 1–3 个 `ice_chip`，精准采集保留方块。掉落表由 `FHBlocks` 生成。营火解冻完整方块得到 4 个粘土球，配方在 TWR 的 `defrost/melt_clay.json`。

铺雪在 top_layer_modification 阶段进行，斑块表面通常会被雪盖住。按高度图统计，岸边斑块约七成有侧面露出。`ImprovedFreezeTopLayerFeature` 用雪替换可替换的植物，不可替换的植物会保留。

## 垃圾堆斑块

2026-12-25 核对源码和配置，未统计完整整合包中的实际密度。FHFeatures.GARBAGE_PATCH 注册 frostedheart:garbage_patch。GarbagePatchFeature.place 使用 DiskConfiguration。TWR 的 kubejs/data/the_winter_rescue/ 下，forge/biome_modifier/garbage_patch.json 将两个地物挂到 #the_winter_rescue:has_feature/clay_patch，在 vegetal_decoration 阶段生成，早于 top_layer_modification 铺雪。

worldgen/placed_feature/ 中 garbage_patch 每区块尝试概率为 1/80，pure_scrap_patch 为 1/400。worldgen/configured_feature/ 中普通堆逐格抽取垃圾、废木材、废金属，权重 8、1、1。纯料堆整片等概率选择废木材或废金属。普通堆地表半径 1–2 格，纯料堆 3–6 格，埋入地面一层的半径多 1 格。

两种地物的上下层均使用 PileBlock 的 snowy=true 状态，积雪分布在顶面和侧面的废料缝隙中，底面保留原材质。手动放置默认 snowy=false。

两种堆均逐列检查 OCEAN_FLOOR，允许与中心高差不超过 half_height（2 格）。中心受阻仅跳过该列。地面必须匹配 #the_winter_rescue:replaceable/garbage_patch，包含原有积雪地面标签、主世界基础岩石及部分砂岩、冰和苔藓。上方可为空气、薄雪或可替换覆盖物。跳过含流体、方块实体、原木、树叶、树苗、#minecraft:features_cannot_replace 或位于已登记结构部件包围盒内的位置。玩家手建的天然方块无法仅凭方块类型区分。检查新生成区块时需同时使用新版 FH 与 TWR 数据。
