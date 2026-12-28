# 个人精力与绘图台

状态　2026-12-28 核对演算等级、纸笔和「拆开看看」。2026-12-26 核对小游戏一键完成、演算与研究员委托的源码。其余内容核对于 2026-12-06。范围包括服务器端个人精力、事件想法、绘图台一键完成、绘图台细想深化和 Tab 健康信息。

代码入口：[PlayerEnergy](../../src/main/java/com/teammoeg/frostedheart/content/health/energy/PlayerEnergy.java)、[HealthCommonEvents](../../src/main/java/com/teammoeg/frostedheart/content/health/handler/HealthCommonEvents.java)、[IdeaAcquisitionService.chance](../../src/main/java/com/teammoeg/frostedresearch/knowledge/IdeaAcquisitionService.java)、[KnowledgeService.ponderDetailed](../../src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeService.java)、[JournalEnergyMeter](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/ui/JournalEnergyMeter.java)、[FRConfig](../../src/main/java/com/teammoeg/frostedresearch/FRConfig.java)、[DeskCompletion](../../src/main/java/com/teammoeg/frostedresearch/knowledge/game/DeskCompletion.java)、[DrawDeskContainer.autoComplete](../../src/main/java/com/teammoeg/frostedresearch/gui/drawdesk/DrawDeskContainer.java)。

## 使用精力

按住 Tab 指向「健康信息」可看到当前精力、事件想法概率倍率和基准刻度，打开后也能查看；知识札记顶栏「抄录台」左侧的精力槽（`JournalEnergyMeter`）同样实时展示当前精力与恢复提示。初始值为 25,000 点。普通事件想法的概率乘以触发者精力 / 25,000，最终最多 100%。精力为 0 时仍可主动联络、手动解题和推进研究。显式必得的行为想法照常发放。在抄录台「拆开看看」旧零件不用精力，得到经验和一条提示，见[抄录台](../knowledge/workbench.md#同一界面内抄录)。

## 绘图台一键完成

手动开局、重开、连线及盖章都免精力。绘图台的 `minigame` 任务点「一键完成」，`calculation` 牌局点「代做一局」，由 `DeskCompletionChoices` 提供「消耗精力」与「城镇代做」。个人精力不足时仍能选择城镇。只有已经用纸笔开局的演算才能交给研究员。想法联络的牌局不使用这两个选项。

### 消耗精力

个人方式沿用 `DeskCompletion` 的固定费用。悬停可见当前精力、费用、耗时和不足数额。

| 任务 | 等待时间 | 完成时扣除 |
|---|---:|---:|
| 0 数字演算 | 5 秒 | 2,500 |
| 两种拼图、规划风道、0 级转镜子、1 数字演算 | 10 秒 | 5,000 |
| 1 级转镜子 | 15 秒 | 8,000 |
| 2 数字演算 | 15 秒 | 10,000 |
| 2 级转镜子、3 级蒸汽能量塔 U 形管、拼装单作用汽缸 | 20 秒 | 10,000 |
| 3 数字演算 | 20 秒 | 15,000 |
| 4 数字演算 | 25 秒 | 20,000 |
| 图纸绘制、5 数字演算 | 30 秒 | 25,000 |
| 6 数字演算 | 35 秒 | 30,000 |
| 7 数字演算 | 40 秒 | 35,000 |

时间按每秒 20 个服务器游戏刻计算。玩家在同一绘图台菜单内等待，取消、退出或断线可以保留手动进度。服务器到期复核当前研究运行、阶段、任务和余额。只有成功新增一次胜利才扣费。任务已满、余额不足或任务变动都不扣费。

演算按罗马数字牌数计价。6 级和 7 级要更好的笔，游戏里还没有，整合包的研究最高用 5 级。取消不退还已用的开局纸笔，代做成功不另扣消牌笔耗。重开会使原倒计时失效。`DrawingDeskTileEntity.finishCalculation` 调用 `KnowledgeService.recordCalculation` 增加一局，仍需下一局时自行重开，必需的研究员劳动单独计算。

### 城镇代做

委托不扣个人精力，也不要求玩家留在绘图台。开工条件和满员工时取自[数据包](../knowledge/definitions.md#绘图台的城镇代做)。下表是内置默认值，时间按每秒 20 个游戏刻折算，只累计在岗工时。

| 任务 | 满员工时 | 满员人数 | 最低教育等级 |
|---|---:|---:|---:|
| 0 数字演算 | 1 分钟 | 1 | 0 |
| 两种拼图、规划风道、0 级转镜子、1 数字演算 | 2 分钟 | 1 | 0 |
| 1 级转镜子 | 3 分钟 | 1 | 0 |
| 2 级转镜子、3 级 U 形管、汽缸、2 数字演算 | 4 分钟 | 2 | 0 |
| 3 数字演算 | 5 分钟 | 2 | 1 |
| 4 数字演算 | 7 分 30 秒 | 2 | 1 |
| 图纸绘制、5 数字演算 | 10 分钟 | 2 | 1 |
| 6 数字演算 | 12 分 30 秒 | 3 | 2 |
| 7 数字演算 | 15 分钟 | 3 | 2 |

研究所把本次委托和实验台一起[分派给合格的研究员](../knowledge/experiment-table.md#研究所的实验操作岗位)。缺人时由已到岗的人继续做。例如 5 数字演算需要 24,000 人刻，只有一名合格研究员时总共要工作 20 分钟。按默认 8:00–18:30 的班次，每天最多工作 10,500 刻，所以这项委托满员也会跨班。没人可用、下班、研究所暂停岗位或研究待机时保留进度。

每张绘图台可接受一份委托，同一次研究的同一任务在全队只能有一份委托。札记的阶段任务显示绘图台位置和进度。可在小游戏或札记中取消，取消会清空委托进度、释放岗位，保留玩家手动盘面。拆除绘图台会撤单。玩家先手动完成小游戏也会释放岗位。委托中的演算保留当前一局，不能在原台消牌、重开或改派其它演算。完成只记一局，不抵扣必需的 `labor`。

服务端通过 `DrawDeskContainer.townWork` 处理 `AUTO_TOWN_STATUS`、`AUTO_TOWN_START` 和 `AUTO_TOWN_CANCEL`。[`DeskAssignments`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/DeskAssignments.java) 在接单时保存工时和人员要求，已接单的条款不随配置重载改变。委托存在 `TeamExperimentData.desk_jobs`，`ExperimentRunClock` 每 20 刻复核进度和结果。区块卸载后仍可结算，服务器停机不计时。原台通过 `town_calculation_wins` 记录交接时该任务已有的牌局胜数，区块重载后对照队伍记录清理已结算的牌局。

### 完成后的盘面

风道按 `AirflowGame.solution` 重新挖出经过炭床的通路并检查漏风。汽缸按 `CylinderGame.completeCycle` 先尝试玩家的装配，无法完成冲程时改用标准装配，通汽、开阀并让活塞回到原位。两者都在成功记录胜局后保存盘面。

转镜子与两种拼图由 `DrawingDeskTileEntity.solution` 和 `drawingAction` 校验布局。玩家已经摆对时保留原解，否则用这张图纸的标准答案。任务在区块卸载期间通过，重新打开后也能看到解法。

## 沉思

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
