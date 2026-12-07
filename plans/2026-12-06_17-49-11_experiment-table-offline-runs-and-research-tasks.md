# 实验台离线运行与统一实验任务

- Time: `2026-12-06 17:49:11 -06:00`
- Authors: `项目所有者（yuesha-yc）：方向与取舍；Claude（Anthropic Opus 5.5）：调查与方案`
- Status: `completed`。步骤 1、2 已实现；步骤 3 由项目所有者取消（2026-12-06），见结果。
- Scope: `frostedresearch` 实验台、实验桌与实验运行；城镇研究所的实验操作岗位；移除 `ExperimentWorkshop` 研究员委托；研究所与札记的实验任务清单。
- Related: [实验台现状](../docs/knowledge/experiment-table.md) · [实验台翻新与研究岗位](2026-11-30_23-44-06_experiment-table-renovation-research-posts.md) · [实验桌](2026-12-01_14-39-07_experiment-bench.md) · [统一研究实验委托](2026-12-06_23-29-00_unified-research-experiment-jobs.md)（本计划确认后由它标为 `superseded`） · [流体运输](../docs/knowledge/fluid-transport.md) · [研究所](../docs/town/town-model.md#24-研究所) · 提交 `c424c3444`

## 目标

实验只在真实的实验台上进行，研究所只提供研究员。世界交互和反馈集中在实验台、实验桌和场地上，延续[翻新计划](2026-11-30_23-44-06_experiment-table-renovation-research-posts.md)的原则：「实验必须以世界交互形式进行，除实验台外不应该有其他 UI」。在此之上满足项目所有者提出的三点：

1. 玩家开工后，实验按时间推进，不需要区块加载。开工前的摆放和检查仍要求区块加载。
2. 札记里开题后的全部实验任务列成一张清单，写明每项在哪张实验台、由谁在做。布置实验台、实验空间和所需物品是玩家的事，研究员只在玩家开工的实验上操作，不做自动化（见 D7）。
3. 除早期实验外，实验需要居民（研究员）才能进行。这由数据包逐条配置 `researchers` 实现，代码不设默认（见 D5）。

### 玩家看到的样子

1. 在札记开题后，研究所的清单里出现「组装动力锯 · 未安排」。
2. 玩家在实验室放好实验台和实验桌、摆上材料，在实验台选用这项任务并构建实验空间，方框变绿后开工。
3. 研究员上工时走进场地，台子上方显示「▶ 研究员 1/1 · 40%」；下班时显示「Ⅱ 下班 · 8:00 继续」。
4. 玩家离开去别处，札记和研究所里的进度照常走。
5. 完成时全队收到带坐标的完成消息。玩家回到实验室，桌上的材料已用掉、产物已放好，台子显示「✓ 离开期间已完成」。

## 现状核对

核对于 `research-261108` 的 `e77c3ae27`。

**两条执行路线。**

- 玩家路线：`ExperimentTableBlockEntity.tick` 每 `CHECK_INTERVAL`（20 刻）检查一次，`RUNNING` 时 `progress += 20`。`complete()` 结算知识、用掉实验桌上的材料、把产物放回桌上。
- 委托路线（`c424c3444`）：`ExperimentWorkshop`、`ExperimentWorkOrder`、`ExperimentConstructionReceipts`，由 `TownRuntimeManager` 驱动。
  - `planBench` 只修补地板和漏风：自动用圆石盖房、装橡木门、放实验桌。其余条件不满足就不接单。
  - `nextExperiment` 自动挑第一条未完成的非测量实验，玩家不能选。
  - `tickBench` 从仓库扣料，产物经 `refund` 退回仓库，实验桌上不放实物。
  - 两条路线靠 `ExperimentWorkshop.ownsRun` 等拦截互斥。

**区块依赖。** 方块实体不 tick 时进度不走。`onUnloaded` 调用 `forget()`，把实验台从内存中的 `ExperimentTableIndex` 移除，触发 `PostChanged` 撤掉研究员岗位，空间互斥也查不到它。[实验空间](../docs/knowledge/experiment-table.md#实验空间)一节已注明「对方所在区块没加载时查不到，此时不拦」。

**重叠 bug。** `ExperimentTableBlockEntity.occupancy()` 在 `ExperimentTableIndex` 里查不到对方时，再问 `ExperimentWorkshop.occupies`。命中时，它用本台的 `worldPosition` 填「与 x, y, z 的实验重叠」，占用框传空列表，预览画不出对方方框。玩家看到的就是和一张不存在的实验台重叠。

**分层。** 研究模块现在有 10 处直接引用 `com.teammoeg.frostedheart.content.town.ExperimentWorkshop`，`aab593381` 时为 0。原先研究模块只通过 `ExperimentStaffing.register` 的提供者接口读取城镇信息。

**研究员在岗不依赖区块。** `ResearchPostPlanner.status` 只读城镇数据和 `BehaviorSystem.isWorkTime(level)`。`ResearchPostPlanner.place` 对未加载的场地直接跳过。卸载后撤岗，只是因为岗位需求来自内存索引。

**实验桌与场地的卸载处理。** `ExperimentBenchBlockEntity` 的锁在实验台区块未加载时保留。`ExperimentBenches.find` 跳过未加载区块；`ExperimentSite.scan` 在方框有部分未加载时只给出 `site.unloaded`（基本项）。两者在运行中都会让实验暂停。

**天时检查。** `ExperimentSite.refreshWeather` 每次检查都刷新 `site.temperature`、`site.light`、`site.biome`、`site.altitude` 以及方块、生物计数。运行中任何一行不满足都会暂停（`ExperimentReport.Line.pauses()`）。

**正式包内容。** TWR 的 `kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/` 中，11 个项目共 14 条 `EXPERIMENT`：

- 13 条是 5×5×5 场地的计时实验；
- 1 条是测量：`fluid_transport` 的 `deliver_pumped_water`，类型 `pump_delivery`，目标 1,000 mB，在试验泵处开始。

没有一条写 `researchers`、`light`、`temperature` 或 `entities`。`mechanical_bellows` 和 `prospecting` 用到静态的 `blocks`。

**手动泵送不依赖委托。** `PrototypePumpBlockEntity.interact` 空手使用即登记测量，只额外排除了委托占用的工位（`ExperimentWorkshop.controlled`、`ownsRun`）。`PumpGameTests` 覆盖这条路线。

**队伍数据。** 组件经 `SpecialDataType` 注册（`FRSpecialDataTypes`）。实现了 `PersistentComponent` 的组件在变化时通知 `TeamDataHolder.invalidateComponent`，检查点只重新编码变化过的组件。服务端加载每个队伍时发出 `TeamLoadedEvent`，`KnowledgeRuntime.loaded` 已订阅。

## 决定

| 编号 | 内容 | 状态 |
|---|---|---|
| D1 | 唯一的执行者是绑定真实实验台的运行记录，只在玩家于实验台开工时产生。研究所只提供人手。 | 已讨论 |
| D2 | 开工后由服务端按时间推进进度，与区块是否加载无关。开工前仍须加载并通过完整检查。 | 项目所有者提出 |
| D3 | 开工后只有世界被改动（方块、生物、实验桌）才暂停。`site.light`、`site.temperature` 只在开工时检查。方框或实验桌所在区块未加载时，视为保持原样。 | 项目所有者确认（2026-12-06） |
| D4 | 离开期间到点：立即结算知识并通知全队。用掉材料、放产物等实验台下次加载时补做，补做前实验桌保持锁定。 | 项目所有者确认（2026-12-06） |
| D5 | 研究员需求不设默认：未写 `researchers` 即不需要研究员，与现在一致。研究模块可以脱离城镇单独运行，需要研究员的实验由数据包显式配置。 | 项目所有者决定（2026-12-06） |
| D6 | 移除整套研究员委托，包括自动盖房、仓库直扣直退、研究所委托卡片和接手 / 交还。 | 项目所有者确认（2026-12-06） |
| D7 | 不做研究员自动化：研究所不领取任务、不备料、不搭场地。布置实验台、实验空间和所需物品都是玩家的事，研究员只在玩家开工的实验上操作。 | 项目所有者决定（2026-12-06）；已被[研究员布置实验空间](2026-12-06_20-27-09_experiment-site-preparation.md)修改：玩家可以请研究员布置实验空间，开工仍由玩家决定 |
| D8 | 测量型实验（泵送）保持现场测量。是否按离开前的实测速率外推，另行讨论。 | 已讨论 |

## 设计

### 1. 职责划分

| 层 | 职责 | 落点 |
|---|---|---|
| 实验任务 | 已开题研究当前阶段里还没做够次数的 `EXPERIMENT` 需求。由知识状态推导，不另存。 | 札记快照 `KnowledgeJournalData.Run.requirements` 与 `Table` |
| 运行记录 | 一张实验台上已开工的一次实验：进度、暂停原因、结算结果。服务端计时的唯一依据。 | 新组件 `TeamExperimentData`；查询仍走 `ExperimentTableIndex` |
| 人手 | 研究员岗位的分配与在岗状态。 | `ResearchPostPlanner`、`ExperimentStaffing`，接口不变 |

实验台方块实体继续负责：选用与预览、开工检查、在场时的世界检查、落地结算、界面与世界内反馈。

### 2. 运行记录 `TeamExperimentData`

需要新建，因为现有两处都不合适：`ExperimentTableIndex` 是不落盘的静态表；知识状态 `KnowledgeState` 的修订号供多处缓存比对（例如 `PrototypePumpBlockEntity` 的 `knowledgeRevision`），不适合放每秒都在变的进度。新组件只负责持久化已开工的运行，实现 `PersistentComponent`，在 `FRSpecialDataTypes` 注册为 `frostedresearch:experiments`。

| 字段 | 说明 |
|---|---|
| `table` | 维度与坐标，作为记录的键 |
| `tableId` | 实验台身份。沿用 `ExperimentTableBlockEntity.workshopId()` 并改名为 `tableId()`；NBT 键 `pump_table_id` 改为 `table_id`，读取时兼容旧键 |
| `run`、`requirement`、`session` | 与实验台现有字段一致。`session` 同时是实验桌锁的编号 |
| `box` | 场地方框，用于空间互斥和研究员站位 |
| `progress` | 已计入的有效刻。`duration` 每次按当前定义读取 |
| `hold` | 实验台在场检查给出的暂停原因（世界被改动）；为空表示没有 |
| `status`、`reason` | 运行或暂停，以及暂停原因（世界、研究员、待机），供札记、研究所和实验台显示 |
| `outcome` | 为空；或 `SETTLE`（已计入，待用掉材料、放产物）；或 `RELEASE`（不计入，待解锁）。附带给实验台显示的消息 |
| `syncTime` | 记录进度时的游戏刻，供客户端推算，与 `ExperimentTableIndex.Entry.syncTime` 同义 |

记录只由实验台删除，时机是：落地结算完成、玩家停止或改选、拆台。计时器只写进度、原因和结果。

需要同时占用几张实验台的对照实验，本计划不做。以后给记录加字段是向后兼容的，现在不预留。

### 3. 计时 `ExperimentRunClock`

`KnowledgeRuntime.tick` 在服务端每刻末尾调用它，没有已开工的记录时立即返回。每条记录每 20 刻处理一次，按坐标哈希错开，与 `ExperimentTableBlockEntity.phase()` 相同。处理顺序如下：

1. 已有 `outcome`：跳过，等实验台落地。
2. 当前需求：`KnowledgeService.forTeam(...).experimentRequirement(run, requirement)` 为空（阶段已变、研究完成或放弃、定义重载后已不存在）时，设 `outcome = RELEASE`，消息为 `unavailable`，并用 `message.frostedresearch.experiment.cancelled` 通知全队。
3. 研究待机（`standby`）：暂停，原因为 `standby`。
4. `hold` 非空：暂停，原因取 `hold`。
5. 需要研究员，且 `ExperimentStaffing.status(team, level, table, need).working()` 为假：暂停，原因取状态（下班、人手不足、岗位暂停、没有研究所）。
6. 其余情况 `progress += 20`。达到时长时调用 `settleExperiment(run, requirement)`：
   - 计入：`SETTLE`，消息为 `completed`；失败试验的消息为 `review:` 加目标键。
   - 不计入：`RELEASE`。
   - 按现有规则通知全队（`message.frostedresearch.experiment.completed`，带坐标）。实验台已加载时立即让它落地。

其他规则：

- 只在状态、原因或结果变化时同步札记（`TeamResearchService.sync`），进度由客户端按 `syncTime` 推算，与现在一致。
- 计时以 `gameTime` 为准。服务器停机期间不计时；睡觉跳过的夜晚 `gameTime` 不推进，同样不计。研究员是否上工，每次按当时的 `dayTime` 判断，所以在场与不在场结果相同。

### 4. 实验台在场时

- 选用、预览、开工检查都不变。开工时照旧锁定实验桌，并写入记录。
- 运行中每 20 刻照常 `refresh()`，但不再自己累加进度，只把检查结果折算为记录的 `hold`：
  - 会暂停的行：`site.floor`、`site.openness`、封闭与漏风、房间上限、露天遮挡、`site.block`、`site.entity`，以及实验桌各行。
  - 不暂停的行：`site.light`、`site.temperature`（只在开工时查）；`site.unloaded`（未加载即保持原样）；研究员行（由计时器统一判断）；`site.biome`、`site.altitude`（本来就不会变）。
  - 实现方式：让 `Line.pauses()` 区分开工前后，或在 `ExperimentTableBlockEntity` 里过滤。
- 已锁定但所在区块未加载的实验桌，视为仍在且未变：`ExperimentBenches.hold` 保留这些用途，不换桌、不暂停。
- 进度和状态从记录读取，再按现有 `syncData` 的节奏同步给客户端。
- 加载后的第一次 tick 先落地 `outcome`，再做常规检查。方框跨区块时，如果有部分在实验台卸载期间被加载并改动（火烧、爆炸等），这次检查会发现并暂停，已计入的时间不回退。

### 5. 落地结算

把现在的 `complete()` 拆成两半：

- **计时器结算知识**：调用 `settleExperiment`，写入 `outcome`，通知全队。
- **实验台 `applyOutcome`**：
  - `SETTLE`：执行现有的 `settle()`（用掉材料、放产物；放不下就掉在台边并提示附近队友），`completed++`，播放音效和粒子。
  - `RELEASE`：只解锁。
  - 之后都执行 `resetRun()` 回到 `PREPARING`；需求已满足时 `clearTarget`；最后删除记录。

几种情况的表现：

- **在场完成**：计时器结算后立即调用 `applyOutcome`，体验与现在相同。
- **离开期间完成**：回来时桌上已是结果，台子上方显示一次「✓ 离开期间已完成」。
- **拆台**：先 `applyOutcome`（如果有待落地的结果），再按现有规则解锁并删除记录。

为什么材料一定还在：实验台卸载期间，实验桌锁一直保留。实验桌离实验台最多 7 格，玩家能碰到实验桌时，实验台所在区块早已进入模拟距离，会先完成落地。

### 6. 查询入口 `ExperimentTableIndex`

- 保留现有 API（`tables`、`table`、`posts`、`occupying`、`teams`、`PostChanged`），把已开工记录并进来：准备中的实验台仍随加载登记在内存里；已开工的来自 `TeamExperimentData`，卸载后不撤。
- 收到 `TeamLoadedEvent` 时装入该队的记录。服务器启动后，所有队伍的记录都在索引里。
- 空间互斥因此能查到未加载区块里的实验，补上上面提到的漏洞。去掉 `ExperimentWorkshop.occupies` 分支后，重叠提示只来自真实的实验台，坐标和紫框都是对方的。
- `posts(team)` 包含已开工且需要研究员的记录，所以 `ResearchPostPlanner`、`TownSettlement` 的清晨重排和研究所界面都不用改。区块卸载时研究员照常算在岗，只是不进场地走动。
- 札记的 `KnowledgeView.experimentTables` 也由此带上不在附近的实验台。

### 7. 边界情况

| 情形 | 处理 |
|---|---|
| 两张实验台同时做最后一次 | 先完成的计入；另一张 `RELEASE`，只解锁（现有规则） |
| 阶段推进、研究完成或放弃、定义重载 | 计时器发现需求失效后设为 `RELEASE` 并通知；回到现场时解锁 |
| 原位换了实验台 | 新台的 `tableId` 不符，旧记录作废；旧锁随 `holds()` 失效 |
| 旧存档里正在运行的实验台 | 加载时没有记录，就按实验台字段补建，进度沿用 |
| 找不到队伍数据 | 沿用现有的「保留，下次检查再看」 |
| 服务器重启 | 记录随队伍数据恢复，索引在 `TeamLoadedEvent` 时重建 |
| 世界被外部工具改动，实验台再也不会加载 | 记录会一直占着岗位。在 `KnowledgeCommands` 加一条管理命令，列出和清除队伍的运行记录 |

### 8. 实验任务清单（只读）

- **数据**：客户端已有 `KnowledgeJournalData.Run.requirements`（含 `count`、`done`、`satisfied`）和 `Table` 列表，可直接推导。缺字段时再补进 `KnowledgeView`。
- **每条显示**：项目、需求、还差几次、在哪张实验台、状态。状态分为：未安排 / 准备中（写明缺什么）/ 运行中（百分比、在岗研究员）/ 暂停（原因，例如下班、人手不足）。
- **研究所**：放委托卡片的那一页（现在同时列实验岗位和理论推导订单）里，委托卡片换成这张清单，实验岗位并入清单的条目；暂停 / 恢复岗位的功能保留。
- **札记**：加一个汇总视图，样式由项目所有者决定。
- 清单只读，实际操作都在实验台上进行。

### 9. 移除研究员委托

- **删除**：
  - `ExperimentWorkshop`、`ExperimentWorkOrder`、`ExperimentConstructionReceipts`；
  - `ExperimentCommissionPacket`，以及它在 `FHNetwork` 里的注册；
  - `ExperimentWorkshopGameTests`、`ExperimentWorkshopRestartGameTests`。
- **还原到委托之前**：
  - `TeamTownData`：去掉字段与 codec。旧存档里的 `experimentWorkshop` 键读取时忽略。
  - `TownRuntimeManager`。
  - `ResearchPostPlanner`：去掉工单岗位的两处。
  - `ResearchInstituteMenu` 与 `ResearchInstituteScreen`：去掉委托卡片。
  - `ExperimentTableMenu` 与 `ExperimentTableScreen`：去掉接手、交还。
  - `ExperimentTableBlock`：去掉登记。
  - `ExperimentTableBlockEntity`：去掉 `ownsRun` 拦截、`occupies` 分支和 `removed` 调用。
  - `ExperimentTankBlock`、`PrototypePumpBlockEntity`、`PrototypeTuyereBlock`、`LevelChunkMixin_ResearchProof`。
  - `TeamTownResourceHolder.visitItemStock`：只有 `ExperimentWorkshop` 在用，一并删除。
- **语言**：`gui.frostedresearch.commission.*` 这组键（中英文各 35 条），以及 `gui.frostedresearch.experiment.message.commission_running`。
- **保留**：
  - 试验泵、实验液箱、手动现场泵送，以及 `pump_start_at_device` 提示；
  - `c424c3444` 中与委托无关的部分：原型方块合并、控温炉、共享知识等。
- **存档**：委托只在开发分支出现过，不做迁移。要保留的测试存档，在删除前先结清。已经盖好的圆石房和实验桌留在世界里。

## 步骤

### 步骤 1：运行记录与离线计时

改动：设计第 2–7 节。

验收用新的 GameTest 命名空间 `frostedresearch_offline`。卸载区块沿用 `ExperimentWorkshopGameTests` 的做法：先用 `setChunkForced` 加载，再放开，并等到 `hasChunkAt` 为假。

1. 不需要研究员的实验：开工后让区块真正卸载。到点时知识已计入、记录为 `SETTLE`；重新加载后材料用掉、产物在桌上、记录删除。
2. 需要研究员的实验：上工时计时、下班暂停、人手不足暂停；区块卸载期间同样遵守。
3. 在场拆墙时暂停、补好后恢复；光照和温度变化不暂停；方框有部分未加载时不暂停。
4. 两张台子同时做最后一次：一张计入，另一张只解锁。
5. 离开期间研究在别处完成：回来只解锁，材料不动。
6. 空间互斥：另一张台子在未加载区块里运行时，本台的检查和预览给出对方的坐标和方框。
7. 原位换台：旧记录作废，旧锁失效。
8. 旧存档：运行中的实验台没有记录时补建，进度保留。
9. 重启：用第二个进程（`-x cleanResearchGameTestWorld`）核对运行中、待落地两种记录。

回归：

- `frostedresearch`：`ExperimentSiteGameTests`、`ExperimentBenchGameTests`；
- `frostedheart_institute`：`ResearchPostGameTests`；
- `frostedresearch_pump`：`PumpGameTests`；
- `frostedresearch_m6_devices`：`ExperimentBenchRunGameTests`，需 `-Pm5Tests`。

### 步骤 2：移除委托

改动：设计第 9 节。

验收：

- 源码中不再有 `ExperimentWorkshop`、`ExperimentWorkOrder`、`ExperimentConstructionReceipts`、`ExperimentCommissionPacket`。
- `grep -rn "com.teammoeg.frostedheart.content.town" src/main/java/com/teammoeg/frostedresearch` 没有结果。
- 带 `experimentWorkshop` 键的旧城镇数据能正常读取。
- 步骤 1 的回归全部通过。

### 步骤 3：实验任务清单

改动：设计第 8 节。

验收：用客户端实机（AgentBridge）截取研究所和札记的画面，覆盖未安排、准备中、离开后运行中、暂停、完成几种状态。

### 不在本计划内

- 正式包里哪些实验要加 `researchers`：之后直接调整数据包（D5）。
- 泵送测量的离线外推（D8）。
- 需要同时占用几张实验台的对照实验（设计第 2 节）。

## 验证命令

使用 JDK 17。Windows 改用 `.\gradlew.bat`。

```bash
./gradlew runGameTestServer -Pm5Tests -PgameTestNamespaces=frostedresearch_offline,frostedresearch,frostedheart_institute,frostedresearch_pump,frostedresearch_m6_devices -PgameTestDirectory=build/experiment-offline
./gradlew runGameTestServer -x cleanResearchGameTestWorld -Pm5Tests -PgameTestNamespaces=frostedresearch_offline_restart -PgameTestDirectory=build/experiment-offline
```

## 文档影响

- `docs/knowledge/experiment-table.md`：
  - 「状态与运行」改写为开工后按时间推进、在场检查的范围、离开期间完成；
  - 删除「研究员委托工位」；
  - 「研究所的实验操作岗位」补充卸载后仍在岗。
- `docs/knowledge/fluid-transport.md`：删除「标准委托」。
- `docs/town/town-model.md` 第 24 节：删除委托一段，补充岗位来自持久记录。
- `docs/knowledge/README.md`：更新流体运输条目的描述。
- `src/gametest/README.md`：用新的回归入口替换「研究员委托与泵送回归」。
- 每一步完成后，在 `diary/` 写一条记录。

## 未决问题

1. 与 dasb 对齐：停掉他计划里的后续步骤（把正式包实验批量接入委托、研究员现场操作），并确认 `c424c3444` 中要保留的部分。
2. 札记里任务清单的样式。

## 结果

- 步骤 1（2026-12-06）：已实现。命名按本计划：`TeamExperimentData`、`ExperimentRun`、`ExperimentRunClock`。与计划的差异：
  - 研究待机要先于「需求是否失效」判断，因为待机期间需求不算开放；
  - 落地前还要等持有的实验桌所在区块加载；
  - `ExperimentRun.CODEC` 必须先初始化 `ProjectRequirement`；
  - 重启测试的研究定义放在测试数据包里。
  
  验证见[开发日记](../diary/2026-12-06_18-44-36_experiment-offline-runs.md)。现行行为见[实验台](../docs/knowledge/experiment-table.md#开工后的计时)。
- 步骤 2（2026-12-06）：已实现，按设计第 9 节删除并还原。另外删了只有委托用到的 `ExperimentTankBlock.storedWater`、`restoreWater`，并把整合包流体运输说明中的委托一句去掉。验证见[开发日记](../diary/2026-12-06_19-25-15_experiment-commission-removal.md)。dasb 的计划仍待他本人或经他同意后标为 `superseded`。
- 步骤 3：不做。项目所有者与 dasb 讨论后（2026-12-06），改为让玩家可选地请研究员布置实验空间，见[研究员布置实验空间](2026-12-06_20-27-09_experiment-site-preparation.md)。
