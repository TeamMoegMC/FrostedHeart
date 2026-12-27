# 天气预报器

作者 OpenAI Codex，2026-12-27，master。

复用温度传感器实体、菜单和红石输出，新增独立方块、模型与时钟升级配方。更新 docs/climate/world-climate-and-temperature.md。未修改整合包。

并发编译争用输出目录，改用串行重编译。Forge frostedheart_temperature_sensor 三项必需测试通过，含区间极值、相等断电、第 48 小时、六面信号及存档。见 build/forecaster-retest.log。未实测图形客户端。
