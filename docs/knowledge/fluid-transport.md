# 流体运输

- 状态　Current，按源码与正式包定义核对
- 核对日期　2026-12-28（在整合包客户端里照本页走过一遍，核对了计量规则。研究员代做核对于 2026-12-24）
- 范围　《冬季救援》T2 流体运输研究、现场泵送与研究员代做
- 实现　[项目 `the_winter_rescue:fluid_transport`](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/fluid_transport.json)、[FieldMeasurement](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/FieldMeasurement.java)、[WaterMeasurement](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/WaterMeasurement.java)、[ResearchRig](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ResearchRig.java)

## 开题与装配

用桶或陶桶取水、往地面倒水，或手动给容器和设备加水。每次成功操作有 5% 的基础概率获得「会走路的水」想法。队伍掌握齿轮设计时加 20 个百分点，合计 25%。也可在绘图台联络有内容的液体容器或桶、小齿轮和铜板的三份物品观察。旧容器观察缺少内容记录时可重新检视。队伍学会想法并掌握齿轮设计后开题。

`KnowledgeBehaviorBridge` 在服务端处理 `frostedresearch:water_collected` 和 `frostedresearch:water_poured`。生存模式下倒水要看到手中容器的普通水减少。创造模式下，向世界倒水检查水桶或陶桶的使用结果，给设备加水则检查目标储罐或炼药锅。给蒸汽锅炉手动添水也可触发倒水领悟。

1. 在绘图台完成四叶转子绘图 `frostedresearch:drafting/four_blade_pump`，取得「转子设计」。已有设计的队伍直接进入排列零件阶段。图纸标出轴心以及右侧桨叶 R20 圆弧的圆心 `(24, 0)` mm，用圆规依次点击圆心和圆周落笔。
2. 完成 `frostedresearch:nesting_pack`，把全部零件装进槽内。
3. 在封闭的 5×5×5 实验空间里，在两张实验桌上分别放一根 Create 流体管道和一个小齿轮（`#the_winter_rescue:cogwheels`）。启动 `pump_assembly` 的装配任务，累计 **200 有效游戏刻**后交付一台 `create:mechanical_pump`。通过装配后暂时开放正式动力泵配方 `create:crafting/kinetics/mechanical_pump`，可以补做动力泵。

## 手动现场泵送

找两只可用管道输送水的独立容器，例如两只 Charcoal Pit 木桶（`charcoal_pit:barrel`）。供水端装一桶普通水，接收端留出空间。两端之间用管道连接动力泵，泵的箭头朝接收端。让一个小齿轮与泵啮合，将手摇曲柄接在齿轮轴上即可提供动力。手动场地可自行选择，动力源、管路和容器位置由玩家安排。

对动力泵或实验记录本使用思索可播放[流体运输示范](../../../TheWinterRescue/kubejs/client_scripts/src/ponder/frostedheart/fluid_transport.js)。播放思索时，`TipOverlay.coveredByBoard()` 暂停并隐藏侧边提示，关闭后继续显示，避免遮住字幕。

对空气右击实验记录本，选择「流体运输」。持本依次右击**出水容器（供水端）、动力泵、接水容器（接收端）**登记。在同一维度选两只独立容器，连成一体的 Create 储罐算一只。登记齐全后收起记录本，开动动力泵。快捷栏上方、记录本和绘图台可查看送达水量。 [实验记录本的操作](workbench.md#实验记录本)

服务器在游戏刻末检查登记的 Create 动力泵和两端的普通水量。与上一刻相比供水端减少、接收端增加时，计入两者中较小的量，前提是动力泵在转（`PumpBlockEntity.getSpeed()` 非零），或者刚停下、管里的水还在走。松开手摇曲柄那一两刻里走掉的水也算数，所以一桶水恰好够，不会因为中途歇手差一点。例如供水端少 80 mB，接收端多 50 mB，就计入 50 mB。仅一端变化或变化方向相反时计 0 mB，两端变化不跨刻累计。供水端空了会提示加水。停泵或动力过载时，保留进度并更新两端存量，重新开泵不会补计停机时移动的水。记录本不追踪管网，泵运转时其他操作造成的同刻同步增减仍会计入。首次登记齐三处或缺测后恢复时，先重新读取存量。任一处所在区块暂时卸载时保留已送达量。拆掉、更换或解除登记任一处后，从头计量。

送达 **1,000 mB** 自动通过 `pumping` 阶段的 `deliver_pumped_water`，取得「泵送给水」`the_winter_rescue:pumped_water_supply`。回绘图台定稿，永久开放动力泵和流体储罐。横竖两种流体管道配方可直接制作。 [0.6 旧档映射](../research/legacy-content-disposition.md)

## 委托研究员

在 5×5×5 场地的主实验台选择泵送任务并授权。安排一名在岗研究员，镇仓备好动力泵、两根流体管道、两只木桶、青铜小齿轮、手摇曲柄和装水的桶。研究员按实验台的固定位置搭建装置，从镇仓补水，按每桶 **1,200 有效工作刻**结算。场地卸载时保留施工和送水进度，装置加载后可从接收端取水。

点击「接手本轮」后手摇齿轮，用已经摆好的泵送水。点击「交还研究员」后，该批已送达的量和两端的余量接续计量。自己用记录本登记的场地由队伍玩家操作。 [主实验台的操作权与交付](experiment-table.md#多设备实验和操作权)
