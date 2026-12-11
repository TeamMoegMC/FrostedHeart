# 简易高炉研究翻新

- 时间 2026-12-10 00:25:52 +08:00
- 作者 OpenAI Codex
- 范围 FrostedHeart 试烧方块和知识条件；TheWinterRescue 简易高炉数据、配方、语言与 T2 任务提示

## 决策与实现

简易高炉由两条想法入口推进：挖掉 `charcoal_pit:bloom` 时按 3% 基础概率判定，木炭/焦煤观察加 2 个百分点，普通耐火砖观察或控温耐火砖成果加 5 个百分点；主动联络使用铁锭观察与冶铁炉设计，木炭/焦煤观察作为辅助。`IdeaAcquisition.WeightedBonus` 新增 `alternatives`，同一加成的多个替代条件只计一次。

项目保留 `the_winter_rescue:mechanical_mixer_design` 开题硬前置。方块拼图完成后，没有耐火砖知识时开放砂质样机；已有想法但未完成普通耐火砖研究时两种样机都不开放；完成研究后开放耐火砖样机。配方权限随当前队伍知识重新判断，不冻结在拼图阶段。

`BlastTrialBlock` 实现单方块、单炉试烧。两份样机配方各消耗 1 个砖方块、4 份砂浆和 4 块高温板材；装料使用铁锭，点火要求一份覆盖配方时长 2 倍的燃料。砂质样机运行正式时长的一半后碎裂、返还铁锭，并在观察、检视或提交时授予普通耐火砖想法；耐火样机运行正式时长的 1.5 倍后完成一炉，产出原配方产物和矿渣，记录当前 run 的试烧任务。两种样机均不能继续生产。

绘图台定稿分别授予 `the_winter_rescue:blast_brick_design` 与 `the_winter_rescue:blast_furnace_construction`。试烧完成的样机可回收 4 块正式高炉砖；正式配方再做 6 批共得到 28 块，满足任务书持有 27 块的检查。T2 文案说明试烧样机提供首批 4 块，并要求正式炉建成后再炼一锭铸铁交验。

旧 `blast_furnace` 的两项效果分别映射为高炉砖设计和高炉搭建权限，部分投入只授予新想法。`generator_T2`、`simple_machines` 继续读取旧完成信用。

## 验证

- JDK 17：`compileJava`、`compileGameTestJava` 成功。
- `frostedresearch_m2` 最终 18 项 Forge GameTest 通过，覆盖实际手持碎样机右键绘图台；日志为 `build/blast-m2-final.log`。
- 引导测试新增对工作区同级 TWR 知识目录的默认查找；单独复跑 4 项通过，日志 `build/twr-blast-data-gametest.log` 记录实际路径为 `D:\games\minecraft\Project TWR\TheWinterRescue\kubejs\data\the_winter_rescue\frostedresearch\knowledge`，并检查了新增简易高炉想法、项目、联络和两项成果。
- 新增 `weightedBonusAlternativesAddOnlyOnce`，验证同一替代组命中多个条件仍只加一次概率。
- 新增简易高炉专项测试，验证知识变化时砂质/耐火样机配方的开合，以及碎裂样机只授予一次普通耐火砖想法。

## 文档影响

新增 [简易高炉正式路线](../docs/knowledge/blast-furnace.md)，更新知识目录、材料混合、普通耐火砖、定义说明和旧研究处置。正式包客户端中的模型旋转/外观、实际观察提交和完整生存材料流程仍未验收。
