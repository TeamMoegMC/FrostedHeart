# 受热混合

- 状态｜现行定义
- 最后核对｜2026-12-30
- 范围｜《冬季救援》烈焰人燃烧室的想法、现场试验和旧档承接，以及高耐火砖的原料与用量
- 代码锚点｜`the_winter_rescue:heated_mixing`、`the_winter_rescue:blaze_burner_design`、`the_winter_rescue:mechanical_crafting/blaze_burner`、`frostedresearch:basin_campfire`、`frostedresearch:basin_burner`、`LegacyResearchBridge`

「在工作盆下面生火」这个想法有四种来路，走通一种就行：

- 空手右击，从不够热的工作盆里取回原料。怎样算不够热见[获得想法](heating-basin.md#获得想法)。
- 学会[动力合成器](electron-tube.md#动力合成器)设计。只在学会的那一刻触发，此前已经掌握设计的队伍走别的路。
- 到绘图台联络工作盆和营火的观察。动力搅拌器设计和动力辊压机设计是辅助知识。
- 到绘图台联络工作盆和岩浆块的观察。

放下的方块和手里的物品都可以检视。开题需要想法、动力合成器设计和[动力搅拌器](material-mixing.md)设计。

1. 用[实验记录本](workbench.md#实验记录本)登记工作盆。给上方的动力搅拌器接通动力，在盆下点燃营火，投入一块冻土和一份生物质或泥炭，观察五秒。营火不够热，原料原样留在盆里。完成后临时开放烈焰人燃烧室配方，放弃研究时收回。
2. 用 14 台动力合成器做一台 `create:blaze_burner`。材料是 6 根铸铁棒、4 张康铜板、3 张铸铁板和 1 桶熔岩，摆成 5×3，上排正中留空。
3. 用它换掉营火，手持煤炭右键添入，等搅拌器把冻土化开。工作盆不用重新登记。回绘图台定稿，队伍永久取得「烈焰人燃烧室设计」。

两次试验怎样算成功见[用同一盆冻土试两种热源](heating-basin.md#用同一盆冻土试两种热源)。

所有需要加热的搅拌配方都靠这台设备，例如树脂、乳胶和硫化橡胶。这些配方本身不设研究门槛，但学会设计之前，JEI 里只画出它们的原料和产物，不写要加热，见[显示与衔接](heating-basin.md#显示与衔接)。烈焰人燃烧室设计也是[炼钢坩埚](power-and-steel.md#炼钢坩埚)和[电路底板](circuits-and-electrolysis.md#电路底板)的前置。[项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/heated_mixing.json) · [营火联络](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/links/heated_mixing_campfire.json) · [岩浆块联络](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/links/heated_mixing.json) · [燃烧室配方](../../../TheWinterRescue/kubejs/server_scripts/src/recipes_types/create/mechanical_crafting.js)

## 高耐火砖

用动力搅拌器加热混合 4 个耐火黏土球、1 份氧化镁粉和 1 份生石灰，得到 2 块 `frostedheart:high_refractory_brick`。燃烧室没有燃料时，动力搅拌器不会工作。

## 氧化镁粉

做氧化镁粉要有[简易高炉](blast-furnace.md)，再加上动力石磨或粉碎轮。

1. 在深板岩里挖深层菱镁矿，得到粗菱镁 `frostedheart:raw_magnesite`。
2. 用动力石磨或粉碎轮打碎。两样都是每份粗菱镁固定得到 1 份粉碎菱镁矿石，粉碎轮另有 50% 机会多得 1 份。粉碎轮要先完成[同名研究](power-and-steel.md#粉碎轮)，第一对由实验室交付。
3. 把粉碎菱镁矿石放进简易高炉，每份烧 200 游戏刻，得到 1 份氧化镁粉 `frostedheart:magnesia_dust`。

## 搭塔用量

4 块高耐火砖加 1 份砂浆，可以做 2 块高耐火砖块。[二级能量塔](generator-t2.md#搭建与升级)和炼钢坩埚各要 16 块。做 16 块砖的用量如下。

| 材料 | 数量 |
|---|---|
| 高耐火砖 | 32 |
| 氧化镁粉、生石灰 | 各 16。粗菱镁用粉碎轮平均约 11，用动力石磨 16 |
| 耐火黏土球 | 64，要搅拌 22 次 |
| 铝土矿粉、高岭土粉 | 各 88 |
| 黏土球 | 22 |
| 砂浆 | 8 |

## 旧研究

旧「加热处理」`heating_basin` 的配方效果 `687b592d2b5c41df` 承接为烈焰人燃烧室设计。只投入过材料或点数的队伍获得想法，已完成的队伍保留完成资格。旧研究附送的空桶和冷却的岩浆块没领的，登录时补发。旧「钢铁冶炼」`crucible` 已由[炼钢坩埚](power-and-steel.md#旧研究)接替。

## 自动检查

下面的检查都读取整合包的正式定义，运行 `./gradlew runGameTestServer -PgameTestNamespaces=frostedresearch_basin,frostedresearch_electron_content`。

- `BasinHeatingGameTests.thawOverTwoHeatSources` 搭好通了动力的搅拌器，从缺热取料得到想法开始，依次走过开题条件、营火、换燃烧室解冻和永久权限。
- `BasinHeatingGameTests.linkAndLegacyReturns` 检查营火联络、临时配方的开放与收回，以及旧附送物只补一次。
- `ElectronTubeContentGameTests.burnerIdeaAndOpening` 检查另外两条想法来路和开题条件，`legacyHeatingProgress` 检查旧档的三种进度。
