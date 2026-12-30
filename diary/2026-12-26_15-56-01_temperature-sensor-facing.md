# 温度传感器朝向与取样切换

- 2026-12-26 15:56:01 UTC，作者 OpenAI Codex。T-20261218115651-5A85。
- 按点击面朝外放置，默认朝上。点击探头或石头图标，在本格气温与前方方块温度之间切换。MeasureBlock 默认关闭。同步更新 docs/climate/world-climate-and-temperature.md。
- 并行的独立编译遇到测试类文件缺失。专项构建 runGameTestServer -PgameTestNamespaces=frostedheart_temperature_sensor 成功，2/2 通过，包含六向取样、切换、存档和红石。日志 build/sensor-5a85-test.log。客户端放置和图标尚未实测。
