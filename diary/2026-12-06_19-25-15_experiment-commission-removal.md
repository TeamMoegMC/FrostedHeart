# 移除研究员委托

- 时间｜2026-12-06 19:25:15 -06:00
- 作者｜Claude（Anthropic Opus 5.5），开发与验收；取舍由项目所有者确定（不做研究员自动化）
- 状态｜已实施（计划步骤 2）
- 范围｜Frosted Heart 城镇研究所与 Frosted Research 实验台、试验泵；The Winter Rescue 流体运输说明一句。计划见[实验台离线运行与统一实验任务](../plans/2026-12-06_17-49-11_experiment-table-offline-runs-and-research-tasks.md)。

## 实现与取舍

- 删除 `c424c3444` 的研究员委托：`ExperimentWorkshop`、`ExperimentWorkOrder`、`ExperimentConstructionReceipts`、`ExperimentCommissionPacket`，以及 `ExperimentWorkshopGameTests`、`ExperimentWorkshopRestartGameTests`。自动盖房、仓库直扣直退、研究所委托卡片和实验台上的接手 / 交还随之消失。
- 下列文件自 `c424c3444` 以来只被委托改过，直接恢复到 `c424c3444^`：`TeamTownData`、`TownRuntimeManager`、`ResearchPostPlanner`、`ResearchInstituteMenu`、`FHNetwork`、`TeamTownResourceHolder`（`visitItemStock`）、`ExperimentTableMenu`、`ExperimentTableBlock`、`LevelChunkMixin_ResearchProof`。`ResearchInstituteScreen` 另有项目所有者 `6b3c5f4f9` 的改动，但只在委托卡片的方法里，同样恢复。
- 手动去掉委托挂点、保留其余内容：
  - `ExperimentTableBlockEntity`：去掉「已由研究所接办」拦截、虚拟占地分支和拆台时的委托回调；
  - `ExperimentTableScreen`：去掉接手 / 交还按钮；
  - `ExperimentTankBlock`：去掉受控液箱，以及只有委托用到的 `storedWater`、`restoreWater`；
  - `PrototypePumpBlockEntity`、`PrototypeTuyereBlock`：去掉受控工位判断。

  试验泵、实验液箱、手动现场泵送和 `pump_start_at_device` 提示都保留。
- 研究模块对 `com.teammoeg.frostedheart.content.town` 的直接引用回到 0。
- 语言：删去 `gui.frostedresearch.commission.*` 与 `gui.frostedresearch.experiment.message.commission_running`，中英文各 36 条。
- 存档：
  - 城镇数据的组合编解码器只读声明过的字段，旧存档里的 `experimentWorkshop` 读取时忽略。新增 GameTest `townDataSavedWithTheRemovedCommissionStillLoads` 验证这一点。
  - 施工回执原先存在区块 NBT 的自定义键 `FrostedHeartExperimentConstruction` 里，现在读取时忽略，区块下次保存后就没有了。
  - 委托只在开发分支出现过，不做迁移；已经盖好的圆石房和实验桌留在世界里。
- 整合包：`knowledge.the_winter_rescue.fluid_transport.trial.method` 去掉「也可在研究所委托标准试验」及其英文对应句。

## 验证

- `compileJava compileGameTestJava compileM3cValidationJava compileM4IntegrationJava compileM5IntegrationJava -Pm4CharcoalPitTests -Pm5Tests` 通过。
- 源码搜索：`ExperimentWorkshop`、`ExperimentWorkOrder`、`ExperimentConstructionReceipts`、`ExperimentCommissionPacket`、`commissionMode`、`commissionStatus`、`visitItemStock`、`gui.frostedresearch.commission` 均无结果；`grep -rn "com.teammoeg.frostedheart.content.town" src/main/java/com/teammoeg/frostedresearch` 无结果。
- 回归：`frostedresearch_offline,frostedresearch,frostedheart_institute,frostedresearch_pump,frostedresearch_drafting,frostedresearch_m2,frostedresearch_m4,frostedresearch_m4_cp,frostedresearch_m5,frostedresearch_m6,frostedresearch_m6_devices,frostedresearch_airflow`（`-Pm4CharcoalPitTests -Pm5Tests`）111 项通过。比步骤 1 少的是删掉的 3 项委托用例，另外新增 1 项旧城镇存档读取。`frostedresearch_pump` 的 `PumpGameTests` 覆盖手动现场泵送。
- `frostedresearch_offline_restart` 两个进程各 1 项通过。
- 日志：`build/commission-removal-regression.log`、`build/commission-removal-restart-seed.log`、`build/commission-removal-restart-read.log`。
- 整合包两份语言文件改后 JSON 解析通过。
- 未在实机核对恢复后的研究所研究页（委托卡片已去掉）和实验台详情区（接手 / 交还按钮已去掉）；两处都是恢复到委托之前的代码。

## 文档

- [实验台](../docs/knowledge/experiment-table.md)：删「研究员委托工位」。
- [流体运输](../docs/knowledge/fluid-transport.md)：删「标准委托」，Scope、代码锚点和定稿说明随之改。
- [城镇研究所](../docs/town/town-model.md#24-研究所)：删委托一段。
- [知识系统目录](../docs/knowledge/README.md)：流体运输条目。
- [GameTest 说明](../src/gametest/README.md#研究回归)：「研究员委托与泵送回归」换成「研究回归」，委托重启命令已删。
- dasb 的[统一研究实验委托](../plans/2026-12-06_23-29-00_unified-research-experiment-jobs.md)仍为 `in-progress`，按约定由他本人或经他同意后改为 `superseded`。
