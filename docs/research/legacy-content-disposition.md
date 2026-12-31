# 旧研究目录与新项目衔接

- Status: `Verified`（目录与现行替换映射）
- Last verified: `2026-12-28`（粉碎轮至 T3 工业机器、能量塔改良、八项支线、五项故事研究、旧档案页关闭、两份真实旧存档升级。加热处理核对于 2026-12-27）
- Scope: TWR 旧研究的当前处置、旧存档承接与验证边界。
- Code anchors: [LegacyResearchBridge](../../src/main/java/com/teammoeg/frostedresearch/knowledge/LegacyResearchBridge.java)、[TeamResearchData](../../src/main/java/com/teammoeg/frostedresearch/data/TeamResearchData.java)、[KnowledgeService](../../src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeService.java)。

## 当前规则

旧目录还留着 79 份 JSON，只用来读旧存档和翻看。其中 65 份由下表的新项目接替，其余 14 份不再需要，去向见[逐项处置](#逐项处置)。旧研究自己的锁全部作废：配方、多方块和工作台只有被新成果或新阶段列出时才锁，见[技术权限](results-and-access.md#projection-and-default-open-rule)。`banner` 也一样，它以前封住的挖掘机、避雷针、精炼厂和柴油发电机现在没有研究锁。

玩家的研究书里没有旧档案的入口。创造模式的玩家可以在札记页眉点「研究目录」翻看，也只有这里和 `/research` 命令还能推进旧研究。

旧研究附送过物品或经验，队伍完成了却没领，那么队伍里先登录的人会在登录时收到，聊天栏写「翻旧档案时找到几件一直没领的东西，都放进背包了。」。每一份只给一次，由 `LegacyResearchBridge.handOverGifts` 在 `KnowledgeRuntime.login` 里处理。下表不再逐项重复这条规则。

`improve_energy`（论文练习）已退役，玩家精力使用个人基础参数。

`millstone` 已退役，所有队伍都可在工作台合成石磨。已有队伍研究记录由 `TeamResearchData` 保留，已领取的木炭粉仍是普通物品。石磨任务改在工作台后开放。

| 旧ID | 新项目 | 旧效果到新成果 |
|---|---|---|
| alloy_kiln | the_winter_rescue:earthen_smelter | 350c485a4b92425c→earthen_smelter_design；1bb68ce233ef4f21→earthen_smelter_construction |
| iron | the_winter_rescue:iron_bloomery | c520be3259914225→iron_bloomery_design，含主冶铁炉和正常鼓风口两配方 |
| geology_understanding | the_winter_rescue:prospecting | e1b61496f49f4857→prospecting_method |
| hand_warmer | the_winter_rescue:hand_warmer | 69684c4aa1f4d7a→hand_stove_design。两种炭棒配方公开 |
| thermos_T1 | the_winter_rescue:thermos | 915e5759ba344d58→thermos_design |
| generator_T1 | the_winter_rescue:generator_t1 | 158adfb5d2a649d0→generator_t1_design，91c6a3ae87914f7a→generator_t1_construction。附送的能量核心跟着新项目走：完成「能量核心再利用」后在研究页按「领取奖励」，领过的不再给 |
| transmission_machinery | the_winter_rescue:transmission_machinery | 6aa606dd64b94197→shaft_design，7866174699b54cd8→hand_crank_design，afbec057af9c49af→bronze_cogwheel_design，a6ea06ff08b4a27→bronze_cogwheel_design |
| fluid_transport | the_winter_rescue:fluid_transport | 管道已直接开放。9bb14fc7e47640d6→mechanical_pump_design，31145c0bc7d4435b→fluid_tank_design。完整研究另授转子设计 |
| steam_powerd | the_winter_rescue:steam_powerd | 青铜、铸铁和钢的引擎与飞轮六项逐项映射，见[蒸汽动力](../knowledge/steam-power.md) |
| mixer | the_winter_rescue:material_mixing | ffd2c74f98494956→mechanical_mixer_design。工作盆配方公开 |
| simple_machines | the_winter_rescue:powered_millstone、the_winter_rescue:encased_fan | dc0086f2b0a04669→动力石磨设计，3d71b57970614d47→鼓风机设计。动力石磨承担旧前置。旧项目完成时同时取得转子设计 |
| electron_tube | the_winter_rescue:electron_tube、the_winter_rescue:mechanical_handling | b57d5551a07844b1→电子管，7f09f15f3749468c→机械手，41c6c03849954567→动力臂。电子管承担旧前置。旧投入引出玫瑰石英想法 |
| mechanical_crafter | the_winter_rescue:mechanical_crafter | b9e9e9c71b7d416e→动力合成器设计。旧投入引出「自己会动的格子」想法，已完成的队伍保留配方和后继资格，不补发试制设备 |
| heating_basin | the_winter_rescue:heated_mixing | 687b592d2b5c41df→blaze_burner_design。旧投入引出「在工作盆下面生火」想法 |
| heating_basin | the_winter_rescue:heating_basin | 687b592d2b5c41df→basin_heating_design。旧完成档可补领尚未领过的空桶和冷却的岩浆块，见[加热处理](../knowledge/heating-basin.md) |
| mechanical_press | the_winter_rescue:mechanical_press | 1d1635e0077042fa→辊压机设计。新项目直接要求齿轮设计 |
| mechanical_saw | the_winter_rescue:mechanical_saw | 68704f366ba4fcd→动力锯设计。工业锯木机读取简单机械与重型工程完成 |
| coke_oven | the_winter_rescue:coke_oven | 5938110ad0154232→coke_brick_design，6d782276c0774dd4→coke_oven_construction |
| blast_furnace | the_winter_rescue:blast_furnace | 7a59b074753747e6→blast_brick_design，8a9d01be7d574eaa→blast_furnace_construction |
| crushing_wheel | the_winter_rescue:crushing_wheel | e2a9deee8e04a59→crushing_wheel_design |
| electromagnetics | the_winter_rescue:induction_generation、the_winter_rescue:servo_control | 33b90660c1b843e6→alternator_design，deac752e9d6c4f95→small_motor_design。感应发电承担旧前置，旧投入引出「线圈里的火花」想法 |
| crucible | the_winter_rescue:steelmaking_crucible | 6e6cf95ee4324e31→burning_chamber_design。坩埚成形不设权限 |
| assembly_line | the_winter_rescue:circuit_board、the_winter_rescue:servo_control | ebf7580a48194e65→circuit_base_design，5d98e60b4c0a4a10→small_motor_design。电路底板承担旧前置，旧投入引出「把导线铺在木板上」想法。三种蓄电池公开 |
| electrolyzer | the_winter_rescue:electrolysis | 3f1dfd24a4324bae→electrolyzer_design |
| multiblock_structure | the_winter_rescue:industrial_structure | d16d016f4df84131→light_engineering_design，ee10ccb46fc6449e→redstone_engineering_design |
| precision_mechanism | the_winter_rescue:precision_mechanism | a342be80757547d6→precision_mechanism_design，d0ec6c32ebb544e0→speed_controller_design |
| steam_heater | the_winter_rescue:steam_heater | 6931e12b7a594fea→steam_heater_construction |
| blast_furnace_upgrade | the_winter_rescue:improved_blast_furnace | e0f18345940740b9→improved_blast_furnace_construction，6b44c4c45ae54c3e→reinforced_blast_brick_design |
| metal_press | the_winter_rescue:metal_press | b8375949ae8044af→metal_press_construction |
| squeezer、fermenter | the_winter_rescue:squeezing_and_fermenting | 4d8ca58a1d414fb2→squeezer_construction，2c104e5484a04ea7→fermenter_construction |
| chemical_reactor | the_winter_rescue:chemical_reactor | 705fb6de10d46f6→chemical_reactor_construction |
| rotary_kiln、car_kiln | the_winter_rescue:industrial_kilns | b51f3e53bee04af0→rotary_kiln_construction，eb4a4d16a7a3400c→car_kiln_construction |
| industrial_electrolyzer | the_winter_rescue:industrial_electrolyzer | 8eb48e58afd24a02→industrial_electrolyzer_construction |
| steam_turbine | the_winter_rescue:steam_turbine | 94083d6042b43d2→steam_turbine_construction |
| heavy_engineering | the_winter_rescue:heavy_engineering | dcd78218d6cd44f6→heavy_engineering_design |
| big_mixer | the_winter_rescue:industrial_mixer | 447aa475382f4b84→mixer_construction |
| assembler | the_winter_rescue:assembler | a926e6d9bfeb471e→assembler_construction |
| better_fluid_transport、bottling_machine | the_winter_rescue:pumping_and_bottling | a9694a53bbab41d6→fluid_pump_design，40400a1bba6d43bd→bottling_machine_construction |
| crusher、sawmill | the_winter_rescue:crushing_and_sawing | 300abf6dd77f4079→crusher_construction，f18bfec4c4454459→sawmill_construction |
| arc_furnace | the_winter_rescue:arc_furnace | d98ea7faad0f4a5d→arc_furnace_construction |
| auto_workbench | the_winter_rescue:auto_workbench | 2942779bc1684ae8→auto_workbench_construction |
| generator_efficiency_1 | the_winter_rescue:generator_air_supply | a6e3c0fcab7f4839→generator_air_supply，效率 +0.1 |
| generator_efficiency_2 | the_winter_rescue:generator_insulation | 6e7419551dce4fec→generator_insulation，效率再 +0.1 |
| generator_heat_1 | the_winter_rescue:generator_heat_recovery | 64580f6865d14082→generator_heat_recovery，送进热网的热 +0.2 |
| stering_generator | the_winter_rescue:steam_core | 260547b9b7d048a4→steam_core_design |
| lining_upgrade | the_winter_rescue:fur_clothing | 狼、狐狸、北极熊三种皮的 15 项→fur_clothing_design。另外 11 项（兔毛衣物和内衬）的配方公开 |
| incubator | the_winter_rescue:incubator | 9fd1d3f9fcde4f04→incubator_design |
| heat_incubator | the_winter_rescue:steam_incubator | c2e507a8822b40d2→steam_incubator_design |
| heating_vest | the_winter_rescue:heating_vest | eede9e221b03433f→heating_vest_design |
| sauna_vent | the_winter_rescue:sauna | aa6927e4f2164989→sauna_vent_design。使用权限公开 |
| thermos_T2 | the_winter_rescue:advanced_thermos | 2859cb96ccf842e2→advanced_thermos_design |
| animal_cage | the_winter_rescue:animal_cage | 5acc6356a60b4822→animal_cage_design |
| create_structure | the_winter_rescue:moving_structures | 7 项→moving_structures_design |
| villager_language | the_winter_rescue:refugee_language | eeab036539724864→refugee_language。新研究不送书，旧研究附送的 6 本书只发给完成过它的队伍 |
| rescue_plan_initiated | the_winter_rescue:relief_supplies | 64a6d42356b84621→relief_supplies，好感 +10 |
| propaganda | the_winter_rescue:memorial | 62f73ac0febc4571→memorial，原谅 5 人 |
| changing_mask | the_winter_rescue:changing_mask | bca5e148a828478b→changing_mask，原谅 5 人 |
| revolver | the_winter_rescue:revolver | 4 项→revolver_design |

两项旧研究合成一个新项目时，两项都完成过才算新项目完成。只完成过一项的队伍得到那一台机器和新项目的想法，例如旧档只做过工业挤压，就直接会搭挤压机，发酵机从「挤压与发酵」取得。

能量塔的三项升级接成改良成果。旧研究写进队伍记录的数值还在，塔取新旧两边较大的一个，不相加，见[数值怎样算](../knowledge/tower-upgrades.md#数值怎样算)。难民的好感和原谅次数用同一个规则，见[他们怎么看玩家](../knowledge/refugees-and-stories.md#他们怎么看玩家)。

一个旧项目拆成多项研究时，如果旧档已领取主项目映射的全部效果，且主项目的所有成果仍有效，`LegacyResearchBridge.isPrerequisiteCompleted` 允许继续后继研究。这种情况只取得后继资格，仍保留旧项目原有的完成状态。只领取机械手或动力臂的队伍须另行取得电子管设计。伺服控制没有同名旧研究，用 `import_only` 接收 `electromagnetics` 的小型马达和 `assembly_line` 的伺服器控制器。完成过其中一项的队伍直接拥有小型马达设计，跳过伺服控制。

旧finished承接对应成果并记旧完成信用，不伪造新实验记录；仅已领取某效果则只承接该映射，不能冒充完成。部分旧投入只授予新想法，保留原材料/点数/线索记录，不把百分比换成实验成功。成功导入有回执，重复登录/重载不重放奖励，遗忘导入成果也不强行补回。有效替换映射停用时恢复旧路线，例如整包撤除或目标配方不可用；原投入可重新选择继续。

新系统真实完成且相关成果有效时可满足旧父项；外来成果可以提供技术权限，但不能单独伪造研究完成。详细来源并集、回执及生命周期见[状态与同步](state-persistence-and-sync.md)和[技术权限](results-and-access.md)。

普通耐火砖是新增项目，没有同名旧项目映射。旧 `blast_furnace` 已由简易高炉新项目接替：两项效果分别映射为高炉砖设计和高炉搭建权限，旧有投入只授予新想法，二级塔开题读取高炉搭建权限，`simple_machines` 继续读取旧项目完成信用。新成果只管理项目解锁的正式高炉砖配方、回收配方和 IE 高炉成形权限；陶窑、工业窑和其它既有高炉工艺继续存在。`thermos_T2` 继续读取 `electrolyzer` 和一级研究的完成状态，完成新的电解研究同样算数。

## 加热工作盆的两版接替

旧研究 `heating_basin` 有两个新项目来接替：[受热混合](../knowledge/heated-mixing.md)（`heated_mixing`）和[加热处理](../knowledge/heating-basin.md)（`heating_basin`）。两边都解锁烈焰人燃烧室的同一条配方，都认领效果 `687b592d2b5c41df`。整合包里只能留一个。两个项目认领同一项旧研究时，`LegacyResearchBridge` 哪个都不承接，日志写 `Duplicate legacy replacement`，旧存档里的进度就转不过来。

## 逐项处置

| 旧ID | 处置 | 权威定义 |
|---|---|---|
| `advanced_geological_tools` | 已退役，原两项铜配方公开 | [现行流程](../knowledge/prospecting.md) · [保留定义](../../../TheWinterRescue/config/fhresearches/advanced_geological_tools.json) |
| `alloy_kiln` | 由土制冶炼炉新项目接替 | [原定义](../../../TheWinterRescue/config/fhresearches/alloy_kiln.json) |
| `animal_cage` | 由动物笼新项目接替 | [现行流程](../knowledge/survival-gear.md) · [原定义](../../../TheWinterRescue/config/fhresearches/animal_cage.json) |
| `arc_furnace` | 由电弧炉新项目接替 | [现行流程](../knowledge/industrial-machines.md) · [原定义](../../../TheWinterRescue/config/fhresearches/arc_furnace.json) |
| `assembler` | 由装配机新项目接替 | [现行流程](../knowledge/industrial-machines.md) · [原定义](../../../TheWinterRescue/config/fhresearches/assembler.json) |
| `assembly_line` | 由电路底板接替，伺服器控制器归伺服控制 | [现行流程](../knowledge/circuits-and-electrolysis.md) · [原定义](../../../TheWinterRescue/config/fhresearches/assembly_line.json) |
| `auto_workbench` | 由自动化工程师装配台新项目接替 | [现行流程](../knowledge/industrial-machines.md) · [原定义](../../../TheWinterRescue/config/fhresearches/auto_workbench.json) |
| `banner` | 隐藏，没有接替项目，原来的四项封锁随旧锁作废 | [原定义](../../../TheWinterRescue/config/fhresearches/banner.json) |
| `better_fluid_transport` | 由流体泵与灌装新项目接替 | [现行流程](../knowledge/industrial-machines.md) · [原定义](../../../TheWinterRescue/config/fhresearches/better_fluid_transport.json) |
| `big_mixer` | 由搅拌机新项目接替 | [现行流程](../knowledge/industrial-machines.md) · [原定义](../../../TheWinterRescue/config/fhresearches/big_mixer.json) |
| `blast_furnace` | 由简易高炉新项目接替 | [现行流程](../knowledge/blast-furnace.md) · [原定义](../../../TheWinterRescue/config/fhresearches/blast_furnace.json) |
| `blast_furnace_upgrade` | 由改良高炉新项目接替 | [现行流程](../knowledge/industrial-machines.md) · [原定义](../../../TheWinterRescue/config/fhresearches/blast_furnace_upgrade.json) |
| `bottling_machine` | 由流体泵与灌装新项目接替 | [现行流程](../knowledge/industrial-machines.md) · [原定义](../../../TheWinterRescue/config/fhresearches/bottling_machine.json) |
| `car_kiln` | 由工业窑炉新项目接替 | [现行流程](../knowledge/industrial-machines.md) · [原定义](../../../TheWinterRescue/config/fhresearches/car_kiln.json) |
| `changing_mask` | 由易容面具新项目接替 | [现行流程](../knowledge/refugees-and-stories.md) · [原定义](../../../TheWinterRescue/config/fhresearches/changing_mask.json) |
| `chemical_reactor` | 由化学反应釜新项目接替 | [现行流程](../knowledge/industrial-machines.md) · [原定义](../../../TheWinterRescue/config/fhresearches/chemical_reactor.json) |
| `coke_oven` | 由焦炉新项目接替 | [现行流程](../knowledge/coke-oven.md) · [原定义](../../../TheWinterRescue/config/fhresearches/coke_oven.json) |
| `create_structure` | 由动态结构新项目接替 | [现行流程](../knowledge/survival-gear.md) · [原定义](../../../TheWinterRescue/config/fhresearches/create_structure.json) |
| `crucible` | 由炼钢坩埚新项目接替 | [现行流程](../knowledge/power-and-steel.md#炼钢坩埚) · [原定义](../../../TheWinterRescue/config/fhresearches/crucible.json) |
| `crusher` | 由破碎与锯切新项目接替 | [现行流程](../knowledge/industrial-machines.md) · [原定义](../../../TheWinterRescue/config/fhresearches/crusher.json) |
| `crushing_wheel` | 由粉碎轮新项目接替 | [现行流程](../knowledge/power-and-steel.md#粉碎轮) · [原定义](../../../TheWinterRescue/config/fhresearches/crushing_wheel.json) |
| `electrolyzer` | 由电解新项目接替 | [现行流程](../knowledge/circuits-and-electrolysis.md#电解) · [原定义](../../../TheWinterRescue/config/fhresearches/electrolyzer.json) |
| `electromagnetics` | 由感应发电接替，小型马达归伺服控制 | [现行流程](../knowledge/power-and-steel.md#感应发电) · [原定义](../../../TheWinterRescue/config/fhresearches/electromagnetics.json) |
| `electron_tube` | [玫瑰石英、电子管和机械手](../knowledge/electron-tube.md) | [原定义](../../../TheWinterRescue/config/fhresearches/electron_tube.json) |
| `enchantment_table` | 不再需要，附魔台的配方和使用公开 | [原定义](../../../TheWinterRescue/config/fhresearches/enchantment_table.json) |
| `fermenter` | 由挤压与发酵新项目接替 | [现行流程](../knowledge/industrial-machines.md) · [原定义](../../../TheWinterRescue/config/fhresearches/fermenter.json) |
| `fluid_transport` | 由新流体运输项目接替 | [现行流程](../knowledge/fluid-transport.md) · [旧定义](../../../TheWinterRescue/config/fhresearches/fluid_transport.json) |
| `gain_experience` | 已退役。经验改由任务和「拆开看看」给出 | [原定义](../../../TheWinterRescue/config/fhresearches/gain_experience.json) |
| `generator_efficiency_1` | 由二次送风接替 | [现行流程](../knowledge/tower-upgrades.md) · [原定义](../../../TheWinterRescue/config/fhresearches/generator_efficiency_1.json) |
| `generator_efficiency_2` | 由炉壁保温接替 | [现行流程](../knowledge/tower-upgrades.md) · [原定义](../../../TheWinterRescue/config/fhresearches/generator_efficiency_2.json) |
| `generator_heat_1` | 由余热回收接替 | [现行流程](../knowledge/tower-upgrades.md) · [原定义](../../../TheWinterRescue/config/fhresearches/generator_heat_1.json) |
| `generator_regain` | 改成公开配方 `the_winter_rescue:energy_core` | [能量核心](../knowledge/tower-upgrades.md#能量核心) · [原定义](../../../TheWinterRescue/config/fhresearches/generator_regain.json) |
| `generator_T1` | 接续为阶段研究，保留塔芯配方、搭建权限和核心奖励 | [能量核心再利用](../knowledge/generator-t1.md) · [原定义](../../../TheWinterRescue/config/fhresearches/generator_T1.json) |
| `generator_T2` | [蒸汽能量塔](../knowledge/generator-t2.md) | [新项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/generator_t2.json) |
| `geology_understanding` | 由探矿镐使用研究接替 | [正式流程](../knowledge/prospecting.md) |
| `hand_warmer` | 由阴燃利用新项目接替 | [正式流程](../knowledge/hand-warmer.md) |
| `heat_incubator` | 由蒸汽培养箱新项目接替 | [现行流程](../knowledge/survival-gear.md) · [原定义](../../../TheWinterRescue/config/fhresearches/heat_incubator.json) |
| `heating_basin` | 由受热混合或加热处理接替，见[两版接替](#加热工作盆的两版接替) | [受热混合](../knowledge/heated-mixing.md) · [加热处理](../knowledge/heating-basin.md) · [旧定义](../../../TheWinterRescue/config/fhresearches/heating_basin.json) |
| `heating_vest` | 由加热背心新项目接替 | [现行流程](../knowledge/survival-gear.md) · [原定义](../../../TheWinterRescue/config/fhresearches/heating_vest.json) |
| `heavy_engineering` | 由重型工程块新项目接替 | [现行流程](../knowledge/industrial-machines.md) · [原定义](../../../TheWinterRescue/config/fhresearches/heavy_engineering.json) |
| `improve_energy` | 已退役 | [个人精力](player-energy.md) |
| `incubator` | 由培养箱新项目接替 | [现行流程](../knowledge/survival-gear.md) · [原定义](../../../TheWinterRescue/config/fhresearches/incubator.json) |
| `industrial_electrolyzer` | 由工业电解槽新项目接替 | [现行流程](../knowledge/industrial-machines.md) · [原定义](../../../TheWinterRescue/config/fhresearches/industrial_electrolyzer.json) |
| `iron` | 由冶铁炉新项目接替 | [原定义](../../../TheWinterRescue/config/fhresearches/iron.json) |
| `lining_upgrade` | 由毛皮大衣新项目接替，兔毛衣物和内衬公开 | [现行流程](../knowledge/survival-gear.md) · [原定义](../../../TheWinterRescue/config/fhresearches/lining_upgrade.json) |
| `mechanical_bellows` | 已迁移 | [机械风箱研究](../knowledge/mechanical-bellows.md) |
| `mechanical_calculator` | 移出主线，机械计算器的配方和使用公开，见[机械计算器](gameplay-and-integrations.md#mechanical-calculator) | [原定义](../../../TheWinterRescue/config/fhresearches/mechanical_calculator.json) |
| `mechanical_crafter` | [动力合成器](../knowledge/electron-tube.md#动力合成器) | [原定义](../../../TheWinterRescue/config/fhresearches/mechanical_crafter.json) |
| `mechanical_press` | 由[机械冷成型](../knowledge/mechanical-press.md)接替 | [原定义](../../../TheWinterRescue/config/fhresearches/mechanical_press.json) |
| `mechanical_saw` | 由动力锯装配接替 | [原定义](../../../TheWinterRescue/config/fhresearches/mechanical_saw.json) |
| `mechanics_measurement` | 不再需要，转速表和应力表的配方公开 | [原定义](../../../TheWinterRescue/config/fhresearches/mechanics_measurement.json) |
| `mechanics_tools` | 不再需要，扳手和工程师护目镜的配方公开 | [原定义](../../../TheWinterRescue/config/fhresearches/mechanics_tools.json) |
| `metal_press` | 由金属冲压机新项目接替 | [现行流程](../knowledge/industrial-machines.md) · [原定义](../../../TheWinterRescue/config/fhresearches/metal_press.json) |
| `millstone` | 退役，石磨配方公开 | [工作台配方](../../../TheWinterRescue/kubejs/server_scripts/src/recipes/shaped/new.js) |
| `mixer` | 由新材料混合项目接替 | [现行流程](../knowledge/material-mixing.md) · [旧定义](../../../TheWinterRescue/config/fhresearches/mixer.json) |
| `multiblock_structure` | 由工业化结构新项目接替 | [现行流程](../knowledge/circuits-and-electrolysis.md#工业化结构) · [原定义](../../../TheWinterRescue/config/fhresearches/multiblock_structure.json) |
| `precision_mechanism` | 由精密构件新项目接替 | [现行流程](../knowledge/precision-and-steam-heating.md#精密构件) · [原定义](../../../TheWinterRescue/config/fhresearches/precision_mechanism.json) |
| `propaganda` | 由纪念碑新项目接替 | [现行流程](../knowledge/refugees-and-stories.md) · [原定义](../../../TheWinterRescue/config/fhresearches/propaganda.json) |
| `prospecting_upgrade` | 已退役，原六项铁钢配方公开 | [现行流程](../knowledge/prospecting.md) · [保留定义](../../../TheWinterRescue/config/fhresearches/prospecting_upgrade.json) |
| `rescue_plan_initiated` | 由救援物资新项目接替 | [现行流程](../knowledge/refugees-and-stories.md) · [原定义](../../../TheWinterRescue/config/fhresearches/rescue_plan_initiated.json) |
| `revolver` | 由左轮手枪新项目接替 | [现行流程](../knowledge/refugees-and-stories.md) · [原定义](../../../TheWinterRescue/config/fhresearches/revolver.json) |
| `rotary_kiln` | 由工业窑炉新项目接替 | [现行流程](../knowledge/industrial-machines.md) · [原定义](../../../TheWinterRescue/config/fhresearches/rotary_kiln.json) |
| `rubbing_tool` | 已退役，拓印工具和拓印底板没有配方，旧存档里的留作纪念 | [原定义](../../../TheWinterRescue/config/fhresearches/rubbing_tool.json) |
| `sauna_vent` | 由桑拿新项目接替 | [现行流程](../knowledge/survival-gear.md) · [原定义](../../../TheWinterRescue/config/fhresearches/sauna_vent.json) |
| `sawmill` | 由破碎与锯切新项目接替 | [现行流程](../knowledge/industrial-machines.md) · [原定义](../../../TheWinterRescue/config/fhresearches/sawmill.json) |
| `simple_machines` | 分别由动力石磨装配和鼓风机研究承接 | [原定义](../../../TheWinterRescue/config/fhresearches/simple_machines.json) |
| `soil_thermometer` | 由植物耐寒谱新项目接替 | [现行流程](../knowledge/crop-temperature-research.md) · [原定义](../../../TheWinterRescue/config/fhresearches/soil_thermometer.json) |
| `squeezer` | 由挤压与发酵新项目接替 | [现行流程](../knowledge/industrial-machines.md) · [原定义](../../../TheWinterRescue/config/fhresearches/squeezer.json) |
| `steam_heater` | 由蒸汽加热器新项目接替 | [现行流程](../knowledge/precision-and-steam-heating.md#蒸汽加热器) · [原定义](../../../TheWinterRescue/config/fhresearches/steam_heater.json) |
| `steam_powerd` | [蒸汽动力](../knowledge/steam-power.md) | [新项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/steam_powerd.json) |
| `steam_turbine` | 由工业蒸汽轮机新项目接替 | [现行流程](../knowledge/industrial-machines.md) · [原定义](../../../TheWinterRescue/config/fhresearches/steam_turbine.json) |
| `stering_generator` | 由蒸汽核心接替 | [现行流程](../knowledge/tower-upgrades.md#蒸汽核心) · [原定义](../../../TheWinterRescue/config/fhresearches/stering_generator.json) |
| `storage_bucket` | 不再需要，木桶的配方公开 | [原定义](../../../TheWinterRescue/config/fhresearches/storage_bucket.json) |
| `storage_drawers` | 不再需要，压缩抽屉的配方公开 | [原定义](../../../TheWinterRescue/config/fhresearches/storage_drawers.json) |
| `tetra` | 不再需要，Tetra 加工台的使用公开 | [原定义](../../../TheWinterRescue/config/fhresearches/tetra.json) |
| `thermos_T1` | 由基础隔热容器新项目接替 | [正式流程](../knowledge/thermos.md) |
| `thermos_T2` | 由高级保温杯新项目接替 | [现行流程](../knowledge/survival-gear.md) · [原定义](../../../TheWinterRescue/config/fhresearches/thermos_T2.json) |
| `transmission_machinery` | 接续为阶段研究，保留旧成果映射 | [传动机械](../knowledge/transmission-machinery.md) · [原定义](../../../TheWinterRescue/config/fhresearches/transmission_machinery.json) |
| `villager_language` | 由难民的语言新项目接替 | [现行流程](../knowledge/refugees-and-stories.md) · [原定义](../../../TheWinterRescue/config/fhresearches/villager_language.json) |
| `wind_utilize` | 由风力利用阶段研究接替，保留三个旧配方效果 | [正式流程](../knowledge/wind-utilize.md) |
| `wool_armor` | 不再需要，6 条配方公开 | [原定义](../../../TheWinterRescue/config/fhresearches/wool_armor.json) |

## 验证范围

- 2026-12-28 拿两份真实旧存档的副本，在装有整个整合包的客户端里打开。一份存于 0.6.2（68 项旧研究完成），一份存于 0.6.9（76 项完成）。对照旧数据逐项核对：应接的成果分别是 74 项和 84 项，全部到位，各 6 个想法也都在。没领的物品登录时放进背包，再次登录不重复发。两份都在工作台上摆过材料：研究过的东西照样做得出来（0.6.9 那份试了七样，0.6.2 那份三样），没研究过的没有产物（各两样）。两份存档的旧研究几乎全满，只领一部分或只投入一半的情况仍由测试覆盖。
- 2026-11-12 建表时逐项读取81份JSON，并与基线 `2d0fefd349f65f3118828c9712f68a8c0782ab75` 比对。2026-11-18 移除 `millstone` 后，目录保留80份定义。
- M3/M4的旧完成、单效果、部分投入、重复初始化、缺定义恢复、权限并集与父项投影有真实服务端测试；M3/M4正式包客户端已检查替换入口及正常完成权限。详见[M3桥接](../../diary/2026-11-12_15-29-57_research-m3b-legacy-bridge-handoff.md)、[M4服务端](../../diary/2026-11-12_17-27-52_research-m4-full-stage-tuyere-handoff.md)和[M4客户端](../../diary/2026-11-12_17-35-19_research-m4-client-fixed-pack-handoff.md)。
- M4与M5的独立进程保存/恢复已验证；两个真实客户端的同队实验、放置者离线后继续和重连同步也已通过，见[M7记录](../../diary/2026-11-12_19-04-00_research-m7-two-client-validation.md)。这些证据不等于崩溃恢复、完整生存材料获取或所有旧世界均已人工通关。
- 显式知识merge保留同项目多份记录，研究页与设备统一按创建时间、UUID排序并可选择记录。完成一份且成果仍有效时，其余进度保留为备用，暂停任务和临时权限；遗忘成果后恢复。普通加入队伍不会自动merge，世界设备和未交样品也不会随知识合并改绑。见[当前状态规则](../knowledge/state-and-api.md#m6-合并记录排序与备用进度)。相关32项测试及最后快照/多人交错修正的16项定向测试通过；[最终客户端](../../diary/2026-11-12_20-12-00_research-m5-m6-client-validation.md)另验证两份构造记录的序号/切换、炉目标、实际出样与备用显示，不冒称客户端真实中途合队。
