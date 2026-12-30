# 城镇工作能力统计单列幼儿

- 时间 `2026-11-29 23:30:46 +08:00`
- 作者 `OpenAI Codex`

## 改动

- `TownObservationModel.observeResidents` 从不能工作人数中排除 `Resident.AGE_INFANT`。幼儿继续计入总人口、健康、精神和退出风险。其他年龄组继续按 `ResidentDailyModel.canWork` 判定。
- `BoardPresenters.headcount` 将低于工作年龄或当前歇工、休养的幼儿归入「孩子」。服务器配置允许工作的幼儿可以显示在在岗或空闲栏。
- `TeamTownData` 把新口径的基准标记 `latestWorkCountExcludesInfants` 和历史一起写入存档。首条新口径日报作为工作能力变化的比较基准，旧日报保留。更新了 [城镇模型](../docs/town/town-model.md) 的统计定义和升级行为。

## 验证

- `TownUiGameTests.infantResidentsStayOutOfWorkIncapacity` 覆盖健康幼儿、患病幼儿、患病儿童和健康成人，验证实时统计、居民分组和告警。旧档加载后保留旧数值，升级结算跳过跨口径告警，新基准存取后可正确报告儿童恢复工作能力。读档夹具补齐了住宅登记与房屋居民名册。
- Java 17 下 `gradlew.bat --offline runGameTestServer -PgameTestNamespaces=frostedheart_town_ui,frostedheart_town_view,frostedheart_persistence -PgameTestDirectory=build/town-infant-work-count-verified-gametest -PthermalTestHeap=4G -PthermalTestProcessors=8 --console=plain` 退出 `0`，34 项必需测试全部通过。日志 `build/town-infant-work-count-gametest-verified.log`。
