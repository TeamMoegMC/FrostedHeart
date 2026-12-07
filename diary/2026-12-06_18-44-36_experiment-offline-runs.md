# 实验台开工后离线计时

- 时间｜2026-12-06 18:44:36 -06:00
- 作者｜Claude（Anthropic Opus 5.5），开发与验收；方向与取舍由项目所有者确定
- 状态｜已实施（计划步骤 1）
- 范围｜Frosted Research 实验台、实验桌与实验运行；研究所实验操作岗位的需求来源。计划见[实验台离线运行与统一实验任务](../plans/2026-12-06_17-49-11_experiment-table-offline-runs-and-research-tasks.md)。

## 实现与取舍

- 开工的实验写入队伍组件 `frostedresearch:experiments`（`TeamExperimentData`），每张实验台一条 `ExperimentRun`。知识状态的修订号供多处缓存比对，进度每秒都变，所以单独成组件；组件实现 `PersistentComponent`，变化时通知检查点。
- `ExperimentRunClock` 接在 `KnowledgeRuntime.tick` 末尾、知识快照发出之前，每条记录每 20 tick 处理一次，与实验台同一错开刻。按顺序判断：需求失效则不计入（`RELEASE`）并通知全队；研究待机、实验台报告的世界改动（`hold`）、研究员不在岗则暂停；否则记 20 tick。到时长调用 `settleExperiment`，计入为 `SETTLE`。计时只看游戏时间，停机和睡觉跳过的夜晚都不计。
- 实验台加载时不再累加进度。`tickStarted` 只把开工后会暂停的行（`ExperimentReport.Line.pausesStarted`：地面、空旷度、封闭与漏风、房间上限、露天遮挡、方块、生物、实验桌）写进 `hold`；光照、温度、`site.unloaded`、群系、海拔和研究员行不暂停。`ExperimentBenches.hold` 把所在区块未加载的已锁实验桌当作原样，不换桌也不暂停。
- 原来的 `complete()` 拆成两半：计时器结算知识与通知，实验台 `applyOutcome` 用掉材料、放产物或只解锁。台子和持有的实验桌都已加载就当场落地，否则等加载后的第一个 tick；离开期间完成的消息为 `completed_away`，台子上方显示「✓ 离开期间已完成」。拆台时若结果是 `SETTLE`，先落地再解锁。
- 实验台加载后的第一个 tick（`resume`）从记录取回进度和状态；有运行而没有记录的实验台按自己的字段补建（`adopt`，覆盖运行记录之前的存档）；没有运行却有本位置记录的，丢掉旧记录，避免重复结算。实验台身份由 `workshopId()` 改名 `tableId()`，NBT 键 `pump_table_id` 改为 `table_id`，读取兼容旧键；`ExperimentWorkshop` 的三处调用随之改名。
- `ExperimentTableIndex` 并入已开工的记录：实验台区块卸载时不撤已开工的条目，服务器启动时 `ExperimentRunClock.started` 用 `restore` 把所有队伍的记录装回（不发岗位事件，岗位已随研究所建筑数据保存）。空间互斥、研究所岗位、清晨重排和札记的 `experiment_tables` 因此都能看到区块未加载的实验，补上了「对方区块没加载就查不到占用」的老漏洞。`ResearchPostPlanner` 没有改动。
- 管理命令 `/knowledge experiments list` 与 `/knowledge experiments clear [<pos>]`（权限 2），用于实验台再也不会加载的残留记录；仍存在的实验台下次加载时按自己的状态重建。
- `ExperimentRun.CODEC` 先引用 `ProjectRequirement.CODEC`。首次运行时 Frosted Research 加载失败：先初始化 `ProjectRequirement.Researchers` 会让空间编解码器拿到空的研究员编解码器（NPE），`ExperimentWorkshop.DefaultStaff` 的注释说的是同一个循环。
- 新增语言键：`world.completed_away`、`world.completed_away_more`、`message.completed_away`、`message.completed_away.items`、`reason.settling`（中英）。
- 已知边界：实验台方块实体与队伍数据分开保存，若服务器恰好在两次保存之间崩溃，可能重复或漏掉一次落地结算。dasb 的委托（`ExperimentWorkshop`）本步未动，按计划步骤 2 移除。

## 验证

- `./gradlew compileJava` 与 `compileGameTestJava compileM3cValidationJava compileM4IntegrationJava compileM5IntegrationJava -Pm4CharcoalPitTests -Pm5Tests` 通过。
- 新命名空间 `frostedresearch_offline` 9 项全部通过，每项单独一个批次。远处场地用 `setChunkForced` 加载，放开后等 `getChunkNow` 为空，确认区块真的卸载。覆盖：卸载期间到点、知识计入、回来后落地并显示 `completed_away`；卸载期间下班不计时、上工继续；在场时拿走方框里要求的金块暂停（`site.block`）、放回恢复，点亮房间使光照行不满足却不暂停；两台争最后一次只算一次；离开期间研究在别处完成只解锁；卸载的实验仍被空间互斥查到；拆台结束运行；清除记录后实验台补建记录。
- `frostedresearch_offline_restart` 两个进程（`-PteamTownPersistencePhase=seed`，再 `-x cleanResearchGameTestWorld` 读取）各 1 项通过：两条记录随队伍数据恢复，实验台加载前已在索引中，运行中的继续计时，离开期间已完成的在加载后落地。研究定义放在测试数据包 `data/frostedresearch_offline/frostedresearch/knowledge/`，两个进程启动时都有。
- 回归：`frostedresearch_offline,frostedresearch,frostedheart_institute,frostedresearch_pump,frostedresearch_drafting,frostedresearch_m2,frostedresearch_m4,frostedresearch_m4_cp,frostedresearch_m5,frostedresearch_m6,frostedresearch_m6_devices,frostedresearch_airflow`（`-Pm4CharcoalPitTests -Pm5Tests`）113 项通过，随后 `frostedresearch_pump_restart` 1 项通过。日志：`build/experiment-offline-regression.log`、`build/experiment-offline-regression-restart.log`、`build/experiment-offline-restart-seed.log`、`build/experiment-offline-restart-read.log`。
- 过程中修掉的两处：
  - `onlyAChangedWorldPausesALoadedRun` 第一次失败，原因是刚砌好的房间光照引擎还没算完，开工检查读到的仍是露天亮度；改为砌好后等 40 tick 再开工。原先用「拆墙通天」制造漏风，但测试区周围不一定是空气，改用方框里要求的金块。
  - 第一轮回归中 `MergedRunDeviceGameTests.experimentStandbyKeepsHeldBenchesAndProgressIncludingStaleMenuActions` 失败：研究待机期间 `experimentRequirement` 查不到需求，计时器和实验台都先查需求，把待机当成需求失效而取消。改为两处都先判断待机，与旧行为一致。
- 实机（AgentBridge 开发客户端，`run/` 中当时没有别的客户端）：`python3 Scripts/experiment_table_validation.py --only offline --world exp-offline-1206-1911 --label offline`，世界留在 `run/saves/exp-offline-1206-1911`，24 项检查全部通过。测试包新增 `offline` 项目（1 分钟，黏土变红砖），脚本新增 `offline` 场景：
  - 在 (3000, 64, 0) 开工，台子上方显示「▶ 16% · 剩余 0:51」；
  - 玩家传送到 6000 格外，`/data get block` 回复「该位置尚未被加载」；
  - `/knowledge experiments list` 显示进度从 `RUNNING 1100/1200` 走到 `PAUSED (settling) 1200/1200 SETTLE`，同时弹出「实验完成：离开计时试验（实验台 3000, 64, 0）」；
  - 回到实验台后黏土已变成红砖，实验桌解锁，台子上方显示「✓ 离开期间已完成」，记录已删除。
  
  截图：`build/experiment-table-validation/offline-01-offline-running-label.png`、`offline-02-offline-completed-away-notice.png`、`offline-03-offline-completed-away-label.png`。
- 未在实机核对：需要研究员的实验在卸载期间按班次计时（只有 GameTest 覆盖），以及札记里显示不在附近的实验台。

## 文档

更新[实验台](../docs/knowledge/experiment-table.md)的状态与运行、开工后的计时、空间互斥、研究所岗位、札记联动和验证范围；[城镇研究所](../docs/town/town-model.md#24-研究所)补卸载后的岗位；[GameTest 说明](../src/gametest/README.md#实验台离线计时回归)加入口。`definitions.md` 无需改动（研究员需求仍不设默认）。
