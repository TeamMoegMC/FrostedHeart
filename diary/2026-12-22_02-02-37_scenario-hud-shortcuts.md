# Scenario 任务 HUD 分行与剧情快捷键

- 作者为 OpenAI Codex
- 时间为 2026-12-22 02:02:37 +08:00
- 状态为已完成，离线编译及布局检查通过，尚未实机验证

## 实现

`ObjectiveScreen.hud` 保留任务名称、提示和阶段说明，首个未完成触发器和进度各自另起一行。用 `Font.split` 计算换行，缓存当前快照的布局，按行数绘制背景。为顶部天气条、章节标题和团队提示留出空间。任务日志按键显示在卡片右侧。

`ClientScene.hasHudDialogue` 判断 HUD 对话框和聊天栏剧情。跳过提示位于卡片下方，无追踪时单独显示。全屏由 `ImageScreenDialog` 在右上角绘制并处理跳过按键，选项链接优先。复用现有按键名称和翻译，补充游戏内鼠标绑定的响应。服务端继续、选择和投票逻辑不变。

更新 [使用指南](../docs/scenario/user-guide.md) 和 [开发指南](../docs/scenario/developer-guide.md)。未改整合包。

## 验证

JDK 17 离线 `compileGameTestJava` 通过，见 `build/scenario-hud-compile.log`。临时探针 `build/ScenarioHudProbe.java` 使用 Minecraft 的换行代码、模拟字宽和记录绘制边界的 GuiGraphics。128、170、224 宽度的长文本检查通过。中英文 320 宽度下验证任务有无追踪、章节标题、团队提示、普通与全屏跳过提示的位置，以及键盘、鼠标、组合键和未绑定时的提示，见 `build/scenario-hud-probe.log`。

按 CRLF 行尾检查代码和文档差异通过。未运行完整游戏客户端或服务端 GameTest。真实字体、按键输入和剧情切换仍待实机确认。
