# 提交前精简开发日志与 GameTest

- 时间 `2026-12-04 03:30:34 +08:00`
- 作者 小怪（OpenAI Codex）
- 范围 12 月 1–4 日待提交的温场、WoodTrim 和仓库记录，以及随工作区变更的测试。

将 50 篇未提交的阶段记录归并到[温场摘要](2026-12-04_03-25-00_thermal-development-and-validation.md)和[WoodTrim 摘要](2026-12-04_03-25-01_woodtrim-development-and-validation.md)。仓库 GUI 独立保留，后来产生的 WoodTrim 接弹验证继续单独记录。原文、原始运行日志和 Windows 专用材料面计时夹具保存在本地归档。现行系统行为无变更。温场两篇文档和风道计划的相关链接指向新摘要。

`TiledThermalFieldGameTests` 复用三个孤立区段用例相同的建场、注入初始焓和推进步骤。风道、材料前沿及区段换热用例删除重复打印，继续以断言核对导热、守恒、路由和驻留。所有功能用例入口均保留。

使用 Java 17 和普通地形，以同一世界种子运行两次 `runGameTestServer`。使用 `frostedheart_tiled_thermal,frostedheart_tiled_ventilation,frostedheart_tiled_geometry,frostedheart_material_frontier,frostedheart_firearm_greybox,frostedheart_town_ui,frostedheart_warehouse_network`。整理前后均通过 76 项必需用例并以退出码 0 结束。原始输出与复现脚本保存在本地归档。本轮验证用于检查精简前后的功能回归。
