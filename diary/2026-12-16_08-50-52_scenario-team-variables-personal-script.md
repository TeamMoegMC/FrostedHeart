# Scenario 团队变量、个人标记统计与个人插段

- 作者为 OpenAI Codex
- 时间为 2026-12-16 08:50:52 +08:00
- 状态为已实现，离线编译通过，未进行多人实测

## 决策与实现

新增 ObjectiveVariables 作为每个执行人的变量视图，复用玩家 Act 与 TeamObjectives 两处存储。团队任务局部及全局默认共享。个人任务判断标记取个人与团队的逻辑或，默认写入只改个人。团队脚本默认只读写团队标记，可显式使用 personal、personalTask 和 flagCount。个人与团队的标记订阅分开，个人覆盖不会取消队伍等待。

Chorda 队伍适配器提供含离线玩家的成员 ID。按当前成员的个人标记统计人数，在线取实际变量，离线从玩家能力存档按需读取，避免每 tick 重读存档。任务 flag 条件支持 scope 和 min。原来通过个人标记解锁的团队定义需要显式指定 personal 或 count。

指令侧仅新增 ActCommand.personal。独立的个人 Act 使用个人作用域、选择与队列，父 Act 保存返回位置，待个人段结束再继续。团队投票仍只处理父 Act 的选择。

## 文档和验证

更新 docs/scenario 下的 Cookbook、阶段表、使用指南和开发指南。修正个人前置标记解锁团队示例，增加独立选择示例。未修改整合包任务或重新导出 PDF。

JDK 17 离线 compileGameTestJava 与 joinLang 成功，见 build/scenario-team-vars-compile.log。检查 FTB Teams 2001.3.0 的成员获取实现以及 git diff --check。按用户之前的要求未运行 GameTest 或客户端。离线成员统计、同名标记回调、多人个人插段和重连的实际行为待实机确认。
