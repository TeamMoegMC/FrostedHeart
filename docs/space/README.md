# 空间站

这里说明无线电终端、队伍空间站经营、补给交易与空投。当前行为以源码及 `src/main/resources/data/frostedheart/` 下的数据定义为准；`design/` 是只读设定资料。

- [空间站经营与舱室规划](station-management.md)：环形布局、玩家消耗预制件自建及命名、共享人口仓库、逐圈项目、30 种舱室、建造升级、资源闭环、故障与队伍存档。
- [无线电通讯平板](radio-communications.md)：手持终端入口、站点目录、信用点。
- [空间站补给](supplies.md)：商品定义、购买额度及交易。
- [补给空投](airdrops.md)：地面物资投放与领取。

最低验证：`./gradlew --offline compileJava compileGameTestJava`；经营和补给 GameTest 使用 `-PgameTestNamespaces=frostedheart_station_simulation,frostedheart_station_supplies`。运行目录用 `-PgameTestDirectory=build/station-simulation-gametest` 指定。
