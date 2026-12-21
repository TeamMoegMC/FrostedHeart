# 序章物资改用个人任务奖励

- 作者为 OpenAI Codex
- 时间为 2026-12-22 02:55:50 +08:00
- 状态为已完成，服务端测试通过

## 整合包

将 `prelogue_rewards.ks` 中的五条 `@giveItem` 迁至 `config/fhscenario/objectives/twr/00_prologue.json` 的 `supplies` 触发器奖励。个人任务在装备教学前即可领取铁瓶（1000 mB 净水）、铁锹、3 粒镁、16 份军用口粮和兔毛手套。中英文 `prelogue.ks` 提示在任务日志领取物资，离舱时提醒未领取的奖励仍在原任务中。五分钟极温抗性留在原调用位置，移除旧子脚本。未改动团队任务。

## 模组与验证

沿用 `ObjectiveRewards` 和 `ObjectiveManager.action`，未改动模组实现及接口，现有系统文档无需调整。核对旧脚本物品 ID、数量和注册项，两个仓库按 CRLF 检查差异通过。

独立 Forge GameTest 24 项全部通过，含临时整合包用例，见 `build/twr-rewards-test.log`。覆盖中英文完整与跳过路线、教学前领取、完成后补领、已领和未领读档、重复领取、仅一格可用时的分次领取、铁瓶流体与后续 FTBQ 团队流程。未实测图形客户端。旧存档已经触发的条目不会因修改 JSON 追溯发奖。
