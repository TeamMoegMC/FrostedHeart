# 简单机械的实验室装配

- 状态｜已实装
- 核对日期｜2026-12-02
- 范围｜动力石磨、动力锯、鼓风机的想法、首台设备和旧档接续
- 源码锚点｜`MillstoneBlockMixin`、`TreeStumpTileEntityMixin`、`ExperimentTableBlockEntity.select`、`KnowledgeService.finishResearch`、`ResearchStages.skipKnownOpening`、`LegacyResearchBridge`

## 动力石磨与动力锯

学会相应想法后，在绘图台开启研究。到封闭实验室，在实验台选用该项目的装配实验，把材料摆在场地内的实验桌上并开始装配。运行 200 游戏刻（20 TPS 时为 10 秒）后，从实验桌取下首台设备。回绘图台完成研究后，队伍取得该机设计和工作台配方。

| 设备 | 世界中的想法入口 | 绘图台联络 | 装配一台的用料 |
|---|---|---|---|
| 动力石磨 `powered_millstone` | 学会齿轮设计后，在手动石磨上启动一批实际扣料的研磨配方。基础概率 1%，小齿轮、铸铁机壳的观察各加 2 个百分点 | 必需手动石磨观察和齿轮设计成果。铸铁机壳观察降低联络难度 | 1 小齿轮、1 铸铁机壳、1 石材（`forge:stone`） |
| 动力锯 `mechanical_saw` | 学会齿轮设计后，每伐倒一棵树，或在树桩用原木劈出木板，各判定一次。基础概率 1%，铁板、铸铁机壳的观察各加 2 个百分点 | 必需铁板和铸铁机壳的观察。原木和木板的观察分别降低联络难度 | 3 铁板、1 铁锭、1 铸铁机壳 |

两条行为入口的概率上限都是 5%。机壳是 `create:andesite_casing`。手动石磨是 `stone_age:millstone`，动力石磨成品是 `create:millstone`。伐树使用 TreeChop 的 `FinishChopEvent.getFelled()`。锯片朝上可加工原木，侧放可伐树。用动力锯切割一个铸铁锭可得到 12 根传动轴。

## 鼓风机与转子

队伍掌握齿轮设计后取得螺旋桨，即可获得鼓风机想法。也可在绘图台联络螺旋桨观察和齿轮设计。绘制四叶转子，在封闭实验室投入一根传动轴、一个铸铁机壳和一个螺旋桨，200 游戏刻后取得鼓风机。回绘图台定稿获得鼓风机设计和「转子设计」。

鼓风机和流体运输使用同一张 `frostedresearch:drafting/four_blade_pump` 图纸。两项研究都在完成时产出发现 `the_winter_rescue:rotor_design`。队伍已有这份发现时，开题直接进入后续阶段。队伍在另一项研究已经进入绘图阶段时获得发现，也会转入下一阶段。[流体运输](fluid-transport.md)

旧 `simple_machines` 中的动力石磨、鼓风机配方分别承接。动力石磨承担该旧研究的后继前置资格，鼓风机可独立完成。工业锯木机检查简单机械和重型工程完成，材料需要两台动力锯和两个电机。[旧档映射](../research/legacy-content-disposition.md)
