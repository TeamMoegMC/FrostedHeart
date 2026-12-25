# 世界生成

本目录解释 FH 与配套 TWR 使用的已实现世界生成系统。Java 源码、TWR 的 `kubejs/data/` 与实际生效配置是最终依据；文档状态和核对日期说明可靠性。

冰霜洞穴从[第二版当前实现](ice-caves.md)开始，查阅覆冰、地下湖、大型冰体、陷阱、晶体和冰锥的源码入口、当前参数与验证边界。[首版实现详解与实测对照](ice-caves-implementation-review.md)保留为首版快照，用于解释旧截图和旧结果，不作为第二版行为说明。其他矿物统计口径见[矿物生成量对比](../worldgen-mineral-generation-estimate.md)。

修改 feature 类型进入 FrostedHeart，修改布置、频率或群系挂载进入 TheWinterRescue。先读相关仓库的 `AGENTS.md`，对照当前文档及数据，执行所需验证；跨仓库引用变更分别检查两库。未实施目标放在 `plans/`，开放讨论放在 `discussion/`，完成和验证记录追加到 `diary/`。

硝石的生成位置、掉落和转换见 [硝石](saltpeter.md)。

## 垃圾堆斑块

2026-12-25 核对源码与配置，未实测整合包地形。FHFeatures.GARBAGE_PATCH 注册 frostedheart:garbage_patch。GarbagePatchFeature.place 复用 DiskConfiguration，配套配置在 TheWinterRescue/kubejs/data/the_winter_rescue/ 下的 worldgen/configured_feature、worldgen/placed_feature 和 forge/biome_modifier 的 garbage_patch.json。

the_winter_rescue:garbage_patch 在 #the_winter_rescue:has_feature/clay_patch 群系的 vegetal_decoration 阶段尝试生成，早于 top_layer_modification 铺雪。每区块尝试概率 1/40。OCEAN_FLOOR 上方须为空气，地面须匹配 #frostedheart:replaceable_with_snowy_stuff。中心不合格则跳过整片，其余列跳过不合格位置及与中心高差超过 half_height（1 格）的位置。

地表层半径为 3–6 格均匀随机，替换地面的一层半径多 1 格。两层逐格独立抽取 garbage_pile、scrap_wood_pile、scrap_metal_pile，权重依次为 8、1、1。自然生成只影响新生成的区块。
