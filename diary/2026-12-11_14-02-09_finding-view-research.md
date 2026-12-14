# 信息视野研究：观察字段贡献者、作物温度、食物营养与红外半径

- 时间：2026-12-11 14:02:09 -06:00
- 作者：Claude（Opus 5.5）
- 关联：[设计稿第二版](../plans/2026-12-10_10-52-20_finding-view-research-design.md) · [观察字段贡献者](../docs/knowledge/observations-and-notes.md#观察字段贡献者) · [作物温度研究](../docs/knowledge/crop-temperature-research.md) · [食物营养研究](../docs/knowledge/nutrition-research.md) · [红外半径研究](../docs/knowledge/infrared-research.md)

## 变更摘要

1. **观察字段贡献者。** 新增 `ObservationContributors`，方块和实体观察在采样末尾调用已注册的贡献者，由它们写 `context.*`/`field.*` 字段。每个贡献者单独缓冲，失败时一个字段也不留，只记一次日志。`ObservationPresentation` 的整数不再带小数，字符串值有 `<字段键>.<值>` 语言键时显示翻译。
2. **多方块与城镇建筑字段。** `MultiblockObservationFields` 从成形方块反查 IE 多方块唯一名，并记归属关系；能量塔另记运行状态、温度/范围等级和半径。`TownBuildingObservationFields` 给城镇建筑核心记类型、归属、能否工作、有效室温和住户/容量，住宅另记营养不良住户数和最低营养。两项营养字段不显示，以保留营养视野的锁定。两个贡献者在 `FHMain.setup` 注册。
3. **TWR 研究内容**，写在 TWR 实例，未提交：
   - 作物耐寒 → 植物耐寒谱两档，第二档产出土壤温度计 Design，承接旧研究 `soil_thermometer`。`new.js` 给它固定配方 ID `the_winter_rescue:research/soil_thermometer`。
   - 寒冬膳食一档，可联络开题，也可观察本队营养不良的住宅开题，必需「居民试吃」协作。
   - 热源测绘 → 暖区勘测 → 热工诊断三档，第二档要观察本队燃烧中的一级塔，第三档要观察两座有供暖的住宅。
   - 每个项目都有消耗材料的计时实验；后两档另需研究员（学历 1/2）和必需协作。
   - 新增研究标签 7 个，中英文语言键 101 个。
4. **测试工具。** `TwrKnowledgeFixtures` 抽出 TWR 夹具的读取、校验、活性检查和安装还原，`WeatherForecastResearchGameTests` 改用它。`assumeKnown` 只扩大活性检查的起点：最初的写法把它们当作初始知识发给新队伍，红外流程测试因此提前拿到了第二档想法，已改正。

## 验证

- `./gradlew --offline compileJava compileGametestJava` 通过。
- `frostedheart_knowledge_views,frostedresearch_observation` 共 24 项全部通过。首轮有两项失败，均为测试本身的问题：
  - 一是住宅测试里 `TeamTown.addResident` 已自动分配住房，测试又手动入住一次。
  - 二是上面说的 `assumeKnown`。
- 回归跑 `frostedheart_town_ui`、`frostedheart_town_view` 与 18 个 `frostedresearch_*` 命名空间，共 139 项，137 项通过。
  - `TrialKilnGameTests.sampleSubmissionBindsRunTeamAndRequirementAndRoundTrips` 断言 `SCHEMA_VERSION == 5`，源码自 2026-10-19 起为 6，与本轮无关，未改。
  - `TownViewSyncGameTests.savedTownKeepsItsRoadLinks` 在 73 分钟长跑接近结束时没等到后台道路扫描（上限 200 tick）。单独重跑 `frostedheart_town_view,frostedresearch`，24 项全部通过，包括这一项。
  - 未跑 `frostedresearch_offline`、`frostedresearch_offline_restart`、`frostedresearch_run_load`。
- 夹具与 TWR 原文件逐字节比对，41 个文件一致。
- 实机（桥接客户端，新建平坦世界 `run/saves/finding-views-1211`，装入 TWR 研究数据包，截图在 `build/finding-view-validation/`）：
  - 观察燃烧中的一级塔和接上蒸汽的住宅，记录窗口显示新字段，营养字段不显示。
  - 作物、营养、红外三类视野的锁定与解锁都正确，红外半径依次为 8、16、32、64 格。
  - 作物耐寒和热源测绘都跑完开题、证据与实验，演算用命令代替。
  - 学会一级塔成形权限后出现暖区勘测想法。
  - 观察需要长按观察键，桥接客户端本身做不到。本次在草稿区另写一个启动脚本，挂上 GameTest 的按键钩子，仓库代码没动。
  - 发现的问题记在[设计稿](../plans/2026-12-10_10-52-20_finding-view-research-design.md)第 6 节。
  - 室内温度和供暖半径两个字段名补上了单位（°C、格）。重开测试世界复看过：显示「室内温度（°C）：14.0」，接上蒸汽的住宅显示「当时有蒸汽供暖。」。
- 按实机发现修改，项目所有者确认后改：
  - **暖区勘测的证据改为三点梯度。** 塔旁 6 格内、8–16 格、24 格以外各一处，`compare temperature gt` 要求一处比一处冷；实验「定点测温」去掉了 ≥5 °C 的场地要求。
  - **热源测绘的冷热两处至少相隔 4 格**（`distance gte 4`）。
  - **城镇建筑核心的 `lit` 改写成蒸汽供暖。** 记录窗口原来写「当时正燃着火。」。
  - **研究文案的「篝火」统一为「营火」。**
  - 实验台标签要求轮流显示全部成员，项目所有者确认不算问题，未改。
- **研究文案筛查重写（TWR 实例，131 条）。** 范围是三条视野研究线，以及天气预报研究里带分号的 3 条。
  - 去掉全部分号，去掉「人·天」「满工日」「运行时」「住宅核心」这类说法。
  - 实验与演算阶段的说明不再重复研究页已列出的场地、材料和协作数字，只讲怎么做和容易做错的地方。证据阶段没有别处显示门槛，保留温度和距离。
  - 改正两处事实：土壤温度计是拿在手里用，不是戴上。「红外视图」统一为模组里的「红外视野」。
- 未覆盖：
  - 营养证据只在 GameTest 里测到缺油脂时不成立；炖锅实验与试吃取料没有实机跑。
  - 土壤温度计配方的存在性只能在整合包里核对。
  - 两项研究的演算小游戏没有实际玩。
- 农夫任务章节提交土壤温度计的任务，新档玩家现在要先做完植物耐寒谱。
