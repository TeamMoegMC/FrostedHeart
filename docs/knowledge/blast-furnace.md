# 简易高炉与正式高炉接续

- Status: Current
- Last verified: `2026-12-28`（在整合包客户端里照本页走过一遍，耐火样机那条路。细节按 2026-12-12 的源码核对）
- Scope: 《冬季救援》的简易高炉想法、方块设计、单方块试烧、正式高炉砖和高炉成形权限。
- Anchors: [正式项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/blast_furnace.json)、[试烧方块](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/BlastTrialBlock.java)、[正式高炉砖配方](../../../TheWinterRescue/kubejs/server_scripts/src/recipes/shaped/change.js)、[T2 任务书](../../../TheWinterRescue/config/ftbquests/quests/chapters/t2.snbt)。

## 玩家路线

**想法有两个入口。** 非创造玩家挖掉 `charcoal_pit:bloom` 方块时，基础概率为 3%。已掌握木炭或焦煤物品观察时增加 2 个百分点；已观察普通/高耐火砖，或已完成 `the_winter_rescue:controlled_refractory_production` 时增加 5 个百分点。两组辅助各自只计一次，所以概率为 3%、5%、8% 或 10%。主动联络需要铁锭观察与 `the_winter_rescue:iron_bloomery_design` 成果；木炭和焦煤观察只降低联络难度。

**开题要求想法与 `the_winter_rescue:mechanical_mixer_design`。** T2 任务书里的 4 块普通耐火砖、镍锭和 27 块高炉砖是任务书依赖，不复制成研究开题的硬前置。完成 `frostedresearch:nesting_fill` 方块拼图后，玩家进入试烧阶段。

**制造阶段按队伍当前知识选择样机。**

试烧任务随队伍知识更新。第一次试烧只提示制作砂质样机、点火和观察炉体。掌握普通耐火砖的烧制后，任务改为用耐火样机炼出铸铁。

| 已有知识 | 可用样机配方 |
|---|---|
| 没有普通耐火砖想法或成果 | `the_winter_rescue:research/sandy_blast_trial` |
| 有想法、未完成普通耐火砖研究 | 两种样机都不可用；先完成 `the_winter_rescue:refractory_brick` |
| 已完成普通耐火砖研究 | `the_winter_rescue:research/refractory_blast_trial` |

两份配方都把一批正式高炉砖的用料做成一台单方块样机：1 个普通耐火砖方块或砂砖方块、4 份砂浆、4 块 `twr:plates/high_temp` 板材。知识变化会在配方权限读取时重新判断，不冻结在拼图阶段。

**每台样机试烧一炉。** 玩家先手持一枚铁锭右键装料，再手持足量的同种高炉燃料右键点火。两种样机都需要合计至少 1,200 游戏刻的燃料，份数按 IE 的高炉燃料燃烧时长换算。砂质样机烧 300 游戏刻后碎裂，返还铁锭并留下碎炉。耐火样机烧 900 游戏刻后完成一炉，产出一锭铸铁和一份矿渣，并记入本队本轮的试烧任务。时间和产物固定在 `BlastTrialBlock`。烧着的样机顶上冒烟、冒火星，有噼啪声，从哪一面看都知道它在烧。

观察炉体、检视碎炉物品或手持碎炉右键绘图台，都可取得 `the_winter_rescue:refractory_firing` 想法。队伍有想法但还未掌握烧制成果时，研究页显示「等待研究成果」，提示去完成「普通耐火砖」。成果入档后，原来的高炉研究恢复显示耐火样机试烧任务。耐火样机完成后，玩家回绘图台定稿，同时取得：

- `the_winter_rescue:blast_brick_design`：正式高炉砖配方和碎样机回收配方。
- `the_winter_rescue:blast_furnace_construction`：`immersiveengineering:multiblocks/blast_furnace` 成形权限。

## 在实验台托管试烧

进入试烧阶段后，可以在实验台选中任务，在以实验台为中心的 5×5、竖直 5 格实验空间布置样机。点「授权本轮实验」后，研究所安排一名研究员，使用实验位上已有的合适样机，或从镇仓领一台成品摆好。玩家先用临时配方制作样机。镇仓里的铁锭和燃料供研究员装炉，缺料时实验台会显示所缺材料。

玩家可以在实验台开始手动试烧，或从研究员手中接手同一炉。手持铁锭和燃料右键样机即可操作。接手、交还和区块卸载均沿用同一炉的装料和进度。授权后，研究员在岗时可以在区块卸载期间推进。炉体和产物在场地重新加载时落地。

点火前按队伍当前知识判断样机。若备料期间材料要求变了，结束旧授权并归还未用的库存，现场已摆好的样机由玩家处理。点过火的这炉照常烧完。砂炉碎裂后检查现场碎炉，回到同一个研究继续耐火样机试烧。 [实验台多设备操作](experiment-table.md#多设备实验和操作权)

## 高炉砖与首炉铸铁

正式配方每批产出 4 块高炉砖。试烧完成的耐火样机可用 `the_winter_rescue:research/recover_blast_bricks` 回收 4 块，因此再制作 6 批共得到 28 块。T2 任务书要求先持有 27 块，再搭成实心 3×3×3 炉体并用工程师锤成形；多出的 1 块留作容错。

第一块铸铁在耐火样机试烧时即可取得。T2 的铸铁任务排在 27 块高炉砖之后，检查持有一锭铸铁，样机所得也可交验。任务文案同时引导玩家用建成的正式炉试炼一炉。任务书的二级能量塔节点依赖一级能量塔任务和铸铁任务。[蒸汽能量塔](generator-t2.md)开题要求一级塔、普通耐火砖与简易高炉的对应成果。

## 旧档与边界

旧 `blast_furnace` 已完成的队伍承接两项新成果和旧完成信用。旧配方效果 `7a59b074753747e6` 对应高炉砖设计，旧多方块效果 `8a9d01be7d574eaa` 对应高炉成形权限。只有部分旧投入的队伍取得新想法，原投入与线索记录保留，按新条件重新开题。

本次验证覆盖 Java 17 编译、`frostedresearch_m2` 行为概率与样机材料门槛测试、`frostedresearch_guidance` 对真实 TWR 知识目录的结构和活性检查，以及 alternatives 加成和碎裂样机授予想法测试。尚未完成正式包客户端中的模型外观、观察交互和完整生存材料流程验收。
