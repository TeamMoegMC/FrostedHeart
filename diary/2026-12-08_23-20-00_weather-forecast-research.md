# 天气预报研究链、寒潮/暖流观察与营养锁补全

- 时间：2026-12-08 23:20:00 -06:00
- 作者：Claude（Opus 5.5）
- 关联：[天气预报研究](../docs/knowledge/weather-forecast.md) · [成果与权限](../docs/research/results-and-access.md#projection-and-default-open-rule)

## 变更摘要

1. **基础预报替代 `has_forecast`。** 新增基础视野 `frostedheart:weather_forecast/days_1`：只要有启用的 Finding 声明它，没掌握任何档位时预报栏与聊天播报都不出现；未声明时仍是完整 5 天。`forceEnableTemperatureForecast` 恢复「无视剧情至少 1 天」的含义（`KnowledgeViews#applyForecastConfig`）。剧本新增 `[completeResearchResult id=...]`（`TeamResearchService#completeResult`，知识定义与兼容目录均可）。
2. **早晚播报。** `ForecastHandler` 按 `KnowledgeViews#forecastDays × 24` 小时截断；早报、晚报改用相对小时（+6/12/18/24），「今天」扫到午夜，「明天」扫 +6 至 min(29, 范围) 小时，修掉了把 (天, 小时) 重载当小时用、晚间暴风雪查 12 天后的旧问题。
3. **TWR 研究链。** 初始想法「天气预报」配一局演算的项目给雷达 Finding；学会该 Finding 时以 `knowledge_learned`（`chance` 1）直接出现「寒潮与暖流」「气候周期」两个想法，分别要寒潮+暖流各一条观察，和三场不同寒潮+三场不同暖流的观察。老存档靠 `observation_completed` / `knowledge_learned` 必定入口补发。
4. **观察新字段。** `climate_event`、`climate_level`、`climate_event_start`：按预报等级判寒潮/暖流，事件身份取 `WorldClimate#eventSourcesAt` 的最冷/最暖轨道事件开始时间；记录窗口多一行寒潮/暖流说明。
5. **成果已掌握的项目。** `ResearchRuns#resultsKnown` 为真且无进行中研究时项目开始状态为 `ALREADY_OWNED`，不再算未完成想法，提示也不指向它；`ResearchRuns#completed` 语义不变。
6. **营养锁补全与测试修复。** 镇长印章的概览/事件页（`TownSignalText`）、城镇警报与提示、各看板病号便签在未掌握营养知识时不点名营养；补上 `town_manager.event.tower_overdrive_warning` 两种语言词条；研究所看板测试改按配置的最低工作温度取相对温度。

## 验证

- `runGameTestServer` 跑 `frostedheart_knowledge_views`、`frostedheart_town_ui`、`frostedresearch` 与 19 个 `frostedresearch_*` 命名空间共 158 项：156 项通过。失败一是 `townWordsExistInBothLanguages` 还缺 `tower_overdrive_critical`，已补；二是 `TrialKilnGameTests.sampleSubmissionBindsRunTeamAndRequirementAndRoundTrips` 断言 `KnowledgeState.SCHEMA_VERSION == 5`，源码自 2026-10-19 起为 6，与本轮无关，未改。
- 修复后重跑 `frostedheart_knowledge_views,frostedheart_town_ui`：25 项全部通过，包括新增的 `WeatherForecastResearchGameTests`（TWR 定义逐字副本的加载与可达性零告警、出生到五天的完整链、老存档补发、观察采样字段）。
- 未在真实客户端验证：序章剧本里的 `completeResearchResult`、观察记录窗口的寒潮/暖流行、预报栏显示，以及真实游戏加载 TWR 数据包。
