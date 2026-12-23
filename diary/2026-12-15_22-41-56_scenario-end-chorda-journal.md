# Scenario 统一剧情结束指令与 Chorda UI 任务日志

- 作者为 OpenAI Codex
- 时间为 2026-12-15 22:41:56 +08:00
- 状态为已实现，已编译，未实机验证

## 决策与实现

任务触发时已有保存的 `next`，因此 `ActCommand.end` 默认把转移交给 `ObjectiveManager`。需要根据脚本选择改变结果时可用 `@end next=...`。目标沿用 `ObjectiveRegistry` 的阶段名和特殊值。旧的六种任务结束指令保留为兼容入口。普通剧情的 `@end` 复用 `ControlCommands.s`。

更新白桦站、雪中电台、开发目录下的相应脚本和北线示例。调整 `ObjectiveGameTests` 里的脚本片段，覆盖默认事件返回、默认完成和覆盖配置的目标。

`ObjectiveScreen` 改用 `PrimaryLayer` 和 `CUIScreenWrapper`。左右面板分别绑定 `LayerScrollBar`，用 `Button`、`TextButton`、`ItemSlot` 和 `TextField` 展示条目、操作和条件。打开时优先定位追踪项，进度刷新只重建详情。保留左上角 HUD、快照和操作包协议。

文档更新在 `docs/scenario/stages.md`、`user-guide.md`、`developer-guide.md`。

## 验证与剩余工作

- 模组仓库离线 `compileGameTestJava -x processResources` 成功，日志在 `build/scenario-cui-compile.log`。静态核对白桦站和北线的脚本目标、白桦站和雪中电台的开发副本。全仓 `git -c core.whitespace=cr-at-eol diff --check` 通过。
- 检查本机整合包仓库 `I:/twr/.minecraft`，未找到 AGENTS.md 或相关任务结束指令、示例任务引用。未修改整合包仓库。
- 按用户要求未运行 GameTest 或游戏。窄屏布局、拖动滚动条和追踪切换时的剧情衔接仍待实机确认。
