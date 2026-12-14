# M0.1 Finding 分级信息视野、住宅菜单推荐与开发者信息锁绕过

- 时间：2026-12-07 16:33:00 -06:00
- 作者：Antigravity（Gemini 4 Neon）
- 关联计划：[M0 闭环引擎计划](../plans/2026-12-07_14-36-30_m0-knowledge-effects-and-education-promotion.md) · [研究—城镇大闭环总路线图](../plans/2026-12-07_00-43-52_research-town-closed-loop-roadmap.md)

## 变更摘要

按项目所有者确认的 M0.1 细则实现 `ResearchResult.Finding#views` 的完整引擎与四大玩法信息消费端（M0.2 与 M0.3 按要求暂缓），同时坚持**未声明保持原样**与 `frostedresearch` 对 `com.teammoeg.frostedheart.content.town` 零直接依赖：

1. **`frostedresearch` 受管视野投影与信息锁豁免**：
   - `ResearchResultCatalog.Snapshot`、`KnowledgeProjection` 与 `TechnologyAccessResolver`：收集所有启用 `Finding` 的 `managedViews`（遵循 `KnowledgeDefinitions` 覆盖旧目录含 `enabled: false` 的优先级），与 `TechnologyAccessProjection` 共享同一队伍级 revision 缓存；`KnowledgeProjection.CODEC` 升级为 `{findings, managed_views}` 对象格式并保留旧列表解码兼容；`FRNetwork#protocolVersion` 追加 `:knowledge-views-1`。
   - 新增 `KnowledgeInfoLocks`：提供 `AUTO`（默认：创造/旁观绕过，生存受限）、`BYPASS`（全模式绕过）与 `ENFORCE`（创造/旁观亦强制生效，便于 QA 验收）三态，写入 `Player.PERSISTED_NBT_TAG`（失去 2 级权限登录自动回落 `AUTO`），新增 2 级权限命令 `/knowledge info_locks [auto|bypass|enforce] [targets]` 与服务端总开关 `FRConfig.SERVER.enableKnowledgeInfoLocks`（默认 `true`），随现有 `KnowledgeSyncSnapshot` 同步至 `ClientKnowledgeDataAPI`（零新增发包类型）。
2. **`frostedheart` 四大 Finding 视野消费端与住宅菜单推荐**：
   - 新增服务端/双端安全解析中心 `KnowledgeViews` 与客户端薄封装 `ClientKnowledgeViews`（对无队伍 `FakePlayer` 安全回退至 `OWNERLESS` 受管投影）。
   - **天气预报（1 → 3 → 5 天，2 个研究）**：移除 `FrostedHud` 与 `ForecastHandler` 对旧 `ResearchVariant.HAS_FORECAST` 的门禁；受管时按 `weather_forecast/days_3`、`days_5` 逐级展开，HUD 仅渲染 `visibleDays * 8` 帧（连带边界相邻事件判断不再越界），并在未预报右侧叠加冷暗霜雾遮罩与分界线（方案 A）。
   - **作物耐寒系列（通配 / 标签 / 单方块）**：`PlantTempStats`、`CultivatedTreeTempStats`、`TemperatureGoogleRenderer` 支持 `crop_temperature`、`crop_temperature/tag/<ns>/<path>` 与 `crop_temperature/block/<ns>/<path>`；受管未解锁时，物品栏按 `S` 显示锁定提示，土壤温度计仍可测温并在田间保留定性状态与肥料条，但隐藏精确 °C/光照区间并抑制 `Shift` 详情展开（同步为 `TemperatureDisplayHelper` 补上 `FHConfig.CLIENT_CONFIG.isLoaded()` 保护）。
   - **食物营养与住宅缺口诊断/推荐菜单**：`FoodNutritionStats` 在受管未解锁时隐藏精确 `%` 与比例条，改示定性等级（少量/适中/丰富/极丰富）；`HouseViewPresenter` 与 `HouseScreen` 隐藏精细四通道条与推荐菜单，解锁（或未声明）后根据住户当前低于健康线的四通道缺口权重与城镇仓库现有合法口粮库存，展示前 3 种最补短板的推荐食物（仓库无匹配口粮时明确建议应补充的营养类别），保留全部既有 `Inputs`/`Meal` 构造兼容。
   - **红外热成像扫描半径（8 / 16 / 32 / 64 格，默认 + 3 个研究）**：新增 `FHConfig.SERVER.INFRARED_VIEW` 四档配置，`InfraredViewRenderer` 改用 `prevRadius`/`radius` 帧插值平滑向目标半径展开或收缩，保持按 `I` 随时可开。
   - 补齐 `frostedheart` 与 `frostedresearch` 中英文本地化键。

## 验证

- **编译与边界**：
  - `./gradlew --offline compileJava compileGameTestJava --console=plain` 通过；
  - `grep -rn "com\.teammoeg\.frostedheart\.content\.town" src/main/java/com/teammoeg/frostedresearch` 返回空；
  - 4 份修改的 JSON 语言文件经 Python `json.load` 语法校验通过。
- **Forge GameTest**：
  - 新增 `src/gametest/java/com/teammoeg/frostedheart/content/research/KnowledgeViewsGameTests.java`（命名空间 `frostedheart_knowledge_views`，6 个独立 batch 用例）。
  - `./gradlew --offline runGameTestServer -PgameTestNamespaces=frostedheart_knowledge_views,frostedresearch,frostedresearch_knowledge_login,frostedresearch_locked_hints -PgameTestDirectory=build/m0-1-views-gametest --console=plain`：**24 / 24 全部通过**（`BUILD SUCCESSFUL`）。
  - 另行运行 `frostedheart_town_ui` 中住宅视图用例 `houseViewSpeaksPlainlyInEveryState` 通过（该套件中 `instituteviewhaswholenumbersandprioritizednotes` 与 `townwordsexistinbothlanguages` 的 `tower_overdrive_warning` 为上游既有失败，与本次改动无关）。
- **客户端 AgentClientBridge 实机验收与视觉修复**：
  - 使用 `./gradlew --offline runClient -I Scripts/dev_client_bridge.init.gradle` 与 `Scripts/agent_client.py` 在临时平面世界挂载 7 项测试 `Finding` 数据包，实机截屏核验了天气预报 1/3/5 天与方案 A 霜雾遮罩、`/knowledge info_locks`（`auto`/`enforce`/`bypass` 及退出重启后 `PERSISTED_NBT_TAG` 持久化）、红外 8/16/32/64 格、作物土壤温度计（受管小麦锁定/解锁 vs 未声明云杉树苗）以及满住户住宅居民页与餐食页推荐菜单（胡萝卜/面包/牛排补短板与零重叠排版）。
  - 实机截屏定位并修复两处视觉瑕疵：
    1. `infrared_view.fsh` + `InfraredViewRenderer`：原 `SCANNING_WIDTH = 3.0` 在 `8m`/`16m` 静态半径下形成刺眼纯白叠加环并遮蔽近处热源；新增平滑衰减的 `scanPulse` uniform（仅半径过渡期间显示波前，稳定后淡出，边缘改为柔和羽化且保留 `[0, radius)` 完整热色），重启客户端复拍 `8m`/`16m`/`32m` 确认消除白环。
    2. `PlantTempStats`、`CultivatedTreeTempStats`、`FoodNutritionStats`：锁定提示文字由 `DARK_GRAY` 提亮至与 `Shift` 提示一致的 `GRAY`，复拍确认在深色框上清晰易读。
- **验证边界**：多人联机端到端同步仍需后续实机测试。

## 文档影响

- 更新 `docs/research/results-and-access.md`、`docs/knowledge/state-and-api.md`、`docs/climate/crop-fertilization.md`、`docs/climate/infrared-view.md`、`src/gametest/README.md` 与 `plans/2026-12-07_14-36-30_m0-knowledge-effects-and-education-promotion.md`。
- 伴随整合包仓库 `TWR-1.20-Dev` 未作改动（待后续 M1 数据包接入对应 `Finding.views`；在此之前遵循「未声明保持原样」零回归）。

## 剩余工作

- 客户端实机目视检查 1/3/5 天天气预报霜雾遮罩、8/16/32/64 红外半径、食物定性提示及住宅推荐菜单排版（可借助 `/knowledge info_locks enforce` 在创造模式直接预览锁定态）。
- 待项目所有者拍板后继续实施 M0.2（`Prototype` 队级数值修饰）与 M0.3（研究所居民学历晋升）。
