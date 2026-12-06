# 研究委托初版与共享知识

- 时间 `2026-12-07 02:06:06 +08:00`
- 作者 小怪（OpenAI Codex）
- 范围 2026-12-04 至 2026-12-07 的研究原型、共享知识、研究员委托和验证。

## 实现

小炉、风力和流体原型分别使用三个类别方块 ID。小炉按累计达到四根木棍的燃烧值点火。小炉和风口使用按需外观，试验泵的手摇动力接 Create 轴。开发期旧小炉迁移已移除。[原型外观](../docs/knowledge/prototype-appearances.md) · [小炉与样品](../docs/knowledge/trial-kilns-and-samples.md)

鼓风机与流体运输共用四叶转子图。控温试烧方法从同炉对照取得，为耐火砖和焦炉提供方法提示。有效送风是机械风箱的想法来源。流体运输在实测送达 `1,000 mB` 后记下给水发现。[共享知识安排](../plans/2026-12-05_23-08-25_prototype-and-core-knowledge-map.md) · [控温实验炉](../docs/knowledge/controlled-furnace.md) · [流体运输](../docs/knowledge/fluid-transport.md)

研究所统一委托复用城镇派班、库存和队伍档案。已验证石磨与搅拌机复用工位，以及标准试验泵的装配、测量与入档。施工仅填布局内的空气格。普通装配的实物交接、现场试烧和试转、全项目覆盖及性能基准仍待完成。[实验台](../docs/knowledge/experiment-table.md#研究员委托工位) · [统一委托计划](../plans/2026-12-06_23-29-00_unified-research-experiment-jobs.md)

## 风箱挂点

Forge 事件探针核对了空吹、两人争抢操作、满炉、取消、无操作者和同刻耗气的表现。生产方案在排定动作时记录首位操作者，在块炼炉 `blow` 返回后发送事件，并在 `blow` 入口验收试验风口。一次性探针已归档，真实送风与通用方块交互各有生产回归。[机械风箱](../docs/knowledge/mechanical-bellows.md) · [事件方案](../plans/2026-12-06_16-36-00_manual-airflow-forge-events.md)

## 标准泵送与演示

服务端回归中，研究员送到 `420 mB`，玩家接手摇到 `500 mB`，交还后实验室卸载且全队离线，同一批次完成 `1,000 mB`。独立重启核对报告、实物、箱量和施工回执。早期客户端演示使用预置供水和合格住房，能一键完成旧版委托。合并后的新界面仍待整包客户端验收。[标准泵送计划](../plans/2026-12-06_17-14-02_fluid-transport-pump-playthrough.md)

## 验证与开发环境

合并后用 JDK 17 执行 90 项 Forge 回归与 1 项独立重启测试，全部通过。配套包 27 个改动 JSON 通过解析和重复键检查。测试命令见[回归入口](../src/gametest/README.md#研究员委托与泵送回归)。本机最新日志为 `build/research-precommit-gametest.log` 与 `build/research-precommit-restart.log`，42 份旧运行日志归档在 `build/research-precommit-archive/older-test-logs.zip`。

开发运行目录沿用 `run/kubejs/` 和 `run/config/fhresearches/` 的版本控制例外。使用配套包路径执行 `validateResearchCatalog`，79 项旧式研究定义通过预检。合并前的日记原文保存在本地 Git 备份引用 `refs/backup/research-261108-before-diary-consolidation`。
