# 风力利用

- Status: Current
- Last verified: 2026-12-06
- Scope: 《冬季救援》T2 风力利用、机械设计理论、原型机试转及旧档配方承接
- Code anchors: `the_winter_rescue:wind_utilize`、`the_winter_rescue:mechanical_design_basics`、`the_winter_rescue:research/vawt_prototype_two_direct`、`VawtTrials`、`ResearchStages.next`、`PendingResearchProofs`、`LegacyResearchBridge`

右键手摇曲柄 `create:hand_crank` 且操作被接受时，有 0.02% 基础概率产生想法。也可以在绘图台联络手摇曲柄和麻布或铁板的观察。队伍学会想法并掌握青铜小齿轮设计后开题。

1. 完成三叶风轮俯视图。用圆规画半径 12 mm 的轮毂，再画三条从圆周到 R64 的叶片。每两片相隔 120°。图上标出轴心和两片叶尖。
2. 进入「拼装原型机」时，按队伍档案是否已有「机械设计基础」选定路线。两条路线都做一次「用完零件的拼图」。
   - 已掌握理论的队伍临时解锁二号机直制配方。用 4 麻布、1 防腐木栅栏和 1 传动杆直接造二号机，再推进到「二号机试转」。
   - 其余队伍用同样的材料造一号机。一号机第一次带动传动杆后会损坏。拆下损坏原型机，完成「填满的拼图」并用损坏件制成二号机。丢失损坏件时，可在「二号机试转」阶段重造一号机来补做。
3. 把二号机放在顶部见天、周围开阔的位置，正下方接一根竖直的 Create 传动杆。带动传动杆后，二号机原位变成布质垂直式风力涡轮。现场检视该涡轮，再回绘图台定稿，获得布质、金属和合金三项设计。

风力一、二号分别保留 `frostedheart:vawt_prototype_one` 和 `frostedheart:vawt_prototype_two` 两个物品 ID。放置时都使用 `frostedheart:mechanical_prototype`，型号由 `VAWTBlockEntity` 保存，选取方块时返回对应物品。一号机试转损坏后拆下仍掉落损坏件，二号机成功后转为正式布质风机。

装配阶段保存路线选择，后续获得或遗忘理论时沿用原选择。两台原型分别在第一次放置时显示试转方法。试转沿用普通风轮的环境与动力判定，并确认正下方传动杆的动力源就是该原型。若在检视前拆掉试转产物，可重做二号机。旧档的三项配方效果按 [旧档映射](../research/legacy-content-disposition.md) 承接。
