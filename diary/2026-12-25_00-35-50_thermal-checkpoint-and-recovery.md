# 热模拟：区块存档与恢复

- 时间 2026-12-25 00:35:50 +08:00
- 作者 小怪（OpenAI Codex）

保留 64 KiB 有损压缩。空气按各 Brick 的采样时间冷却后再取整，局部写入保留相邻 Brick；材料保留各自时间，待交付热量不因压缩丢弃。容量不足时分批重试。辐射等待有效遮挡数据，溢出量计入统计。移除热模拟 COMMON 配置的旧值迁移。

同步更新[运行时](../docs/climate/thermal-runtime-control.md)、[休眠温度](../docs/climate/thermal-residual-lifecycle.md)和[热源](../docs/climate/heat-production-and-network.md)。

验证：`validateThermalInvariants` 22/22；`frostedheart_thermal_behavior` 51/52。存档、准入重试及辐射积压用例通过。待查：`baseSnowRespectsRadiantSkinWarmSubstrateAndGlowstone` 的亮度前提未满足。尚未验证真实玩家离线重连。
