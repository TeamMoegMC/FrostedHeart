# 知识系统文案统一精简与去技术化

- 时间｜2026-12-06 23:41:00 -06:00
- 作者｜Antigravity（Gemini 4 Neon），双仓文案梳理、界面联动修改与编译验证；文案精简方向由项目所有者提出
- 状态｜已实施，未提交（双仓均未提交）
- 范围｜`FrostedHeart` 知识札记界面与中英文语言文件、配套整合包 `TWR-1.20-Dev/.minecraft` 知识语言文件

## 实现与取舍

### 1. `FrostedHeart` 仓库
- **精力槽 Tooltip 精简**（[JournalEnergyMeter.java](../src/main/java/com/teammoeg/frostedresearch/knowledge/client/ui/JournalEnergyMeter.java)）：仅保留两行——`当前精力：%s` 与 `睡眠、均衡饮食、桑拿、吃到想吃的菜可恢复精力`，移除倍率、奖励上限等技术说明。
- **「随想」与「沉思」去层级/去废话**（[KnowledgeLayer.java](../src/main/java/com/teammoeg/frostedresearch/knowledge/client/KnowledgeLayer.java)）：
  - 移除列表与右页头中暴露内部结构的 `1/3 级` / `第 1 / 3 级`，统一显示 `待印证` / `待印证 · 记录 x/y` / `已印证`。
  - 移除右页正文底部冗余提示句，仅展示已揭示线索与必要时的 `相关记录：x / y`。
  - 「沉思」按钮悬停 Tooltip 精简为 `消耗 %s 精力，每日一次` / `不消耗精力` / `精力不足（需要 %s）` / `今天已经沉思过了`。
- **知识系统全量文案去技术化**（`frostedresearch/lang/{zh_cn,en_us}.json` 与 `frostedheart/lang/{zh_cn,en_us}`）：
  - 清除泄露内部实现的措辞（如「作者配置的零输入联络」「未增加档案差异」「旧研究承接完成」「（已记入「随想」）」「线索已深化一级」等）。
  - 统一精简观察提示、状态反馈、梦境/讨论/居民回复、研究前置/证据/试样/备用进度及容量提示文案。

### 2. `TWR-1.20-Dev/.minecraft` 仓库
- 梳理 [zh_cn.json](file:///Users/wyc/Library/Application%20Support/PrismLauncher/instances/TWR-1.20-Dev/.minecraft/kubejs/assets/frostedresearch/lang/zh_cn.json) 与 [en_us.json](file:///Users/wyc/Library/Application%20Support/PrismLauncher/instances/TWR-1.20-Dev/.minecraft/kubejs/assets/frostedresearch/lang/en_us.json)：
  - 移除 18 项正式内容与分级线索中的机械/内部术语（「连连看难度」「正常自动入档」「只有实际留在来件未学时才需手动学习」「同类材料每类只计算一次」「在绘图台直接把……摆上桌面联络，即可推导出……构想」等），精炼为简洁自然的玩家导向措辞。

## 验证

- 脚本校验全部 6 个中英文 JSON 文件语法、占位符数量一致、`KnowledgeLayer`/`JournalEnergyMeter` 全部引用的键存在、以及 `TWR` 323 条中英文键完全成对。
- `./gradlew --offline compileJava --console=plain` 编译通过（`BUILD SUCCESSFUL`）。
- 界面实际排版与文案观感待客户端进游戏验收。

## 文档

- 已同步更新 [workbench.md](../docs/knowledge/workbench.md) 与 [player-energy.md](../docs/research/player-energy.md)。
