# 温度传感器测量框架内气温

- 2026-12-18 23:38:00 +08:00，作者 OpenAI Codex，分支 `master`。
- 根据玩家反馈 T-20261130163839-55C4 所述场景，按本次要求将取样点从上方改回本格。原先金属实体占格时空气查询可能回退到背景值。现在 `MinecraftThermalProfiles.classify` 排除传感器材料，`StateStaticThermalResolver.ventilation` 返回 100，两个输出状态与空气的热模拟参数一致。`TemperatureSensorBlockEntity.refresh` 查询本格 `SURROUNDINGS`。
- 保留碰撞、配方、金属机器标签、存档字段与六面红石输出。框架镂空并取消遮挡，顶框通电变红。用传感器代替外墙会漏热。同步更新 [世界温度与传感器](../docs/climate/world-climate-and-temperature.md)。
- Forge `frostedheart_temperature_sensor` 两项必需测试均通过。新用例在石质密闭小室里把传感器装在天花板下，烧煤营火使本格气温和读数至少升高 0.5°C，输出从 0 变为 15。原用例验证阈值、反转、保存、定时刷新和拆除。日志 `build/sensor-test.log`。
- Mojang 版本服务不可达，使用本机 1.20.1 缓存。客户端与测试服同时运行时内存不足，分开运行后均成功。通过开发客户端检查两种状态，原始截图 `run/agent/screenshots/01797608279673464600-sensor-frame-close.png`。未部署到整合包或修改研究分支。
