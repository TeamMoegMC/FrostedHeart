# 玩家标记与过程式脚本
Codex，2026-12-15。ScenarioFlags 保存玩家标记和已完成定义，JSON 监听变化。ScriptExpression、ScriptValues 与 LoopNode 支持五类值、转换、分支和跨 Tick 循环。负数条件现在为真。同步 docs/scenario/user-guide.md 和 developer-guide.md。
中断前服务端日志 6/6 通过，独立复跑 frostedheart_scenario 6/6，Gradle 退出码 0，耗时 2 分 51 秒，git diff --check 通过。未进行真实客户端重连或多人联机验证。
