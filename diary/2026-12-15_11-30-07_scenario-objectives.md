# Scenario 阶段与日志

作者 Codex

统一剧情和任务的阶段表、玩家存档、变量作用域和前台调度。客户端就绪后直接启用，移除 init.ks 启动和旧等待命令。原任务系统未改动。新增 O 键日志、HUD 追踪、状态同步和归档。

参见 docs/scenario/stages.md 和 examples/radio.json、radio.ks。旧剧情内容需改写为阶段表。

两轮 frostedheart_scenario GameTest 各 11 项通过，最后一次构建成功。git diff --check 和示例 JSON、标签检查通过。客户端界面和示例尚未在游戏中实测。
