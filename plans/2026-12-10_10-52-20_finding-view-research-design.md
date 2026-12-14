# Finding 信息视野研究设计：作物温度、食物营养、红外半径

- Time: `2026-12-10 10:52:20 -06:00`（初稿）；`2026-12-11` 按项目所有者审阅意见改为第二版
- Authors: Claude（Opus 5.5）草拟，项目所有者审阅
- Status: `implemented`。FrostedHeart 代码、TWR 数据和 GameTest 已完成，2026-12-11 在开发客户端实机检查，发现的问题见第 6 节，已修改；两个仓库都没有提交
- Scope: TWR 知识研究内容（`kubejs/data/the_winter_rescue/frostedresearch/knowledge`），为 M0.1 已接好的三类信息视野补研究；FrostedHeart 侧新增观察字段贡献者接口和两组观察字段。
- Related: [作物温度研究](../docs/knowledge/crop-temperature-research.md) · [食物营养研究](../docs/knowledge/nutrition-research.md) · [红外半径研究](../docs/knowledge/infrared-research.md) · [观察字段贡献者](../docs/knowledge/observations-and-notes.md#观察字段贡献者) · [成果与权限](../docs/research/results-and-access.md#projection-and-default-open-rule) · [研究—城镇闭环路线图](2026-12-07_00-43-52_research-town-closed-loop-roadmap.md)

## 1. 审阅意见与结论

| # | 初稿问题 | 项目所有者意见 | 第二版处理 |
|---|---|---|---|
| 1 | 土壤温度计配方要不要迁进 C2 | 可以迁 | C2 产出 Design `soil_thermometer_design`，配方取稳定 ID，旧研究由 `legacy_replacement` 承接 |
| 2 | 营养研究的居民协作是否必需 | 必须，相当于居民试吃 | 改为必需协作「居民试吃」，每个满工日从仓库取四类食材 |
| 3 | 红外第三档的前置 | 先接流体管道设计。「观察塔芯」不可行：塔芯成形后包在多方块内部；观察多方块和城镇房屋都要查接口 | 新增观察字段贡献者接口（I1），观察成形多方块本身（I2）和城镇建筑核心（I3） |
| 4 | 作物第一档只管田间作物 | 可以 | 不变 |
| 5 | — | 各阶段成本偏低，尤其是实验，有的项目根本没有 | 每个项目都有消耗材料的计时实验；后两档加研究员和必需协作，见第 4 节成本原则 |
| 6 | — | 先总结可复用接口，再重写方案 | 见第 3 节 |

## 2. 探查结论

- **多方块。** 一级能量塔成形后，30 个位置全部变为方块 `frostedheart:generator_t1`。这个方块只在成形时存在，瞄准塔的任何部位都能观察到，`block_state.active` 表示正在燃烧。原有观察系统不认识多方块：记录不了多方块名、归属队伍，也读不到运行状态。多方块的唯一名 `frostedheart:multiblocks/generator`、方块 ID 和 IE 注册 ID（`immersiveengineering:` 命名空间）是三套不同的 ID。
- **城镇建筑。** 核心方块是可见的家具方块，如 `frostedheart:house`。原有观察只记下 `block_state.status` 和 `block_state.lit`（有蒸汽供暖），读不到有效室温、住户数、营养和归属队伍。居民在服务端只是数据，客户端用的是负 ID 假实体，目前观察不了。
- **扩展口。** 方块和实体观察的采样原本是封闭的静态方法 `ObservationSampling.block/entity`。模型早已允许 `context.*`（文本）和 `field.*`（数值）字段，但从没有地方写入。
- **城镇信号。** 「居民营养严重不足」信号只有离线模拟器会产生，城镇信号也没有接到研究触发上。住户的营养数值本身在实际游戏里照常更新，所以 I3 直接从住户营养统计，不依赖这个信号。
- **成本基线。** TWR 原有 21 个项目都不用居民劳力；实验 200–600 tick，多为「装配后返还成品」；只有 3 个项目用研究员，学历都是 0。演算 2、3 级没有对应的笔，无法开局，可用的只有 0 级与 1 级（1 级需羽毛笔与墨）。
- **土壤温度计。** 配方 ID `the_winter_rescue:minecraft/crafting_shaped/new/33` 由 `new.js` 按数组下标生成，会漂移；旧研究锁已在 12-06 退役，当时不受任何门控。旧研究 `soil_thermometer` 的配方效果 nonce 为 `4b7f02c44a714ea8`。

## 3. 可复用接口

### 引擎接口（已实现）

- **I1 观察字段贡献者**（`frostedresearch/knowledge/observation/ObservationContributors`）
  - 用 `registerBlock(id, …)`、`registerEntity(id, …)` 注册，`unregister(id)` 注销。注册表是 volatile 写时复制 Map。
  - 每个贡献者先写进自己的缓冲区，成功才合并；失败只记一次日志。
  - 通过 `FieldSink.text`/`number` 写字段，`context.`/`field.` 前缀自动补上。
  - 在 `ObservationSampling.block`/`entity` 末尾调用。
  - 记录窗口按 `knowledge.frostedresearch.field.<键>` 显示字段，按 `<键>.<值>` 翻译值。
- **I2 多方块观察字段**（`frostedheart/content/research/observation/MultiblockObservationFields`）
  - `context.multiblock`：按 `IETemplateMultiblock#getBlock()` 从成形方块反查唯一名，焦炉、合金炉等也适用。
  - `context.multiblock_owner`：`own`、`other` 或 `none`。
  - 能量塔另记 `context.generator`（burning/idle/broken/overdrive），以及 `field.generator_temperature_level`、`field.generator_range_level`、`field.generator_radius`。
- **I3 城镇建筑观察字段**（`TownBuildingObservationFields`）
  - 核心方块记 `context.town_building`、`context.town_owner`、`context.town_workable`、`field.town_temperature`、`field.town_residents`、`field.town_capacity`。
  - 住宅另记 `field.town_malnourished` 和 `field.town_lowest_nutrition`，这两个字段不显示，以保留营养视野的锁定。
  - frostedresearch 仍不依赖城镇包。
- **I4 TWR 知识夹具测试工具**（gametest `TwrKnowledgeFixtures`）
  - 按目录读逐字副本，提供校验、活性检查、安装与还原和常用断言。
  - `assumeKnown` 只扩大活性检查的起点，不发初始知识。
  - 每条研究线只需加一个夹具目录和一个流程测试。

### 数据约定（复用，不加代码）

- **D1 分档 Finding 链。** 下一档想法在前一档 Finding 学会时以 `knowledge_learned`（`chance` 1）出现，并以 `observation_completed` 补发；第一档用带 `subject` 的 `observation_completed` 作必定入口。
- **D2 成果已掌握。** 成果全部已掌握的项目直接显示已完成（`ResearchRuns.resultsKnown`）。
- **D3 实验场地。** 用 `space.blocks` 要求场地内有成形多方块部件、作物、炖锅等，配合 `temperature`、`researchers`。材料一律在完成时消耗，只有体温计这类量具用完返还。
- **D4 必需协作。** `labor.required: true` 配合仓库物品；取食物即「居民试吃」，与当天饭食抢同一批库存。
- **D5 稳定配方 ID。** 给研究门控的 TWR 配方在 `new.js` 的特例链里取稳定 ID `the_winter_rescue:research/<名>`，第一个用户是土壤温度计。
- **D6 旧研究迁移。** 用 `legacy_replacement`。Finding 放进 `completion_findings`，不能放进 `effects`，否则旧档已完成的队伍拿不到。

### 留作后续

- 城镇日结到研究事件的桥：挂在 `TownSettlement.advanceOneDay` 的 `publishDayEffects` 之后，同时补实际游戏里的营养缺口信号。
- 居民观察：涉及服务端解析负 ID，以及客户端拾取批量渲染的居民。
- 多方块观察坐标归一到主方块，以及「房间方块 → 所属建筑」索引。
- `context.*` 字段的标签匹配。目前 `tag` 只适用于 `object`、`block_object`、`biome`。

## 4. 三条研究线

成本原则如下。演算只用 0、1 级。

| 档 | 要求 |
|---|---|
| 第一档（T0–T1） | 单人可做，但必须有一项消耗材料的 6000 tick 实验，外加 2 局演算 |
| 第二档（T1–T2） | 1 名学历 1 的研究员守 24000 tick 的实验（只在工作时段推进，约 2.3 个游戏日），外加必需协作 3–4 人·天 |
| 第三档（T2） | 2 名学历 2 的研究员守 48000 tick 的实验，外加必需协作 6 人·天 |

| 项目 | 开题 | 阶段 | 成果 |
|---|---|---|---|
| **C1 作物耐寒** | 观察任一 `#minecraft:crops`，必定得到 | 证据：同种作物暖处 ≥10°C、冷处 ≤0°C（`compare object eq`）<br>实验「暖房育苗」：5×5×5 封闭，≥10°C，作物×4、耕地×4，6000 tick，耗骨粉×4<br>演算 0 级×2 | `field_crop_tolerance` → `crop_temperature/tag/minecraft/crops` |
| **C2 植物耐寒谱** | 学会 C1 时出现 | 证据：三种植物 × 三个群系（`surveyed_plants`，`distinct object`/`biome`）<br>实验「温室对照」：7×7×5 封闭，5–25°C，受调查植物×6，研究员 1（学历 1），24000 tick，耗骨粉×8、纸×4<br>演算 1 级×3，必需协作 1 人×3 天（学历 1，每天纸×2） | `plant_hardiness` → `crop_temperature`（通配）；Design `soil_thermometer_design`；承接旧研究 `soil_thermometer` |
| **N1 寒冬膳食** | 绘图台联络肉 + 主食 + 蔬菜（油脂为辅助）；或观察本队 `field.town_malnourished ≥ 1` 的住宅，必定得到 | 证据：蛋白、主食、蔬菜、油脂、炖汤各一条物品观察<br>实验「炖煮配比」：5×5×5 封闭，≥5°C，炖锅×1，6000 tick，耗四类食材 2/2/2/1<br>演算 1 级×2，必需协作「居民试吃」2 人×2 天（学历 1，每天四类食材 2/2/2/1） | `winter_nutrition` → `food_nutrition` |
| **H1 热源测绘** | 观察一处 ≥25°C 的方块，必定得到 | 证据：≥25°C 与离它 4–16 格的 ≤−10°C<br>实验「测温布点」：7×7×5，营火×1，6000 tick，耗原木×16，体温计返还<br>演算 0 级×2 | `heat_mapping` → `infrared_view/tier_1`（16 格） |
| **H2 暖区勘测** | 同时掌握 H1 与 `generator_t1_construction` 时出现 | 证据（I2）：本队燃烧中的一级塔，再由近到远三处读数（塔旁 6 格内、8–16 格、24 格以外），一处比一处冷<br>实验「定点测温」：9×9×6，成形塔部件 `frostedheart:generator_t1`×1，研究员 1（学历 1），24000 tick，耗纸×8，体温计返还<br>演算 1 级×2，必需协作 2 人×2 天（学历 1，每天纸×2） | `heat_field_survey` → `infrared_view/tier_2`（32 格） |
| **H3 热工诊断** | 同时掌握 H2 与 `fluid_pipe_design` 时出现 | 证据（I3）：两座有供暖、室温 ≥10°C 的住宅相距 ≥48 格，户外 ≤−25°C 一处<br>实验「热网巡检」：11×11×6 封闭，≥10°C，`create:fluid_pipe`×8，研究员 2（学历 2），48000 tick，耗铜板×8、纸×16<br>演算 1 级×4，必需协作 2 人×3 天（学历 2，每天纸×2） | `thermal_diagnostics` → `infrared_view/tier_3`（64 格） |

ID 均在 `the_winter_rescue` 命名空间，视野前缀省略 `frostedheart:`。H3 等 T2 热网、相变与潜热、电子管研究做出来后再改接前置。

## 5. 落地内容

- **FrostedHeart**
  - 代码：I1–I3；`FHMain.setup` 里注册两个贡献者；`ObservationPresentation` 改为整数不带小数，并翻译字段值。
  - 语言：frostedresearch 语言文件加入新字段的显示名。
  - 测试：I4；三条线的夹具与流程测试（`CropTemperatureResearchGameTests`、`NutritionResearchGameTests`、`InfraredViewResearchGameTests`）；采样测试 `ObservationContributorGameTests` 和 `ObservationFieldGameTests`（真实成形的一级塔、带住户的住宅核心）。
  - 文档：三篇内容文档，并更新观察、定义和成果三份文档。
- **TWR 实例**
  - 知识定义：`results/` 6 个 Finding 加 1 个 Design；`ideas/`、`projects/` 各 6 个；`links/winter_nutrition.json`。
  - 标签：方块 `surveyed_plants`、`cooking_pots`；物品 `protein/staple/vegetable/fat_foods`、`stews`。
  - `new.js` 给土壤温度计固定配方 ID；语言文件加入 101 个键。
- **影响**
  - 农夫任务章节有提交土壤温度计的任务，新档玩家要先做完 C2。
  - 老存档更新后，这些精确信息会先锁上，直到做完对应研究。

## 6. 验证

- **已完成**
  - `./gradlew --offline compileJava compileGametestJava` 通过。
  - `frostedheart_knowledge_views` 与 `frostedresearch_observation` 共 24 项 GameTest 全部通过，覆盖加载与活性零告警、开题到解锁的流程、旧研究承接声明、试吃协作的解码，以及 I1–I3 的真实采样。
  - 回归跑 `frostedheart_town_ui`、`frostedheart_town_view`、`frostedresearch` 与 18 个 `frostedresearch_*` 命名空间，未发现由本轮引起的失败：
    - 一项是已知的 `SCHEMA_VERSION` 断言过时。
    - 另一项是长跑末尾道路扫描超时，单独重跑已通过。
- **未覆盖**
  - GameTest 环境没有石器时代和 Caupona：只测到「缺油脂时证据不成立」，凑齐食材、炖锅实验和试吃取料要实机检查。
  - 桥接在运行时核对 Design 配方，GameTest 里没有这条 TWR 配方。
  - 燃烧中的塔与有供暖住宅的观察要在整合包里实机检查。
- **实机检查（2026-12-11，开发客户端）**
  - 环境：桥接客户端，新建平坦世界 `run/saves/finding-views-1211`，装入 TWR 研究数据包；`/knowledge info_locks enforce`。截图在 `build/finding-view-validation/`。
  - 记录窗口：
    - 燃烧中的本队一级塔显示归属、能量塔状态、两项等级与供暖半径；刚点火时等级 0.2、半径 2，烧约 25 分钟后为 1、1、16。
    - 接上蒸汽的住宅显示建筑、归属、能否运转、室内温度、容量与人数；营养字段不显示。
  - 视野：
    - 小麦在作物耐寒完成前只显示定性状态，完成后改为「按住 Shift 查看详细信息」；橡树苗仍锁定。
    - 住宅餐食页先只有锁定提示，授予寒冬膳食后出现四项储备与推荐菜单。
    - 红外半径依次为 8、16、32、64 格。
  - 流程：
    - 作物耐寒：观察作物得想法，冷暖小麦证据通过，暖房育苗跑完并耗掉骨粉。
    - 热源测绘：点燃并加了燃料的营火读到 28 °C，得想法；营火实验跑完，耗掉原木，体温计返还。
    - 两项研究的演算都用 `/knowledge research complete` 代替。
    - 学会一级塔成形权限后出现暖区勘测想法。
- **实机发现的问题（2026-12-11 已改）**
  - **暖区勘测的证据在 TWR 气候下几乎达不成。** 环境 −10 °C 时，一级塔（等级 1、半径 16）旁的地面温度为：4.5 格 4.4 °C、8 格 2.8 °C、13 格 0.7 °C、20 格回到 −10 °C。连塔边都不到「≥5 °C」，TWR 冬季更冷。已改为相对梯度：塔旁 6 格内、8–16 格、24 格以外各一处，用 `compare temperature gt` 要求一处比一处冷。实验「定点测温」原来也要求场地 ≥5 °C，场地已须包含塔身，于是去掉了温度要求。
  - **热源测绘的「冷处」可以是同一堆营火点燃前的读数。** 实测被采用的两条记录都是营火（28 °C 与点燃前的 −10 °C），距离为 0。已加 `distance gte 4`。
  - 实验台的标签要求会轮流显示标签里的全部成员（截图里恰好停在「灵魂营火」「去皮诡异菌核」等），项目所有者确认不算问题，未改。
  - 小问题：
    - 住宅核心有蒸汽时，记录窗口原有的 `lit` 行显示「当时正燃着火。」。已改为城镇建筑核心显示「当时有蒸汽供暖。」或「当时没有蒸汽供暖。」。
    - 「篝火」与原版名「营火」混用。已统一为「营火」。
