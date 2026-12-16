# 个人精力与绘图台

状态　已核对源码与服务端 GameTest。2026-12-16 复核转镜子一键完成。其余内容核对于 2026-12-06。范围包括服务器端个人精力、事件想法、绘图台一键完成、绘图台细想深化和 Tab 健康信息。

代码入口：[PlayerEnergy](../../src/main/java/com/teammoeg/frostedheart/content/health/energy/PlayerEnergy.java)、[HealthCommonEvents](../../src/main/java/com/teammoeg/frostedheart/content/health/handler/HealthCommonEvents.java)、[IdeaAcquisitionService.chance](../../src/main/java/com/teammoeg/frostedresearch/knowledge/IdeaAcquisitionService.java)、[KnowledgeService.ponderDetailed](../../src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeService.java)、[JournalEnergyMeter](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/ui/JournalEnergyMeter.java)、[FRConfig](../../src/main/java/com/teammoeg/frostedresearch/FRConfig.java)、[DeskCompletion](../../src/main/java/com/teammoeg/frostedresearch/knowledge/game/DeskCompletion.java)、[DrawDeskContainer.autoComplete](../../src/main/java/com/teammoeg/frostedresearch/gui/drawdesk/DrawDeskContainer.java)。

## 使用精力

按住 Tab 指向「健康信息」可看到当前精力、事件想法概率倍率和基准刻度，打开后也能查看；知识札记顶栏「抄录台」左侧的精力槽（`JournalEnergyMeter`）同样实时展示当前精力与恢复提示。初始值为 25,000 点。普通事件想法的概率乘以触发者精力 / 25,000，最终最多 100%。精力为 0 时仍可主动联络、手动解题和推进研究。显式必得的行为想法照常发放。检验旧零件得到的团队研究灵感由旧研究系统管理。

所有手动开局、重开、连线及盖章都免精力。绘图台在支持的任务上提供「一键完成」，悬停可见当前精力、费用、耗时和不足数额。

| 任务 | 等待时间 | 完成时扣除 |
|---|---:|---:|
| 填满的拼图、用完零件的拼图 | 10 秒 | 5,000 |
| 0 级转镜子 | 10 秒 | 5,000 |
| 1 级转镜子 | 15 秒 | 8,000 |
| 2 级转镜子、3 级蒸汽能量塔 U 形管 | 20 秒 | 10,000 |
| 图纸绘制 | 30 秒 | 25,000 |

时间按 20 个服务器游戏刻/秒计算。玩家在同一绘图台菜单内等待，取消、退出或断线可以保留手动进度。服务器到期复核当前研究运行、阶段、任务和余额。只有成功新增这次小游戏胜利才扣费。队友先完成、余额不足或任务变动都不扣费。

所有转镜子图纸都由 `DrawingDeskTileEntity.finishAutoFoldline` 校验布局。玩家已经摆对时保留原解，否则用这张图纸的标准答案。成功后在同一台重开可以看到通过校验的布局。

绘图台「随想」与「细想一会儿」的**沉思**（`KnowledgeWorkbenchActionPacket.Action.PONDER`）同样接入个人精力：
- 队伍已有可推进的开放想法/研究时，每人每日可沉思一次，成功揭示或深化提示后扣除 `FRConfig.SERVER.knowledgePonderEnergyCost`（默认 `2,000`，范围 `0..100,000`）；无可用新提示或精力不足时不扣费。
- 队伍处于无开放想法空窗期（`!hasOpenIdea()`）时，沉思免费（`0` 精力）且允许同一游戏日内连续将活跃线索深化至最高级，确保精力归零时仍不会卡死想法引导。

## 自然增减

`frostedheart:energy` 能力为每名玩家保存带小数的余额，显示和支付使用整数部分。服务器每 20 刻为在线且存活的生存/冒险玩家结算一次。

- 令 E 为余额（点），X = E + 10,000。D 为当前脂质、碳水、蛋白质、蔬果四项平均百分数 / 100，范围 0～1。
- t 为自上次睡眠以来的在线结算秒数 / 1,200。Q 是睡眠质量。尚无睡眠记录时 S = 0，否则 S = Q / (t⁶ + 2Q)。M = 30,000 × (0.5 + S)。
- 每秒变化点数为 `[0.3934 × (1 − X/M) + 1.3493 × (D − 0.4)] × X / 1,200 / N`。N = 1 + 0.8 × (同队在线人数 − 1)，最低取 1。结算后最低 0。
- 睡满 100 刻后，每个以黄昏划分的游戏日可重记一次。用玩家所在处的环境等效温度 T（°C）和全身按面积加权的衣物换热比例 F，计算 `Q = 10^(4 − |T + 30/(0.5 + F) − 40|/10)`。较好的睡眠让增益维持更久。过热或失温时，距睡眠的时间继续增加，自然增减暂停。
- 死亡重生取整数余额的一半并向下取整，清除睡眠与桑拿余效。正常跨维度、离线重登保留状态。

## 直接奖励

直接奖励按同一队伍人数系数 N 折算，余额最多补到 **90,000**。已高于 90,000 时发放量为 0。自然结算使用上述公式。

- 桑拿设备每 1,000 刻检查符合原有房间、供热、归属和卸甲条件的玩家。一次补 1,000，随后每 5 个在线秒再补 9，共 230 次。完整单人奖励 3,070。余效期间再进入桑拿房也只领这一轮。房内的热环境仍按自身短时效果结算。
- 每日厨房成功兑现一道心愿菜时，以当天菜单记录的已吃食物种数 K，奖励 `floor((5,000 + 当前整数精力) × min(K/200, 0.5))`。独立 `dailykitchen` 通过 Forge IMC `wanted_food_reward` 通知一次成功领取。超过次数限制、普通进食和重复吃已兑现的菜均由独立模组处理。仅安装 Frosted Heart 时，沿用内置厨房规则。
