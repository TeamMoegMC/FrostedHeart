# 铸铁装配台

- 状态　Current
- 核对日期　2026-12-13
- 范围　整合包手工制造、装配进度、分件显示和蒸汽试制
- 源码　[AssemblyTableBlock、AssemblyTableEntity、AssemblyPlan、AssemblyTableRenderer](../src/main/java/com/teammoeg/frostedheart/content/assembly/)、[SteamTrial.crafted](../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/SteamTrial.java)
- 配方　[装配台与手工工序](../../TheWinterRescue/kubejs/data/the_winter_rescue/recipes/assembly/)、[动力合成](../../TheWinterRescue/kubejs/server_scripts/src/recipes_types/create/mechanical_crafting.js)

## 放置和操作

普通工作台上排三块铸铁板，中排两根铸铁杆夹工作台，下排两端各一块铸铁锭。将 `frostedheart:cast_iron_assembly_table` 放在空出的 3×3 范围中心。正面有铜色标记，方向跟随放置者。九块台板各占一格，只有中央夹具有方块实体。

中央放青铜锭做飞轮，放铸铁杆做引擎。看向台面时潜行可查看本阶段摆法，手持材料可查看匹配位置。每次右键放一件。瞄准材料看工具，按顺序使用 `frostedheart:bronze_hammer` 和 `create:wrench`。每次有效操作对可损耗工具调用一次 1 点耐久消耗。相同顺序组可交错操作，最后一步把零件并入中央。空手右键中央取成品。工作台无自动化物品接口，拒绝 Forge FakePlayer。

| 设备 | 材料 | 步骤 |
|---|---|---|
| 青铜飞轮 | 青铜锭 1、铸铁杆 8、青铜板 12 | 轮毂、八根轮辐、八段轮圈、四块加固板 |
| 青铜蒸汽引擎 | 铸铁杆 3、青铜板 9、流体管道 2、传动杆 1 | 活塞、气缸、管道、连杆曲柄和输出轴、机架 |

空手右键未装好的材料取回该件，清除该件的加工进度。若已经摆入其他材料，取回中心需拆解。潜行空手连续两次右键中心可拆解整个工件，两次间隔至多 60 游戏刻。拆除任意台板会清除整台，返还在制材料或成品。队伍和实际投入的物品保存在中央方块实体的 `Team`、`Route`、`Parts`（含 `Cell` 和 `Steps`）中。完成后只保存 `Output`。卸载再加载时从每件进度推导当前阶段。

## 与动力合成、研究的关系

`frostedheart:hand_assembly` 复用 Chorda 的 `DataContainerRecipe`。每张手工配方的 `mechanical` 指向一张动力合成配方，材料和产物均取自动力配方。当前两个起始材料不同。新增手工路线时应使用不同的核心，当前以第一个匹配的核心选定路线。

`stages` 按数组顺序推进。每个 `parts` 项的 `cell` 为动力配方从零开始的行优先格号，包含空角的占位。每个有料格恰好使用一次。`slot` 为台面从左上 0 到右下 8 的位置，4 只在首阶段使用。`order` 较小的先装，默认 0。`tools` 是逐次右键的物品 ID 数组。`model` 对应 [parts 目录](../src/main/resources/assets/frostedheart/models/block/assembly/parts/)的分件，`yaw` 是绕 Y 轴旋转的角度，默认 0°。

手工只开放青铜两件。铸铁、钢版本仍需动力合成器。装配台无单独研究。使用材料或工具时检查本队 `ResearchHooks.canUseRecipe`，包括[蒸汽动力](knowledge/steam-power.md)演算后的临时权限。完成时调用 `SteamTrial.crafted`，试制记录和动力合成器共用，装好设备后仍须真正带动同轮飞轮。

Forge 测试使用 `-PgameTestNamespaces=frostedheart_assembly,frostedresearch_steam`，见 [HandAssemblyGameTests](../src/gametest/java/com/teammoeg/frostedresearch/knowledge/HandAssemblyGameTests.java)。
