# 温度传感器接入新版热材料分类

2026-12-19 00:01:17 +08:00，作者 OpenAI Codex。

合并 master 的 d49df677f 与本地 069b4a26d。沿用远端热材料重构，将传感器的零材料热容、100% 通风移入 GameplayMaterial.OPEN_FRAME，由 classDefault 匹配。保留本地镂空框架和通电模型，保留远端纹理文件。已更新 [世界温度文档](../docs/climate/world-climate-and-temperature.md) 的代码位置。

合并后 frostedheart_temperature_sensor 两项 Forge GameTest 全部通过，日志在 build/sensor-merge.log。模型与合并前客户端验收版本一致，合并后未再启动客户端。
