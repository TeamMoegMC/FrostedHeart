# Scenario Cookbook 的 KS 脚本与界面动画

- 作者为 OpenAI Codex
- 时间为 2026-12-16 01:11:12 +08:00
- 状态为手册更新完成，已对照源码，未启动游戏

## 决策与文档影响

参考作者提供的六页《Scenarios 系统说明书 1.1》，直接扩写 [Scenario Cookbook](../docs/scenario/cookbook.md) 第八、九章。增加正文提交时机、富文本与翻译键、参数替换、命名调用、脚本队列和宏示例。旧幕指令、保存点、布尔值、任务书等待和客户端参数差异收在第十一章迁移表。

第十章专述 HUD、全屏对白、画布与源图坐标、图层提交、文字裁剪、转场方向和等待信号。连续演出与分段进度条只使用内置绘制指令和原版资源。保持一份手册，不改运行代码、整合包或原 PDF。

## 核对与后续

核对 ScenarioParser、BaseScenarioRunner、StringTextComponentParser、ClientControl、LayerManager、RenderParams、Transition 和 GL 绘制路径。手册 7 段 JSON 可解析，检查了章节和文件链接、表格列数、标签、阶段去向、图层配对、指令名及 15 个转场名称。按用户要求未运行 GameTest 或客户端。实际字形、宽高比、点击位置和镜头节奏尚待游戏内确认。
