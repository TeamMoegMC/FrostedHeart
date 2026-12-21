# 任务卡下方并排显示剧情与日志快捷键

- 作者为 OpenAI Codex
- 时间为 2026-12-22 03:49:29 +08:00
- 状态为已完成，离线编译和布局检查通过

`ObjectiveScreen.drawHud` 把任务日志快捷键移到任务卡下方。剧情播放时左侧为跳过对话，右侧为任务日志，单个提示靠左。组合键名称过长时整行等比缩小。保留无追踪时的单独跳过提示和全屏右上角提示。同步更新 [使用指南](../docs/scenario/user-guide.md) 和 [开发指南](../docs/scenario/developer-guide.md)。

JDK 17 离线 `compileJava` 和差异检查通过。临时探针 `build/ScenarioHudRowProbe.java` 使用模拟字宽和变换后的绘制坐标，验证中英文 320 宽度下的并排顺序、单项对齐、长组合键缩放、团队提示及章节标题避让。见 `build/scenario-hud-row-compile.log` 和 `build/scenario-hud-row-probe.log`。未启动完整客户端，实际字体效果待实机确认。
