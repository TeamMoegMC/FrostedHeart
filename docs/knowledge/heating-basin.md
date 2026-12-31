# 加热处理

- Status: Current（已核对源码和整合包定义，GameTest 与隔离客户端已验证热量文字、悬停、书签和独立显隐）
- Last verified: 2026-12-30
- Scope: 工作盆的想法入口、现场解冻、研究权限和配方显示
- Code anchors: [BasinHeating](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/BasinHeating.java)、[BasinHeatTrial](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/BasinHeatTrial.java)、[FieldExperiments](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/FieldExperiments.java)、[JEICompat](../../src/main/java/com/teammoeg/frostedresearch/compat/JEICompat.java)、[项目定义](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/heating_basin.json)

## 获得想法

用空手右击工作盆取回原料。服务端在 Forge `RightClickBlock` 事件中、Create 取物前检查主手、工作盆上方两格的动力搅拌机或辊压机、转速与盆下热源。盆内要有固体输入。相应类型的普通配方没有匹配，且忽略热量后可以匹配某条 `HEATED` 搅拌或压制配方时，触发 `frostedresearch:basin_needs_heat`。[行为入口](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/ideas/heating_basin.json)显式设置 `chance: 1`，不受精力倍率影响。这是尝试取物的判定，取出物品和清槽仍由 Create 处理。投料和自动化取料不触发。

也可以在绘图台[联络](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/links/heating_basin.json)工作盆和营火的方块观察。动力搅拌机设计和辊压机设计是辅助知识。开题要求想法和动力合成器设计。

## 用同一盆冻土试两种热源

1. 用[实验记录本](workbench.md#实验记录本)登记工作盆。接通动力搅拌机，在盆下点燃营火。投入一块冻土和一份生物质或泥炭。冻结的砂土、冻泥和冻结的根土也可用。按[实际配方](../../../TheWinterRescue/kubejs/server_scripts/src/recipes_types/create/mixing.js)核对过滤、输入和输出空间。营火的热量不足时连续观察 100 游戏刻（20 刻/秒），保留原料。中断后重新计时。
2. `frostedresearch:basin_campfire` 完成后自动推进到 `frostedresearch:basin_burner`，沿用本队本轮的登记位置。第一阶段的 `completion_recipes` 临时开放 [the_winter_rescue:mechanical_crafting/blaze_burner](../../../TheWinterRescue/kubejs/server_scripts/src/recipes_types/create/mechanical_crafting.js)。用 6 根铸铁棒、3 张铸铁板、4 张康铜板和 1 桶熔岩动力合成。替换营火后投入煤炭。
3. 记录本检查燃烧室的热量、搅拌机实际加工状态及两类输入的消耗。直接从输入变化判断，输出可以马上输走。它不追踪某个燃烧室的制作人，也不校验加工回调。取料或补料与加工结束同刻发生时，数量变化可能无法反映这一批的实际消耗。完成后回绘图台定稿，取得 `the_winter_rescue:basin_heating_design`。放弃撤回临时权限。

## 显示与衔接

Create 的 `mixing` 和 `packing` 始终展示原配方。燃烧室配方受研究管理且只有临时权限或尚未取得权限时，`HEATED` 页保留机器、原料和产物，省略热量栏、燃烧室动画及其可悬停图标。定稿后，打开的页面和同一配方的书签均按当前队伍权限显示原有提示。`NONE` 保留“无需加热”，`SUPERHEATED` 保留超高温提示。服务端继续按真实配方加工。现场试验和取料判断用 `BasinHeating.matchesWithoutHeat` 模拟缺热时的匹配。

[客户端燃烧室槽](../../src/main/java/com/teammoeg/frostedresearch/compat/BasinHeatDisplay.java)随布局一起创建，绘制和鼠标命中共用同一权限判断。[研究权限查询](../../src/main/java/com/teammoeg/frostedheart/mixin/client/jei/RecipeManagerResearchVisibilityMixin.java)在 JEI 已可见的行中过滤当前团队锁定的原配方 ID。其他插件通过 `hideRecipes` 隐藏的行由该插件控制。若一条普通加热配方在解锁后仍缺失，可在客户端 `logs/latest.log` 中搜索 `JEI hideRecipes:` 和配方 ID。显式隐藏状态从显示变为隐藏时会记录类别和调用方，重复隐藏不会重复记录。

钢铁冶炼继续通过旧前置 `heating_basin` 查询完成资格。[动力石磨](../../../TheWinterRescue/kubejs/server_scripts/src/recipes_types/create/milling.js)可将 1 粗菱镁磨成 1 粉碎菱镁矿石，再经简易高炉制得氧化镁粉。粉碎轮仍有概率增产。旧存档效果和返还物见[旧研究衔接](../research/legacy-content-disposition.md)。[受热混合](heated-mixing.md)是接替同一项旧研究的另一版，整合包里只能留一版，见[两版接替](../research/legacy-content-disposition.md#加热工作盆的两版接替)。
