# 硝石

状态　已在客户端核对培养箱和加热搅拌的 JEI 配方。矿物生成与挖掘仍待实测。最后核对　2026-12-31。

代码入口：FHItems、FHBlocks、FHFeatures、SaltpeterCrystalFeature。生成配置位于配套 TheWinterRescue/kubejs/data/the_winter_rescue/，三个 saltpeter_* configured_feature、placed_feature 和 forge/biome_modifier。

saltpeter_crystal 在主世界地下、低于 Y=64 且不见天空的石质侧壁生成；每区块 12 个候选，每候选最多搜索 48 个局部位置。挖掘掉落 1 份硝土（saltpeter_soil）。

saltpeter_rock 在 minecraft:lush_caves 每区块尝试 5 次，矿脉大小 3，Y=-56..56；替换 stone_ore_replaceables。saltpeter_ore 在 minecraft:desert 每区块尝试 6 次，矿脉大小 7，Y=0..96；只替换砂岩。二者挖掘各掉落 1 份硝土。结晶不需要正确工具，岩石与矿石需要镐。暂不应用时运或精准采集分支。

自然生成仅作用于新生成区块。硝土、硝石粉、硝石结晶、硝石岩和硝石矿各使用独立的 16×16 像素贴图。需在游戏中继续检查实际密度、外观和挖掘交互。

培养箱每批用 2 份夜香或粪便和 2 mB 水产出 1 份硝土。用 Create 加热搅拌或化学反应釜，将 4 份硝土与 100 mB 水加工为 1 份硝石粉。

`the_winter_rescue:incubate/saltpeter_soil` 不需要催化剂。`IncubatorCategory.setRecipe` 仅在配方带有催化剂时显示该槽，保留的催化剂标明“不消耗”。硝石粉的加热搅拌配方使用独立 ID `the_winter_rescue:create/mixing/heated/saltpeter_dust`，已有的编号配方仍沿用原 ID。
