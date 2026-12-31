# 蒸汽动力

- Status: Current
- Last verified: 2026-12-28（在整合包客户端里照本页走过一遍。细节按 2026-12-14 的源码核对）
- Scope: 《冬季救援》蒸汽动力的想法、绘图台任务、青铜样机和旧研究接续
- Code anchors: [项目 steam_powerd](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/steam_powerd.json)、[CylinderGame](../../src/main/java/com/teammoeg/frostedresearch/knowledge/game/CylinderGame.java)、[SteamTrial](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/SteamTrial.java)、[LegacyResearchBridge](../../src/main/java/com/teammoeg/frostedresearch/knowledge/LegacyResearchBridge.java)

## 从烧水到开题

在灶台烧水时观察[汤锅](observations-and-notes.md#汤锅里的水正在沸腾)。绘图台联络这次观察和「手摇曲柄设计」，风箱观察可以降低难度。成功操作手摇曲柄也能产生想法。按 25,000 点精力计算，每次被接受的交互有 0.02% 基础概率，队伍记录水沸腾后加 1 个百分点，有风箱观察再加 0.05 个百分点。见[想法](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/ideas/steam_powerd.json)和[联络](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/links/steam_powerd.json)。

有想法和手摇曲柄设计即可开题。机械传动还授予曲柄滑块研究所需的齿轮设计。流体管道直接开放，简易高炉提供铸铁。[动力合成器](electron-tube.md#动力合成器)有想法和电子管设计即可开题，可以先于蒸汽动力完成。

## 绘图台

想法图标是汤锅和手摇曲柄。研究列表以青铜蒸汽引擎标识本项目，右页列出三种材质的引擎和飞轮设计。每项设计用对应的成品做图标。

1. 在 14×7 格上布置至多 20 格缸壁、沿行程长 2 格且高 3 格的活塞和一只排气阀。点击汽源，活塞前进 5 格后停汽。点击闪烁的阀门，按住活塞向左拖回原位。只有汽口到盘边的连通路径才会显示漏汽。回程逐格检查排气路径。
2. `DrawingDeskTileEntity.cylinderAction` 按本轮研究及任务保存装配和行程。服务端重放零件放置和操作。成功后进入 `experiment_review`。有 `the_winter_rescue:slider_crank` 就继续，否则先给「怎样让压杆沿直线往返？」想法。研究页保留已完成的汽缸步骤，提示先完成这项研究。取得成果后在原研究推进。
3. 在进排汽演算完成一局 `level: 4` 的连连看。此时该队可临时使用[两条青铜动力合成配方](../../../TheWinterRescue/kubejs/server_scripts/src/recipes_types/create/mechanical_crafting.js)。用量和定稿后相同。

## 让蒸汽机带动飞轮

研究任务只要求制作本次青铜机组，观察飞轮运转。装配顺序见 JEI 的铸铁装配台分类，也可观看装配台「思索」。玩家首次放置 [任一蒸汽引擎或飞轮](../../../TheWinterRescue/kubejs/data/frostedheart/tags/blocks/steam_drive.json) 时收到一次摆放教学，参见 [steam_drive](../../../TheWinterRescue/config/fhtips/tips/steam_drive.json)。

本队通过[铸铁装配台](../hand-assembly.md)或动力合成器产出青铜引擎和飞轮时，`SteamTrial.crafted` 为成品记录队伍、研究轮次和任务。引擎背靠锅炉，锅炉下面放燃烧器。沿引擎正面空出一格再放飞轮，轮轴与引擎朝向垂直。给锅炉加水、燃烧器加燃料。玩家给锅炉添水也算一次倒水，有机会获得[流体运输](fluid-transport.md)想法。

也可以在主实验台授权研究员。依照 `RigStep.Steam` 的四个位置摆放设备，或备在镇仓，由研究员领用。研究员给实际锅炉加水并退回空桶，给燃烧器放燃料。交接时水、热量和燃料留在设备中。设备所在区块恢复活动后继续运转。

服务端检查同轮机组、引擎输出、飞轮连接与实际转速。成功后可保留机器，回绘图台定稿，永久开放青铜、铸铁、钢的引擎和飞轮共六条配方。六件设备都能在铸铁装配台上手工制作，也能用动力合成器制造。T2 的铸铁装配台任务在获得铸铁后可选。[蒸汽能量塔](generator-t2.md)可并行研究，开题检查一级塔、普通耐火砖和简易高炉。

## 旧档

新研究只授予设计。旧版 `steam_powerd` 完成记录承接完成资格和六条配方。仅有部分效果时按旧 ID 逐项承接，已有投入的队伍取得想法。旧研究附送的引擎 `57f02c832f354f6f` 和飞轮 `c59910e60b74917` 没领的，登录时补发，各查自己的领取记录。
