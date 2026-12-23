# 通用工坊建筑基类

状态：共用界面、配置与调度逻辑已更新。最后核对：2026-12-17。
范围：可继承的城镇工坊方块实体、样板配置菜单、共享仓库加工与生产线分配，以及首个子类合成工坊。
代码锚点：`AbstractWorkshopBlockEntity`、`WorkshopEngine`、`WorkshopRecipe`、`WorkshopStock`、`TownWorkshopStock`、`WorkshopMenu`、`WorkshopScreen`、`WorkshopLimitBox`。

## 子类接入

`AbstractWorkshopBlockEntity<T extends AbstractTownBuilding>` 继承现有 `AbstractTownBuildingBlockEntity<T>`，沿用建筑绑定、结构扫描、道路和可工作状态。构造时传入具体方块实体类型、位置、状态和样板槽数（1–9）。子类继续实现父类要求的建筑创建/类型转换/扫描，并实现 `getWorkThreadCount(T building)` 返回本 tick 可用的生产线数。

生产发生在服务端游戏主线程，不创建操作系统线程。建筑未绑定、不可工作、没有库存来源或生产线数不大于零时不生产。`getWorkPerCraft(Recorded)` 默认一次加工需要 20 个工作量单位，子类可覆盖；`acceptsPattern(Recorded)` 默认接受所有已登记记录类型，可限制为合成、熔炉或高炉等。基类默认 `getWorkshopStock()` 使用所属 `TeamTown` 的共享仓库；其他库存来源可通过 `WorkshopStock` 适配并覆盖该方法。

基类实现 `MenuProvider#createMenu`，统一使用 `frostedheart:workshop` 菜单；具体方块打开界面时须像其他城镇建筑一样通过 `NetworkHooks.openScreen` 传递方块位置，并接入现有 `CTickableBlockEntity` tick 路径。基类本身不能作为方块放置，具体建筑的方块/实体/建筑模型注册与建筑设计由子类提供。

## 建筑概览与合成设置

概览顶部显示核心温度、岗位、生产设施和样板占用数。下方显示生产中的样板数与启用数，右侧便签提示道路、工人、样板开关和原料下限等问题。

合成工坊和铁匠铺默认展示概览，使用服务器每 20 tick 采样的核心位置温度、岗位占用、可用工人、道路状态与工作台或炉具数量。点击左侧样板木牌或概览中的合成设置纸卡进入设置页。样板槽和物品栏仅在设置页显示，

悬停数值框查看操作提示。滚轮每格调整 1，Shift 为 16，Ctrl 为 64，Shift 与 Ctrl 同按为 576。从 0 向下滚动回到无限。悬停物品图标滚动列表。有效数值自动保存。

## 每张样板的配置

合成工坊与铁匠铺共用 `WorkshopScreen`。鼠标悬停在样板或下方状态图标上 150 毫秒即可切换样板，移开后保留选择。空槽下方留空。灰色暂停表示关闭，绿色三角表示生产中，蓝色上限表示本次加工会超过产物库存上限，橙红色警示三角表示原料不足，紫色人形表示无工人。沙漏表示等待生产线，箱子表示仓库已满，叉号表示无法生产。左栏固定显示原料下限（≥），右栏固定显示产物上限（≤），宽屏下每个面板最多显示两栏八行，按从左至右、从上至下排列。样板槽下显示编号、加工方式、主产物、运行状态和生产线。窗口较窄时每个面板改为单栏，最窄布局显示三行并隐藏信息区。鼠标悬停在对应栏的物品图标上滚动，或点击、拖动该栏的滚动条。界面沿用城镇建筑自适应宽度，高度为 234 GUI 像素。

每次装入样板默认关闭。点击左侧样板信息区的开关直接开启或关闭生产。关闭保留已积累的工作量。运行中修改阈值也会自动生效。

- 默认每项阈值为 `-1`，代表不设置该项库存限制。输入框显示 `∞`，输入 `-1` 会转换为 `∞`；也可以输入 `∞`。其他允许值为 `0` 至 `2147483647` 的整数。
- 同一样板中，物品及 NBT 相同的精确原料共用一个下限，同一 Tag 的原料也共用一个下限。精确原料和 Tag 分开设置。图标数量为单次加工总用量，旧设置取同组最高下限。物品与 NBT 相同的产物合并显示单次总产量，共用一个上限。旧值取最小有限上限，全部无限时才保留无限。
- 原料下限在加工前检查：匹配该精确物品/NBT 或 Tag 的仓库库存必须达到下限，并且足够支付本次配方。下限不是加工后必须保留的库存量；`-1` 也不会允许缺料加工。
- 产物上限针对本次加工后的预计库存检查，不能因一次加工数量大而越过上限。相同物品/NBT 的重复输出先合并计数；合并后的上限对预计总库存生效。
- 原料、燃料、配方和样板阈值满足时，该样板才参与本 tick 的生产线分配。
- 样板物品的 `WorkshopSettings` 保存原料下限和产物上限。取出再放入后保留阈值，工作进度归零，开关恢复关闭。

`WorkshopLimitBox` 继承现有 Chorda `TextBox`，复用输入、焦点与验证；`WorkshopLimit` 负责公共数值解析/格式化。菜单复用 `CBlockEntityMenu`、Chorda 操作消息、数据槽同步及城镇 `NoticeBoardTheme`，服务端保存生效值。

## 工作量与生产线分配

设本 tick 可用生产线数为 `T`，符合条件的安装样板数为 `N`，二者均为非负整数：

- `N = 0` 时不分配；否则每项先分配 `floor(T/N)` 条生产线。
- 剩余 `T mod N` 条生产线按样板槽位顺序，各给前面的一条额外生产线。例如 7 条生产线、3 项样板分配为 3/2/2；1 条生产线、3 项样板为 1/0/0。
- 每条已分配的生产线每 tick 增加一个工作量单位，进度达到该配方所需工作量时执行一次加工。足够的工作量可以在同 tick 完成多次加工，每次都重新检查库存与上下限。
- 不轮转、不重新平衡，也不把加工途中因库存争用而闲置的生产线再分配。多个样板争用材料时，后处理的配方重新检查实际库存，不能重复扣除同一份原料。
- 因库存不足等暂停时保留进度；已积累到一次加工的工作量遇到阻塞时最多保留一次加工所需工作量，防止解除阻塞后突发大量陈旧任务。

## 实际加工与库存

`WorkshopEngine` 先从库存快照中选择实际材料，精确材料优先，再为 Tag 材料回溯选择，避免宽泛 Tag 抢占另一项的精确原料。Tag 不会把物品凭空转换为样板上的代表物品；消耗的是仓库中的实际物品。

`TownWorkshopStock.exchange` 通过 `TeamTownResourceHolder.openTransaction()` 将一次加工的扣料与入库合并提交。`TeamTownResourceHolder.extract(key, requested)` 按具体物品或虚拟资源键尝试扣除，返回资源键和实扣量。调用方可以接受部分扣除并提交。工坊要求每种原料足额，缺料或产物无法完整入库时，关闭事务时恢复库存和占用容量。内层提交仍可由外层撤销，最外层提交后才按资源净变化通知监听器。

完成工作量时使用 `PatternTypes.simulate` 执行原版合成/冶炼取出流程，检查实际配方 ID 和全部实际产物是否与样板一致，再将材料扣除、完整产物加入仓库。实际产物包括合成格残留、模拟玩家收到的赠品和丢出物。真实输出与已记录样板不同或对应配方不可执行时不扣库存；这类样板需要重新记录，使可配置输出与真实输出保持一致。

`TownWorkshopStock` 复用 `TeamTownResourceHolder` 的物品/NBT 键、库存、容量，在同一事务中用 `extract` 扣料、用 `insert` 入库。扣料释放的容量立即可用。交付失败时回滚原料、燃料和已插入的产物，保留一次加工进度并显示仓库已满，下次调度重试。共享资源操作在同一服务端线程内顺序完成；自定义 `WorkshopStock.exchange` 必须整批成功或保持库存不变。

## 存档与扩展

方块 NBT 的 `Workshop` 保存 `Patterns` 与 `Recipes`，后者按槽位记录样板快照、阈值、Enabled 和 Progress。读档恢复已安装样板的开关和进度，旧版 Confirmed 为 false 的样板保持关闭。WorkshopMenu.Apply 绑定菜单、槽位和本次配置版本，WorkshopEngine.confirm 校验整组数据后再写入。

样板读取器把缺失或空白的 `Tag` 字段视作精确物品匹配，而不是空路径资源 Tag。这是工坊回归验证中修复的兼容问题，不涉及紧凑样板工作台的坐标或交互调整。

## 验证

`./gradlew --offline runGameTestServer -PgameTestNamespaces=frostedheart_workshops,frostedheart_patterns -PgameTestDirectory=build/workshop-gametest`

`WorkshopGameTests` 覆盖原料/产物阈值、无限值、预计输出上限、固定生产线均分、共享原料不重复支付、满仓净容量、Tag 实物替代、精确与 Tag 重叠、蛋糕残留桶上限、配置/进度恢复和缺省 Tag 读取；同时运行既有 `PatternGameTests`。首次 15 项中 8 项因缺省 Tag 解析错误失败；修复并补充回归测试后，16 项全部通过，`BUILD SUCCESSFUL`（3 分 38 秒），见本次开发记录与 `build/workshop-tests-fixed.log`。

## 合成工坊

状态：子类已实现，6 项专用测试与相关回归全部通过。代码锚点：`CraftingWorkshopBlock`、`CraftingWorkshopBlockEntity`、`CraftingWorkshopBuilding`。

方块与实体 ID 为 `frostedheart:crafting_workshop`，城镇建筑存档类型为 `craftingWorkshop`。放置时沿用城镇核心的队伍归属和注册生命周期；右键扫描房间并打开共用工坊菜单，提供九个样板槽。当前未定义获取配方，可从功能方块创造栏或 `/give` 获取。

有效房间须封闭且有门，沿用现有城镇道路资格、初始化、有效结构和空间不重叠检查，不额外添加温度、装饰或面积系数。扫描 `minecraft:crafting_table`，每个工作台提供一个岗位；核心自己不计作工作台，墙外隔开的工作台不计入。完整方块家具会落在扫描的房间邻接集合中，因此使用现有 `RoomData.countAllBlock`，与仓库储物架和研究所桌子保持一致。房间没有工作台时不可工作。

岗位上限等于工作台数量，通过 `AbstractTownResidentWorkBuilding` 接入现有 `TownStaffingPlan` / `TownAssignments`。沿用默认居民年龄、健康、精神和住房工作资格；每名合格在岗居民提供恰好一条生产线，空岗不供给，生产线不超过工作台数量。工作台被拆除后，下一次结构扫描会减少岗位上限并立即限制生产线数，即便每日岗位重排尚未运行；常规自动结构刷新间隔沿用基类 200 tick，右键会主动刷新。居民失去资格、建筑失效或道路资格失效时停止相应生产线。

合成工坊只接受 `minecraft:crafting` 类型的样板，熔炉和高炉样板不能正常插入；调度层仍检查类型，已有数据中混入的非合成样板也不会执行。消耗/产出、逐项阈值、`∞`、共享仓库和固定顺序生产线均分均复用工坊基类。一次加工默认需要 20 工作量；2 条生产线在单一配方上需要 10 tick，多个可执行样板继续按基类规则均分。每日 `work` 返回 false，避免按日结算再次生产。

工作台数、居民 UUID、初始化/结构状态与占用空间随城镇建筑 Codec 保存；岗位上限由工作台数恢复，不另存一套不一致的数字。样板、限制和进度仍保存于核心的 `Workshop` NBT。城镇管理建筑卡片显示合成台图标和在岗/岗位数；拆除核心会返还其中安装的样板并按既有生命周期注销建筑。

验证入口：`./gradlew --offline runGameTestServer -PgameTestNamespaces=frostedheart_crafting_workshop,frostedheart_workshops,frostedheart_patterns,frostedheart_buildings -PgameTestDirectory=build/crafting-workshop-gametest`。`CraftingWorkshopGameTests` 覆盖房内工作台计数/拆除、原生岗位分配、实际子类 tick 加工、空岗/道路停止、仅合成类型、建筑 Codec/管理视图以及拆除返还。

最终验证：先运行 `./gradlew --offline compileJava compileGameTestJava`（27 秒，成功），随后运行上述四组 GameTest（3 分 38 秒，42 项全部通过）。日志分别为 `build/crafting-workshop-compile-confirmed.log` 和 `build/crafting-workshop-tests-final.log`。本次验证未改动紧凑样板工作台布局。

## 铁匠铺

代码锚点：`BlacksmithBlock`、`BlacksmithBlockEntity`、`BlacksmithBuilding`。核心物品与方块 ID 为 `frostedheart:blacksmith`，建筑存档类型为 `blacksmith`。可用 `/give @s frostedheart:blacksmith` 或现有功能方块创造栏获取。核心材质沿用城镇核心侧面并使用锻造台顶面，自己的核心不算炉子。

铁匠铺复用现有工坊菜单、九个样板槽、逐项原料下限/产物上限、共享仓库供料、进度保存、道路资格、封闭带门房间扫描和拆除返还。仅接受 `minecraft:smelting` 与 `minecraft:blasting` 样板；普通合成样板无法正常插入，旧数据强行混入也不会执行。加工仍沿用工坊每次 20 工作量和原有料理样板语义，不读取实体炉子物品栏。WorkshopEngine.requireCoal 启用城镇仓库供燃料，每份 minecraft:coals（煤炭、木炭）供 8 次加工，熔炉与高炉共享。首次成功出货时与原料一起扣除，剩余次数存入 FuelLeft，耗尽且缺燃料时按缺料暂停。

扫描分别统计房内及其邻接家具集合中的 `minecraft:furnace` 和 `minecraft:blast_furnace`。普通/点燃状态均计数；没有任何炉子时不可工作。每台炉子提供一个岗位，因此岗位上限为两种炉子数量之和。只计算实际在岗且满足现有年龄、健康、精神、住房资格的居民，每人最多提供一条生产线。岗位与城镇原生岗位分配共用同一份居民名单。

调度时所有样板共用合格居民生产线总量，但两种配方各有独立的机器容量：

- 熔炉冶炼全部样板的生产线合计不超过熔炉数量。
- 高炉冶炼全部样板的生产线合计不超过高炉数量。
- 两类生产线合计不超过合格在岗居民数。

例如 2 个熔炉、1 个高炉、2 名合格在岗居民：最多同时使用 2 条生产线，高炉配方至多占 1 个；只有高炉时普通熔炼样板等待。有多张可执行样板时，按槽位固定顺序公平均分，少量余数从前往后分配，受限炉型不会把机器数量借给另一类配方。分配完成后不因同 tick 原料竞争重新分配已发出的生产线，延续现有工坊规则。

共用 `WorkshopEngine.tick` 增加配方类型容量回调，原有签名保留并使用无限类型上限，合成工坊及通用工坊的生产线均分行为不变。实现按完整轮次批量分配，不按生产线数逐一循环。

拆除炉子后，下一次结构扫描立即缩减相应炉型容量和岗位上限；居民缺岗、失去资格、房间或道路失效时不供给相应生产线。两类炉子数量、居民、占用空间随建筑 Codec 保存；样板、库存限制和进度沿用核心 `Workshop` NBT。城镇管理页用高炉图标显示铁匠铺及在岗/岗位数。

验证入口：

```text
./gradlew --offline compileJava compileGameTestJava
./gradlew --offline runGameTestServer -PgameTestNamespaces=frostedheart_blacksmith,frostedheart_crafting_workshop,frostedheart_workshops,frostedheart_patterns -PgameTestDirectory=build/blacksmith-gametest
```

`BlacksmithGameTests` 覆盖房间两类炉子统计/拆除、原生岗位分配、混合配方与共享员工、单类炉子不能供给另一类、拒绝合成样板、同类多配方容量均分、建筑/管理 Codec 及拆除返还。客户端在 SmithCheck1216 副本验证了熔炉和高炉各一台、两个岗位、便签翻页、两类样板分别保存阈值及重放保留阈值。无在岗工人，实际生产由 GameTest 覆盖。

铁匠铺验证结果（2026-12-02）：`compileJava compileGameTestJava` 通过（1m24s）；上述四组共 30 项 GameTest 全部通过（8 项铁匠铺专用、22 项既有工坊/样板回归），`BUILD SUCCESSFUL`（3m5s）。日志为 `build/blacksmith-compile.log`、`build/blacksmith-gametest.log`。

铁匠铺选择新燃料时遵循城镇的 `/towndemand fuel` 有序白名单，详见 [城镇需求](town-model.md#城镇需求与消耗顺序)。修改规则不清除已点燃的剩余加工次数。
