# 红外半径研究

- 状态 `Current`
- 核对日期 `2026-12-28`（按 TWR 数据与 `InfraredViewResearchGameTests`、`ObservationFieldGameTests` 核对，三档都在整合包客户端里从想法做到完成）
- 范围为 TWR 的热源测绘 → 暖区勘测 → 热工诊断三档研究，以及它们用到的能量塔与住宅观察字段。
- 源码锚点为 `KnowledgeViews#infraredScanRadius`、`InfraredViewRenderer`、`MultiblockObservationFields` 与 `TownBuildingObservationFields`。

红外视野的扫描半径由三个 Finding 的视野决定：`the_winter_rescue:heat_mapping` 给 `frostedheart:infrared_view/tier_1`，`heat_field_survey` 给 `tier_2`，`thermal_diagnostics` 给 `tier_3`。默认半径依次为 8（一个都没有）、16、32、64 格，可在服务端配置的 `Infrared View` 段调整；视野本身见[红外视野](../climate/infrared-view.md)。研究页的成果卡片依次显示营火、一级能量塔核心和热管（成果定义的 `icon`）。

1. **热源测绘（单人可做）。** 观察一处 25°C 以上的方块，必定得到想法「火能暖多远」。项目分三阶段：
   - 证据「温度梯度」：一处 ≥25°C，离它 4 到 16 格另一处 ≤−10°C。至少相隔 4 格，免得把同一堆营火点燃前的读数当成冷处。
   - 实验「测温布点」：7×7×5 场地，场内有营火，6000 tick。完成时耗原木×16；体温计×1 用完返还。
   - 演算 2 局，每局 4 张罗马数字牌。
2. **暖区勘测。** 想法「走到哪儿算出界」在同时掌握热源测绘与一级能量塔成形权限（`generator_t1_construction`）时出现；学会其中后一个时立即出现，早于定义的队伍在下一次观察时补得。项目分三阶段：
   - 证据「暖区边界」：一条本队正在燃烧的一级或二级能量塔观察（`context.generator eq burning`、`context.multiblock_owner eq own`），再由近到远三处方块观察：塔旁 6 格内、离塔 8 到 16 格、离塔 24 格以外各一处，要一处比一处冷（`compare temperature gt`）。只比冷暖、不设温度门槛，所以在任何气候下都能做；但天气会变，最好一次测完。两级塔的成形方块分别为 `frostedheart:generator_t1`、`frostedheart:generator_t2`，瞄准塔的任何部位都能观察。
   - 实验「定点测温」：9×9×6 场地，场内含成形塔的部件（`#the_winter_rescue:heat_towers`），1 名学历 1 的研究员守着，24000 tick（只在工作时段推进）。完成时耗纸×8，体温计返还。
   - 演算 2 局，每局 5 张罗马数字牌，外加必需的居民协作：2 人 × 2 天，学历 1，每个满工日取纸×2。
3. **热工诊断。** 想法「热气去哪儿了」在同时掌握暖区勘测与[流体运输](fluid-transport.md)的动力泵设计（`mechanical_pump_design`）时出现。项目分三阶段：
   - 证据「全镇热况」：两座有蒸汽供暖的住宅（`context.town_building eq house`、`block_state.lit eq true`、`field.town_temperature gte 10`），相距至少 48 格，另有户外一处 ≤−25°C。住宅字段只在观察核心方块时出现。
   - 实验「热网巡检」：11×11×6 封闭场地，不低于 10°C，场内有 8 段 `create:fluid_pipe`，2 名学历 2 的研究员，48000 tick。完成时耗铜板×8、纸×16。
   - 演算 4 局，每局 5 张罗马数字牌，外加必需的居民协作：2 人 × 3 天，学历 2，每个满工日取纸×2。

能量塔与住宅的观察字段见[观察字段贡献者](observations-and-notes.md#观察字段贡献者)。

参见[第一档项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/heat_mapping.json)、[第二档项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/heat_field_survey.json)与[第三档项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/thermal_diagnostics.json)。`src/gametest/resources/twr-infrared-fixtures` 是这些定义的逐字副本，另带一级塔与动力泵两个前置成果的定义；活性检查把它们当作可达，流程测试则照常不给。修改 TWR 数据时同步更新，`./gradlew runGameTestServer -PgameTestNamespaces=frostedheart_knowledge_views` 会校验加载、可达性和整条研究链。

2026-12-28 在整合包客户端的一座小镇里把三档连着做完：测温布点、定点测温、两名研究员值守四个多工作日的热网巡检和研究所协作都等足了时间。场地温度只在开工时检查，寒潮里大厅低于 −18°C 开不了工，寒潮过去后回到 16°C 才开始；之后再来寒潮也不会打断。

2026-12-11 已在开发客户端里实机看过几项：燃烧中的塔与接上蒸汽住宅的观察字段，8、16、32、64 格半径，以及热源测绘的开题与实验。

暖区勘测最初要求「塔旁 19 格内 ≥5 °C、塔外 ≤−15 °C」，实验场地也要 ≥5 °C，实测在 TWR 气候下做不到：环境 −10 °C、一级塔等级 1 时，塔边 4.5 格的地面才 4.4 °C，13 格 0.7 °C，20 格就回到环境温度，TWR 冬季更冷。所以证据改为上面的三点梯度，实验去掉温度要求。

热源测绘最初只限制「16 格内」，可以用同一堆营火点燃前后的两次读数凑成，所以加了至少相隔 4 格的条件。

详情见[设计稿](../../plans/2026-12-10_10-52-20_finding-view-research-design.md)第 6 节。
