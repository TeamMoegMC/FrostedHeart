# 出行、牧养与动态结构

- 状态｜现行定义
- 最后核对｜2026-12-28
- 范围｜《冬季救援》八项支线研究的想法、做法和判定：毛皮大衣、培养箱、蒸汽培养箱、加热背心、桑拿、高级保温杯、动物笼、动态结构，以及它们的旧档承接
- 代码锚点｜`the_winter_rescue:fur_clothing`、`the_winter_rescue:incubator`、`the_winter_rescue:steam_incubator`、`the_winter_rescue:heating_vest`、`the_winter_rescue:sauna`、`the_winter_rescue:advanced_thermos`、`the_winter_rescue:animal_cage`、`the_winter_rescue:moving_structures`、`CarriedItemObservationFields`、`ItemRetrieval.registerField`、`KnowledgeBehaviorBridge.coldAfterCopper`

这八项都不在主线上，没有别的研究等着它们。

| 研究 | 想法 | 什么时候想到 | 要先学会 | 可以联络的两条观察 |
|---|---|---|---|---|
| 毛皮大衣 | 它们怎么不冷？ | 拿到狼皮、狐狸皮或北极熊皮 | 无 | 三种皮子之一、一件粗糙的夹克 |
| 培养箱 | 捂在手里的菌床 | 拿到蘑菇菌床 | 植物耐寒谱 | 蘑菇菌床、生石灰 |
| 蒸汽培养箱 | 石灰又见底了 | 学会最后一项前置 | 培养箱设计、二级能量塔搭建 | 培养箱、输热管 |
| 加热背心 | 把塔穿在身上 | 冻得发抖，同时已经有铜 | 蒸汽充气机设计、燃烧室设计 | 蒸汽瓶、皮革 |
| 桑拿 | 漏了一回汽 | 学会最后一项前置 | 加热背心设计、蒸汽加热器搭建 | 加热背心、蒸汽加热器 |
| 高级保温杯 | 一背包杯子 | 拿到铝板 | 保温杯设计、电解槽设计 | 保温杯、铝板 |
| 动物笼 | 绳子那头 | 拿到拴绳 | 燃烧室设计 | 拴绳、一只野鸡、野羊、野牛或野猪 |
| 动态结构 | 推得动一堵墙吗？ | 学会最后一项前置 | 青铜蒸汽引擎设计 | 活塞、青铜蒸汽引擎 |

「拿到」是捡起来，或者从箱子、机器和工作台里取出来（`frostedresearch:item_obtained`）。「冻得发抖」是 `frostedheart:cold_after_copper`：生存模式下核心体温低于 36.5°C，或双手冷过头，并且拿到过铜。

## 做法

每项研究两步。先在绘图台做一道题，通过后配方借给本队；再真的做一件、用一次，检视它就能定稿。放弃研究会收回配方，想法还在。

| 研究 | 绘图台 | 借出的配方 | 检视什么 |
|---|---|---|---|
| 毛皮大衣 | 填满的拼图 | 狼、狐狸、北极熊三种皮的帽子、夹克、裤子、袜子、手套，共 15 条 | 任意一件毛皮衣物，周围不高于 −15°C |
| 培养箱 | 用完零件的拼图 | `…/incubator` | 运转中的培养箱，`lit=true` |
| 蒸汽培养箱 | 演算 3 级 | `…/heat_incubator` | 运转中的蒸汽培养箱，`lit=true` |
| 加热背心 | 图纸 `heating_vest` | `…/heater_vest` | 有蒸汽的背心，周围不高于 −15°C |
| 桑拿 | 演算 4 级 | `…/sauna_vent` | 冒汽的桑拿排气口，`lit=true` |
| 高级保温杯 | 用完零件的拼图 | `…/advanced_thermos` | 装了东西的高级保温杯 |
| 动物笼 | 填满的拼图 | `…/cage` | 关着动物的笼子 |
| 动态结构 | 图纸 `scissor_lift` | 强力胶、发条轴承、起重机取物器、起重机杆、动力活塞、粘性动力活塞、活塞杆，共 7 条 | 伸出去停住的动力活塞，`state=extended` |

`…` 是 `the_winter_rescue:research`。动态结构里起重机杆和活塞杆用整合包的配方，另外五条是 `create:crafting/kinetics/` 下的原配方。

兽皮、干草、兔毛和羊毛衣物，以及所有内衬，都不用研究。

## 容易卡住的地方

- 野外平时 −10°C，毛皮大衣和加热背心的试用要等寒潮。
- 检视穿在身上的衣服：打开物品栏，把鼠标放在那件衣服上，长按检视键。
- 背心在蒸汽充气机里灌满。右键放进去，再右键取出来。满背心存 30000 份蒸汽。
- 培养箱开工时外面看不出来，打开界面能看到生石灰上头冒热气。蒸汽培养箱的两侧会透出火光。
- 蒸汽培养箱的供热口在背面，是块铁色的接口。
- 桑拿房用木板搭：地板离排气口最远 5 格，墙高 3 格，天花板和墙顶齐平。天花板再高一格就不冒汽。墙上可以装门，顶上可以装活板门。每 200 刻检查一次。
- 笼子装得下野鸡和幼崽，装不下成年的牛羊和野猪。

## 物品的观察内容

检视物品时多记两项，由 `CarriedItemObservationFields` 登记：

| 字段 | 物品 | 值 |
|---|---|---|
| `item.steam_charge` | 加热背心 | `filled` 还有蒸汽，`empty` 没有了 |
| `item.caged_animal` | `supplementaries:cage` | 笼子里动物的实体 ID，空笼是 `none` |

札记把它们写成一句话，例如「里面还有蒸汽。」「里面关着一只野鸡。」装了液体的容器写「里面装着东西。」，伸出去的活塞写「活塞杆伸在外面。」

穿着的背心一直在耗汽，物品数据每刻都变。检视只在物品换了种类或数量时中断，见[观察与研究笔记](observations-and-notes.md)。

## 旧研究

| 旧研究 | 旧效果 | 新成果 |
|---|---|---|
| 内衬保暖 `lining_upgrade` | 三种皮的 15 项 | 毛皮大衣设计 |
| 进阶真菌养殖 `incubator` | `9fd1d3f9fcde4f04` | 培养箱设计 |
| 改进培养箱 `heat_incubator` | `c2e507a8822b40d2` | 蒸汽培养箱设计 |
| 加热背心 `heating_vest` | `eede9e221b03433f` | 加热背心设计 |
| 桑拿适配性 `sauna_vent` | `aa6927e4f2164989` | 桑拿排气口设计 |
| 进阶隔热容器 `thermos_T2` | `2859cb96ccf842e2` | 高级保温杯设计 |
| 动物笼子 `animal_cage` | `5acc6356a60b4822` | 动物笼设计 |
| 运动结构设计 `create_structure` | 7 项 | 动态结构设计 |

合成一项的旧效果领过任意一条，就得到整项设计。只投入过材料的队伍得到想法。「羊毛大衣」`wool_armor` 的 6 条配方已经公开，不需要新成果。

## 自动检查

- `SurvivalGearGameTests`（命名空间 `frostedresearch_survival_gear`）检查想法来源、联络、借出和收回、每项试用认什么和不认什么、旧档承接，以及两张图纸能不能照尺寸画完。
- `CarriedItemObservationGameTests`（命名空间 `frostedheart_knowledge_views`）检查背心和笼子写下的内容。

2026-12-28 在装有整个整合包的客户端里走完八项研究。前置研究、材料和低温用指令给出，绘图台的题、合成、充气、进屋蒸桑拿、装水、抓野鸡和推墙都用鼠标键盘操作。

[项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/) · [基础隔热容器](thermos.md) · [作物温度研究](crop-temperature-research.md) · [玩家体温](../climate/player-temperature.md)
