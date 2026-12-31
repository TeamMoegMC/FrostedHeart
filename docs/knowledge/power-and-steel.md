# 粉碎轮、发电与炼钢

- 状态｜现行定义
- 最后核对｜2026-12-30（粗菱镁的打碎办法；其余核对于 2026-12-28）
- 范围｜《冬季救援》粉碎轮、感应发电、炼钢坩埚三项研究的想法、做法、判定和旧档承接，以及供电和炉温的实测
- 代码锚点｜`the_winter_rescue:crushing_wheel`、`the_winter_rescue:induction_generation`、`the_winter_rescue:steelmaking_crucible`、`the_winter_rescue:drafting/alternator_section`、`frostedresearch:nesting_fill`、`LegacyResearchBridge`

| 研究 | 想法 | 要先学会 | 可以联络的两条观察 | 成果 |
|---|---|---|---|---|
| 粉碎轮 | 让两只轮子对着咬 | 动力合成器设计、动力石磨设计 | 石磨、粗菱镁 | 粉碎轮设计 |
| 感应发电 | 线圈里的火花 | 青铜蒸汽引擎设计、动力合成器设计 | 青铜飞轮、低压线圈 | 交流式发电机设计 |
| 炼钢坩埚 | 让炉火再热一点 | 烈焰人燃烧室设计、交流式发电机设计、简易高炉搭建 | 高耐火砖块、高炉预热器 | 燃烧室设计 |

学会前置设计里的最后一项时，队伍直接得到想法，学习先后不限。从 0.6 旧档导入成果时同样会触发。更新前已经学会全部前置的队伍，到绘图台联络两条观察取得想法。石磨、飞轮、砖块和预热器要检视已经放下的方块。开题需要想法和全部前置。

## 粉碎轮

1. 在绘图台铺满一次凹槽（`frostedresearch:nesting_fill`），可以剩件。
2. 在封闭的 5×5×5 实验室里，三张实验桌分别放 12 个铸铁锭、5 块木板和 4 块石头，用料和正式配方相同。在实验台开始装配，200 游戏刻后取走两个 `create:crushing_wheel`。
3. 回绘图台定稿，永久开放 `the_winter_rescue:mechanical_crafting/crushing_wheel`。以后再做，用 21 台动力合成器摆成 5×5、空出四角，一次做出两个。

第一对由实验室交付，不必先凑齐 21 台动力合成器，所以研究期间不临时开放配方。

高耐火砖要用的[氧化镁粉](heated-mixing.md#氧化镁粉)由粗菱镁制成。动力石磨也能磨碎粗菱镁，一份只出一份；粉碎轮另有一半机会多得一份。炼铝要用的冰晶石粉只能靠粉碎轮，见[炼铝](circuits-and-electrolysis.md#炼铝)。

## 感应发电

1. 在绘图台画出「交流式发电机 · 剖面图」。机壳 R40、转子 R20、轴 R6，三个圆的圆心都在轴心。上下两个磁极的极面落在 R22 圆上，和转子留 2 mm 气隙，各占 60°。以 R22 圆和水平轴线的交点为圆心再画两个 R22 圆，交点就是磁极的边。通过后临时开放发电机配方，放弃研究时收回。
2. 用 15 台动力合成器摆成 5×3，做一台 `steampowered:alternator`。材料是 8 张铸铁板、2 个铜线圈、2 个低压线圈、1 根铸铁棒、1 个铸铁齿轮和 1 个铸铁大齿轮。
3. 引擎从背面带动发电机，正面用低压接线器和低压线圈接到外置加热器 `immersiveengineering:furnace_heater`。先用工程师锤敲一下加热器要接线的那一面，否则那一面不收电。旁边放一座熔炉，放入粗铜，不加燃料。
4. 加热器亮起后检视它，判定条件是 `block_state.active` 为 `true`。回绘图台定稿，永久开放 `the_winter_rescue:mechanical_crafting/alternator`。

加热器存满 3200 FE、熔炉里又有能烧的东西时才会亮，所以亮灯就证明电送到了。断线、转速为零或熔炉空着都不会误判。

| 接法 | 发电机转速 | 输出 |
|---|---|---|
| 青铜蒸汽引擎直接带动 | 32 RPM | 19 FE/t |
| 青铜蒸汽引擎，大齿轮带小齿轮 | 应力过载，停转 | 0 |
| 铸铁蒸汽引擎，大齿轮带小齿轮 | 64 RPM | 38 FE/t |

高炉预热器和简易电解槽各要 32 FE/t。19 FE/t 两样都带不满，38 FE/t 够带一样，两样同时开要再加一套。

## 炼钢坩埚

1. 在绘图台铺满一次凹槽。通过后临时开放 `the_winter_rescue:research/burning_chamber`，放弃研究时收回。
2. 在工作台做 18 块燃烧室 `immersiveindustry:burning_chamber`。5 张铁板和 4 张铸铁板做 2 块，共用 45 张铁板和 36 张铸铁板。
3. 用 18 块燃烧室和 16 块高耐火砖块搭好坩埚，用工程师锤成形，搭法见思索。砖块用量见[搭塔用量](heated-mixing.md#搭塔用量)。
4. 把高炉预热器贴着底层突出的接口放，从它顶上供电。放入焦煤、铁锭和助焊剂，烧到 1500 °C。1 个铁锭加 1 份助焊剂得到 1 个钢锭，要 1200 游戏刻。燃料只能用焦煤。
5. 检视一个钢锭（`#forge:ingots/steel`），回绘图台定稿，永久得到燃烧室配方。

上锁的是燃烧室。它只用来搭坩埚，没有它就搭不起来，所以坩埚成形不另设权限。

| 供电 | 炉温 |
|---|---|
| 没有热风 | 停在约 1000 °C，炼不出钢 |
| 19 FE/t | 热风断断续续，1000 °C 升到 1500 °C 约 90 秒 |
| 38 FE/t | 1000 °C 升到 1500 °C 约 18 秒 |

炉料一直留在坩埚里，补上供电后接着炼。

## 旧研究

| 旧研究 | 旧效果 | 新成果 |
|---|---|---|
| 矿物粉碎流程 `crushing_wheel` | `e2a9deee8e04a59` | 粉碎轮设计 |
| 电与磁的关系 `electromagnetics` | `33b90660c1b843e6` | 交流式发电机设计 |
| 电与磁的关系 `electromagnetics` | `deac752e9d6c4f95` | 小型马达设计，归[伺服控制](circuits-and-electrolysis.md#伺服控制) |
| 钢铁冶炼 `crucible` | `6e6cf95ee4324e31` | 燃烧室设计 |

只投入过材料或点数的队伍得到对应的想法。已经完成的队伍直接得到成果，并保留后续旧研究的资格。低压线圈、低压接线器和三种蓄电池保持公开。

## 自动检查

`MainlineContentGameTests`（命名空间 `frostedresearch_mainline_content`）读取整合包的正式定义，检查两种想法来源、临时配方的开放与收回、试制判定、永久权限和旧档的三种进度，再按标注尺寸把剖面图画一遍。运行方法见[测试说明](../../src/gametest/README.md#想法活性与引导强化回归)。

转速、发电量、炉温和升温时间在装有整个整合包的客户端里测得，材料和前置用指令给出。

[项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/) · [图纸](../../../TheWinterRescue/kubejs/data/the_winter_rescue/drafting/alternator_section.json) · [动力合成器配方](../../../TheWinterRescue/kubejs/server_scripts/src/recipes_types/create/mechanical_crafting.js) · [工作台配方](../../../TheWinterRescue/kubejs/server_scripts/src/recipes/shaped/change.js)
