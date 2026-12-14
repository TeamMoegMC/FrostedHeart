# 研究—城镇大闭环总路线图（M0–M4）

- Time: `2026-12-07 00:43:52 -06:00`
- Authors: 项目所有者提出研究—城镇闭环目标与方向；Antigravity（Gemini 4 Neon）核对双仓源码、数据与既有文档并整理路线图。
- Status: `draft`（2026-12-07 项目所有者已确认 4 项核心取舍，正细化 [M0 引擎计划](2026-12-07_14-36-30_m0-knowledge-effects-and-education-promotion.md) 细节）
- Scope: `FrostedHeart` 知识研究系统（`com.teammoeg.frostedresearch.knowledge`）、城镇/营养/热力/探索联动（
  `com.teammoeg.frostedheart`），以及配套整合包 `The Winter Rescue` 知识数据包、配方、任务与战利品表。
-
Related: [知识系统设计](../design/knowledge_research.md) · [世界设计](../design/world-design.md) · [世界观年表](../design/lore.md) · [技术权限与成果](../docs/research/results-and-access.md) · [旧研究目录处置](../docs/research/legacy-content-disposition.md) · [城镇数值模型](../docs/town/town-model.md) · [玩家与居民营养](../docs/nutrition/nutrition-player-resident.md) · [原型与共享知识安排](2026-12-05_23-08-25_prototype-and-core-knowledge-map.md) · [移除研究员委托](../diary/2026-12-06_19-25-15_experiment-commission-removal.md) · [实验台离线计时](../diary/2026-12-06_18-44-36_experiment-offline-runs.md) · [研究员布置实验空间](../diary/2026-12-06_21-40-00_experiment-site-preparation.md) · [想法活性与引导强化](../diary/2026-12-06_22-16-00_knowledge-idea-liveness-and-guidance.md) · [统一联络原料标签](../diary/2026-12-07_05-51-09_shared-link-material-tags.md)

## Goal

打通《冬季救援》的核心玩法闭环，使研究系统、城镇经营、工业自动化与野外探索互为因果而非彼此孤立：

> **新机器 / 新工具 / 新能力 → 维持温度与四通道营养 → 城镇自给自足养活高素质居民 → 居民支撑实验与想法产出 →
研究与探索产出知识 → 解锁下一阶机器 / 工具 / 能力**

---

## 1. Verified Current State 与已确立的设计红线

截至 2026-12-07 核对双仓源码、日记与数据包，当前已落地能力及路线图必须遵守的架构红线如下：

| 维度         | 当前现状（已验证）                                                                                                                                                                                                                                                             | 路线图必须遵守的红线                                                                                   |
|------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------------------------------------------|
| **实验所有权**  | 已移除研究员全自动代打委托（[移除研究员委托](../diary/2026-12-06_19-25-15_experiment-commission-removal.md)）；已落地**实验台开工后离线计时**（[实验台离线计时](../diary/2026-12-06_18-44-36_experiment-offline-runs.md)）与**研究员布置实验空间**（[研究员布置实验空间](../diary/2026-12-06_21-40-00_experiment-site-preparation.md)） | **2026-12-07 确认的目标**：玩家放主实验台，在台上选定本轮实验并点击一次授权，研究员从库存领料、搭设、自动开工、操作取样并入档。玩家可离开或中途接手、交还。本轮授权随批次结束。既有 `space.researchers` 和 `labor` 继续承担岗位和理论推导。[工程方案](2026-12-06_17-49-11_experiment-table-offline-runs-and-research-tasks.md) |
| **引导与防卡死** | 已落地 `KnowledgeGuidance`、梦境顿悟、绘图台细想、**城镇居民与流浪难民「探讨思路」**（学历 0–1 推至 2 级，学历 ≥ 2 推至满级）（[想法活性与引导强化](../diary/2026-12-06_22-16-00_knowledge-idea-liveness-and-guidance.md)）                                                                                                  | 所有新项目均须配套 3 级递进提示，并通过 `KnowledgeLivenessValidator` 零警告校验                                     |
| **联络扩展性**  | 已新增统一知识元素标签 `data/<namespace>/tags/frostedresearch/knowledge_elements/`（带可选贡献值 `count` 与 `tag_requirements`）以及 7 种内置学科灵感（[灵感说明](../docs/knowledge/inspiration.md) · [学科划分](../docs/knowledge/research-disciplines.md)）                                                                                                                            | 优先使用统一标签归并同类观察、想法与共享 `Finding`；主动学科灵感作为玩家纯手动小游戏快进/支线通道，与城镇研究所的宏观闭环两条腿并行不冲突                                                  |
| **模块边界**   | `frostedresearch` 对 `com.teammoeg.frostedheart.content.town` 的直接引用为 **0**，通过 `ExperimentStaffing`、`ExperimentSiteSupply`、`KnowledgeCapacity`、`ResearchLaborPool`、`ResearchSupplies` 扩展点解耦                                                                             | 新增联动继续走薄扩展点或查询 `TechnologyAccessResolver`，不引入双向硬依赖                                           |
| **内容覆盖缺口** | 新版已实现 **18 项**（T0–早期 T2）；旧目录现存 79 份 JSON 的访问锁已退役（[技术权限与成果](../docs/research/results-and-access.md)），除已接替的 15 份和退役/隐藏的 3 份外，余下 **61 份**及全部**城镇建筑**当前默认开放；现有 18 项中 `space.researchers` 配置为 **0**；`Finding.views` 与 `Prototype` 尚未接入实际游戏消费端                              | 按“先闭环 MVP、再扩全树”逐步接管锁定，并激活 `Finding` / `Procedure` / `Prototype` 三类成果，使知识不止是“解锁合成表”           |

---

## 2. 核心闭环总架构

```mermaid
flowchart TD
    Explore["野外探索与生存危机\n冰洞 / 温泉 / 暴雪 / 遗迹笔记 / Boss"] --> Obs["观察与来件\n主动采样 / 物品检索 / 城镇居民观察 / 遗迹抄本"]
    TownObs["城镇运营反馈\n矿工深层采样 / 猎人荒野目击 / 营养与供暖缺口"] --> Obs

    Obs --> Idea["想法与联络\n绘图台联络 / 梦境与探讨 / 研究所每日联想"]
    Residents["城镇居民与研究所\n学历 0-5 / 智力权重 60% / 书架知识容量"] -->|"探讨深化 + 每日联想"| Idea
    Residents -->|"协作站岗 space.researchers\n理论人天 labor + 布置场地"| Research["分阶段研究\n绘图 / 拼装 / 控温试烧 / 台架实测 / 理论演算"]
    Idea --> Research

    Research --> Results["五类知识成果"]
    Results --> R1["Finding 发现\n天气预报 / 作物温区 / 红外视图 / 营养透视 / 科研跳步"]
    Results --> R2["Design & Construction\n蒸汽 / 热网 / 温室肥料 / 物流终端 / 城镇建筑 / 钻机"]
    Results --> R3["Procedure 流程\n探矿 / 温度计 / 超载调压 / 钻机操作 / 城镇政策"]
    Results --> R4["Prototype 原型\n塔燃烧效率 / 产热与过载恢复 / 采矿狩猎与保温升级"]

    R1 --> Prod["玩家工业与生存能力提升\n焦煤 / 蒸汽 / 电力 / 自动化加工 / 温室农业 / P2P物流"]
    R2 --> Prod
    R3 --> Prod
    R4 --> Prod

    Prod --> TownSupply["维持城镇温度与四通道营养\nT2热网抗寒潮 + 蛋白养矿工猎人 + 蔬果脂质碳水养高智学者"]
    TownSupply --> TownSelf["城镇自给自足与人口升级\n健康精神稳定 -> 儿童与学徒智力达标 -> 学历 1-5 晋升"]
    TownSelf --> Residents
    TownSelf --> TownObs
    Prod -->|"解锁更强防寒/载具/钻探/反制武器"| Explore
```

### 隐藏枢纽：四通道营养矩阵与燃料瓶颈的天然咬合

- **燃料张力**（[城镇数值模型](../docs/town/town-model.md)）：无效率加成下，一座 T1 塔烧原煤需约 `18.37 mining SWE`，烧焦煤仍需
  `9.18 mining SWE`；寒潮下 T1 半径（16 格）与热场（10°C）难以同时保住多栋住宅与研究所。
- **营养张力**（[玩家与居民营养](../docs/nutrition/nutrition-player-resident.md)）：
    - **力量**（矿工/猎人核心）：蛋白质占比 **75%**，碳水 14%，脂质 8%，蔬果 3% —— 单靠打猎烤肉即可维持体力岗位；
    - **智力**（研究员核心，占研究人力权重 **60%**）：**蔬果 40% + 脂质 30% + 碳水 25% + 蛋白仅 5%**。
- 只要中后期研究要求**高智力 + 高学历研究人力**，玩家就必须从纯狩猎转向**供暖温室 + 肥料 + 磨粉/榨油/Caupona 烹饪自动化 +
  仓库接口与 P2P 配送**，城镇生产与科技推进由此形成自驱闭环。

---

## 3. 五阶段实施路线图（M0 → M4）

```mermaid
flowchart LR
    M0["M0 闭环基座钩子\nFinding/Prototype消费端\n居民学历晋升 + 城镇观察"] --> M1["M1 最小闭环 MVP\n10个T1-T2核心项目\n首次启用labor与researchers"]
    M1 --> M2["M2 T2生态与探索回馈\n气象/冰洞/保温/精密计算\n遗迹理解条件笔记"]
    M2 --> M3["M3 T3工业与大城镇\nP2P物流/派遣所/StrataDrill\n化工电力冶金全线迁入"]
    M3 --> M4["M4 T4真相与终局\n好奇心Boss/冰鱼生理\n磁极矩阵/空间港衔接"]
```

---

### M0：闭环基座钩子（`FrostedHeart` 引擎层，小而准）

**目标**：让五类知识成果均具备实际玩法消费端，并补齐“营养/智力 → 学历”与“城镇 → 观察”两条断链，随后 M1–M4
的绝大部分工作即可在数据包层快速推进。

| 编号       | 改动模块                   | 具体能力                                                                                                                                                                                                                                          | 复用入口 / 边界                                                                 | 验收标准                                              |
|----------|------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------|---------------------------------------------------|
| **M0.1** | `Finding` 信息消费端        | 让既有 HUD/工具查询 `TechnologyAccessResolver#hasFinding`：<br>1. 气候预报 HUD（替代 `ResearchVariant.HAS_FORECAST`）<br>2. 土壤温度计/作物提示精确温区（未学仅显模糊冷暖）<br>3. 红外热像视图入口（[红外视图](../docs/climate/infrared-view.md)）<br>4. 食物四通道营养精确数值与居民缺口诊断                        | 复用 `KnowledgeProjection` 与既有客户端快照同步，不增新网络协议                               | 获得/遗忘对应 `Finding` 后四处界面即时切换，重启读档一致                |
| **M0.2** | `Prototype` 数值消费端      | 为 `ResultDefinition` 的 `Prototype` 提供队级数值修饰汇总投影：<br>先接管 `GeneratorData` 的燃烧效率（替代 `GENERATOR_EFFICIENCY`）、产热（替代 `GENERATOR_HEAT`）与过载恢复（替代 `OVERDRIVE_RECOVER`），并预留采矿/狩猎/书库/住宅保温修饰键                                                             | 挂接在 `TechnologyAccessResolver` 投影缓存中；重复学习幂等，忘记即撤回                         | 学会效率原型后，T1/T2 塔实测单燃料有效时长精确提升（如 `0.7 → 0.8 → 0.9`） |
| **M0.3** | 居民学历晋升机制               | 解决当前学历 `0–5` 仅由 `ResidentGenerationModel` 招募随机抽取（3/4/5 级仅 `10%/4%/1%`）的死结：<br>在研究所日结算中，当建筑可工作、书架与队伍有效 `Finding` 数满足要求、且居民**智力达标**（参考阈值：1→2 需智 ≥ 50，2→3 需智 ≥ 68，3→4 需智 ≥ 82，4→5 需智 ≥ 92 且需导师/高阶 Finding）时，累计研学进度并在满期后晋升 1 级学历；儿童高智力成长直接形成高起点后备 | 复用现有 `ResearchInstituteBuilding` 与 `TownSettlement.advanceOneDay`，不新增建筑方块 | 均衡供餐城镇可在可控天数内将 1 级研究员/儿童培养至 2–3 级；缺蔬果/脂质时智力停滞无法晋升 |
| **M0.4** | 城镇产出 `TownObservation` | 矿工之家（首探新群系/深层矿脉）、狩猎基地（暴雪/极寒出猎）、住宅（持续营养失衡或严寒压力）按冷却低频向队伍来件区投递 `TownObservation(teamUUID, residentUUID)`                                                                                                                                         | 复用现有 `Observation.Source` 的 `town` 来源类型与 `KnowledgeService#receive`       | 城镇运行数日后，来件区收到署名具体居民的观察并可参与联络，严格去重不刷屏              |
| **M0.5** | 遗迹/世界生成研究笔记接入          | 提供通过战利品表/结构生成发放含 `WorldGeneratedObservation`、高阶 `Idea` 或带 `understanding` 理解门槛的 `Result` 研究笔记的轻量入口                                                                                                                                            | 复用现有研究笔记物品格式与 `KnowledgeService#learn` 理解条件校验                             | 野外遗迹拾取的高阶成果笔记可录入来件区查看缺项，补齐前置后可直接学会                |

---

### M1：最小闭环 MVP（T1 → T2 中期，10 个核心项目）

**目标**：以最小项目集跑通一圈完整的“个人生存 → 建镇 → 养研究员 → 蒸汽与 T2 热网 → 农业营养 → 效率原型”实机体验，并*
*首次正式启用 `space.researchers` 与刚性 `labor`**。

| 项目 ID（建议）                   | 来源分类                                         | 核心发现 / 联络入口                                           | 研究方式 & 城镇居民要求                                                                     | 产出成果（类型）                                                               | 闭环反馈作用                            |
|-----------------------------|----------------------------------------------|-------------------------------------------------------|-----------------------------------------------------------------------------------|------------------------------------------------------------------------|-----------------------------------|
| `camp_organization`         | **全新（城镇）**                                   | 能量塔暖区观察难民/床铺，或招募首位居民触发                                | 观察房间/床/储物 + 简单绘图（**单人可完成**）                                                       | `Design`: 住宅、仓库、猎人营地、矿工之家                                              | 把建镇接入知识节奏                         |
| `archival_institute`        | **全新（城镇）**                                   | 来件/档案积累达阈值，联络「纸/书架 + 绘图台」                             | 实验台布置书架与绘图台环境（**单人可完成**）                                                          | `Design`: **研究所核心** (`research_institute`)；`Finding`: 档案编目             | **开启城镇科研大循环的钥匙**                  |
| `blast_furnace`             | 迁移旧 `blast_furnace`                          | 联络「普通耐火砖（已有）+ 冶铁炉（已有）+ 焦煤/送风」                         | 控温高温试烧 + **研究所 `labor`（学历 ≥ 1，2 人·天，耗焦煤/铁矿）**                                     | `Design`: 高炉砖；`Construction`: 简易高炉                                     | 钢材与中期重工基石                         |
| `phase_change_heat`         | **全新（共享原理）**                                 | 对比观察冰/雪/温泉/沸水或房檐冰溜子（温差 ≥ 20°C）                        | 控温炉/热源相变观察 + 绘图（单人或学历 ≥ 1 协作）                                                     | **`Finding`: 相变与潜热**（跨线共享原理）                                           | 同时服务蒸汽动力、T2 热网、桑拿、保温材料            |
| `steam_power`               | 迁移旧 `steam_powerd`                           | 联络「泵送给水（已有）+ 相变与潜热 + 曲柄滑块（已有）」                        | 绘图 + **实验空间 `space.researchers: 1`（学历 ≥ 1）**协同测试持续带载 + `labor`（学历 ≥ 1，3 人·天）      | `Design`: 青铜/铸铁/钢蒸汽引擎与飞轮                                               | 解放机械加工产能（磨粉/压板/搅拌/烤肉自动化）          |
| `generator_t2_network`      | 迁移旧 `generator_T2` + `steam_heater`          | 寒潮低温告警 + 联络「T1 能量塔 + 蒸汽动力 + 流体管道」                     | 热路绘图 + **`space.researchers: 2`（学历 ≥ 2）** + **必需 `labor`（学历 ≥ 2，5 人·天，耗纸/焦煤/铜板）** | `Construction`: T2 能量塔、蒸汽散热器；`Design`: 热网管道、充能器；`Procedure`: 热网供热与超载调压 | 打破 T1 16 格/10°C 瓶颈，支撑 25–40 人温暖城镇 |
| `combustion_optimization_1` | 迁移旧 `generator_efficiency_1`                 | 联络「有效送风（已有）+ 控温试烧（已有）+ 运行中能量塔观察」                      | 研究所 `labor`（学历 ≥ 1，4 人·天）+ 燃料工况对比试烧                                               | **`Prototype`: 炉膛二次配风原型**（塔燃料时长 +10%）                                  | 降低城镇矿工占比，腾出人口转入研究所                |
| `cold_climate_agronomy`     | **全新 + 迁移 `soil_thermometer` / `incubator`** | 观察黑麦/白萝卜/雪果或作物冻死事件 + 联络热源/耕地观察                        | 对比不同温度下同种作物（`abs(a.temp - b.temp) >= 15`）+ 实验台试制培养箱                               | `Design`: 培养箱、土壤温度计；`Procedure`: 精准测温；**`Finding`: 植物耐寒谱（解锁作物温区透视）**   | 开启可控温室种植，补齐城镇最缺的**蔬果与碳水**         |
| `winter_nutrition_science`  | **全新（营养闭环）**                                 | 居民出现营养缺口（或玩家贫血）+ 联络「肉/谷物/蔬果/汤品」标签观察（`link_materials`） | **研究所 `labor`（学历 ≥ 1，3 人·天，耗食物样品/纸）** + Caupona 炖汤试制                              | **`Finding`: 寒冬膳食营养学**（精准营养画像与缺口诊断）；`Design`: 高阶复合汤锅/食谱与基础肥料           | 把农业与烹饪直接焊进**研究员智力与学历成长**          |
| `town_logistics_basics`     | **全新（城镇物流）**                                 | 联络「集体营地 + 传动机械/矿车 + 仓库」观察                             | 研究所 `labor`（学历 ≥ 1，3 人·天）+ 储运布置实验                                                 | `Design`: 货运站（`transport_station`）、仓库储物架；`Finding`: 城镇运力调度基础           | 为加工产线与城镇仓库联动打底                    |

**M1 验收重点**：

- 不建镇养人时，`steam_power` 与 `generator_t2_network` 因缺 `researchers` 与学历 2 `labor` 而无法推进；
- 纯打猎供肉小镇因缺蔬果/碳水/脂质导致研究员智力停滞、难以晋升学历 2，自然引导玩家推进农业、营养与自动烹饪；
- 解锁 T2 热网 + 二次配风原型后，城镇供暖与燃料压力显著缓解，形成清晰的正反馈破局感。

---

### M2：T2 丰满、野外探索回馈与精密计算（约 16–18 个项目）

**目标**：将“出门探索”“个人生存防寒”“机械进阶与计算”编入知识网，补齐探索对城镇与研究的短期回馈。

#### A. 气象、地质与生态探索线

| 项目                                   | 探索 / 观察亮点                                                                     | 居民要求                                            | 解锁玩法                                                |
|--------------------------------------|-------------------------------------------------------------------------------|-------------------------------------------------|-----------------------------------------------------|
| `cold_wave_meteorology`（全新 · 寒潮气象学）  | 对比晴朗与暴雪气候事件（`a.climate != b.climate`），提交跨越 ≥ 3 天的独立观测证据（`abs(time) >= 72000`） | `labor`（学历 ≥ 2，4 人·天）                           | **`Finding`: 寒潮天气预报 HUD**；`Design`: 气象测具、雪橇强化件      |
| `ice_cave_hydrothermal`（全新 · 冰洞热液地质） | 深入冰洞观察热液岩、冰晶、软锰矿、温泉，与地表岩层做海拔对比（`abs(a.y - b.y) >= 45`）                        | `labor`（学历 ≥ 2，4 人·天）；矿工 `TownObservation` 可作捷径 | **`Finding`: 地层成矿谱**（矿井预览稀有矿/提升产出）；`Design`: 锰钢基础利用 |
| `arctic_husbandry`（迁移 `animal_cage`） | 跨群系观察极地动物（`a.biome != b.biome`）或采用猎人带回的 `TownObservation`                     | `labor`（学历 ≥ 1，2 人·天）                           | `Design`: 动物笼、畜牧设施；`Prototype`: 改良冬猎具（狩猎效率提升）       |
| 遗迹研究笔记内容包                            | 野外废墟/科考站宝箱发放 15–20 份预制笔记（历史观察 + 带 `understanding` 门槛的提前一阶 `Idea`/`Result`）    | 归档扩容倒逼书架建设                                      | 探索直接给短期惊喜与科研跳步捷径                                    |

#### B. 个人防寒、生活与工具线

| 项目                          | 迁移自                                            | 联动亮点                                                | 解锁                                      |
|-----------------------------|------------------------------------------------|-----------------------------------------------------|-----------------------------------------|
| `polar_textiles_insulation` | `wool_armor` + `lining_upgrade`                | 极寒（`< -20°C`）下观察毛皮/纤维/手炉；使用毛皮 `link_materials` 标签   | 毛皮护甲、衣物内衬升级；`Prototype`: 住宅基础保温规范       |
| `portable_thermal_gear`     | `heating_vest` + `sauna_vent` + `thermos_T2`   | 复用「相变与潜热」「T2 热网」「保温杯」；高温蒸气室实测                       | 加热背心、桑拿喷口（`Design` + `Procedure`）、二级保温杯 |
| `thermal_cultivation`       | `heat_incubator` + 肥料进阶                        | 复用「植物耐寒谱」「T2 热网」；温和室内 `space.researchers: 1` 多日培养实验 | 加热培养箱、进阶/终极保温增产肥料（严冬高产温室）               |
| `modular_tools_and_storage` | `tetra` + `storage_drawers` + `storage_bucket` | 观察金属工具/储物容器 + 实验台试装                                 | Tetra 工作台使用权限（`Procedure`）、抽屉储物、流体储桶    |

#### C. 机械进阶、电子管与机械计算线

| 项目                     | 迁移自                                                               | 居民要求                                                  | 解锁 & 城镇反哺                                                          |
|------------------------|-------------------------------------------------------------------|-------------------------------------------------------|--------------------------------------------------------------------|
| `mechanical_tooling`   | `mechanics_tools` + `mechanics_measurement`                       | 单人或学历 ≥ 1 协作                                          | Create 扳手、测速仪、应力计                                                  |
| `vacuum_electron_tube` | `electron_tube`                                                   | `space.researchers: 1`（学历 ≥ 2）+ 控温封接实验                | 电子管、机械手、动力臂                                                        |
| `precision_mechanisms` | `precision_mechanism` + `mechanical_crafter` + `create_structure` | `space.researchers: 2`（学历 ≥ 2）+ `labor`（学历 ≥ 2，5 人·天） | 精密构件、转速控制器、动力合成器、动态结构（自动收割/农场核心）                                   |
| `mechanical_computing` | `mechanical_calculator` + `rubbing_tool`                          | **`labor`（学历 ≥ 2，6 人·天）** + 精密装配                      | 机械计算器（`Design` + `Procedure`）；**将机械计算器纳入研究所高阶增效设施，放置后提升研究所理论人力倍率** |

---

### M3：T3 工业化、自动化物流与深层勘探（约 18–22 个项目）

**目标**：面向 30–60+ 人成熟城镇，将 **P2P 物流、劳动力派遣所、S04 地层钻机、全套 IE / Immersive Industry 工业线**迁入新系统，以
**学历 3–4 研究员 + 工业级耗材 + 多人实验室**支撑大工业时代。

#### A. 城镇高级自动化与热诊断线（全新核心）

| 项目                             | 发现与前提                              | 居民要求                                                  | 解锁                                                                       |
|--------------------------------|------------------------------------|-------------------------------------------------------|--------------------------------------------------------------------------|
| `automated_dispatch_logistics` | 联络「城镇物流基础 + 电子管 + 两个相距 ≥ 64 格建筑观察」 | `space.researchers: 2`（学历 ≥ 2）+ `labor`（学历 ≥ 3，6 人·天） | 仓库接口、存量发信器、P2P 发货/收货/双向终端、货运路线牌                                          |
| `industrial_labor_dispatch`    | 联络「集体营地 + 精密机构 + 机械计算」             | `labor`（学历 ≥ 3，6 人·天）                                 | **劳动力派遣所（`labor_dispatch`）**，将城镇富余劳动力转为队伍机器劳工池                           |
| `advanced_thermal_diagnostics` | 联络「T2 热网 + 相变与潜热 + 电子管」            | `space.researchers: 2`（学历 ≥ 3）                        | **`Finding`: 红外热成像视图**；`Prototype`: **高效换热器（`generator_heat_1`）与过载泄压恢复** |

#### B. 工业四大集群（接管剩余 28 项旧工业研究）

1. **《工业电力与电磁学》**（迁移 `electromagnetics`、`stering_generator`、`steam_turbine`、`assembly_line`）
    - 依赖「机械计算」「蒸汽动力」；需学历 ≥ 3 理论推导（8 人·天）+ 2 名研究员带载发电测试；
    - 解锁铜导线、交流发电机、电动机、蒸汽轮机、斯特林发电、组装流水线。
2. **《高温冶炼与特种合金》**（迁移 `heating_basin`、`crucible`、`blast_furnace_upgrade`、`car_kiln`、`rotary_kiln`、
   `generator_efficiency_2`）
    - 依赖「简易高炉」「冰洞热液/软锰矿」「电磁学」；需学历 ≥ 3 协作；
    - 解锁烈焰人燃烧室、坩埚、高炉升级、隧道窑、回转窑 + **`Prototype`: 二级燃烧效率原型（塔燃料时长再 +10%）**。
3. **《流体化工与食品深加工》**（迁移 `better_fluid_transport`、`electrolyzer`、`multiblock_structure`、`big_mixer`、
   `squeezer`、`fermenter`、`industrial_electrolyzer`、`chemical_reactor`、`bottling_machine`、`metal_press`、`assembler`、
   `auto_workbench`）
    - 依赖「流体运输」「寒冬膳食营养学」「电磁学」；需学历 ≥ 3 研究员 + 化学试剂耗材；
    - 解锁**榨油机（城镇脂质自由）**、**发酵机**、**灌装机（高级耐存城镇口粮）**、大搅拌机、电解槽、化工反应器、重型金属压机、装配机与自动工作台。
4. **《重型工程与深层钻探》**（迁移 `heavy_engineering`、`crushing_wheel`、`crusher`、`sawmill`、`arc_furnace` + *
   *全新 `strata_drilling`**）
    - 依赖「地层成矿谱」「工业电解」「特种合金」；需学历 ≥ 3–4 多人实验；
    - 解锁粉碎轮、大型破碎机、工业锯木机、电弧炉，以及 **S04 地层钻机（[StrataDrill](../docs/stratadrill.md)）**的制造（
      `Design`）与特种钻头操作权限（`Procedure`），根治大城镇后期矿井耗尽问题。

---

### M4：T4 纳米真相、生态极限与终局收束

**目标**：把世界观核心设定（[世界设计](../design/world-design.md)、[世界观年表](../design/lore.md)）与 4–5
级顶尖学者团队结合，完成残余旧项收尾并衔接终局系统。

| 项目方向                          | 触发与证据来源                                                                                                                                           | 居民要求                         | 解锁新玩法                                               |
|-------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------|------------------------------|-----------------------------------------------------|
| `anomalous_heat_pump`（纳米冷场解析） | 遭遇雪原「好奇心」Boss（[好奇心 Boss 设计](../docs/boss/curiosity-boss-design.md)），对其冷场/核心现场采样 + 联络「相变与潜热」「红外热像」                                                 | 学历 ≥ 3–4 理论团队（10 人·天）        | **`Finding`: 胞体热泵解析**；高效热能反制武器与纳米胞体采集器（`Procedure`） |
| `cryo_physiology`（极寒生理学）      | 极地水域采集冰鱼/嗜冷真菌观察 + 联络「寒冬膳食营养学」「化学反应」                                                                                                               | 学历 ≥ 4 研究员 + 高级培养实验          | 极寒适应药剂 / 高阶防寒生理改良                                   |
| `polar_node_network`（磁极矩阵测绘）  | 收集 ≥ 3 处相距极远（`distance >= 1500`）的旧世界磁极遗迹观察 + 联络「电磁学」「异常热泵」                                                                                        | 学历 ≥ 4–5 学者团（15+ 人·天 + 高阶耗材） | 磁极修复（`Construction`）、局部气候干预或纳米信号解析                  |
| `diplomacy_and_relics`（收束旧项）  | 整合重构 `villager_language`、`rescue_plan_initiated`、`propaganda`、`changing_mask`、`revolver`、`enchantment_table`、`gain_experience`、`generator_regain` | 居民交流/讨论 + 遗迹档案               | 势力外交好感、核心补领应急规程、军工防卫、附魔体系                           |
| `orbital_uplink`（空间港衔接 · 预留）  | 对接 [空间站设计](../docs/space/README.md) 后续世界玩法                                                                                                        | 最高级城镇产能与学者团                  | 轨道补给 / 空间港模块与救援终局                                   |

---

## 4. 旧目录 79 项 JSON 精确处置总账

2026-12-07 核对 `TWR-1.20-Dev/.minecraft/config/fhresearches/*.json` 共 **79** 份现存文件（原 `improve_energy` 与
`millstone` 已移除），全部精确归类（`15 + 3 + 7 + 18 + 28 + 8 = 79`，零重复、零遗漏）：

| 处置归属                   |  数量 | 精确 ID 清单                                                                                                                                                                                                                                                                                                                                                                                                                                                                           |
|------------------------|----:|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| **已由新版 18 项接替**        |  15 | `alloy_kiln`、`coke_oven`、`fluid_transport`、`generator_T1`、`geology_understanding`、`hand_warmer`、`iron`、`mechanical_bellows`、`mechanical_press`、`mechanical_saw`、`mixer`、`simple_machines`、`thermos_T1`、`transmission_machinery`、`wind_utilize`（注：`simple_machines` 拆为动力石磨+鼓风机，外加新增 `refractory_brick`、`slider_crank`）                                                                                                                                                              |
| **已退役或保持隐藏**           |   3 | `advanced_geological_tools`、`prospecting_upgrade`、`banner`                                                                                                                                                                                                                                                                                                                                                                                                                         |
| **M1 首批迁入（MVP 闭环）**    |   7 | `blast_furnace`、`steam_powerd`、`generator_T2`、`steam_heater`、`generator_efficiency_1`、`incubator`、`soil_thermometer`                                                                                                                                                                                                                                                                                                                                                               |
| **M2 第二批迁入（T2 生态与精密）** |  18 | `animal_cage`、`wool_armor`、`lining_upgrade`、`heating_vest`、`sauna_vent`、`thermos_T2`、`heat_incubator`、`tetra`、`storage_drawers`、`storage_bucket`、`mechanics_tools`、`mechanics_measurement`、`electron_tube`、`precision_mechanism`、`mechanical_crafter`、`create_structure`、`mechanical_calculator`、`rubbing_tool`                                                                                                                                                                    |
| **M3 第三批迁入（T3 工业全树）**  |  28 | `electromagnetics`、`stering_generator`、`steam_turbine`、`assembly_line`、`heating_basin`、`crucible`、`blast_furnace_upgrade`、`car_kiln`、`rotary_kiln`、`generator_efficiency_2`、`generator_heat_1`、`better_fluid_transport`、`electrolyzer`、`multiblock_structure`、`big_mixer`、`squeezer`、`fermenter`、`industrial_electrolyzer`、`chemical_reactor`、`bottling_machine`、`metal_press`、`assembler`、`auto_workbench`、`heavy_engineering`、`crushing_wheel`、`crusher`、`sawmill`、`arc_furnace` |
| **M4 收尾与重构**           |   8 | `generator_regain`、`revolver`、`villager_language`、`rescue_plan_initiated`、`propaganda`、`changing_mask`、`enchantment_table`、`gain_experience`                                                                                                                                                                                                                                                                                                                                       |
| **全新新增（填补闭环空白）**       | ~16 | 城镇组织 5 项（`camp_organization`、`archival_institute`、`town_logistics_basics`、`automated_dispatch_logistics`、`industrial_labor_dispatch`）、共享原理与探索 5 项（`phase_change_heat`、`winter_nutrition_science`、`cold_wave_meteorology`、`ice_cave_hydrothermal`、`advanced_thermal_diagnostics`）、深层钻探 1 项（`strata_drilling`）、纳米与终局 4–5 项（`anomalous_heat_pump`、`cryo_physiology`、`polar_node_network`、`orbital_uplink` 等）                                                                          |

---

## 5. 各阶段「玩家 vs. 城镇居民」分工与数值红线

| 阶段              |   城镇预期规模 |  所需最高学历 |    单项典型 `labor` | 单项 `space.researchers` | 探索 / 观察跨度                   | 营养与供暖要求                               |
|-----------------|---------:|--------:|----------------:|-----------------------:|-----------------------------|---------------------------------------|
| **T0–T1**       |    0–8 人 | 0（单人为主） |           0（可选） |                      0 | 基地周边方块/物品/试烧                | 篝火 / T1 塔 + 烤肉/采集                     |
| **T2 早–中期（M1）** |  12–25 人 |   1–2 级 |   2–5 人·天（开始必需） |                  1–2 人 | 温差对比、气候变化、简单远行              | T1 超载→T2 热网；必须引入**温室蔬果+碳水**支撑学历 2     |
| **T2 晚期（M2）**   |  25–40 人 |   2–3 级 |         4–6 人·天 |                  1–2 人 | 冰洞深层、跨群系动物、跨 3 天气象、野外遗迹笔记   | 成熟温室 + 肥料 + Caupona 炖汤；研究所配机械计算器      |
| **T3 工业期（M3）**  | 40–60+ 人 |   3–4 级 | 6–10 人·天 + 工业耗材 |                  2–3 人 | 跨区 >64 格建设、深层矿脉勘探、遗迹高阶抄本    | 全自动焦煤/蒸汽/电力 + P2P 物流供粮 + 榨油补脂质 + 学历培养 |
| **T4 终局期（M4）**  | 60+ 人成熟镇 |   4–5 级 |      12–20+ 人·天 |                  3–4 人 | 好奇心 Boss 现场、>1500 格磁极网、极地深海 | 高舒适高营养城镇，全四通道稳定 ≥ 70 健康线              |

---

## 6. Decisions & Open Questions

2026-12-07 项目所有者已确认以下 4 项核心架构取舍：

1. **实施切入顺序（已确认）**：先落 **M0 引擎闭环三件套**（`Finding` 视图信息消费端、`Prototype` 队级数值增益、研究所居民学历 0–5 晋升），细则讨论见 [M0 计划草案](2026-12-07_14-36-30_m0-knowledge-effects-and-education-promotion.md)。
2. **`labor` 与 `space.researchers` 的刚性程度（已确认）**：采用 **刚性门槛**——T0–T1 维持纯单人可通，从 T2 核心项目（`steam_power`、`generator_t2_network` 等）起必须依靠城镇研究所的 `labor` 与站岗研究员。
3. **居民学历（0–5）的培养落点（已确认）**：直接**复用现有研究所**的日结算（高智力 + 研学天数 + 书架 + 队伍 `Finding` / 导师加速 → 晋升学历），不新增独立学校建筑。
4. **`Prototype` 升级成果的表现形式（已确认）**：M0 先以**队级有效知识投影**直接生效（学了即生效、忘记即撤回，最快替代旧 `ResearchVariant`），后续按需扩展物理插槽。

待后续阶段确认的剩余项：
- **M0 细则待拍板**：`Finding` 具体涵盖哪些视野/能力与“未掌握时的呈现方式”、`Prototype` 需覆盖哪些修饰键、学历晋升的具体门槛曲线（见 [M0 计划草案](2026-12-07_14-36-30_m0-knowledge-effects-and-education-promotion.md)）。
- **城镇建筑解锁粒度（M1 前）**：基础营地/研究所是否纳入极简 T1 知识解锁，或仅锁中后期自动化城镇方块（货运站、仓库接口、P2P 终端、派遣所）。
- **7 学科灵感动态碰撞接入（M1 前）**：是否为 7 个学科标签配置通用碰撞规则，作为玩家主动小游戏快进/开支线的补充路径。

---

## 7. Documentation & Validation Impact（计划阶段预估）

- 各子阶段落地前均须拆出独立实施计划，并在实施后同步更新对应活文档（`docs/knowledge/`、
  `docs/research/results-and-access.md`、`docs/research/legacy-content-disposition.md`、`docs/town/town-model.md`、
  `docs/nutrition/nutrition-player-resident.md`）与 `diary/` 记录。
- 每次新增/迁移数据包项目均须通过 `KnowledgeLivenessValidator` 零警告检查、旧存档桥接回归以及真实 Forge 服务端 GameTest
  验证。

## Outcome

*(待确认 Open Questions 并拆分子计划后更新)*
