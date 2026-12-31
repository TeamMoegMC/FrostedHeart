# 受热混合

- 状态｜现行定义
- 最后核对｜2026-12-28
- 范围｜《冬季救援》烈焰人燃烧室的想法、试制和旧档承接，以及高耐火砖的原料与用量
- 代码锚点｜`the_winter_rescue:heated_mixing`、`the_winter_rescue:blaze_burner_design`、`the_winter_rescue:mechanical_crafting/blaze_burner`、`frostedresearch:nesting_pack`、`LegacyResearchBridge`

学会[动力合成器](electron-tube.md#动力合成器)设计时，队伍直接获得「在工作盆下面生火」想法。也可以先检视工作盆和岩浆块，再到绘图台联络两条观察，这样能提前想到。触发只发生在学会设计的那一刻，此前已经掌握设计的队伍用联络取得想法。开题需要想法、动力合成器设计和[动力搅拌器](material-mixing.md)设计。

1. 在绘图台完成一局方块拼图（`frostedresearch:nesting_pack`），零件全部放进凹槽即可，允许留空格。完成后临时开放烈焰人燃烧室配方，放弃研究时收回。
2. 用 14 台动力合成器做一台 `create:blaze_burner`。材料是 6 根铸铁棒、4 张康铜板、3 张铸铁板和 1 桶熔岩，摆成 5×3，上排正中留空。
3. 把烈焰人燃烧室放在工作盆正下方，手持燃料右键添入。用动力搅拌器混合 4 个耐火黏土球、1 份氧化镁粉和 1 份生石灰，得到 2 块高耐火砖。燃烧室没有燃料时，动力搅拌器不会工作。
4. 检视一块 `frostedheart:high_refractory_brick`。来源不限，普通耐火砖不算。回绘图台定稿，队伍永久取得「烈焰人燃烧室设计」。

所有需要加热的搅拌配方都靠这台设备，例如树脂、乳胶和硫化橡胶。这些配方本身不设研究门槛，但学会设计之前，JEI 里只画出它们的原料和产物，不写要加热，见[显示与衔接](heating-basin.md#显示与衔接)。烈焰人燃烧室设计也是[炼钢坩埚](power-and-steel.md#炼钢坩埚)和[电路底板](circuits-and-electrolysis.md#电路底板)的前置。[项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/heated_mixing.json) · [联络](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/links/heated_mixing.json) · [燃烧室配方](../../../TheWinterRescue/kubejs/server_scripts/src/recipes_types/create/mechanical_crafting.js)

## 氧化镁粉

高耐火砖需要氧化镁粉，因此第一次试制之前要先有粉碎轮和[简易高炉](blast-furnace.md)。

1. 在深板岩里挖深层菱镁矿，得到粗菱镁 `frostedheart:raw_magnesite`。
2. 用粉碎轮打碎。每份粗菱镁固定得到 1 份粉碎菱镁矿石，另有 50% 机会多得 1 份。粉碎轮要先完成[同名研究](power-and-steel.md#粉碎轮)，第一对由实验室交付。
3. 把粉碎菱镁矿石放进简易高炉，每份烧 200 游戏刻，得到 1 份氧化镁粉 `frostedheart:magnesia_dust`。

## 搭塔用量

4 块高耐火砖加 1 份砂浆，可以做 2 块高耐火砖块。[二级能量塔](generator-t2.md#搭建与升级)和炼钢坩埚各要 16 块。做 16 块砖的用量如下。

| 材料 | 数量 |
|---|---|
| 高耐火砖 | 32 |
| 氧化镁粉、生石灰 | 各 16，粗菱镁平均约 11 |
| 耐火黏土球 | 64，要搅拌 22 次 |
| 铝土矿粉、高岭土粉 | 各 88 |
| 黏土球 | 22 |
| 砂浆 | 8 |

## 旧研究

旧「加热处理」`heating_basin` 的配方效果 `687b592d2b5c41df` 承接为烈焰人燃烧室设计。只投入过材料或点数的队伍获得想法，已完成的队伍保留完成资格。[加热处理](heating-basin.md)是接替同一项旧研究的另一版，整合包里只能留一版，见[两版接替](../research/legacy-content-disposition.md#加热工作盆的两版接替)。旧「钢铁冶炼」`crucible` 已由[炼钢坩埚](power-and-steel.md#旧研究)接替。

## 自动检查

`ElectronTubeContentGameTests.burnerTrialAndPermanentDesign` 检查两条想法来源、临时配方的开放与收回、检视判定和永久权限。`legacyHeatingProgress` 检查旧档的三种进度。两项都读取整合包的正式定义，运行 `./gradlew runGameTestServer -PgameTestNamespaces=frostedresearch_electron_content`。
