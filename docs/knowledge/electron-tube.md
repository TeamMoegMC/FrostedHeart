# 玫瑰石英、电子管与后续机械

- 状态　Current
- 核对日期　2026-12-28 在整合包客户端里照本页走过一遍，2026-12-26 核对动力合成器，2026-12-24 核对机械手与动力臂，2026-12-21 按源码核对现场记录本操作
- 范围　《冬季救援》的材料对比、现场电路、电子管试制、机械手与动力臂、动力合成器、研究员操作和 0.6 旧档
- 实现　[研究项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/)、[实验记录本](../../src/main/java/com/teammoeg/frostedresearch/knowledge/item/ExperimentNotebookItem.java)、[FieldExperiments](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/FieldExperiments.java)、[CircuitTrial](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/CircuitTrial.java)、[StaffedCircuit](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/StaffedCircuit.java)、`ResearchHooks.onMechanicallyCraftedShaft`

## 玫瑰石英的红石特性

在绘图台联络红石粉与普通石英的观察。已铺设的红石线也可作为红石粉的观察。红石火把、中继器、比较器的观察各减一张数字牌，墙上和地上的火把算同一项。联络时无需先制作玫瑰石英。

另一条途径是掌握动力石磨设计后取得磨制玫瑰石英。手持砂纸完成打磨也计入。两种方式都会得到「掺入红石的石英」想法。掌握动力石磨设计后可在绘图台开题。

在封闭的 5×5×5 实验室里，四张实验桌各放一件红石粉、石英、磨制玫瑰石英、砂纸。启动材料对比，200 游戏刻后消耗前两件，晶体和砂纸留在原处。回绘图台定稿，获得成果「红石元件的小型化」和想法「用红石信号控制机械」。

## 基本逻辑电路元件

1. 在绘图台开题，准备一本实验记录本。 [配方与登记方法](workbench.md#实验记录本)
2. 在任意地点用普通拉杆和红石灯布线。手持记录本对空气右击选择研究，再右击方块登记。登记不会拨动拉杆。持本可看附近登记方块的名称和轮廓，在「记下的方块」中更换或解除登记。
3. 收起记录本，按金色轮廓上方的提示拨动拉杆。墙上的拉杆会显示「拉下拉杆甲」「抬起拉杆乙」等操作。装在地面或顶面的拉杆显示「打开」或「关闭」。测量期间暂时收起高亮，等快捷栏上方显示结果后再拨下一根。若当前灯光不符合要求，先按红石灯上的提示检查接线。
4. 通过一题就自动进入下一题。第二题保留原有拉杆，标为拉杆甲，补登拉杆乙。第三题沿用三处登记。通过全部三题后可拆走电路，直接去实验室试制。

| 题目 | 亮灯条件 | 本轮需要验证的状态 | 最长响应时间 |
|---|---|---:|---:|
| 唱反调的灯（反转红石信号） | 拉杆关闭 | 2 | 7 红石刻 |
| 哪根都行（任意一根拉杆打开时亮灯） | 至少一根打开 | 4 | 6 红石刻 |
| 缺一不可（两根拉杆都打开时亮灯） | 两根都打开 | 4 | 8 红石刻 |

记录本「眼下要做的」与绘图台显示相同的目标、方法、时限和本轮进度。绘图台另可展开状态表、测量明细、分步提示和参考图。

输入顺序不限。初始状态仅用于对照。每次操作按拨杆后的状态计入，重复状态不重复计数。灯光错误、闪烁或超时会清空本题本轮进度。再次拨动拉杆即可重测。操作重叠、临时离开或区块停止运行时，未完成的测量作废，保留先前通过的状态。拆掉或换掉登记设备会重置本轮，已完成的题目仍保留。验收只读取登记端点，无法辨别未引起端点变化的中间改线。

## 试制与后继

在两张实验桌上放磨制玫瑰石英和一块铁板（`#forge:plates/iron`）。封闭实验室中完成 200 游戏刻的装配，消耗两件，交付一支可以使用的电子管。绘图台定稿解锁电子管配方。首件只在实验桌交付一次。

动力合成器、精密构件和[机械手与动力臂](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/mechanical_handling.json)可以分别推进。掌握电子管设计时自动获得「给机器装上一只手」想法，无需观察砂纸。

1. 在绘图台开题，完成一次用完零件的方块拼图（`layout` 阶段的 `frostedresearch:nesting_pack`）。所有零件都要放入凹槽，可以留空格。拼图不消耗材料。
2. 在封闭的 5×5×5 实验室内，三张实验桌各放一支电子管、一个铸铁机壳和一个黄铜手部零件。在实验台启动装配，200 游戏刻后消耗三件材料，交付一台机械手。
3. 回绘图台定稿，解锁机械手和动力臂配方。制作动力臂仍需要精密构件。

## 动力合成器

想法「自动合成与装配」有两种获取方式。可在绘图台[联络](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/links/mechanical_crafter.json)已放置的工作台观察、齿轮设计和电子管设计。也可以在掌握齿轮设计后使用工作台。按 25,000 点[精力](../research/player-energy.md)计算，每次服务端接受的工作台交互有 0.05% 概率产生[想法](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/ideas/mechanical_crafter.json)，掌握电子管设计后提高到 2.05%。提前想到也要等掌握电子管设计才能在绘图台[开题](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/mechanical_crafter.json)。

1. 在绘图台完成一局转镜子（`frostedresearch:foldline`，`level: 1`），进入装配阶段。
2. 在封闭的 5×5×5 实验室中，三张实验桌各放一支电子管、一个黄铜机壳和一张工作台。启动实验台，200 游戏刻后消耗材料并交付三台动力合成器。此时临时开放 `create:crafting/kinetics/mechanical_crafter`，丢失时可以补做。
3. 进入试验阶段后，取两台上下排列、正面同向的动力合成器。示例搭法为两台箭头都朝上，在下方合成器旁放前后轴向的小齿轮，给小齿轮接入动力。上下各放一根铁棒可制得 8 根传动杆，各放一根铸铁棒可制得 12 根。两条配方均由[传动机械](transmission-machinery.md)开放，整合包默认启用 `allowRegularCraftingInCrafter`。
4. [MechanicalCrafterBlockEntityMixin](../../src/main/java/com/teammoeg/frostedresearch/mixin/create/MechanicalCrafterBlockEntityMixin.java) 在输出端合成 `create:shaft` 时通知 [ResearchHooks](../../src/main/java/com/teammoeg/frostedresearch/ResearchHooks.java)，只为该机器所属队伍当前开放的 `frostedresearch:mechanical_crafter_shaft` 试验记一次成功。无需登记设备或提交成品。手工合成、取出现货和其他队伍的机器均不计。回绘图台定稿后永久开放动力合成器配方，保留试验设备和传动杆。

T2 任务要求收齐 15 台，首批 3 台可以计入。学会动力合成器设计后，队伍直接想到[受热混合](heated-mixing.md)。任务与研究分别判定。蒸汽动力和机械手均不作为开题条件。

## 委托研究员

玩家可直接在[主实验台](experiment-table.md#多设备实验和操作权)选择电路任务，授权一名在岗研究员完成三题。主实验台需要 9×9×5 场地，电路占靠近授权者一侧的 8×3 格。为研究员备齐两根拉杆、一盏红石灯、三块石头、三支红石火把和八份红石粉。已有合适零件可留在原位。缺料时查看实验台的缺料清单。

研究员按绘图台的参考图布线，每隔 20 游戏刻检查一次工序，布线变动后等下一次检查再拨杆。记录本与研究员使用相同的世界计时和判据。区块停止运行时，研究员等待设备恢复。交接中断当前测量。沿用同一套登记设备的队友或研究员可以继续本轮，换用另一套设备则重新验证本题。研究员仅在主实验台范围内改线，完成或停止时回收自己放置的零件。

## 数据和计时

- [电子管项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/electron_tube.json)的 `circuits` 任务使用 `observation`、`team_current_run`、`frostedresearch:redstone`。装置只有一个 `redstone` 工序，`placements` 为空。三个 `deadlines` 按题给出红石刻上限，每项 1 至 100。两个游戏刻为一红石刻。
- [CircuitQuestion](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/CircuitQuestion.java)共用亮灯条件和参考图。玩家不受参考图的位置或方向限制。[FieldDevices](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/FieldDevices.java)按维度和位置索引设备角色。原方块照常运行，研究系统不替换方块或添加方块实体。
- [ExperimentNotebookOverlay](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/experiment/ExperimentNotebookOverlay.java)只显示 24 格内的标记。收起记录本后，附近的手动试验在登记齐全且方块已加载时给出提示。玩家和研究员共用 `CircuitQuestion.nextLever`，按实际开关状态优先选择拨一次即可验证的新组合。玩家可以自行选择另一根拉杆，测量后提示随之调整。研究员操作期间不给玩家拨杆提示。
- 拉杆状态写入时读取原有灯光。玩家实际拨杆触发 `VanillaGameEvent`，研究员调用 `LeverBlock.pull` 后进入同一判定。先比对拨杆前灯光，拨杆当刻立即采样，随后仅对测量中的电路逐游戏刻读取。变化可在截止当刻发生，连续保持两个游戏刻即通过。要求不变时必须观察整个时限。
- [TeamExperimentData](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/TeamExperimentData.java)保存每轮研究的登记、本题进度和每题最近 16 次测量。客户端通过 `field_trials` 和 `FieldUpdatePacket` 接收同一份数据。物品只保存 `field_run` 和待替换的 `field_role`。重启后已验证的状态仍有效，未结束的测量重新操作。放弃研究会清除登记和明细。
- 0.6 的三条配方逐项导入，具体映射和下游资格见[旧研究衔接](../research/legacy-content-disposition.md)。
