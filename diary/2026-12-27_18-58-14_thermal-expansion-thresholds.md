# 热场扩张阈值与寒潮对照

2026-12-27 18:58:14 UTC，OpenAI Codex

SectionResidencyManager 的正常、高压、临界扩张阈值从 0.5/2/6°C 调为 3/6/12°C，资源水位仍为 85% 和 95%，退出条件仍为低于 0.2°C 连续三次维护。同步更新[运行合同](../docs/climate/thermal-runtime-control.md)和[余温生命周期](../docs/climate/thermal-residual-lifecycle.md)。

使用现有离线类路径编译，javap 核对常量。ThermalHeadlessValidationMain 23/23 通过。临时基准 build/thermal-ab/PressureGates.java 和 pressure.log 使用同一求解器，固定各档阈值，单 Section 中心保护 8 Brick，普通边界倍率 0.25，预热 60 秒后测 300 个一秒步长。各组合预跑一轮，轮换顺序测五轮，取每步线程 CPU 毫秒中位数。

| 新阈值 | 恒温 | 降4°C | 降10°C | 降30°C |
|---|---:|---:|---:|---:|
| 3 | 0.04977 | 0.22088 | 0.22204 | 0.43600 |
| 6 | 0.05047 | 0.05410 | 0.22018 | 0.38843 |
| 12 | 0.05129 | 0.05478 | 0.05306 | 0.21872 |

30°C 降温下三档峰值分别为 64、56、32 Brick，区外累计面请求分别为 489、0、0。未实际接纳区外请求，也未模拟整服资源压力切档。正常档仍可能向外扩张。
