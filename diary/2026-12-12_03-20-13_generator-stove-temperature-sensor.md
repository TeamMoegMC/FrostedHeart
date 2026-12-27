# 能量塔、铸铁暖炉和温度传感器调整

- 2026-12-12 03:20:13 +08:00。作者 小怪。
- 能量塔有效解析热场整体提高 5°C。铸铁暖炉的固体面采用金属档，贴石头的接口热导约为 16.22 W/K。温度传感器通过 `WorldTemperature.getTempAtBlock` 读取正上方一格。
- 数值和取样规则见[温度系统](../docs/climate/world-climate-and-temperature.md)和[炉具](../docs/climate/stoves.md)。已同步回归用例预期，按用户要求暂缓编译和运行测试。
