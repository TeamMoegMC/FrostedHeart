# 硝石

状态：已实现，未进行客户端实测。最后核对：2026-12-14。

代码入口：FHItems、FHBlocks、FHFeatures、SaltpeterCrystalFeature。生成配置位于配套 TheWinterRescue/kubejs/data/the_winter_rescue/，三个 saltpeter_* configured_feature、placed_feature 和 forge/biome_modifier。

saltpeter_crystal 在主世界地下、低于 Y=64 且不见天空的石质侧壁生成；每区块 12 个候选，每候选最多搜索 48 个局部位置。挖掘掉落 1 份硝土（saltpeter_soil）。

saltpeter_rock 在 minecraft:lush_caves 每区块尝试 5 次，矿脉大小 3，Y=-56..56；替换 stone_ore_replaceables。saltpeter_ore 在 minecraft:desert 每区块尝试 6 次，矿脉大小 7，Y=0..96；只替换砂岩。二者挖掘各掉落 1 份硝土。结晶不需要正确工具，岩石与矿石需要镐。暂不应用时运或精准采集分支。

自然生成仅作用于新生成区块。硝土、硝石粉、硝石结晶、硝石岩和硝石矿各使用独立的 16×16 像素贴图。需在游戏中继续检查实际密度、外观和挖掘交互。

培养箱每批用 2 份夜香或粪便和 2 mB 水产出 1 份硝土。用 Create 加热搅拌或化学反应釜，将 4 份硝土与 100 mB 水加工为 1 份硝石粉。
