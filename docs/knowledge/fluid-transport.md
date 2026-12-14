# 流体运输

- Status: `Current`（按源码和包数据核对，验证范围见文末）
- Last verified: 2026-12-14（取水与倒水）
- Scope: 《冬季救援》T2 流体运输研究、现场泵送与倒水
- Code anchors: `the_winter_rescue:fluid_transport`、`KnowledgeBehaviorBridge`、`frostedresearch:water_collected`、`frostedresearch:water_poured`、`item.filled_container`、`PrototypePumpBlockEntity`、`ExperimentTankBlock`、`ResearchHistory.PumpReport`

玩家用桶或陶桶取水、往地面倒水或手动给容器和设备加水时，每次成功操作都有 5% 的基础概率获得想法。队伍掌握齿轮设计时加 20 个百分点，合计 25%。也可以在绘图台联络三份物品观察，分别是有内容的液体容器或桶、小齿轮和铜板。旧容器观察缺少内容记录时可重新检视。队伍学会想法并掌握齿轮设计后开题。

`KnowledgeBehaviorBridge` 在服务端分别处理物品使用和方块交互。生存模式下检查手中容器的普通水是否减少。创造模式下，向世界倒水检查水桶或陶桶的成功使用，给设备加水则检查目标储罐或炼药锅。自动泵送不触发倒水想法。

1. 完成 `frostedresearch:drafting/four_blade_pump` 四叶转子绘图，图纸通过校验时队伍即取得「转子设计」发现。队伍已有「转子设计」时直接进入排列泵零件的阶段。图纸标出轴心和右侧桨叶的 R20 圆弧圆心（24, 0）mm。用圆规依次点击圆心和圆周落笔。
2. 完成 `frostedresearch:nesting_pack`，把全部零件装进槽内。
3. 在阶段 `pump_assembly` 装配试验泵。现场用实验台和三张实验桌，在 5×5×5 的封闭场地内投入 3 铜板、1 铜锭、1 普通齿轮（青铜、铸铁或钢），累计 **200 有效游戏刻**后生成一台 `frostedresearch:prototype_pump`。验收后队伍同时解锁相同材料的补泵配方 `the_winter_rescue:research/prototype_pump`。
4. 进入 `pumping`，送达 **1,000 mB** 普通水。获得「泵送给水」`the_winter_rescue:pumped_water_supply` 后在绘图台定稿。正式成果解锁机械泵与流体储罐。流体管道的横竖两种工作台配方直接开放。玩家可以先研究[蒸汽动力](steam-power.md)，给锅炉添水和向其他设备倒水一样触发 `frostedresearch:water_poured`。旧效果见[旧档映射](../research/legacy-content-disposition.md)。

## 由研究员完成泵送

在主实验台选「泵送给水」并授权本轮。仓库提供试验泵、侧轴手摇曲柄、两只实验液箱和水桶。研究员按布局装泵，源箱在后、接收箱在前。正式包 `deliver_pumped_water` 目标为 1,000 mB，`researcher_ticks_per_bucket` 为 1,200 有效游戏刻。只放主台的场地可在授权后离开，服务端继续上工计时，回到实验室能从接收箱取水。缺水会等待补货。在主实验台点击「接手本轮」，再转动曲柄产生实际输水。回主实验台点击「交还研究员」，研究员从本批已送达的水量继续。

## 手动现场试验

- 放下试验泵，让出口接一个空的 `frostedresearch:experiment_tank` 或能从对应面进水的相邻容器。入口可接相邻液箱或普通源水。把 Create 手摇曲柄接到试验泵的水平轴面，再空手使用试验泵登记当前试验。试验泵从相邻方块取水，普通流动水不会直接作为一桶水收取。
- 有有效转速时，试验泵每刻最多向接收端送 **10 mB**。`1,000 mB` 需要至少 **100 个有效刻**。以接收端实际接受量为准，停轴、过载、接收端已满、模拟传输和直接灌接收端均不会增加送达。现场报告与本次安装绑定，现场泵或接收端被替换会结束绑定。
- 实验液箱容量 **1,000 mB**，可用液体容器交互。试验泵、鼓风口和实验液箱的方块与外观安排见[试验原型外观](prototype-appearances.md)。

工程验收和已知缺项见[试验泵实施计划](../../plans/2026-12-06_17-14-02_fluid-transport-pump-playthrough.md)。
