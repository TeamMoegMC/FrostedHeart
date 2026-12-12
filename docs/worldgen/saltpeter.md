# 硝石

状态：已实现，未进行客户端实测。最后核对：2026-12-08。

代码入口：FHItems、FHBlocks、FHFeatures、SaltpeterCrystalFeature。生成配置位于配套 TheWinterRescue/kubejs/data/the_winter_rescue/，三个 saltpeter_* configured_feature、placed_feature 和 forge/biome_modifier。

saltpeter_crystal 在主世界地下、低于 Y=64 且不见天空的石质侧壁生成；每区块 12 个候选，每候选最多搜索 48 个局部位置。挖掘掉落 1 个 small_saltpeter_dust，4 小堆合成 1 个 saltpeter_dust，并可反向拆分。

saltpeter_rock 在 minecraft:lush_caves 每区块尝试 5 次，矿脉大小 3，Y=-56..56；替换 stone_ore_replaceables。saltpeter_ore 在 minecraft:desert 每区块尝试 6 次，矿脉大小 7，Y=0..96；只替换砂岩。二者挖掘各掉落 1 份硝石粉。结晶不需要正确工具，岩石与矿石需要镐。暂不应用时运或精准采集分支。

自然生成仅作用于新生成区块。结晶复用冰晶模型贴图；矿石与小堆粉提供像素贴图。需在游戏中继续检查实际密度、外观和挖掘交互。
