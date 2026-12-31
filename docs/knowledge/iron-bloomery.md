# 冶铁炉正式内容与操作路线

- Status: Current（按源码和正式数据核对）
- Last verified: 2026-12-28（在整合包客户端里照本页走过一遍。细节按 2026-12-20 的源码核对）
- Scope: 冶铁炉的风道规划、定稿后配方、有效送风和 0.6 旧档承接
- Code anchors: `the_winter_rescue:iron_bloomery`、`airflow_win`、`iron_bloomery_design`、`effective_airflow`、`BlockBellowsMixin_ResearchTrial`、`LegacyResearchBridge`
- Sources: [正式项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/iron_bloomery.json) · [正式配方脚本](../../../TheWinterRescue/kubejs/server_scripts/src/recipes/shaped/new.js) · [风口脚本](../../../TheWinterRescue/kubejs/server_scripts/src/recipes/shapeless.js)

## 玩家路线

1. 获取铁矿或常见铁制品可产生「冶铁与鼓风的构想」想法。也可在绘图台把任一种铁矿料和任一种燃料的物品观察放到桌面联络，再完成连连看。铁矿料包括铁矿石、黄铁矿、粗矿、粉碎矿、铁粉和铁矿浆等形态，燃料可选煤、木炭或焦炭。学会铜锭或青铜锭观察可把联络难度从 1 级降到 0 级。队伍掌握构想后即可开启研究。
2. 在研究详情点击「规划风道」。从入口旁的小空腔按住左键拖动，凿开砂砖。让气流先通过炭床再从炉顶排出。冷风若从入口以外的任何边界漏出，本轮立即失败并暂停。重置无消耗。返回研究或关闭绘图台会保存进度。
3. 通关后回研究详情，点击「完成研究」。定稿取得冶铁炉设计，开放主冶铁炉和砂质鼓风口配方，也满足传动机械的冶铁炉设计条件。
4. 建成冶铁炉后，操作手动风箱经砂质鼓风口向炉内送风。实际送风时取得「有效送风」，学会发现后会得到机械风箱想法。普通风箱仍可公开制作，材料为 4 防腐木、2 防腐木台阶和 3 皮革。[机械风箱](mechanical-bellows.md)

## 正式数据与权限

知识定义位于 TWR 的 `kubejs/data/the_winter_rescue/frostedresearch/knowledge/`。想法为 `the_winter_rescue:iron_smelting`，项目为 `iron_bloomery`，结果为 `iron_bloomery_design`。项目的 `access.start_all` 与 `from_idea` 检查项均只列 `idea`。联络的 `raw_iron` 匹配物品标签 `the_winter_rescue:research/iron_ore_materials`。联络另需 `carbon_fuel` 输入，`optional_knowledge` 为 `copper_or_bronze`。保留联络槽位名 `raw_iron` 以读取已有存档中的联络记录。获取构想的行为触发沿用 M2 服务器概率，`acquisition.required` 为空，`acquisition.optional` 中的 `iron_copper_or_bronze` 和 `iron_carbon_fuel` 观察可提高触发概率。

联络所用的 `iron_ore_materials` 标签 汇集铁及黄铁矿的 `forge:ores`、`forge:raw_materials` 和 `forge:crushed_raw_materials` 子标签，以及 `forge:dusts/iron`、粗铁块、凝结铁矿与凝结黄铁矿各形态、铁矿浆和铁矿泥。联络使用档案中的物品观察。

唯一的 `airflow` 阶段以 `frostedresearch:airflow` 小游戏的 `airflow_win` 任务验收。两条生产配方都由定稿所得的 `iron_bloomery_design` 授权。

最终 Design 的两条稳定 ID：

| 配方 ID（the_winter_rescue:research/） | 保留的生产材料/数量 |
|---|---|
| main_bloomery | 4砂浆 + 4青铜板 + 1砂砖方块 → 1主冶铁炉 |
| sandy_tuyere | 1砂砖方块 + 1青铜板 + 1砂浆 → 1正常风口 |

new.js 只针对主冶铁炉选择稳定 ID，其他数组条目继续原索引。shapeless.js 通过 helper 的既有 id 参数固定风口 ID，其他索引不变；按产物清理正常风口全部原模组/conditional 路线，覆盖 sandy_tuyere 和 sandy_tuyere2，不仅移除一个旧 ID。主冶铁炉同样清理同产物旧路线。

旧 config/fhresearches/iron.json 保留。legacy_replacement 将 c520be3259914225 映射单 Design；旧 finished 或已领取该效果者获得双配方结果，只有 finished 获得 completed_credit。桥接、重复初始化、权限并集与独立进程重启见[M4服务端记录](../../diary/2026-11-12_17-27-52_research-m4-full-stage-tuyere-handoff.md)。

## 触发覆盖与材料证据

`iron_materials` 用于获取物品时触发构想，包含完整的 `iron_ore_materials`，以及铁锭、铁粒、铁板、铁杆、铁块、`the_winter_rescue:bloom_iron`、`twr:rusted_iron` 和明确列出的常见铁制品。铁制品可帮助获得构想。联络使用矿料的物品观察。

当前正式包已有窑坑铜锡制青铜、树桩 hammer_dig 制青铜板、沙/黏土制砂砖坯、砂浆合成砂砖方块等源码路线。防腐木已有 barrel 配方，风箱不使用铁；但杂酚油、皮革、早期工具、砖烧成及所有实际获取均需正式包生存核验。本次不以这些配方存在宣称材料闭环已经实玩通过。

## M4 风箱前置材料补核（源码静态证据，游玩待验）

无铁的短路线可用铜/锡窑坑配方一批3铜类+1锡类→4青铜锭；树桩配方每1青铜锭经 hammer_dig 三次 choptime 得1青铜板。stone_hammer 由石料、木杆和线制作，FH HammerItem 明确执行 hammer_dig；TWR 的 minecraft:bucket 配方只要3块 #twr:plates/structural，结构金属集合含青铜，所以一批青铜锭足够做一个空桶。Charcoal Pit 原生 sandy_collector 合成用铁桶；TWR change.js 的同产物替换改为接受 frostedheart:ceramic_bucket 或 minecraft:bucket，陶桶可用黏土制。Ponder 显示 sandy_collector 收集燃烧 log_pile 后的杂酚油，并用 immersiveengineering:creosote_bucket 取液。就已核对配方而言，桶不要求铁或冶铁炉。

处理链为 log_pile（9原木）+charcoal_pit:fire_starter（2木棍+1稻草）；collector 周围按 Ponder 用4个固体方块并在上方放木堆。TWR 收集器图案为 `A A / ABA`，需要4个 sandy_brick_item 和一个陶桶或普通桶。barrel 配方每批1木板+125mB杂酚油，1200tick→1 immersiveengineering:treated_wood_horizontal。TWR 风箱图案 `ABA / CCC / ABA` 需要4防腐木+2防腐木台阶+3皮革；树桩用 axe_dig 两次 choptime 将1防腐木切成2个水平台阶，因此至少需5个防腐木、625mB杂酚油。Ponder 展示用 immersiveengineering:creosote_bucket 从 collector 取液；正式Charcoal Pit 3.12.0依赖的BlockBarrel.use检查桶的FLUID_HANDLER_ITEM能力，并经FluidUtil.interactWithFluidHandler灌入桶槽，配方读取该槽。因此源码支持手持杂酚油桶右键barrel灌液；这个结论仍不是实际生存加工记录。

砂砖烧成有原生 Charcoal Pit 陶窑路线，不依赖 IE blast furnace 或 Car Kiln：依赖 JAR 7748097 的 pottery_recipes/sandy_bricks.json 把 unfired_sandy_brick 烧成 sandy_brick_item（exp=0.3）。原生坯料配方被 TWR change.js 按同产物移除，正式保留的是5沙+4黏土球→4未烧砖；不能用原生1沙的数量计算正式材料。remove.js 移除的 charcoal_pit:sandy_bricks 是普通组块配方，不会移除陶窑烧制。TWR 组块配方为1砂浆+4 sandy_brick_item→2 charcoal_pit:sandy_brick。两批正式坯料共需10沙+8黏土球，烧成8单砖：4给collector，4加砂浆合成两个砂砖方块，正式风口还需青铜板和砂浆。IE blast furnace/Car Kiln 是替代烧成路径。Coke Oven 即使旧目录 parents 为空，实体仍需焦炉砖和工程锤；TWR 焦炉砖也使用已烧砂砖、砂浆及结构金属板，不能据无父项推断材料零门槛。


## 验证记录

风道盘面和冷风漏气判定的客户端验证见[风道验证记录](../../diary/2026-11-16_22-01-22_research-airflow-cold-leaks-and-smolder.md)。此前的客户端和双人客户端记录使用当时的试吹任务。当前的单阶段定稿和真实送风分别由 `frostedresearch_m4_cp` 下的 `formalAirflowCanFinalizeWithoutABellows`、`manualBellowsIdeaRequiresAirDelivery` 覆盖。
