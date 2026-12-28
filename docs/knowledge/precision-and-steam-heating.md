# 精密构件与蒸汽加热器

- 状态｜现行定义
- 最后核对｜2026-12-28
- 范围｜《冬季救援》精密构件、蒸汽加热器两项研究的想法、做法、判定和旧档承接，以及二级能量塔带加热器要多少蒸汽
- 代码锚点｜`the_winter_rescue:precision_mechanism`、`the_winter_rescue:steam_heater`、`frostedheart:multiblocks/heat_radiator`、`StageDefinition.completionMultiblocks`、`RadiatorLogic`、`T2GeneratorLogic.tickLiquid`、`LegacyResearchBridge`

| 研究 | 想法 | 要先学会 | 可以联络的两条观察 | 成果 |
|---|---|---|---|---|
| 精密构件 | 差之毫厘 | 机械手设计 | 机械手、黄铜板 | 精密构件设计、转速控制器设计 |
| 蒸汽加热器 | 一座「假」能量塔 | 输热管设计 | 铸铁蒸汽锅炉、输热管 | 蒸汽加热器搭建 |

学会前置设计时直接得到想法，也可以到绘图台联络两条观察。机械手、锅炉和输热管要检视已经放下的方块。

## 精密构件

1. 在绘图台把零件全部装进凹槽（`frostedresearch:nesting_pack`），可以留空。
2. 在封闭的 5×5×5 实验室里，四张实验桌分别放 1 块黄铜板、1 个电子管、1 根传动杆和 2 个齿轮，用料和工作台配方相同。青铜、铸铁和钢的齿轮都行。200 游戏刻后取走一个 `create:precision_mechanism`。
3. 回绘图台定稿，永久开放 `the_winter_rescue:research/precision_mechanism` 和 `the_winter_rescue:mechanical_crafting/rotation_speed_controller`。

第一个由实验室交付，所以研究期间不临时开放配方。转速控制器用 11 台动力合成器做，材料里就有一个精密构件。土壤温度计、动力臂和可编程逻辑控制器也要用精密构件。

精密构件另有一条流水线配方，从锯黄铜板开始。研究锁管不到流水线配方，它没有上锁。

## 蒸汽加热器

1. 在绘图台赢一局 3 级数字演算（`calculation`，`level: 3`）。通过后临时允许搭建 `frostedheart:multiblocks/heat_radiator`，放弃研究时收回，已经搭好的加热器照常工作。
2. 底下放一台铸铁蒸汽锅炉，上面叠两块康铜板金属，用工程师锤敲底部。
3. 趁它还凉检视一次，再用输热管接到二级能量塔。顶上冒出白汽后再检视一次。
4. 回绘图台整理证据，然后定稿，永久得到搭建权限。

判定要同一台加热器的两条观察：都是本队搭的，一条没有供暖、一条正在供暖，两处相距不超过 4 格，后一条的温度更高。塔的暖圈里温度已经由塔决定，加热器在那里点着也不会更暖，这样的一对不算，所以要搭在暖圈外面。

### 塔要喂多少蒸汽

二级能量塔的加热器用的是塔里的蒸汽等级，不是燃料。塔每个游戏刻吃 144 mB 蒸汽（`T2GeneratorLogic.tickLiquid`），罐里不够时把剩下的吃完，停 40 刻再试。只有 `forge:steam` 能灌进去。

| 锅炉 | 产汽 |
|---|---|
| 青铜 | 12 mB/刻 |
| 铸铁 | 24 mB/刻 |
| 钢 | 48 mB/刻 |

- 三台铸铁蒸汽锅炉喂不动塔，蒸汽等级一直是 0。
- 四台时等级大约每 9 秒涨 1%，六台时每 3 秒涨 1%。
- 等级到 14% 左右，加热器断断续续地热；到 25% 以上才一直热。
- 每台铸铁锅炉每刻用 2 mB 水，一块木炭在铸铁燃烧室里烧 162 刻。

加热器每刻从管网里取 4 份热。发热量、暖圈和白汽的规则见[供暖与管网](../climate/heat-production-and-network.md#steam-radiator)。

## 旧研究

| 旧研究 | 旧效果 | 新成果 |
|---|---|---|
| 精密机构制作 `precision_mechanism` | `a342be80757547d6` | 精密构件设计 |
| 精密机构制作 `precision_mechanism` | `d0ec6c32ebb544e0` | 转速控制器设计 |
| 蒸汽辐射技术 `steam_heater` | `6931e12b7a594fea` | 蒸汽加热器搭建 |

只投入过材料或点数的队伍得到想法。旧「蒸汽辐射技术」附送的康铜板金属没领的，登录时补发。旧「研究效率提升」`mechanical_calculator` 移出主线，机械计算器的配方公开，任务改成可选。

## 自动检查

- `MainlineContentGameTests` 检查精密构件的想法、实验室交付、两份永久配方和旧档的三种进度。测试服不运行 KubeJS，配方和齿轮标签由测试代入。
- `MachineContentGameTests`（命名空间 `frostedresearch_machine_content`）检查加热器权限的借出、收回和保留，别的队伍用不到，旧档的三种进度。它还搭一台真的加热器，从冷到热检视两次，确认研究只接受同一台、本队的、变暖了的两条观察。

锅炉的产汽、蒸汽等级和两项研究的整个过程在装有整个整合包的客户端里走过，塔由手动成形、点火，前置、材料、锅炉和管道用指令给出。

[项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/) · [工作台配方](../../../TheWinterRescue/kubejs/server_scripts/src/recipes/shaped/new.js) · [动力合成器配方](../../../TheWinterRescue/kubejs/server_scripts/src/recipes_types/create/mechanical_crafting.js)
