# 风力利用

- Status: Current（按源码和正式数据核对）
- Last verified: 2026-12-28（正式配方的固定 ID 和同图配方，其余核对于 2026-12-24）
- Scope: 《冬季救援》T2 风力利用、原地改进、布质风机试转与 0.6 旧档承接
- Code anchors: `the_winter_rescue:wind_utilize`、`the_winter_rescue:mechanical_design_basics`、`VawtTrials`、`VAWTBlockEntity`、`ResearchStages.next`、`LegacyResearchBridge`

右键手摇曲柄 `create:hand_crank` 且操作被接受时，有 0.02% 基础概率产生想法。也可在绘图台联络手摇曲柄与坚韧布料或铁板的观察。队伍学会想法并掌握青铜小齿轮设计后可以开题。

1. 完成三叶风轮俯视图。用圆规画半径 12 mm 的轮毂，再画三条从圆周到 R64 的叶片。每两片相隔 120°。画出轴心并标记两片叶尖。
2. 做一次把全部零件摆进匣子的拼图。进入装配阶段时，档案中的「机械设计基础」决定试制哪一种风机。两种配方都需要 4 份坚韧布料、1 个防腐木栅栏及 1 根传动杆。
   - 普通路线先试制一号原型机。放在上方见天、周围开阔的位置，正下方接竖直的 Create 传动杆。试转前的任务书、放置提示和绘图台只说明安装与观察。第一次带动传动杆时，一号机损坏停转，播放一次原版 `SoundEvents.ITEM_BREAK` 并飞出碎屑。附近 24 格内的同队玩家收到快捷栏提示。试转步骤完成后，绘图台显示本次故障的结论。回绘图台完成改进拼图，再手持锤子右击损坏的一号机两次。第一下后风机仍停转，第二下原位换成布质风机。支持 `hammer_dig` 的锤子可用，如石锤和青铜锤。
   - 已掌握机械设计基础时可直接试制布质风机，跳过一号机试转与改进。开阔地和传动杆的布置相同。
3. 布质风机实际带动正下方的竖直传动杆时，结果自动记入研究。回绘图台定稿，正式开放布质、金属和合金风机的三项配方。

普通路线在完成改进图纸后仍能补做一号机。让补做的风机带轴直至损坏，再敲击两次。拆下重放损坏的一号机，会保留停机状态和已经敲过的次数。直制路线也可用临时配方补做。

## 试制配方与验收

- 正式配方是 `the_winter_rescue:research/fabric_vawt`、`research/metal_vawt` 和 `research/alloy_vawt`，在整合包的 `shaped/new.js` 里写了固定 ID，加减别的配方不会让它们换号。
- 一号机 `the_winter_rescue:research/vawt_prototype_one` 和布质风机在工作台上的摆法相同。工作台给出队伍现在能用的那一张：研究期间是一号机，定稿以后是布质风机（`CraftingMenuMixin_Research`，GameTest `VAWTNetworkGameTests.sharedGridOffersTheRecipeThePlayerMayUse`）。
- 一号机物品 `frostedheart:vawt_prototype_one` 放置为 `frostedheart:mechanical_prototype`。风向和出力沿用风力涡轮的判定。一号机的结构损坏发生于带动传动杆时，现场没有可用研究记录也会停机。
- 临时配方 `the_winter_rescue:research/vawt_direct_trial` 直接产出 `frostedheart:fabric_vawt`，物品用 `WindDirectTrial` 标记可以参与直制试转。普通配方生产的布质风机按自身的正常磨损与动力规则运行。
- 放置试件时关联队伍的研究记录。已有多项可用记录时，可在试转前空手右击切换。若装配已通过、还没点进下一阶段，一号机仍能保留下轴试转的结果。正下方传动杆必须竖直、正在旋转，并以试件为动力源。普通空转与外部动力带动的传动杆都不会记分。
- 结题或放弃后撤回临时配方。阶段路线在进入装配阶段时固定。0.6 旧研究的三项配方效果继续按原映射承接。[旧档映射](../research/legacy-content-disposition.md)
