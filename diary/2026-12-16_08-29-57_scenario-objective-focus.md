# Scenario 任务专注与团队剧情中途加入

- 作者为 OpenAI Codex
- 时间为 2026-12-16 08:29:57 +08:00
- 状态为已实现，离线编译通过，未运行游戏

## 决策与实现

在 ObjectiveScreen 详情中复用 Chorda CheckBox。个人任务可以预先勾选，按玩家与任务保存，追踪时生效。任务顶层 `force_focus` 默认为 false。强制专注只锁定勾选，允许主动切换。团队不提供手动专注。专注时保留其他任务的进度和个人补完队列，跳过其他团队段、投票和相关通知。

ObjectiveManager 在团队阶段检查期间持续吸纳符合 participant_flag 且未专注其他任务的队员。强制团队任务沿用原追踪备份。TeamObjectives 移除退出者及选票，保存按顺序结算的选项目标。新加入者从段首跟随既有决定，参与未完成的投票。普通团队段仍以触发时的就绪队员为准。

更新 docs/scenario 下的用户指南、阶段表、开发指南和 Cookbook Markdown。未改整合包或先前发布的 PDF。

## 验证与后续

JDK 17 离线 compileGameTestJava 和 joinLang 成功，日志见 build/scenario-focus-compile.log。核对中英文 JSON 及 git diff --check。沿用用户不运行测试的要求，未执行 GameTest 或客户端。多人中途加入、选票倒计时、重登恢复及实际复选框布局待实机确认。
