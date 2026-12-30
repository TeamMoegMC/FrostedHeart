# 城镇生产样板

状态：样板工作台与 JEI 录入已实现。最后核对 2026-12-16。
范围：样板工作台、合成/熔炉/高炉记录、Tag 材料及类型扩展；不包含自动生产执行器。
代码锚点：`PatternWorkbenchMenu`、`PatternTypes`、`PatternData`、`PatternItem`。

## 玩家操作

- 创造模式在功能方块页或搜索「样板」可找到工作台和城镇生产样板。
- JEI 合成、熔炉和高炉配方的「＋」会切换模式并替换虚拟材料。服务端按配方 ID 查询，候选材料默认采用配方列出的第一种。无需携带原料。手动切换模式保留隐藏格，JEI 填充会重建九格。
- 持物右键拖动可连续放置，空手右键拖动可连续清除。悬停原料格查看按键提示。
- 箭头从原料指向产出。熔炉和高炉只显示九宫格右上角的一个原料格。
- 两个样板槽为空时显示半透明样板。相同样板最多堆叠 64 张。Shift 点击空白样板送入左格，已写入的送入右格。
- 放置并打开 `frostedheart:pattern_workbench`。界面复用城镇 `NoticeBoardTheme` 的雪顶木板、纸张和格子。
- 拿起材料，点击 3×3 材料格放置单件虚拟材料，手中的真实材料不消耗。
- 空手左键材料格，按 Tag ID 排序循环选择物品所属的所有 Tag，最后回到精确物品。选中格显示 `#`，悬停显示完整 Tag。右键清除材料。
- 产物预览右侧的 22×22 图标按钮循环切换合成、熔炉、高炉，分别显示合成台、熔炉、高炉物品图标，悬停显示类型名称；冶炼模式只显示一个输入格，其余八格隐藏且不可操作；切回合成时恢复原材料与 Tag。隐藏格不参与冶炼匹配或写入。
- 右上方无文字标签的物品格为只读主产物预览：材料或类型改变后由服务端重新匹配配方并同步；不消耗材料，不执行取出回调。容器残留与回调赠品仍在正式写入时模拟、记录。
- 点两格中间的箭头写入右格整叠空白样板。右格为空时，配方有效才从左格取一张空白样板写入。右格已有配方时需先点右侧红叉，清除整叠样板的配方和工坊设置，保留自定义名称。
- 关闭界面后工作台保存两格样板、模式、九格虚拟材料和标签。拆除时只掉落真实样板，虚拟材料与产物预览不会掉落。
- 当前未定义生存获取配方；可通过创造物品栏或 `/give` 获取上述两个注册物品，整合包可定义其获取方式。

## 模拟与输出合同

写入时服务端先使用独立的 `FakePlayer` 和复制材料执行一次记录，不只保存 `Recipe#getResultItem`。合成使用原版 `CraftingMenu` 的实际材料格和 `ResultSlot#remove/onTake`，保留 `assemble`、配方剩余物和 Forge 合成回调语义。结果包括：

1. 取出的主产物；
2. 合成完成后材料格的全部残留（包括容器、工具及未消耗材料）；
3. 模拟玩家背包中的全部物品；
4. 模拟玩家通过 `Player#drop` 丢出的物品。

冶炼由 `RecipeType.SMELTING` / `BLASTING` 匹配真实配方、`assemble` 生成产物，按原版熔炉语义扣除一件材料，再通过 `FurnaceResultSlot` 执行取出回调，收集相同输出位置。燃料、等待时间和经验不是物品配方的输入/输出。

模拟玩家背包起初为空，丢出物由覆写 `drop` 收集，不生成实体。模拟针对同步取物流程；异步回调、直接向世界生成实体或修改世界的第三方回调不属于可捕获的物品返回合同。模拟不复制真实玩家身份、背包和研究进度。

Tag 选择只泛化输入匹配；模拟仍使用玩家放置的具体物品。样板产物是该具体输入的模拟结果，不承诺任意 Tag 成员一定拥有相同配方或相同产物。后续执行器须重新匹配并模拟实际选择的材料。

开发环境中，Stone Age 1.6.8 的六个树桩配方占用了原版木板配方 ID。Gradle 任务 `stoneAgeDevJar` 将开发副本的树桩配方移到 `stone_age:tree_stump/` 下，保留原版合成。白桦原木选择 `#minecraft:logs` 后仍记录 `minecraft:birch_planks` 和四块白桦木板。去皮白桦原木可替代，橡木原木不可替代。发布包仍遵循实际加载的配方，移除木板合成的整合包不会因选择标签而恢复该配方。

## 数据与扩展

样板 ItemStack 的 `TownPattern` compound 版本 `Version=1`：`Type` 为记录类型资源 ID，`Recipe` 为实际配方 ID；`Inputs` 保存九个有序材料格（空格也保存），每格 `Stack` 保存完整 ItemStack NBT，可选 `Tag` 保存泛化 ID；`Outputs` 保存模拟得到的所有非空 ItemStack，保留数量、NBT 和重复条目。

`PatternData.read` 提供独立读取入口，`Input.matches` 按可选 Tag 或精确物品/NBT 匹配；数量由调用方另行验证。新增类型在 common setup 的 `enqueueWork` 调用 `PatternTypes.register(ResourceLocation, Recorder)`。`Recorder.simulate` 接收材料副本，返回实际配方 ID 与全部物品输出，不能扣除真实玩家物品。`Recorder.inputSlots()` 声明可见输入格数（默认九格，冶炼为一格），`Recorder.preview()` 可提供不触发取出回调的主产物预览（默认空）。菜单自动将新类型加入循环；扩展同时提供 `pattern.frostedheart.type.<path>` 文案。数据读取不要求当前已注册对应类型，便于持久保存。

## 验证

`./gradlew --offline runGameTestServer -PgameTestNamespaces=frostedheart_patterns -PgameTestDirectory=build/pattern-gametest`

`PatternGameTests` 覆盖蛋糕三只桶、调用方输入不变、熔炉/高炉、额外冶炼格拒绝、Tag 保存、单张取用、整叠写入、关闭后存档恢复，以及 Forge 合成事件赠品与丢出物。2026-12-01 四项测试全部通过（`build/pattern-validation.log`）。客户端美术及真实鼠标交互需在游戏内核对。

### 实机补充（2026-12-01）


### 单输入布局与预览验证（2026-12-01）

`singleInputModeAndReadonlyPreview` 验证冶炼只启用一格、隐藏材料不参与记录、预览不可取出或快捷移动、切换模式和清空材料及时刷新预览，以及切回合成恢复原格。`previewDoesNotFireCraftingCallbacks` 验证重复预览不触发合成回调且不消耗输入。本轮六项样板测试全部通过；此次布局未重新启动图形客户端验证。

### 新版布局实机验证（2026-12-01）

已重新进入 `PatternScreenshots_20261201`，用真实鼠标操作确认熔炉/高炉仅显示一个输入格，铁矿石主产物预览为铁锭，右上角 22×22 图标按钮切换机器图标且悬停显示类型名称。点击预览后未取出物品，预览仍保留。截图保存于 `run/agent/screenshots/`，熔炉：`01796108977157808300-pattern-layout-furnace-icon.png`；高炉：`01796109098003337500-pattern-layout-blast-icon.png`。

### 紧凑布局（2026-12-01）

空白和已写入样板共用木质纸张贴图 `textures/item/town_pattern.png`。背包和工坊槽位中的已写入样板在中央叠加第一项产物图标。
