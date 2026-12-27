# Scenario 任务和触发器奖励收件箱

- 作者为 OpenAI Codex
- 时间为 2026-12-22 02:11:24 +08:00
- 状态为已实现，服务端 GameTest 与客户端列表排序检查通过

## 决策与实现

任务与触发条目共用 `rewards` 和 `reward_mode`。新增 `ObjectiveRewards` 集中处理模板、入箱快照与实际发放，避免在条件求值和脚本重播时重复发奖。沿用个人和团队任务 NBT、日志快照与操作数据包。触发器被选中时入箱，任务在正常或强制完成时入箱。所有奖励由玩家点击领取，指令使用领取者的等级 2 命令源。

团队默认按当时成员 UUID 每人一份，另支持全队唯一。全队唯一奖励部分领取后，剩余物品转到该领取者的个人份。调试重置保留未领内容。待领任务置顶并禁止归档，列表选中与追踪独立，完成的任务不能手动切换追踪。

更新 [阶段表](../docs/scenario/stages.md)、[示例](../docs/scenario/examples/radio.json)、Cookbook、使用指南和开发指南。未改整合包或已有 KS 即时发放指令。

## 验证与后续

JDK 17 离线运行 `runGameTestServer -PgameTestNamespaces=frostedheart_scenario -PgameTestDirectory=build/scenario-rewards-gametest`，23 项全部通过。新增用例覆盖优先级、读档与变更定义、禁止归档和追踪、重复点击、两名模拟玩家组建 FTB 队伍、强制完成、指令目标、满包与 130 件带 NBT 的共享物品分次领取。日志在 `build/scenario-rewards-gametest.log`。

临时探针调用 `ObjectiveScreen.rebuildLists` 验证个人与共享待领行优先、领完恢复剧情顺序及追踪保持，见 `build/scenario-rewards-probe.log`。中英文合并语言文件、示例 JSON 和 Git 差异检查通过。未启动图形客户端，实际按钮布局与多人客户端同步仍待实机确认。
