# M0 闭环引擎三件套：Finding 信息视野、Prototype 队级增益与研究所学历晋升

- Time: `2026-12-07 14:36:30 -06:00`
- Authors: 项目所有者确认 M0.1 全部细则；Antigravity（Gemini 4 Neon）实施 M0.1，M0.2 / M0.3 暂缓待续。
- Status: `partial`（**M0.1、M0.2 已完成并验证**；M0.3 明确暂缓至后续评审）
- Scope: `FrostedHeart` 知识投影与权限解析（`com.teammoeg.frostedresearch.knowledge`）、客户端信息消费端（`FrostedHud`、`PlantTempStats`、`FoodNutritionStats`、`FHKeyHandler` / `InfraredViewRenderer` / `FHRequestInfraredViewDataSyncPacket`）、能量塔与状态预测（`GeneratorData`、`TownOperationalStatusProvider`）、城镇研究所与居民持久化/界面（`Resident`、`ResearchInstituteDailyModel`、`TownResearchSettlement`、`InstituteViewPresenter`、`TownModelParameters`、`FHConfig`）。
- Related: [研究—城镇大闭环总路线图](2026-12-07_00-43-52_research-town-closed-loop-roadmap.md) · [技术权限与成果](../docs/research/results-and-access.md) · [城镇数值模型](../docs/town/town-model.md) · [玩家与居民营养](../docs/nutrition/nutrition-player-resident.md) · [作物温度与肥料](../docs/climate/crop-fertilization.md) · [红外视图](../docs/climate/infrared-view.md)

## Goal

补齐研究—城镇大闭环在引擎层的三处高杠杆能力，且保持 `frostedresearch` 对 `com.teammoeg.frostedheart.content.town` 零直接依赖、对现有数据包与旧存档 100% 兼容：

1. **M0.1 `Finding` 分级信息视野与开发者豁免**：让 `ResearchResult.Finding#views` 驱动四大玩法信息视野（**分级天气预报 1→3→5 天**、**分系列作物耐寒温区透视**、**食物精确营养 % + 城镇住宅营养缺口诊断与菜单推荐**、**分级红外热成像扫描半径 → 64 格**），取消旧 `HAS_FORECAST` 锁，并建立统一的**开发者/管理员信息锁绕过机制**。
2. **M0.2 `Prototype` 队级数值修饰消费端**：让 `ResearchResult.Prototype` / `PrototypeProfileDefinition` 携带有限浮点数值修饰表，经缓存投影汇入 `KnowledgeProjection`，并接入能量塔燃料效率、T2 热网产热效率、过载恢复及城镇燃料续航预测，无双倍叠加风险地接替旧 `ResearchVariant`。
3. **M0.3 研究所居民学历晋升（0 → 5 级）**：在现有研究所日结算中引入由**智力门槛 + 书架规模 + 队伍有效 `Finding` 数 + 研学天数（含导师/装饰/超额智力加速）**驱动的学历晋升机制，彻底打通「四通道营养 → 智力 → 学历 → 高阶研究门槛」。

## Verified Current State & Design Decisions

### M0.1 `Finding` 分级信息视野与开发者豁免

**核心机制升级**：
- `KnowledgeProjection` 增加 `Set<ResourceLocation> managedViews`（所有启用 `Finding` 声明过的视图 ID 集合），提供 `isViewManaged(id)`、`hasView(id)`、`isViewAllowed(id)`、`viewsWithPrefix(prefix)` 与 `findingCount()`。
- 客户端与服务端通过统一的 `KnowledgeViewAccess` 入口查询，内建**开发者/管理员绕过规则**，不再在各个消费者里各自硬编码权限。

#### 1. 天气预报 HUD（取消旧 `HAS_FORECAST`，改为开局自带 + 3 档 / 2 个研究）
- **现状核对**：`ClientClimateData.forecastData` 固定为 `40` 帧（每天 8 帧、每帧 3 小时，**完整窗口正好 5 天**）；`FrostedHud#renderForecast` 窗口总宽 358px（左侧 98px 为日期与当前气候温度，右侧 260px 为 5 天时间轴）；`ForecastHandler#sendForecastMessages` 同样受旧 `has_forecast` 限制。
- **已拍板规则**：
  - 移除 `FrostedHud` 与 `ForecastHandler` 对旧 `ResearchVariant.HAS_FORECAST` 的门禁；只要服务端配置允许预报，开局即可使用天气预报与 24 小时预报提醒。
  - **3 档 / 2 个研究**：默认 0 级 **1 天**（`8` 帧） → 1 级 `frostedheart:weather_forecast/days_3` **3 天**（`24` 帧） → 2 级 `frostedheart:weather_forecast/days_5` **5 天**（`40` 帧，当前完整窗口）。
  - **未声明保持原样**：若当前加载的数据包未在任何启用 `Finding` 中声明 `frostedheart:weather_forecast/*` 视图，默认保持完整 5 天。
- **HUD 渲染调整（已拍板方案 A）**：
  - 仅渲染 `i < visibleDays * 8` 帧的色带与天气图标（连带图标相邻事件判定也限制在 `visibleFrames` 内，避免边界泄露未预报暴雪），并将末段色带右端裁剪至可见边界 `visibleRightX`。
  - 保持 358px `forecast_window` 窗框不变，在右侧未解锁区域 `[visibleRightX, windowX + 257]` 叠加半透明冷暗霜雾遮罩与清晰分界线。

#### 2. 作物温度与耐寒系列研究（定性保底 + 按标签/作物分系列解锁）
- **现状核对**：`PlantTempData` 当前覆盖 97 种作物、野生植物与树苗；`PlantTempStats` 同时服务物品栏按 `S` 与世界中土壤温度计 HUD（`TemperatureGoogleRenderer`）。
- **设计澄清（为什么是一系列研究而非单一研究）**：
  - 路线图中“植物耐寒谱”是这类研究的统称，实际在 M1–M2 应拆成**一系列按植物类群推进的研究**（例如：耐寒极地作物系、温带谷物与根茎系、喜温经济作物系、栽培树木系，甚至特定珍稀作物）。
  - 因此 M0.1 引擎**不在 Java 里写死单一全局开关或作物列表**，而是提供**分级/标签驱动的视图匹配**：
    - `frostedheart:crop_temperature`（通配，解锁全部 97 种）；
    - `frostedheart:crop_temperature/tag/<ns>/<path>`（解锁带有对应方块标签 `#<ns>:<path>` 的一整类作物/树苗）；
    - `frostedheart:crop_temperature/block/<ns>/<path>`（解锁单个指定作物/树苗）。
- **默认未解锁表现**：
  - **物品栏按 `S`**（种子/树苗 Tooltip）：不显示精确 °C 存活/生长/最适温区与光照区间，提示「需要对应的植物耐寒知识以查看精确温区」。
  - **手持土壤温度计**：右键仍可正常测量土壤/方块实际温度；准星对准田间作物时，**保留定性状态**（适宜 / 可生长 / 存活 / 将冻死、偏冷 / 偏热、暴露风雪提示、当前实测温度与肥料储量条），**仅隐藏精确的 min/max °C 区间条与 `Shift` 展开详情**（改为提示需对应植物耐寒知识）。
  - **学会对应 `Finding` 后**：该类作物的物品栏按 `S` 与田间 `Shift` 展开完整恢复精确温区与全部参数。

#### 3. 食物营养与城镇居民膳食诊断/菜单推荐
- **现状核对**：
  - `FoodNutritionStats`（按住 `N`）当前直接展示精细比例条与四通道精确百分比；
  - `HouseViewPresenter` 仅显示平均四项储备条与单一最低项提示，**尚无“菜单推荐”功能**。
- **默认未解锁表现（定性模式）**：
  - 食物按住 `N` 时，**隐藏精确百分比数值**，仅展示该食物含有的营养通道及其**定性等级**（例如按单通道画像值 `<15%` 少量 / `15–35%` 适中 / `35–60%` 丰富 / `≥60%` 极丰富，不暴露精确 `%`）；
  - 住宅界面保留基本的饱食/饥饿与健康/精神状态，隐藏精细的四通道缺口诊断与菜单推荐（改为轻提示：研究膳食营养学后可查看精细缺口与配餐建议）。
- **学会营养学 `Finding`（`frostedheart:food_nutrition`）后**：
  1. 食物按住 `N` 恢复**精细比例条 + 精确四通道百分比**；
  2. 城镇住宅「餐食」页解锁**精确四通道营养缺口诊断**，并新增**「菜单推荐」**：结合该住宅居民当前各通道缺口权重（优先补足低于健康线 `70` 的短板）与城镇仓库现有合法口粮库存，经 `FoodNutritionResolver` 评估出最能补齐短板的前 2–3 种库存食物（仓库中缺乏对应补短板食物时，明确提示应补充哪类营养食物，如“建议向仓库补充蔬果或脂质类食物”）。

#### 4. 红外热成像视图（随时可开 + 4 档半径：8 / 16 / 32 / 64 格）
- **现状核对**：`InfraredViewRenderer` 当前硬编码 `SCAN_RADIUS_BLOCKS = 64`（`PAGE_RADIUS = 4`，144×144×144 体素窗口，展开时长 `EXPANDING_TICKS = 20`）。
- **已拍板规则**：
  - 保持按 `I` **开局随时可开**，不再把红外彻底锁死。
  - 将有效扫描半径 `effectiveScanRadius` 设为由 `Finding.views` 分 **默认 + 3 级研究**四档逐步扩大到满配 `64` 格（全部可在 `FHConfig.SERVER.INFRARED_VIEW` 配置）：
    - 默认（0 级）：**`8` 格**
    - 1 级研究（`frostedheart:infrared_view/tier_1`）：**`16` 格**
    - 2 级研究（`frostedheart:infrared_view/tier_2`）：**`32` 格**
    - 3 级研究（`frostedheart:infrared_view/tier_3`）：**`64` 格**（当前完整最大半径 `SCAN_RADIUS_BLOCKS`）
  - **未声明保持原样**：若当前加载的数据包未在任何启用 `Finding` 中声明 `frostedheart:infrared_view/*` 视图，保持当前完整 `64` 格半径。
  - 渲染端 `InfraredViewRenderer` 使用 `prevRadius` / `radius` 插值平滑向目标半径展开或收缩（忘记研究或切换档位时同样平滑过渡，无闪烁或过冲）。

#### 5. 开发者 / 管理员信息锁绕过方案（参考现有 `TownUiMode` 范式）
为了既让开发者/服主日常调试零障碍，又能随时在实机里测试“普通生存玩家的锁定体验”，设计**三层一致且可切换的绕过机制**：
1. **默认模式 `AUTO`**：创造模式（`player.isCreative()`）与旁观模式（`player.isSpectator()`）自动绕过全部信息锁（直接看满级 5 天预报、全部作物精确温区、完整营养与菜单推荐、64 格满半径红外）；生存/冒险模式按队伍知识生效。
2. **每玩家持久化管理员开关（2 级权限，完全复用 `TownUiMode` 模式）**：
   - 指令：`/knowledge info_locks [auto|bypass|enforce] [targets]`（或 `/knowledge view_bypass [auto|on|off] [targets]`）
     - `auto`（默认）：创造/旁观绕过，生存受限；
     - `bypass` / `on`：**生存模式也完全绕过所有信息锁**（方便管理员在生存下排查城镇或地图）；
     - `enforce` / `off`：**即使在创造模式也强制按队伍真实知识显示锁定态**（方便开发者与测试人员实机验收未解锁 UI！）。
   - 存在玩家 `PERSISTED_NBT_TAG`（失去 2 级权限登录时自动回落 `auto`），随 `KnowledgeSyncSnapshot` 同步至客户端，不新增独立发包时机。
3. **服务端配置总开关**：`FRConfig.SERVER` 增加 `enableKnowledgeInfoLocks`（默认 `true`），并随 `KnowledgeSyncSnapshot` 同步到客户端，允许整合包作者或测试服一键关闭全部信息视野锁。

> **未声明保持原样（全系列统一准则）**：四大视野家族均遵守「若当前启用 `Finding` 中未声明对应视野（对作物耐寒而言，未声明任何匹配该作物的通配/标签/方块视图），保持原有无限制行为」，确保 TWR 数据包尚未接入 M1 之前对现有存档与玩家零破坏。

### M0.2 `Prototype` 队级数值修饰与 O(1) 缓存投影
- `PrototypeProfileDefinition` 增加可选 `Map<ResourceLocation, Double> modifiers`（默认空）；`ResearchResult.Prototype` 增加可选 `Map<ResourceLocation, Double> modifiers`（默认空），保留旧构造器完全兼容。
- 有效修饰解析：先取 `ResearchResultCatalog.current().profile(prototype.profile())` 的 `modifiers`，再叠加/覆盖内联 `prototype.modifiers()`；加载与校验拒绝非有限数（`NaN`/`Infinity`）。
- 投影汇总：在 `TechnologyAccessResolver` 中将 `KnowledgeProjection` 与 `TechnologyAccessProjection` 同口径按 `(knowledge, revision, catalog, definitions)` 缓存，避免 `GeneratorData` 每 20 tick 重复分配；按队伍档案中互异有效 `Prototype` 结果逐键累加，重复学习幂等，遗忘即撤回。
- 在 `com.teammoeg.frostedheart.content.research.KnowledgeModifiers` 定义标准修饰键并接入消费者：
  - `frostedheart:generator_efficiency` → `GeneratorData#getEfficiencyResearchBonus` 与 `TownOperationalStatusProvider#captureT1FuelReserve`（取 `Math.max(legacy, prototype)`，防止旧档迁移后重复叠加，新档纯由 `Prototype` 驱动）；
  - `frostedheart:generator_heat` → `GeneratorData#getHeatEfficiency`（同取 `Math.max(legacy, prototype)`）；
  - `frostedheart:overdrive_recover` → `GeneratorData#tickFuelProcess`（同取 `Math.max(legacy, prototype)`）。
- `KnowledgeProjection.CODEC` 采用兼容解码（兼容仅含列表的旧格式与含 `findings`/`managed_views`/`prototype_modifiers` 的对象格式），并在 `FRNetwork#protocolVersion` 追加 `:knowledge-effects-1`。

### M0.3 研究所居民学历晋升（0 → 5 级）
- 持久化字段：`Resident` 新增 `double educationProgress`（非负有限小数，默认 `0.0`），同步接入 `Resident.CODEC`（`optionalFieldOf("educationProgress", 0.0)`）与旧版 `serialize()` / `deserialize()`，旧存档零迁移成本。
- 纯数值模型：`ResearchInstituteDailyModel` 新增 `EducationParameters`、`EducationStepResult` 与纯函数 `evaluateEducationStep(...)`：
  - 晋升至目标等级 `target ∈ [1..5]` 的默认参数全部定义于 `TownModelParameters.Defaults` 并经 `FHConfig.SERVER.TOWN.RESEARCH_INSTITUTE` 暴露：
    - 最低智力：`35 / 50 / 68 / 82 / 92`
    - 所需有效研学天数：`4 / 7 / 12 / 18 / 25`
    - 研究所最低书架数：`1 / 2 / 4 / 8 / 12`
    - 队伍最少有效 `Finding` 数：`0 / 1 / 3 / 6 / 10`
    - 导师加速倍率（同所存在合格且学历 `≥ target` 的研究员）：`+0.5`（50%）
    - 超额智力加速上限：`min(0.5, max(0, (intelligence - minIntelligence) / 20.0))`
    - 装饰加速：沿用研究所 `decorationBonusAtFullRating × decorationRating`
  - 每日增量：`dailyGain = 1.0 × (1.0 + intelligenceBonus + decorationBonus + mentorBonus)`；当 `educationProgress + dailyGain >= requiredDays` 时，学历 `+1` 且进度归零（单日最多晋升 1 级）。
  - 条件不足时进度**暂停保留**不归零。
- 结算时机：在 `TownResearchSettlement#settle` 中（位于 `buildingsWork` 之后、住宅供餐与年龄成长之前）遍历本镇全部可工作研究所的合格在岗研究员（含实验岗位研究员，确保做实验同样成长）统一执行学历结算，读取 `KnowledgeService` 当前有效 `Finding` 数量，**无论当天理论人力是否为 0 均执行**。
- 界面可见性：`InstituteViewPresenter` 在研究员人事卡上显示当前研学进度或下一级学历的明确缺口（缺智力 / 缺书架 / 缺有效发现），让玩家直观理解“供均衡食物涨智力 / 摆书架 / 做研究”之间的因果关系。

## Steps

1. 实现 M0.1 & M0.2 核心：`ResearchResult.Prototype`、`PrototypeProfileDefinition`、`KnowledgeProjection`、`TechnologyAccessResolver`（含 `KnowledgeProjection` 缓存与校验）、`KnowledgeDefinitions` / `ResearchResultCatalogLoader`、`FRNetwork` 协议版本号。
2. 接入 M0.1 & M0.2 消费端：`KnowledgeViews`、`KnowledgeModifiers`、`FrostedHud`、`PlantTempStats`、`FoodNutritionStats`、`FHKeyHandler`、`InfraredViewRenderer`、`FHRequestInfraredViewDataSyncPacket`、`GeneratorData`、`TownOperationalStatusProvider` 及本地化文案。
3. 实现 M0.3 学历晋升：`TownModelParameters.Defaults`、`FHConfig.Server.Town.ResearchInstitute`、`Resident`（`educationProgress` 持久化）、`ResearchInstituteDailyModel`（纯函数与参数）、`TownResearchSettlement#settleEducation`、`InstituteViewPresenter` 与本地化文案。
4. 编写真实 Forge GameTest 套件（覆盖 Finding 视图受管/解锁/遗忘、Prototype 修饰累加/幂等/遗忘/能量塔实际燃料时长变化、研究所学历晋升/缺智力营养阻塞/书架与 Finding 门槛/导师加速/Resident NBT 与 Codec 往返/UI 呈现）并运行全量相关回归。
5. 更新 `docs/research/results-and-access.md`、`docs/town/town-model.md`、`docs/knowledge/state-and-api.md`、`src/gametest/README.md`，追加 `diary/` 记录，并更新本计划与总路线图状态。

## Validation

- 编译校验：`./gradlew --offline compileJava compileGameTestJava`
- 真实 Forge 服务端 GameTest 回归：新增 M0 专项测试命名空间 + 既有 `frostedresearch`、`frostedheart_institute`、`frostedheart_town_ui`、`frostedresearch_knowledge_login` 等回归通过。
- 验证模块解耦：`grep -rn "com.teammoeg.frostedheart.content.town" src/main/java/com/teammoeg/frostedresearch` 结果为空。

## Open Questions

### M0.1 已全部拍板
1. 天气预报：**3 档 / 2 个研究**（默认 1 天 → `days_3` 3 天 → `days_5` 5 天）。
2. 天气预报不足 5 天的 HUD：**方案 A**（保留 358px 框，右侧未预报区叠加半透明霜雾遮罩与分界线）。
3. 红外扫描半径四档：**`8 / 16 / 32 / 64` 格**（默认 + 3 个研究）。
4. 未声明策略：**未声明保持原样**（仅当数据包在启用 `Finding` 中声明对应视图时生效）。

### 关于 M0.2（暂缓，待后续讨论）
1. **首批要接入消费的修饰键范围**：草案首批接入能量塔 3 项（`generator_efficiency`、`generator_heat`、`overdrive_recover`），并同步更新镇长印章的燃料续航预测；要不要顺手把城镇生产类修饰键（如采矿产率、狩猎产率、研究所书架容量倍率、住宅保温修正）的读取口也一并埋好？
2. **旧存档兼容规则**：旧 `ResearchVariant` 与新 `Prototype` 同时存在时，用 `Math.max(legacy, prototype)` 防重复叠加是否可接受？

### 关于 M0.3（研究所居民学历晋升）
1. **四项门槛的取舍与数值感受**：
   - 智力门槛 `35 / 50 / 68 / 82 / 92`
   - 所需有效研学天数 `4 / 7 / 12 / 18 / 25`（有导师 +50%、高智力最高 +50%、满装饰 +30%，满加成下约缩短一半）
   - 书架门槛 `1 / 2 / 4 / 8 / 12`
   - 队伍有效 `Finding` 数门槛 `0 / 1 / 3 / 6 / 10`
   - 要不要调整其中哪一项的权重或去掉某一项（例如 0→1 或 1→2 要不要极宽松，让初期容易养出 2 级研究员；或者 4→5 级是否必须有导师/耗材）？
2. **实验岗位研究员与儿童**：草案让在实验台站岗的研究员也能正常积累研学进度（不因出外勤吃亏），且允许在研究所工作的儿童借高智力成长更快晋升；是否赞同？

## Outcome

- **M0.1（2026-12-07 完成）**：
  - `frostedresearch` 实现 `KnowledgeProjection` 受管视野集合（`managed_views`，兼容旧列表解码）、`TechnologyAccessResolver` 统一缓存、`KnowledgeInfoLocks`（`AUTO` / `BYPASS` / `ENFORCE`、`/knowledge info_locks` 权限 2 指令、`PERSISTED_NBT_TAG` 持久化、`FRConfig.SERVER.enableKnowledgeInfoLocks` 总开关）、`KnowledgeSyncSnapshot` 同步与网络协议后缀 `:knowledge-views-1`，且保持对 `com.teammoeg.frostedheart.content.town` 零直接依赖。
  - `frostedheart` 实现 `KnowledgeViews` / `ClientKnowledgeViews` 并接入四大消费端：天气预报去旧 `HAS_FORECAST` 门禁 + 1/3/5 天分级裁剪与方案 A 霜雾遮罩、作物耐寒通配/标签/单方块系列与田间定性保底、食物营养定性分级与住宅四通道缺口诊断/仓库推荐菜单、红外热成像 8/16/32/64 四档平滑半径（`FHConfig.SERVER.INFRARED_VIEW`）；未声明视野默认保持原样。
  - 验证：`./gradlew --offline runGameTestServer -PgameTestNamespaces=frostedheart_knowledge_views,frostedresearch,frostedresearch_knowledge_login,frostedresearch_locked_hints -PgameTestDirectory=build/m0-1-views-gametest` **24/24 全通过**（`BUILD SUCCESSFUL`）；同时 `TownUiGameTests#houseViewSpeaksPlainlyInEveryState` 通过。
  - 文档与日记同步：`docs/research/results-and-access.md`、`docs/knowledge/state-and-api.md`、`docs/climate/crop-fertilization.md`、`docs/climate/infrared-view.md`、`src/gametest/README.md` 与 `diary/2026-12-07_16-33-00_m0-1-finding-views-and-info-locks.md`。
- **M0.2（2026-12-28 完成，Claude Code / Claude Opus 5.6）**：项目所有者在[剩余研究迁移方案](2026-12-26_23-10-09_remaining-research-migration-mainline-first.md#已确认的决定)里确认，随第六批实施。
  - 数值直接写在 `ResearchResult.Prototype#modifiers`，没有动 `PrototypeProfileDefinition`；`KnowledgeProjection#modifier` 给出本队各项改良之和，`KnowledgeModifiers` 再与旧 `ResearchVariant` 取较大者。
  - 只接了草案首批的三个键。城镇生产类的键没有埋，等有研究要用时再加。
  - 二级塔的产热加成同时抬高塔口的上限，满负荷的塔也能多送，草案里没有写到。
  - 行为与检查见[能量塔改良与蒸汽核心](../docs/knowledge/tower-upgrades.md)。
- **M0.3**：按项目所有者要求暂缓，待后续拍板再实施。
