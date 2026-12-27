# Scenario 任务排序、自动追踪与白桦站剧情

作者 Codex

## 变更

ObjectiveScreen 收到快照后统一按状态和 ID 排列日志、归档和追踪列表。左上角 HUD 为进度保留宽度。已追踪任务完成或失败后，ObjectiveManager 在整轮解锁检查后依序补位，跳过未解锁、已结束、归档及已经追踪的条目。手动取消和调试重置不触发补位。

PlayerTriggers.Move 复用移动阈值显示当前距离和上限，保留原先超过距离才命中的判定。白桦站 10 个脚本段增加对白，等待改为原来的 3 倍，距离改为原来的 2 倍，同步 docs/scenario/examples/birchline 与开发目录 run/config/fhscenario。使用说明更新于 docs/scenario/stages.md。

## 验证与剩余工作

核对三份 JSON、脚本标签、运行目录副本及 git diff --check。补充自动追踪及移动进度 GameTest 用例。沿用此前不运行测试的要求，未编译、未运行 GameTest 或实机验证。已完成的存档不会因更换示例自动重播，重看可使用日志里的重置任务。
