# 能量塔改良与蒸汽核心

- 状态｜现行定义
- 最后核对｜2026-12-28
- 范围｜《冬季救援》三项能量塔改良和蒸汽核心的想法、做法、判定和旧档承接，以及改良的数值怎样算进塔里
- 代码锚点｜`the_winter_rescue:generator_air_supply`、`the_winter_rescue:generator_insulation`、`the_winter_rescue:generator_heat_recovery`、`the_winter_rescue:steam_core`、`ResearchResult.Prototype`、`KnowledgeProjection.modifier`、`KnowledgeModifiers`、`GeneratorData.buyOutletHeat`、`LegacyResearchBridge`

| 研究 | 想法 | 要先学会 | 可以联络的两条观察 | 成果 |
|---|---|---|---|---|
| 二次送风 | 灰里还有煤 | 一级能量塔搭建、青铜蒸汽引擎设计、鼓风机设计 | 能量塔灰烬（手里的物品）、鼓风机 | 同样的燃料多烧，效率 +0.1 |
| 炉壁保温 | 靠着窑打盹 | 二级能量塔搭建、二次送风、车窑搭建 | 本队烧着的二级能量塔、车窑 | 效率再 +0.1 |
| 余热回收 | 飘走的白汽 | 蒸汽加热器搭建、工业蒸汽轮机搭建 | 工业蒸汽轮机、本队烧着的二级能量塔 | 送进热网的热 +0.2 |
| 蒸汽核心 | 会走路的杯子 | 输热管设计、铸铁蒸汽引擎设计 | 输热管、铸铁蒸汽引擎 | 蒸汽核心设计 |

学会最后一项前置时直接得到想法。联络时，熄了火的塔和别的队伍的塔都不算。

## 三项改良

先在绘图台做一道题，再把实验台摆到塔边，由研究员把零件装上去。

| 研究 | 绘图台 | 实验材料，完成后用掉 | 时长 | 研究员 |
|---|---|---|---|---|
| 二次送风 | 折线图纸 2 级 | 2 个铸铁燃烧室、4 台鼓风机、8 块铸铁板 | 10000 刻 | 1 人，教育 1 |
| 炉壁保温 | 填满的拼图 | 48 块耐火窑砖、8 块加热窑壁、32 块钢板 | 20000 刻 | 2 人，教育 2 |
| 余热回收 | 折线图纸 3 级 | 2 台钢蒸汽锅炉、8 块散热器、32 块殷钢板、2 台动力泵 | 20000 刻 | 2 人，教育 2 |

场地是 9×9、高 6。方框里至少要有一格塔身：二次送风认一级和二级塔（方块标签 `the_winter_rescue:heat_towers`），另外两项只认二级塔。研究员只在 8:00 到 18:30 干活，其余时间实验暂停。

研究员必须到场，这是方案的决定二给能量塔升级留的例外。

### 数值怎样算

改良是 `prototype` 类型的成果，数值写在 `modifiers` 里，格式见[定义与联络规则](definitions.md#改良成果)。`KnowledgeModifiers` 读三个键：

| 键 | 作用 | 旧数值 |
|---|---|---|
| `frostedheart:generator_efficiency` | 加到基础燃料时长倍率 0.7 上 | `generator_effi` |
| `frostedheart:generator_heat` | 加到 1 上，乘二级塔送进热网的热 | `generator_heat` |
| `frostedheart:overdrive_recover` | 加到 1 上，乘过载消退的速度。现在没有研究用它 | `overdrive_recover` |

同一个键上，本队学会的改良相加，再和旧研究留下的数值比，取较大的一个，两者不相加。旧档完成过的升级会接成新成果，相加就算了两遍。

| 改良 | 一块煤（配方 1600 刻） | 一块木炭（配方 1000 刻） |
|---|---|---|
| 没有 | 1120 刻 | 700 刻 |
| 二次送风 | 1280 刻 | 800 刻 |
| 再加炉壁保温 | 1440 刻 | 900 刻 |

余热回收让每个燃料过程刻买到的热从 25/8 变成 30/8，塔口存的热也从 25 提到 30。二级塔满负荷时多送两成热，燃料一点不多用。蒸汽加热器每刻用 4 份热，满蒸汽的塔从带六台变成带七台。

打开塔的界面，把鼠标放到中间的塔上，会写出「同样的燃料，能多烧29%」和「送进热网的热，多出20%」。城镇面板的燃料可用天数也按改良后的时长算。

## 蒸汽核心

1. 在绘图台把零件全部装进凹槽（`frostedresearch:nesting_pack`）。
2. 通过后临时开放 `the_winter_rescue:research/steam_core`。做一台，背面接输热管，连到有蒸汽的二级能量塔。
3. 等它转起来，检视它。判定看方块状态 `lit=true`。
4. 回绘图台定稿，配方永久开放。

蒸汽核心每刻用 8 份热，转速 32，每转带 32 SU，合 1024 SU，和青铜蒸汽引擎一样。满蒸汽的塔带三台。

## 能量核心

「重获能量核心」不再是研究。公开配方 `the_winter_rescue:energy_core` 用 7 个铜块和 1 块铜锭，合 64 块铜锭，做一枚能量核心。

## 旧研究

| 旧研究 | 旧效果 | 新成果 |
|---|---|---|
| 能量塔效率提升1 `generator_efficiency_1` | `a6e3c0fcab7f4839` | 二次送风 |
| 能量塔效率提升2 `generator_efficiency_2` | `6e7419551dce4fec` | 炉壁保温 |
| 能量塔能量提升1 `generator_heat_1` | `64580f6865d14082` | 余热回收 |
| 高压蒸汽动力 `stering_generator` | `260547b9b7d048a4` | 蒸汽核心设计 |

只投入过材料或点数的队伍得到想法。旧研究附送的蒸汽核心没领的，登录时补发。

## 自动检查

- `TowerUpgradeGameTests`（命名空间 `frostedresearch_tower_upgrades`）检查想法的两种来源、场地和研究员、数值的相加与取大、一级塔里一块煤的真实时长、城镇燃料天数、旧档承接，以及蒸汽核心配方的借出和收回。
- `T2PressureGameTests.heatUpgradeSendsMoreFromTheSameFuel`（命名空间 `frostedheart_t2_pressure`）用真的二级塔状态比较升级前后每刻送出的热和用掉的燃料。

2026-12-28 在装有整个整合包的客户端里走完四项研究：木炭从 700 刻变成 800 刻、900 刻，四台蒸汽核心一起用热时，塔每刻送出的热从 25 变成 30。前置、材料、城镇的房子和居民用指令给出，两项 20000 刻的实验看过开工后用作弊按钮跳过。

[项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/) · [塔的供热和热网](../climate/heat-production-and-network.md) · [城镇的燃料账](../town/town-model.md#52-燃料时长与-e_generator)
