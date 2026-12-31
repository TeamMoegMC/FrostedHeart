# 土制冶炼炉：正式整合包路线

- Status: `Current`，实际研究定义、试烧、检视与解锁规则已核对。
- Last verified: `2026-12-28`（在整合包客户端里照本页走过一遍。细节按 2026-12-19 的源码核对）
- Scope: TWR `earthen_smelting` 想法、`earthen_smelter` 项目、两项成果及小炉比较观察路线。
- Code/data anchors: [小炉与实物提交](trial-kilns-and-samples.md)、[正式项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/earthen_smelter.json)、[正式想法](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/ideas/earthen_smelting.json)、[合金配方](../../../TheWinterRescue/kubejs/server_scripts/src/recipes_types/immersiveengineering/alloy.js)。

## 玩家操作

1. **准备并开始研究。** 获取铜/锡原矿或碎矿可产生「土制冶炼炉的构想」想法。也可先观察粗铜并学会入档，把这份物品观察放到桌面联络，在绘图台通用页面完成连连看。黏土球和沙观察每缺一项增加一级难度，全缺为2级，齐全为0级。沙可观察世界中的方块或手里的物品，任一形式入档即可。辅助记录只需学会，摆到桌面也可以正常联络。掌握构想后即可开题。
2. **拼出炉壁截面。** 在绘图台用零件铺满凹槽，可以剩件。确认定稿后，队伍在本次研究期间取得三种未烧小炉的配方。点击进入下一阶段。
3. **在本次研究中试烧。** 进入试烧阶段，用随身合成栏按黏土球与沙 3:1、1:3、2:2 三种配比各做一座小炉。放下三座小炉，手持熔炉燃料右键各点一次。每座自动取足四根木棍的等值燃料，手中不足时可再补。若有多个可用的研究目标，先空手右键选择。点火时绑定本轮研究。可以并排试烧，也可分批进行。第 200 个加载中的游戏刻出现高温变化，第 400 刻熄火（20 TPS 下总计 20 秒）。
4. **比较炉壁并完成研究。** 烧完后，分别对准三座小炉，用观察键（默认 N）或放大镜检视。黏土偏多的炉壁收缩开裂，沙偏多的炉壁局部坍塌，均衡配比保持完整。可保留全部小炉作陈设，也可空手右键收取后检视试样。观察直接计入本轮，不消耗样品，无需入档或使用实验记录本。重复观察同一配比只计一次。未烧完、未关联、其他队伍或其他轮次的小炉和试样均不能抵用。丢失可重烧。
5. **回到绘图台定稿。** 「土制炉砖设计」和「土制冶炼炉搭建」正常自动入档，分别取得炉砖配方和正式炉成型权限。

## 材料与后续生产

小炉用黏土球和沙制作，每座可一次投入四根木棍，或使用其他熔炉燃料达到同一门槛，不需要正式炉砖、金属板、打火石或铁工具。TWR `recipes/defrost/melt_clay.json` 定义冻黏土在营火上 200 tick 变成 4 黏土球；`recipes/shapeless.js` 定义普通黏土块拆 4 球、2 腐木变 2 木棍。营火由 `recipes/shaped/new.js` 的稻草和原木配方制作。沙与冻黏土的世界供应、营火点燃和采集过程仍需实际生存确认。

正式土制炉砖保持原材料与产量：4 砖 + 4 `#twr:plates/structural` → 4 `immersiveengineering:alloybrick`。配方 ID 固定为 `the_winter_rescue:research/alloybrick`。工程锤使用 2 结构金属锭、2 木杆和高级线材；结构金属包含青铜，铜不在该结构金属集合中。现有 `recipes_types/charcoal_pit/pottery.js` 可用三份铜类材料和一份锡类材料，经窑坑产 4 青铜锭；`recipes_types/stone_age/tree_stump.js` 可用 `hammer_dig` 将青铜锭制青铜板，铜板同理。因此源码有不依赖正式合金炉的铜板/青铜路线，但砖、采矿工具、窑坑供热及整条后续生产尚未实测。

## 定义与权限边界

- 正式定义位于 TWR `kubejs/data/the_winter_rescue/frostedresearch/knowledge/`，随 KubeJS 数据加载；不依赖手动装知识示例包。
- `the_winter_rescue:research/alloy_kiln_minerals` 标签收录当前合金脚本的四种矿物输入标签：铜/锡 `raw_materials` 和 `crushed_raw_materials`。`kiln_dust` 是配料；石、沙、玻璃原料和黄铜配方中的金属锭不作为本项目矿物获取触发。正式客户端已核对实际 RecipeManager 中唯一的炉砖配方及其材料、产量。
- 想法 `acquisition.required=[]`，行为获取不强制先有黏土球/沙观察；它们仍是 acquisition.optional，增加行为概率并降低联络连连看难度。主动联络另由 LinkRule.inputs 要求粗铜（minecraft:raw_copper）物品观察，`optional_knowledge` 为黏土与沙。不再有本项目的零输入入口。未指定 `chance`，源码默认 `knowledgeBehaviorChance=0.15`，每项已掌握 optional 加 `knowledgeBehaviorOptionalBonus=0.1`，上限 1。联络不计时；缺0/1/2项辅助时，需要完成0/1/2数字的连连看，通关立即结算。
- `access.start_all` 只引用 `idea`。联络中的粗铜和黏土球匹配物品观察的 `object`，沙通过 `block_object` 匹配 `minecraft:sand`，用于想法加成和联络减难。
- `earthen_smelter_design` 为 Design，只解锁稳定 recipe ID；`earthen_smelter_construction` 为 Construction，只解锁 `immersiveengineering:multiblocks/alloy_smelter`。本项目的想法和两成果均为 `understanding=[]`，行为/联络和完成研究通过 `produce` 正常自动学入档；不会要求先使用尚未解锁的设备，也不额外要求手动学习一次成果。
- 项目声明 `legacy_replacement` 对应旧 `alloy_kiln` 和原两项 effect nonce；旧 JSON 保留。旧完成承接两成果，旧部分投入只授予想法，原投入留存；映射撤除可继续旧路线。详见[状态与 API](state-and-api.md)及[桥接验证记录](../../diary/2026-11-12_15-29-57_research-m3b-legacy-bridge-handoff.md)。

旧版正式客户端曾验证槽位提交消耗一件、完成前后配方和成型权限变化、旧入口承接；这不能代替当前三观察路线的客户端验证。见[M3客户端记录](../../diary/2026-11-12_16-58-51_research-m3c-client-prism-handoff.md)。成型验证调用真实IE事件，不等于手摆多方块挥锤。世界、材料及初始知识使用夹具，完整采集和下游生产仍未实玩；不以这些记录代替生存体验。

## 观察任务

三种未烧小炉物品保留各自的配方和名称，放入世界后共用 `frostedresearch:firing_prototype`。方块注册和渲染见[小炉与实物提交](trial-kilns-and-samples.md#制作与试烧)。

正式项目先在 `drawing` 完成 `kiln_wall_drawing`（`frostedresearch:nesting_fill`），再进入 `main`。试烧阶段要求观察黏土偏多、沙偏多和均衡配比的烧后炉体或试样。阶段`method`说明供燃料和原地观察，三项`tasks[].method`各给出对应【未烧小炉】的配比；这些准备说明不增加任务数量。实验 ID 分别为 `frostedresearch:trial_kiln/clay_rich`、`sand_rich`、`balanced`（后两项同前缀）；原地观察与收取后观察共用检查结果物品与 `item.trial_kiln_variant` 的条件。两种坏样物品 ID 相同，但配比字段不同。

均衡配比的观察任务 ID 为 `submit_intact`。三项任务都使用本轮试烧样品的观察结果。

## 当前验收

本轮服务端回归覆盖从绘图、临时开放三项配方到原地观察或收样观察并完成项目。本轮[独立客户端验收](../../diary/2026-12-19_15-32-00_earthen-smelter-in-place-kilns.md)使用实际整合包定义逐一检视三座烧好的炉体，完成研究后仍保留全部小炉。此前的正式 Playtest 客户端通过实际计时的手持观察C2S，完成三种配比任务，保留全部三件样品，并验证完成前后真实配方与IE成型事件权限。人工核对任务界面中的三项完成显示。使用客户端按钮绑定回调、准备好的材料和新建测试世界；不是物理鼠标键盘或完整生存通关。详细证据见[本轮开发记录](../../diary/2026-11-16_13-46-10_research-template-and-three-kiln-observations.md)。
