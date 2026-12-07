# 研究员布置实验空间

- 时间｜2026-12-06 21:40:00 -06:00
- 作者｜Claude（Anthropic Opus 5.5），开发与验收；玩法与取舍由项目所有者确定（与 dasb 讨论）
- 状态｜已实施，未提交
- 范围｜Frosted Research 实验台与 Frosted Heart 城镇研究所。计划见[研究员布置实验空间](../plans/2026-12-06_20-27-09_experiment-site-preparation.md)，玩家规则见[实验台](../docs/knowledge/experiment-table.md#研究员布置实验空间)。

## 实现与取舍

- **施工单** `ExperimentSitePlan`：只读世界，单元依次是地板、墙与屋顶、门、实验桌、方框要求的方块、实验物品。外壳沿用 dasb 在 `c424c3444` 的 `ExperimentWorkOrder.room`：方框外一圈墙，上面一层屋顶，门开在发起玩家那一侧墙的正中，门前一格留空。只往空气或会被顶替的格子放；已经挡住的墙格、已经结实的地板格不放。研究员做不到的失败行原样记为「需要玩家处理」。
- **布置记录** `ExperimentPreparation`：存在 `TeamExperimentData` 的 `preparations`，以 `CompoundTag` 编解码，记下单元、游标、当前单元的工时、已领未放的物品、缺口、暂停原因，以及实验名、场地方框和岗位。存方框和岗位是为了重启时不读定义就能把索引条目放回去。同一组件另加 `returns`（镇仓放不下的退料）和 `notices`（不在线玩家的 Tip）。
- **计时与落地** `ExperimentPreparations`：
  - 挂在 `KnowledgeRuntime.tick`，在运行计时器之后、知识快照之前；每条记录每 20 tick 处理一次，与实验台同一个错开刻。
  - 计时只看岗位：用 `ExperimentStaffing` 按 1 人、教育 0 判断岗位上是否有人在岗。每个单元 40 tick。
  - 场地连同外壳的区块都加载时当场放；否则领料记为已领未放。已领的在场地加载后每 tick 最多放 8 个，放之前再看一次格子。
  - 有生物站在格子里时等；连续等 30 秒仍没放下就跳过并记为占用。物品要放的桌子还没放好时也等。
  - 建材：先挑库存最多的一种，之后一直用它，用完再换。实机里最初是每块都挑最多的，圆石和木板一样多时两者交替，南墙砌成了棋盘格；改成接着用上一块建材，记在布置记录的 `building` 里。
  - 结束时场地加载就重查一次（场地、实验桌、空间占用，不含研究员），据此写 Tip。
  - Tip 在玩家登录 60 tick 后补发，避免压在载入画面后面。
- **扩展点** `ExperimentSiteSupply`：能否派人、领料、退料三件事。研究模块不引用城镇代码；没有提供者时按钮写「需要研究所」。城镇的 `ExperimentSiteSupplier` 注册在 `ResearchPostPlanner.register()` 里：领料从接受的物品里挑库存最多的一种，同样多时按物品 id；退料用 `ADD`/`MAXIMIZE`，放不下的交回。
- **岗位**：
  - 实验本身要研究员时，布置沿用它的岗位，人员不必换；不要研究员时挂 1 人、教育 0 的岗位。
  - `ExperimentTableIndex.Entry` 加 `preparing` 与 `onSite()`，`ResearchPostPlanner.place` 改用 `onSite()`。
  - 布置时 `place` 只让一名岗位上的研究员进场，站位避开还要放方块的格子（`ExperimentPreparations.ahead`）。这样多人岗位也只有一人干活（E8）。
- **实验台**：
  - 新操作 `PREPARE`、`CANCEL_PREPARE`，与开始、停止一样要求界面绑定在这项实验上。
  - 方块实体同步 `prep_done`、`prep_total`、`prep_reason`、`prep_short`、`prep_availability`。加载后的第一个 tick 从记录取回布置状态；记录不再属于这张实验台时停止它。
  - 布置记录在时，`publish` 用布置的索引条目；卸载时保留条目。
  - 改选、开工、需求失效和拆台都会结束布置。取消时实验台按自己的需求重新挂岗位。
  - 每次检查时核对布置记录还在不在。区块在卸载完成前又被需要时，Minecraft 会留下原来的方块实体，不再调用 `onLoad`；这期间布置若已结束，实验台只能靠这次核对知道。第一次全量回归里，卸载时停止的用例就因此失败过一次（见下）。
- **界面**：
  - 第三个按钮在没开工时是「请研究所布置」，布置中是「取消布置」，取消要点两次。
  - 布置中显示进度条和进度或暂停原因，「研究员没能完成的」一组列出缺口，状态章写「布置中」。
  - 台上显示「○ 研究员布置中 · n/N」或「Ⅱ 布置暂停 · 原因」。
  - 札记的实验详情和研究所岗位页显示布置进度；知识快照的实验台条目加 `preparing`。
- 网络协议加 `experiment-site-tip-1`。语言：研究模块中英文各加 48 条，城镇研究所各加 1 条。

## 验证

- `compileJava compileGameTestJava compileM3cValidationJava compileM4IntegrationJava compileM5IntegrationJava -Pm4CharcoalPitTests -Pm5Tests` 通过。
- 新命名空间 `frostedresearch_prepare` 9 项通过：
  - `ExperimentSitePlanGameTests`：施工单、物料规则、存档格式；
  - `ExperimentSitePreparationGameTests`：研究所能否派人与领料、场地加载时布置完成并能开工、场地卸载期间领料与加载后放下、缺料与 Tip 内容、取消、卸载时停止的退料。

  耗时与工时相符：7 个单元的房间约 300 tick，17 个单元的卸载场地约 660 tick。
- 研究回归（`frostedresearch,frostedresearch_offline,frostedresearch_prepare,frostedresearch_pump,frostedheart_institute,frostedresearch_drafting,frostedresearch_m2,frostedresearch_m4,frostedresearch_m4_cp,frostedresearch_m5,frostedresearch_m6,frostedresearch_m6_devices,frostedresearch_airflow`，`-Pm4CharcoalPitTests -Pm5Tests`）跑了三次：
  1. 119/120。卸载时停止的用例最后一步失败：实验台还显示布置中。原因是区块在卸载完成前又被需要，留下了原来的方块实体，没有重新加载。实验台加上每次检查时的核对（见上）。
  2. 36 项失败。这次与开发客户端同时运行，其他套件大量出现模拟玩家登录时队伍为空（`ResearchCommonEvents.syncDataToClient` 里的 `CTeamDataManager.get`），与本改动无关。本改动的 3 项失败另有原因：测试世界每次换种子，y=80 的场地四周是岩石，门洞和墙洞被地形堵住，房间不漏风，施工单里也就没有墙和门。布置用例的场地改到 y=200，四周和头顶都是天空。
  3. 单独运行，120/120 通过（原有 111 项、新增 9 项）。日志 `build/site-preparation-regression-1.log`、`build/site-preparation-regression-3.log`。
- 21:49 起，另一个代理（Antigravity，计划「想法活性保障与梦境/讨论引导强化」，尚未提交）在同一个工作区里改知识系统和城镇居民交互，主工作区一度编译不过。其中 9 个文件两边都改了：`KnowledgeCommands`、`KnowledgeRuntime`、`KnowledgeView`、`KnowledgeJournalData`、`KnowledgeLayer` 和四个语言文件。重启测试和实机复测因此改在单独的 git 工作树 `.claude/worktrees/site-preparation-verify` 里做：从 HEAD 开始，放入本改动的 43 个文件；那 9 个文件取 HEAD 版本，只重做本改动的修改。
- 隔离工作树里（只有本改动）：上面五个源码集编译通过；`frostedresearch_prepare` 9 项通过；`frostedresearch_offline_restart` 两个进程各 2 项通过，其中新增的 `ExperimentPreparationRestartGameTests` 核对布置记录与已领未放的物料随队伍数据恢复、实验台加载前索引里就有、场地加载后放下。日志 `build/site-preparation-verify-logs/`；验证完后该工作树已删除。
- 实机（AgentBridge，`--only prepared`，`run/saves` 里复制的 `institute-fresh`）：19 项检查过 17 项，截图在 `build/experiment-table-validation/prepared-*.png`。
  - 通过：选用后第三个按钮「请研究所布置」可用；布置中状态章「布置中」、进度「研究员布置中 · 2/29」、按钮变「取消布置」；台上「○ 研究员布置中 · 8/29」，一名研究员在场；研究所岗位页「布置实验空间 10/29 · 在岗 1/1」；完成后地板、南墙、门、实验桌、工作台和黏土齐全，实验台各项满足、按钮变灰，开工后运行。
  - 没过的 2 项都是区块没有卸载：场地离出生点只有 3 个区块，在常加载的出生区块里。脚本已改为测试副本里远行期间把世界出生点一起移走，回来再放回，但改后还没在实机重跑。
  - 发现南墙是圆石和木板交替的棋盘格，见上文建材一条，已修并由 GameTest 覆盖。
- 实机复测由项目所有者决定跳过。未在实机确认：离开期间领料、回来后放下这条路（GameTest 用真实卸载覆盖了）；Tip 弹窗的样子（这次布置在玩家远行期间完成，弹窗在截图前已经消失）；修复后墙用同一种建材的样子。

## 文档

- [实验台](../docs/knowledge/experiment-table.md)：新增「研究员布置实验空间」，Scope、代码锚点、岗位一节和验证一节随之改。
- [城镇研究所](../docs/town/town-model.md#2431-研究岗位)：布置的岗位、站位与 `ExperimentSiteSupplier`。
- [GameTest 说明](../src/gametest/README.md#研究员布置实验空间回归)：新命名空间与命令；重启测试说明加上布置记录；研究回归命令加入 `frostedresearch_prepare`。
- [实验台测试数据包](../testpacks/experiment-table/README.md)：新增 `prepared`。
- 计划 [研究员布置实验空间](../plans/2026-12-06_20-27-09_experiment-site-preparation.md) 改为 `completed`，写明结果和与计划不同之处。
