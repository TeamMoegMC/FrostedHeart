# 简易高炉与正式高炉接续

- Status: Current
- Last verified: `2026-12-11`
- Scope: 《冬季救援》的简易高炉想法、方块设计、单方块试烧、正式高炉砖和高炉成形权限。
- Anchors: [正式项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/blast_furnace.json)、[试烧方块](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/BlastTrialBlock.java)、[正式高炉砖配方](../../../TheWinterRescue/kubejs/server_scripts/src/recipes/shaped/change.js)、[T2 任务书](../../../TheWinterRescue/config/ftbquests/quests/chapters/t2.snbt)。

## 玩家路线

**想法有两个入口。** 非创造玩家挖掉 `charcoal_pit:bloom` 方块时，基础概率为 3%。已掌握木炭或焦煤物品观察时增加 2 个百分点；已观察普通/高耐火砖，或已完成 `the_winter_rescue:controlled_refractory_production` 时增加 5 个百分点。两组辅助各自只计一次，所以概率为 3%、5%、8% 或 10%。主动联络需要铁锭观察与 `the_winter_rescue:iron_bloomery_design` 成果；木炭和焦煤观察只降低联络难度。

**开题要求想法与 `the_winter_rescue:mechanical_mixer_design`。** T2 任务书里的 4 块普通耐火砖、镍锭和 27 块高炉砖是任务书依赖，不复制成研究开题的硬前置。完成 `frostedresearch:nesting_fill` 方块拼图后，玩家进入试烧阶段。

**制造阶段按队伍当前知识选择样机。**

| 已有知识 | 可用样机配方 |
|---|---|
| 没有普通耐火砖想法或成果 | `the_winter_rescue:research/sandy_blast_trial` |
| 有想法、未完成普通耐火砖研究 | 两种样机都不可用；先完成 `the_winter_rescue:refractory_brick` |
| 已完成普通耐火砖研究 | `the_winter_rescue:research/refractory_blast_trial` |

两份配方都把一批正式高炉砖的用料做成一台单方块样机：1 个普通耐火砖方块或砂砖方块、4 份砂浆、4 块 `twr:plates/high_temp` 板材。知识变化会在配方权限读取时重新判断，不冻结在拼图阶段。

**试烧沿用正式高炉的输入和燃料。** 玩家先手持铁锭右键装料，再手持一组同种高炉燃料右键点火。样机一次扣除足以覆盖正式配方时长 2 倍的燃料。砂质样机运行正式配方时长的一半后碎裂，返还铁锭并留下可观察的碎炉。耐火样机运行正式配方时长的 1.5 倍后完成一炉，产出原配方的铸铁和矿渣，并记入本队本轮的试烧任务。两种样机都只运行一炉。

观察、检视或用手持碎炉右键绘图台都会取得 `the_winter_rescue:refractory_firing` 想法。耐火样机完成后，玩家回绘图台定稿，同时取得：

- `the_winter_rescue:blast_brick_design`：正式高炉砖配方和碎样机回收配方。
- `the_winter_rescue:blast_furnace_construction`：`immersiveengineering:multiblocks/blast_furnace` 成形权限。

## 高炉砖与首炉铸铁

正式配方每批产出 4 块高炉砖。试烧完成的耐火样机可用 `the_winter_rescue:research/recover_blast_bricks` 回收 4 块，因此再制作 6 批共得到 28 块。T2 任务书要求先持有 27 块，再搭成实心 3×3×3 炉体并用工程师锤成形；多出的 1 块留作容错。

第一块铸铁在耐火样机试烧时即可取得。T2 的铸铁任务排在 27 块高炉砖之后，检查持有一锭铸铁，样机所得也可交验。任务文案同时引导玩家用建成的正式炉试炼一炉。任务书的二级能量塔节点依赖一级能量塔任务和铸铁任务。研究系统里的 `generator_T2` 要求 `generator_T1`、`steam_powerd` 和旧 `blast_furnace` 完成资格。

## 旧档与边界

旧 `blast_furnace` 已完成的队伍承接两项新成果和旧完成信用。旧配方效果 `7a59b074753747e6` 对应高炉砖设计，旧多方块效果 `8a9d01be7d574eaa` 对应高炉成形权限。只有部分旧投入的队伍取得新想法，原投入与线索记录保留，按新条件重新开题。

本次验证覆盖 Java 17 编译、`frostedresearch_m2` 行为概率与样机材料门槛测试、`frostedresearch_guidance` 对真实 TWR 知识目录的结构和活性检查，以及 alternatives 加成和碎裂样机授予想法测试。尚未完成正式包客户端中的模型外观、观察交互和完整生存材料流程验收。
