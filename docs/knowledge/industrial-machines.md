# 工业机器

- 状态｜现行定义
- 最后核对｜2026-12-28
- 范围｜《冬季救援》T3 十四项研究的想法、绘图台题、借出的权限、试机判定和旧档承接，以及试机时容易卡住的地方
- 代码锚点｜`the_winter_rescue:metal_press` 等十四个项目、`StageDefinition.completionMultiblocks`、`context.multiblock_owner`、`field.machine_runs`、`MachineRunStateMixin`、`IndustryMachineRunMixin`、`SawmillRunMixin`、`RotaryKilnRunMixin`、`HammerItemMixin`、`LegacyResearchBridge`

十四项研究用同一套流程：

1. 在绘图台做一道题。
2. 题做完，研究借出这台机器的搭建权限。放弃研究时收回，已经搭好的照常运转。
3. 搭起来，真正跑一次，检视它。
4. 回绘图台定稿，永久得到搭建权限。

重型工程块不同，它在实验室装配，得到的是配方。

## 想法从哪里来

| 研究 | 想法 | 要先学会 | 可以联络的两条观察 |
|---|---|---|---|
| 改良高炉 | 守炉子的人 | 燃烧室设计 | 粗制高炉、漏斗 |
| 金属冲压机 | 又压歪了 | 红石工程块设计 | 动力辊压机、钢板 |
| 挤压与发酵 | 使劲，再使劲 | 红石工程块设计 | 焦煤块、粉碎轮 |
| 化学反应釜 | 都飘走了 | 红石工程块设计 | 动力搅拌器、硫磺粉 |
| 工业窑炉 | 见底的木炭 | 工业挤压机搭建 | 焦炉、高定向热解石墨锭 |
| 工业电解槽 | 泡不烂的电极 | 工业挤压机搭建、金属冲压机搭建 | 简易电解槽、高定向热解石墨锭 |
| 工业蒸汽轮机 | 一路都在漏 | 工业挤压机搭建 | 交流式发电机、铸铁蒸汽引擎 |
| 重型工程块 | 冻裂的铁架子 | 化学反应釜搭建、金属冲压机搭建 | 轻型工程块、铝锭 |
| 搅拌机 | 一盆哪够 | 轻型工程块设计 | 动力搅拌器、木桶 |
| 装配机 | 手要抽筋了 | 轻型工程块设计 | 动力合成器、工作台 |
| 流体泵与灌装 | 到处都在漏 | 轻型工程块设计 | 动力泵、流体管道 |
| 破碎与锯切 | 大力出奇迹 | 重型工程块设计 | 粉碎轮、动力锯 |
| 电弧炉 | 关在炉子里的闪电 | 重型工程块设计、改良高炉搭建、工业挤压机搭建 | 改良高炉、石墨电极 |
| 自动化工程师装配台 | 还差一双手 | 重型工程块设计、装配机搭建 | 工程师装配台、装配机 |

学会最后一项前置时直接得到想法。搅拌机、装配机和流体泵与灌装三项例外：学会轻型工程块设计后，还要检视一次动力搅拌器、动力合成器或动力泵。三个想法一起冒出来太多，任务「IE轻型机器」会提醒玩家去看看。

顺序由材料决定：

- 高定向热解石墨锭只有工业挤压机挤得出来。耐火窑砖和石墨电极都要它，散热器方块要它榨的植物油，所以两种窑、工业电解槽、工业蒸汽轮机和电弧炉排在它后面。
- 石墨电极和硬铝板要用金属冲压机压。
- 炼硬铝要镁，镁从化学反应釜做的氯化镁电解得到。

## 做题、借权限和试机

| 研究 | 绘图台 | 借出 | 试机成功 | 定稿得到 |
|---|---|---|---|---|
| 改良高炉 | 铺满凹槽 | `immersiveengineering:crafting/blastbrick_reinforced`、`improved_blast_furnace` | 本队搭成 | 搭建权限、强化高炉砖设计 |
| 金属冲压机 | 图纸 `press_mold` | `metal_press` | 干完一次活 | 搭建权限 |
| 挤压与发酵 | 装进凹槽 | `squeezer`、`fermenter` | 检视高定向热解石墨锭 | 两份搭建权限 |
| 化学反应釜 | 数字演算 5 级 | `immersiveindustry:…/chemical_reactor` | 干完一次活 | 搭建权限 |
| 工业窑炉 | 铺满凹槽 | `immersiveindustry:…/rotary_kiln`、`…/car_kiln` | 任一座烧完一次 | 两份搭建权限 |
| 工业电解槽 | 数字演算 5 级 | `immersiveindustry:…/industrial_electrolyzer` | 干完一次活 | 搭建权限 |
| 工业蒸汽轮机 | 图纸 `turbine_rotor` | `immersiveindustry:…/steam_turbine` | 本队搭成 | 搭建权限 |
| 重型工程块 | 装进凹槽 | 不借，由实验室交付 | 取走装配成品 | `the_winter_rescue:research/heavy_engineering` |
| 搅拌机 | 装进凹槽 | `mixer` | 干完一次活 | 搭建权限 |
| 装配机 | 转镜子 2 级 | `assembler` | 本队搭成 | 搭建权限 |
| 流体泵与灌装 | 转镜子 1 级 | `the_winter_rescue:research/fluid_pump`、`bottling_machine` | 灌装机干完一次活 | 流体泵设计、灌装机搭建权限 |
| 破碎与锯切 | 铺满凹槽 | `crusher`、`sawmill` | 任一台干完一次活 | 两份搭建权限 |
| 电弧炉 | 数字演算 5 级 | `arcfurnace` | 炼完一炉 | 搭建权限 |
| 自动化工程师装配台 | 转镜子 2 级 | `auto_workbench` | 做出一件东西 | 搭建权限 |

没写前缀的权限是 `immersiveengineering:multiblocks/<名称>`。

- **本队搭成**看 `context.multiblock_owner`，值不是 `other` 就算数。更新前搭好的机器没有归属，哪个队伍都能拿它交差，不用拆掉重搭。
- **干完一次活**看 `field.machine_runs` 至少为 1。检视记录会写「它还没开过工」或「它已经干完 3 回活了」。装配机、改良高炉和工业蒸汽轮机没有计数，搭成就算。
- **两台选一台**用方块标签 `the_winter_rescue:research/industrial_kilns` 和 `…/crusher_or_sawmill`。定稿后两台都能搭。

数字演算最高用 5 级。6 级和 7 级要更好的笔，现在的笔最好只有羽毛笔与墨，开不了局。

### 重型工程块

在封闭的 5×5×5 实验室里，三张实验桌分别放 4 块硬铝板、4 个钢机械零件和 1 块硬铝锭，用料和工作台配方相同。200 游戏刻后取走两块重型工程块。

硬铝在炼钢坩埚里炼：7 份铝、1 份铜、1 份镁，630 °C，得 9 份。

## 试机时容易卡住的地方

还没学会就拿工程师锤敲，只会看到「你还不会搭建……」，机器的每一块都原样不动（`HammerItemMixin`、`LockedAccessHints.refusesMachine`）。沉浸工程的锤子本来会接着转动敲中的方块，装配机和灌装机的传送带就歪了，学会以后也敲不成。

| 机器 | 要注意 |
|---|---|
| 金属冲压机 | 工程师锤敲的是动力辊压机，朝向不对时每敲一下只转一格，继续敲到成形。电从顶上接，模具在工程师装配台照蓝图做 |
| 工业挤压机 | 每个焦煤块要很多电，供电小只会慢，不会退回 |
| 化学反应釜 | 流体从侧面和背面的口进，电从顶上接 |
| 旋转窑 | 电从正面接。煤进去，焦煤和杂酚油出来 |
| 工业电解槽 | 两根石墨电极在界面里放。用手拿着电极点机器，只会打开界面 |
| 工业蒸汽轮机 | 只搭成就能交差。真要发电，蒸汽从正面进，高压接线器接在后端顶上。每刻至少要 48 mB 蒸汽。六台铸铁锅炉（每刻 144 mB）发出约 504 FE/t，转得越久越多 |
| 锯木机 | 没装锯片时只会剥树皮，装上锯片才锯木板 |
| 粉碎机 | 物品从顶上的料斗扔进去 |
| 电弧炉 | 三根石墨电极在界面里放。铁锭加焦煤粉出钢锭和炉渣 |
| 自动化工程师装配台 | 放上蓝图后，右边会列出能做的东西，要点选一样才开工 |

石墨电极要绕几道弯：石墨粉 4 份加 1000 mB 焦油搅成粘性石墨，金属冲压机装金属棒模具压成形，高炉里烧成粗制石墨电极，再用砂纸磨光。

## 旧研究

| 旧研究 | 旧效果 | 新成果 |
|---|---|---|
| 工业高炉 `blast_furnace_upgrade` | `e0f18345940740b9` | 改良高炉搭建 |
| 工业高炉 `blast_furnace_upgrade` | `6b44c4c45ae54c3e` | 强化高炉砖设计 |
| 冲压的力量 `metal_press` | `b8375949ae8044af` | 金属冲压机搭建 |
| 工业挤压 `squeezer` | `4d8ca58a1d414fb2` | 工业挤压机搭建 |
| 发酵 `fermenter` | `2c104e5484a04ea7` | 工业发酵机搭建 |
| 化工学 `chemical_reactor` | `705fb6de10d46f6` | 化学反应釜搭建 |
| 旋转窑 `rotary_kiln` | `b51f3e53bee04af0` | 旋转窑搭建 |
| 固液混合烧结 `car_kiln` | `eb4a4d16a7a3400c` | 车窑搭建 |
| 导电材料突破 `industrial_electrolyzer` | `8eb48e58afd24a02` | 工业电解槽搭建 |
| 蒸汽轮机 `steam_turbine` | `94083d6042b43d2` | 工业蒸汽轮机搭建 |
| 重型机械 `heavy_engineering` | `dcd78218d6cd44f6` | 重型工程块设计 |
| 工业搅拌机 `big_mixer` | `447aa475382f4b84` | 搅拌机搭建 |
| 自动合成 `assembler` | `a926e6d9bfeb471e` | 装配机搭建 |
| 流体运输进阶 `better_fluid_transport` | `a9694a53bbab41d6` | 流体泵设计 |
| 灌注密封 `bottling_machine` | `40400a1bba6d43bd` | 灌装机搭建 |
| 电动粉碎 `crusher` | `300abf6dd77f4079` | 粉碎机搭建 |
| 电动原木处理 `sawmill` | `f18bfec4c4454459` | 锯木机搭建 |
| 电弧炉 `arc_furnace` | `d98ea7faad0f4a5d` | 电弧炉搭建 |
| 自动组装 `auto_workbench` | `2942779bc1684ae8` | 自动化工程师装配台搭建 |

四项研究各由两项旧研究合成：挤压与发酵、工业窑炉、流体泵与灌装、破碎与锯切。两项都完成过才算新研究完成。只完成过一项的队伍得到那一台机器和这项研究的想法，另一台从新研究取得。

## 自动检查

- `MachineContentGameTests`（命名空间 `frostedresearch_machine_content`）对十四项研究各检查一遍：想法来源，学会前做不了，做完题借出，放弃后收回，别的队伍用不到，定稿后永久保留。试机要是本队的、干过活的才算，别人的、还没开工的都不算。它还装配一次重型工程块，照标注画完两张图纸，并核对旧档的三种进度。
- `MainlineContentGameTests.calculationsStayWithinPenAndPaper` 检查整合包里每一局数字演算都有够用的笔和纸。
- `ObservationFieldGameTests` 用真机器检查归属和次数。

测试服没有装 Immersive Industry，反应釜、窑、工业电解槽和蒸汽轮机只在客户端里跑过。十四项研究在装有整个整合包的客户端里各走完一遍，机器都真正做出了东西。蒸汽轮机在研究里只搭成，后来另外接上六台烧着的铸铁锅炉，把高压电容充上了电。前置、材料、机器方块和供电用指令给出，汽轮机的锅炉、燃料和水也是。

[项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/) · [图纸](../../../TheWinterRescue/kubejs/data/the_winter_rescue/drafting/) · [工作台配方](../../../TheWinterRescue/kubejs/server_scripts/src/recipes/shaped/change.js) · [Immersive Industry 配方](../../../TheWinterRescue/kubejs/server_scripts/src/recipes_types/immersiveindustry/)
