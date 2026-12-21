# Scenario 任务详情直接显示奖励

- 作者为 OpenAI Codex
- 时间为 2026-12-22 03:34:24 +08:00
- 状态为已完成，编译和语言检查通过

`ObjectiveScreen.Details.inbox` 直接排列奖励图标和内容，移除个人与团队收件箱标题及对应中英文键。满包提示改为说明如何继续领取。保留待领取标记、领取按钮和服务端分配规则。同步更新[使用指南](../docs/scenario/user-guide.md)。

JDK 17 离线 `compileJava joinLang` 通过，见 `build/scenario-reward-labels.log`。核对中英文合并文件、奖励绘制分支及 Git 差异。未启动图形客户端。
