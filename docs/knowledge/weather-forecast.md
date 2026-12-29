# 天气预报研究

- 状态 `Current`
- 核对日期 `2026-12-28`（按 TWR 数据、`WeatherForecastResearchGameTests`、`ClimateWindGameTests` 与整合包客户端实测核对）
- 范围为 TWR 的 1/3/5 天天气预报研究链、寒潮与暖流观察、老存档补发与剧情授予。
- 源码锚点为 `KnowledgeViews#visibleForecastDays`、`ObservationSampling#putClimateEvent`、`WorldClimate#forecastBandStart`、`IdeaAcquisitionService`、`ResearchRuns#resultsKnown` 与 `MCCommands#completeResearchResult`。

预报天数由三个 Finding 的视野决定：`the_winter_rescue:radar_forecast` 给 `frostedheart:weather_forecast/days_1`，`three_day_forecast` 给 `days_3`，`five_day_forecast` 给 `days_5`。因为声明了 `days_1`，一个都没掌握时预报栏完全不显示，聊天栏也不播报；规则见[成果与权限](../research/results-and-access.md#projection-and-default-open-rule)。三个成果在研究页的成果卡片上都显示气象雷达（成果定义的 `icon`）。

1. **一天预报。** 序章拆下雷达时剧本执行 `[completeResearchResult id=the_winter_rescue:radar_forecast]` 直接给出 Finding。万一剧情没走完（例如服务器上中断），队伍出生自带想法「看天的本事」（`initial/weather_forecasting.json`），对应项目只要求在绘图台赢一局演算（`calculation`，`level` 4，即四张罗马数字牌，`count` 1），不需要实验，也不需要研究员。老存档的队伍早已初始化，拿不到初始知识；这个想法另设了两个必定触发（`chance` 1）的入口：下一次完成观察，或下一次学会任何知识，就会补上。已经从剧情拿到 Finding 的队伍，这个项目显示为已完成，不再算作待开的研究，见下文第 4 条。新队伍有可开题的预报研究时，系统无需额外补发随想。没有可开展的项目和有效随想后，系统才补发下一条引导。
2. **三天预报。** 学会雷达 Finding 时，`knowledge_learned` 事件（主体为该 Finding）以 `chance` 1 直接给出想法「寒潮与暖流」，不需要联络。早于这些定义就拿到 Finding 的队伍，在下一次观察时补得。项目「寒暖对照」只有一项证据：寒潮期间一条观察、暖流期间一条观察，观察对象不限。一条记录只占一个槽位，同一时刻也不可能既是寒潮又是暖流，所以两条记录必然来自不同时间，不另加时间规则。
3. **五天预报。** 想法「又是一场寒潮」同样在学会雷达 Finding（不是三天的 Finding）时出现。项目「气候周期观测」要三条寒潮观察和三条暖流观察，并且三条寒潮的 `climate_event_start` 两两不同、三条暖流也两两不同，也就是预报栏上三段互不相连的冷色和三段互不相连的暖色。同一场寒潮里观察多次只算一场，这时证据槽提示「和第 1 条是同一场天气，等下一场再记」。
4. **已掌握成果的项目。** 项目的全部成果都已有效入档（无论来自剧情、指令还是别的项目），又没有进行中的研究时，开始状态为 `ALREADY_OWNED`：研究页显示已完成，不再计入未完成的想法（不会压住做梦顿悟），提示也不再指向它。这不算完成了研究；`ResearchRuns.completed` 仍只认实际完成的研究记录。进行中的研究照常保持 `ACTIVE`，可以做完。

## 寒潮与暖流的判定

观察采样新增三个字段，适用于方块、实体和物品观察（定义见[定义与联络规则](definitions.md#身份与观察快照)）：

| 字段 | 类型 | 含义 |
|---|---|---|
| `climate_level` | 数值 | 观察现场所在区块的预报栏当前格的色带等级（`WorldClimate#forecastBandNow`），与玩家看到的颜色一致。负数为寒潮色段，正数为暖期色段，暴风雪格显示为最深的冷色 |
| `climate_event` | 字符串 | `cold_wave`（冷色段）、`warm_current`（暖色段）或 `normal` |
| `climate_event_start` | 数值 | 预报栏上这一段冷色或暖色开始的时间（气候秒，`WorldClimate#forecastBandStart`），同一段里的观察读到相同值。平常天气不适用 |

预报栏上连成一段的冷色算一场寒潮，隔开的下一段是另一场，暖流同理。`WorldClimate#updateForecast` 在当前格转冷、转暖或回到常温时记下时间，随存档保存（`forecastBand`、`forecastBandStart`），重进世界后同一场寒潮仍是同一场；没有这两个值的旧存档从载入那一刻算起。只有白幕经过的区块才显示的冷色，取白幕自己的开始时间。2026-12-28 之前按事件轨道认身份，而轨道当时不随存档保存，重进世界后的头几天里记下的暖流往往没有身份，研究认不出来。

观察记录窗口在寒潮或暖流期间多一行「当时正值寒潮。」或「当时有暖流过境。」。这些字段只出现在新观察里；更新前的旧观察不计入预报研究。

玩家看预报栏就能判断时机：冷色段对应寒潮，暖色段对应暖流。判定直接读预报栏当前格的色带，所以显示什么颜色就记成什么。当前格每三小时按前一小时的气温重画一次：达到暖期门槛（默认 4 °C）显示暖色，低于 −8 °C 显示冷色，其余是平常天气。同一张预报里往后的格子带滞后，转暖以后一直画到气温跌回 0 °C，转冷以后一直画到气温回升到 −2 °C。白幕区块读的是白幕的预报。早先的实现按当下气温的瞬时等级判定，与重画前的预报栏对不上，2026-12-13 改为读色带。寒潮或暖流期间的任意观察都对这两个项目有用，档案去重按事件身份判断，同一场事件里最多保留三条等价记录。

**暖流不会提前出现在预报栏上。** `WeatherForecast#getFrames` 从平常天气转成暖色，要求气温高过 8 °C（`getLevelMaxThresold`），而暖流的峰值最高正好是 8 °C（`warmPeakCelsius`）。所以只有气温真的到了 4 °C、预报栏重画以后，当前格才变成暖色。寒潮会提前显示，没有这个问题。这是预报栏本身的问题，截至核对日期没有修。

**暖流也不升温。** 没有白幕时，气候的正温度被抹成 0 °C（见[天气与世界温度](../climate/world-climate-and-temperature.md)的白幕一节），所以暖流里记下的气温和平常天气差不多，只能靠预报栏的颜色分辨。截至核对日期没有修。

## 等一场暖流要多久

2026-12-28 用 `WorldClimate` 的真实代码按默认参数推演了 150 个世界，每个 200 天。寒潮平均 6 天一场，暖流平均 24 天一场，暖色段一般只有一天多。两项研究要等的天数如下，起点是开始留意天气的那一天，此前没有记录：

| 起点 | 寒暖对照（各一场） | 气候周期观测（各三场） |
|---|---|---|
| 第 1 天，赶上开局剧情里的暖期 | 中位 2 天 | 中位 41 天，十分之一超过 107 天 |
| 第 5 天 | 中位 13 天，十分之一超过 47 天 | 中位 70 天，十分之一超过 132 天 |
| 第 20 天 | 中位 19 天，十分之一超过 62 天 | 中位 81 天，十分之一超过 143 天 |

两项研究开题前保留的记录同样算数，所以阶段说明提醒玩家暖流少见，遇上就记。暖流要几场是项目所有者定的。

参见[想法](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/ideas/weather_forecasting.json)、[一天项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/weather_forecasting.json)、[三天项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/short_range_forecasting.json)与[五天项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/medium_range_forecasting.json)。`src/gametest/resources/twr-forecast-fixtures` 是这些定义的逐字副本，修改 TWR 数据时同步更新，`./gradlew runGameTestServer -PgameTestNamespaces=frostedheart_knowledge_views` 会校验加载、可达性与整条研究链。
