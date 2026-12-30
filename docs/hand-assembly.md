# 铸铁装配台

- 状态　Current
- 核对日期　2026-12-14
- 范围　整合包手工制造、装配进度、分件显示和蒸汽试制
- 源码　[AssemblyTableBlock、AssemblyTableEntity、AssemblyPlan、AssemblyTableRenderer](../src/main/java/com/teammoeg/frostedheart/content/assembly/)、[SteamTrial.crafted](../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/SteamTrial.java)
- 配方　[装配台与手工工序](../../TheWinterRescue/kubejs/data/the_winter_rescue/recipes/assembly/)、[动力合成](../../TheWinterRescue/kubejs/server_scripts/src/recipes_types/create/mechanical_crafting.js)

## 放置和操作

普通工作台上排三块铸铁板，中排两根铸铁杆夹工作台，下排两端各一块铸铁锭。一次制成 9 块 `frostedheart:cast_iron_assembly_table`。在同一高度铺成 3×3 正方形，放好最后一块时中央自动出现夹具。九块台板各占一格，只有中央夹具有方块实体。相邻的完整台面各自独立。

拼合台面使用 `cast_table.png` 左上角 48×48 区域（64×64 图集，模型 UV 从 0 到 12）。`build.gradle` 的 `assemblyTableTops` 在 `processResources` 时调用 `nineSliceTops`，按行生成西北角到东南角的 `top_0` 至 `top_8`。方块状态用 multipart 将不旋转的顶面叠到对应的支架模型上。独立台 `slot=9` 仍使用 `item` 模型。更换贴图时请保持台面区域比例，右侧和底部留给支架和独立台。

中央放对应金属锭做飞轮。做引擎时先放活塞杆，再用第一块板确定材质。铸铁杆可以配青铜板或铸铁板，钢杆配钢板。每次右键放一件。看向台面时，只有已放材料唯一确定配方才显示本阶段缺少的材料虚影。手里拿的物品和队伍解锁情况都不参与这一步判断。瞄准可以加工的零件，准星右上方只显示下一件工具。按图标用锤子或扳手右键。每次有效操作对可损耗工具调用一次 1 点耐久消耗。相同顺序组可交错操作，最后一步把零件并入中央。空手右键中央取成品。工作台无自动化物品接口，拒绝 Forge FakePlayer。

| 设备 | 材料 | 步骤 |
|---|---|---|
| 青铜飞轮 | 青铜锭 1、铸铁杆 8、青铜板 12 | 轮毂、八根轮辐、八段轮圈、四块加固板 |
| 铸铁飞轮 | 铸铁锭 1、铸铁杆 8、铸铁板 12 | 同青铜飞轮 |
| 钢飞轮 | 钢锭 1、钢杆 8、钢板 12 | 同青铜飞轮 |
| 青铜蒸汽引擎 | 铸铁杆 3、青铜板 9、流体管道 2、传动杆 1 | 活塞、气缸、管道、连杆曲柄和输出轴、机架 |
| 铸铁蒸汽引擎 | 铸铁杆 3、铸铁板 9、流体管道 2、传动杆 1 | 同青铜蒸汽引擎 |
| 钢蒸汽引擎 | 钢杆 3、钢板 9、流体管道 2、传动杆 1 | 同青铜蒸汽引擎 |

空手右键未装好的材料取回该件，清除该件的加工进度。若已经摆入其他材料，取回中心需拆解。潜行空手连续两次右键中心可拆解整个工件，两次间隔至多 60 游戏刻。拆除任意一块会返还在制材料或成品，其余八块留在原位。队伍和实际投入的物品保存在中央方块实体的 `Team`、`Route`、`Parts`（含 `Cell` 和 `Steps`）中。完成后只保存 `Output`。卸载再加载时从投入材料和每件进度推导材质和阶段。

## 查看配方和演示

- [HandAssemblyCategory](../src/main/java/com/teammoeg/frostedheart/compat/jei/category/HandAssemblyCategory.java) 在 JEI 注册 `frostedheart:hand_assembly`。从成品、原料用途或铸铁装配台可打开。顶部为一整件所需的材料，左右箭头切换工序。九格图上方朝北，右侧图标从左到右表示每个零件的操作顺序。飞轮分四步，引擎分八步。装配台与动力合成器在 JEI 中使用同一个 `MechanicalCraftingRecipe` 实例，由现有研究索引同步隐藏或显示。
- [AssemblyScene](../src/main/java/com/teammoeg/frostedheart/compat/create/AssemblyScene.java) 使用 [hand_assembly.nbt](../src/main/resources/assets/frostedheart/ponder/hand_assembly.nbt) 和客户端的青铜飞轮配方。对装配台使用「思索」可看铺台、轮毂、轮辐、轮圈、加固和取件。演示使用独立场景内的装配台和演示时间。
- 首次手持装配台右键方块或使用已有装配台触发 [hand_assembly](../../TheWinterRescue/config/fhtips/tips/hand_assembly.json)。放置引擎或飞轮触发 [steam_drive](../../TheWinterRescue/config/fhtips/tips/steam_drive.json)。`TipManager` 按客户端保存已读状态，三种金属的六件设备共用一条摆放提示。

## 与动力合成、研究的关系

`frostedheart:hand_assembly` 复用 Chorda 的 `DataContainerRecipe`。每张手工配方的 `mechanical` 指向默认动力合成配方。可选的 `variants` 把相同布局的其他动力配方 ID 映射到分件模型子目录。各配方独立读取材料、成品和研究权限。第一件材料选定工序，后续材料必须和已放入的所有零件同时匹配一张可用配方。取回未装好的活塞头后可重新选择板材。

`stages` 按数组顺序推进。每个 `parts` 项的 `cell` 为动力配方从零开始的行优先格号，包含空角的占位。每个有料格恰好使用一次。`slot` 为台面从西北角 0 到东南角 8 的位置，4 只在首阶段使用。`order` 较小的先装，默认 0。`tools` 按次序指定工具，可填物品 ID 或带 `#` 前缀的物品标签。锤击用 [#frostedheart:assembly_hammers](../src/main/resources/data/frostedheart/tags/items/assembly_hammers.json)，包含石锤、青铜锤和工程师锤，也接受提供 `hammer_dig` 动作的工具。工程师锤图标代表锤击，扳手仍用 `create:wrench`。`model` 对应 [parts 目录](../src/main/resources/assets/frostedheart/models/block/assembly/parts/)的分件，`yaw` 是绕 Y 轴旋转的角度，默认 0°。

装配台无单独研究。[蒸汽动力](knowledge/steam-power.md)演算后临时开放青铜两件，定稿后可手工装配或动力合成三种材质的六件设备。使用材料或工具时检查本队 `ResearchHooks.canUseRecipe`。完成时调用 `SteamTrial.crafted`，试制记录和动力合成器共用，装好设备后仍须真正带动同轮飞轮。

Forge 测试使用 `-PgameTestNamespaces=frostedheart_assembly,frostedresearch_steam`，见 [HandAssemblyGameTests](../src/gametest/suites/research/com/teammoeg/frostedresearch/knowledge/HandAssemblyGameTests.java)。
