# Scenario 单任务追踪、剧情恢复点与待播队列

作者 Codex

## 实现

一次追踪一条。没有追踪目标时，仅在首次解锁时自动选择同轮 ID 最靠前的新任务。没有新解锁时不自动补入旧任务。旧存档多条追踪保留首个可用项。移动与交互条件仅在追踪中的任务阶段有效，显示条件和普通外部订阅保持原行为，切换前的移动位移通过 pausedAt 延续。

切换追踪中断旧脚本的等待和画面，未追踪的待播任务不运行。重新追踪及重登时从最近标签或 @save 重建对白，无可用恢复点时回到触发条目的脚本入口。保留玩家变量，重播不会撤销已有副作用。任务队列按触发顺序保存在 objectives.$stories，队列入口、待转移状态、恢复点返回栈和脚本内 queue 分别存档。重置任务会清理对应队列。

更新 docs/scenario/stages.md、developer-guide.md、中英文状态及白桦站示例，开发目录同步加入 found_switch 恢复点。

## 验证与剩余工作

离线 compileGameTestJava、joinLang 成功。补充单任务自动追踪、操作隔离、切换和跨读档队列用例。按此前要求未执行 GameTest 或运行游戏。静态检查 git -c core.whitespace=cr-at-eol diff --check 通过，ClientScene.java 原文件使用 CRLF。待实机检查 HUD 与全屏对话切换、重登等待及队列恢复。
