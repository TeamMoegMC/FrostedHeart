# 绘图台风道、汽缸与演算一键完成

- Time: `2026-12-26 15:18:46 +08:00`
- Author: `OpenAI Codex，开发与验证`
- Status: `completed`（客户端实测未完成）
- Scope: FrostedHeart 绘图台、研究任务、个人精力与回归测试

## Completed

- 风道与汽缸接入 `TimedDeskPanel`。成功结算后保存经过炭床的通路或完成进排汽和回程的装配。
- 提取 `DeskCompletionTimer` 让演算与各小游戏共用倒计时、取消和精力提示。演算保留纸笔开局，手动与代做共用 `finishCalculation`。新牌局使旧倒计时失效。
- 更新[个人精力](../docs/research/player-energy.md)、[绘图台](../docs/research/gameplay-and-integrations.md)、[札记](../docs/knowledge/workbench.md)、知识定义、编写指南、阶段说明与 GameTest 索引。整合包数据无需改动。

## Decisions

- 风道采用基础拼图费用。汽缸还需密封、推动和回程，采用高阶转镜子的费用。按玩家要求，5 数字演算与绘图同价，每次代做一局。保留必需的研究员劳动。

## Validation

- Java 17 离线编译通过。[42 项 Forge GameTest](../build/desk-auto-tests.log) 全部通过，覆盖 `frostedresearch_energy`、`frostedresearch_matching`、`frostedresearch_m4`、`frostedresearch_steam`、`frostedresearch_drafting` 和 `frostedresearch_foldline`。
- 客户端测试工具首次启动未加载，修正路径和工具编译后进入 Forge 加载。另一客户端同时运行，可用内存较低，主动终止本次独立客户端。未操作玩家存档。

## Remaining

- 内存充足时检查三个按钮的实际布局、点击、倒计时与刷新。临时工具位于 `build/desk-auto-src`，测试实例位于 `build/desk-auto-client`。
