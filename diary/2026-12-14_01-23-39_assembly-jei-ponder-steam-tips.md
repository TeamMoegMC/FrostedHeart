# 铸铁装配教学与蒸汽动力任务

- 时间｜2026-12-14 01:23:39 +08:00
- 作者｜OpenAI Codex
- 范围｜FrostedHeart 手工装配、JEI、思索和 Tips，TheWinterRescue 工序与中英文教学

## 改动

装配台上的材料只在唯一匹配时显示虚影，空台和材料上方不再显示说明。准星旁只画当前工具。石锤、青铜锤、工程师锤和提供对应锤击动作的模块化工具可用。JEI 复用动力合成配方的研究权限，分步显示九格布局和工具顺序。思索演示青铜飞轮的装配。蒸汽动力页面保留本次实验的目标，操作教学移至首次使用装配台和首次摆放机组的 Tips。同步维护[装配台](../docs/hand-assembly.md)及[蒸汽动力](../docs/knowledge/steam-power.md)。

## 验证

- [离线构建与 13 项 Forge GameTest](../build/assembly-teach-qa/final.log)通过，覆盖装配、蒸汽和研究指引。生产 JAR 未包含测试助手。
- 独立 Prism 实例用正式包和新建创造世界，测试助手推进研究阶段。JEI 隐藏时 0 件，临时试制 2 件，定稿 6 件。验证从成品与材料查找、翻页、锤子切到扳手、材料虚影和两条首次教学。[JEI](../build/assembly-teach-qa/final-jei.png)、[虚影](../build/assembly-teach-qa/finished-table.png)、[思索](../build/assembly-teach-qa/ponder-360.png)。
- 首次测试时出生建筑占用部分位置，改在高空平台复测。思索场景改按演示时间播放，复核轮辐、加固和收取画面。未逐种实测 Tetra 锤头，未重跑完整生存流程。研究样机和居民委托规则不变。
