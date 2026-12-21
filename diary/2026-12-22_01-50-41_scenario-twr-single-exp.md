# 冬季救援剧情单参数表达式与个人标记

- 作者为 OpenAI Codex
- 时间为 2026-12-22 01:50:41 +08:00
- 状态为已完成，已通过服务端测试

## 整合包

中英文 `config/fhscenario/prelogue.ks` 都改用 `@eval exp="returning = global.client.preloguePlayed || 0"` 和 `@eval exp="scale = global.uiScale || 2"`。保留任务局部变量供后续阶段使用。图层的参数插值与 `setCookie` 仍按各自的参数规则执行。整合包当前脚本没有旧式 `emb`。

团队阶段默认读取团队标记。`01_landing.json` 和 `02_guide.json` 改用 `scope: personal` 检查在线队员的离舱记录。`chapter1_act2.ks` 将讲解选择写入 `personal.flags.twr_guided`，与 `participant_flag` 的读取范围一致。保留 1 个个人任务和 16 个 FTBQ 团队绑定。

## 模组与验证

沿用当前分支的 `ScenarioParser.createCommand`、`EmbNode` 和 KScript，未修改 Java。修正 [Cookbook](../docs/scenario/cookbook.md) 与 [开发指南](../docs/scenario/developer-guide.md) 的过时参数说明、赋值及格式化示例。

独立 Forge GameTest 运行 22 项全部通过，含临时整合包用例，见 `build/twr-exp-test.log`。模拟中英文客户端应答、完整与跳过路线、领取后读档、单人队伍投票及 FTBQ 完成至工作台。两个仓库分别检查差异和脚本，未进行多人客户端或 HUD 渲染实测。
