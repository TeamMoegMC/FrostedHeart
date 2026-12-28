# 电路、电解与工程块

- 状态｜现行定义
- 最后核对｜2026-12-28
- 范围｜《冬季救援》电路底板、电解、伺服控制、工业化结构四项研究的想法、做法、判定和旧档承接，以及炼铝路线
- 代码锚点｜`the_winter_rescue:circuit_board`、`the_winter_rescue:electrolysis`、`the_winter_rescue:servo_control`、`the_winter_rescue:industrial_structure`、`the_winter_rescue:drafting/machine_frame`、`frostedresearch:foldline`、`LegacyResearchBridge`

| 研究 | 想法 | 要先学会 | 可以联络的两条观察 | 成果 |
|---|---|---|---|---|
| 电路底板 | 把导线铺在木板上 | 机械手设计、烈焰人燃烧室设计 | 防腐木板、低压线圈 | 电路基板设计 |
| 电解 | 让电去拆盐水 | 燃烧室设计、电路基板设计、交流式发电机设计 | 交流式发电机、氯化钠粉 | 简易电解槽设计 |
| 伺服控制 | 让机器知道停在哪里 | 简易电解槽设计、电路基板设计 | 机械手、电路底板 | 小型马达设计 |
| 工业化结构 | 把机器装进框架里 | 小型马达设计 | 铁机械零件、伺服器控制器 | 轻型工程块设计、红石工程块设计 |

想法的取得方式和[粉碎轮、发电与炼钢](power-and-steel.md)相同：学会最后一项前置时直接得到，也可以到绘图台联络两条观察。防腐木板、发电机和机械手要检视已经放下的方块。

## 电路底板

1. 在绘图台完成一局 2 级转镜子（`frostedresearch:foldline`，`level: 2`），接通三条线路。通过后临时开放 `the_winter_rescue:research/pcb_base`，放弃研究时收回。
2. 在工作台用 1 块防腐木板和 1 个低压线圈做一块电路基板 `kubejs:pcb_base`。
3. 把电路基板放上传送带，依次用机械手加绿色染料、用注液器灌 500 mB 乳胶、用机械手装金粒、用动力辊压机压一次、用机械手装电子管，得到一块电路底板 `immersiveengineering:circuit_board`。
4. 检视电路底板，回绘图台定稿，永久得到电路基板配方。电路基板本身不算。

研究锁管不到流水线配方，所以锁的是它的起始物。原来流水线的第一道工序「在防腐木板上装低压线圈」改到工作台做，产物就是电路基板，JEI 里不再隐藏它。少了一道工序时，后面的机器不加工半成品，半成品的物品说明写着下一步。

## 电解

1. 在绘图台赢一局 5 级数字演算（`calculation`，`level: 5`），要用羽毛笔与墨。通过后临时开放 `the_winter_rescue:mechanical_crafting/electrolyzer`，放弃研究时收回。
2. 用 20 台动力合成器摆成 5×4，做一台 `immersiveindustry:electrolyzer`。材料是 12 块钢板金属台阶、3 个银锭、3 个金锭、1 块电路底板和 1 个低压线圈。
3. 接上电，对着侧面倒入一桶水，放入氯化钠粉。1 份氯化钠粉加 500 mB 水，240 游戏刻后得到 1 份氢氧化钠粉。
4. 检视氢氧化钠粉，回绘图台定稿，永久得到简易电解槽配方。

六个面都能接电，除顶面外都能倒水。

**供电要一直保持在 32 FE/t 以上。** 机内能存 20,000 FE。只供 19 FE/t 时，存电用完后进度退回开头，原料还在，永远做不完。供 38 FE/t 时每 12 秒做出一份。接法见[感应发电](power-and-steel.md#感应发电)。

## 伺服控制

1. 在绘图台把零件全部装进凹槽（`frostedresearch:nesting_pack`），可以留空。通过后临时开放 `the_winter_rescue:research/motor`，放弃研究时收回。
2. 在工作台做 4 个小型马达 `kubejs:motor`，每个用 4 个低压线圈、1 根铸铁棒和 1 块铝板。
3. 把电路底板放上传送带，依次装小型马达、装低压线圈、灌 100 mB 乳胶，重复四轮，得到一个伺服器控制器 `kubejs:servo_core`。
4. 检视伺服器控制器，回绘图台定稿，永久得到小型马达配方。

伺服器控制器和沉浸工程的传送带都要用小型马达，所以锁它。灌装机另有一条小型马达配方 `the_winter_rescue:bottling/motor`，属于 T3，没有上锁。

## 工业化结构

1. 在绘图台画出「机器框架 · 正视图」。外框 72×72，内框 56×56，中间是 R8 轴孔，斜撑沿内框的对角线，四个 R3 螺栓孔在内外框之间的四角。这一步不开放配方。
2. 在封闭的 5×5×5 实验室里，三张实验桌分别放 4 块铝板、4 个铁机械零件和 1 个钢锭，用料和正式配方相同。在实验台开始装配，200 游戏刻后取走两块 `immersiveengineering:light_engineering`。
3. 回绘图台定稿，永久开放 `the_winter_rescue:research/light_engineering` 和 `the_winter_rescue:research/rs_engineering`。

红石工程块用 4 块铁板金属、4 块铜板和 1 个伺服器控制器，除改良高炉外的 T3 机器都要用它。

## 炼铝

1. 粗石盐在[简易高炉](blast-furnace.md)里烧成氯化钠粉，电解得到氢氧化钠粉。
2. 1 份氢氧化钠粉加 2 份粉碎铝土矿石，在加热的工作盆里搅拌，得到 1 份氢氧化铝粉，进熔炉烧成 1 份氧化铝粉。
3. 1 份硫磺粉加 1 桶水，在加热的工作盆里搅拌，得到 1000 mB 硫酸。
4. 2 份冰晶石粉、1 份氢氧化铝粉和 500 mB 硫酸搅拌，得到 500 mB 氟铝酸钠。这一步不用加热。冰晶石粉只能用粉碎轮打碎铝土矿得到，每块有 20% 的机会。
5. 1 份氧化铝粉加 100 mB 氟铝酸钠，电解得到 1 份铝粉，进简易高炉烧成铝锭，要 800 游戏刻。

**硫酸和氟铝酸钠都没有桶。** 两种液体要在同一个工作盆里接着做，再用动力泵把氟铝酸钠抽进电解槽，泵可以直接夹在工作盆和电解槽中间。工作盆先交出排在前面的液体，电解槽又不收硫酸，所以盆里还剩硫酸时泵抽不动。一盆硫酸正好做两次，用完就能抽。

做满一盆氟铝酸钠炼 10 个铝锭，要 12 份氢氧化钠粉、24 份粉碎铝土矿石和 4 份冰晶石粉，平均用掉 20 块铝土矿，电解 22 次。

## 旧研究

| 旧研究 | 旧效果 | 新成果 |
|---|---|---|
| 有序组装 `assembly_line` | `ebf7580a48194e65` | 电路基板设计 |
| 有序组装 `assembly_line` | `5d98e60b4c0a4a10` | 小型马达设计 |
| 电与磁的关系 `electromagnetics` | `deac752e9d6c4f95` | 小型马达设计 |
| 活泼金属的冶炼 `electrolyzer` | `3f1dfd24a4324bae` | 简易电解槽设计 |
| 工业化结构 `multiblock_structure` | `d16d016f4df84131` | 轻型工程块设计 |
| 工业化结构 `multiblock_structure` | `ee10ccb46fc6449e` | 红石工程块设计 |

伺服控制没有自己的旧研究，用 `import_only` 接收前两项旧研究里的马达和伺服器控制器。完成过其中任意一项的队伍已经有小型马达设计，不用再做伺服控制，直接想到工业化结构。

其余规则和其他研究一样：投入过但没完成的队伍得到想法，只领过一项效果的队伍得到那一份成果。

## 自动检查

`MainlineContentGameTests` 同时检查这四项研究，内容和运行方法见[粉碎轮、发电与炼钢](power-and-steel.md#自动检查)。测试服不运行 KubeJS，配方由测试代入。流水线、电解槽的供电表现、实验室交付和从硫酸到铝锭的整条炼铝路线，都在装有整个整合包的客户端里走过一遍，材料、机器和前置用指令给出。

[项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/) · [图纸](../../../TheWinterRescue/kubejs/data/the_winter_rescue/drafting/machine_frame.json) · [流水线配方](../../../TheWinterRescue/kubejs/server_scripts/src/recipes_types/create/sequence.js) · [工作台配方](../../../TheWinterRescue/kubejs/server_scripts/src/recipes/shaped/new.js)
