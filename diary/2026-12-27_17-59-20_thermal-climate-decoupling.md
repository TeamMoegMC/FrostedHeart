# 热场与气候解耦及性能对照

- 时间 2026-12-27 17:59:20 UTC
- 作者 OpenAI Codex
- 基线 master d573c190d，保留本地 PLC 工作。仅变更温度系统及相关配置、回归测试和文档。

活跃格按实际温度导热，背景刷新保留焓。缺邻面按本格自接触热导乘 0.25 与本格自然温度交换，流出能量只记外部账，露天空气保留独立风力换热。普通显热面缓存权重。默认暂停休眠投影，保留旧开关和薄冰修复，恢复材料及相变记录，资源驱逐延迟重试。不执行历史导热补算。

更新[温度入口](../docs/climate/world-climate-and-temperature.md)、[运行合同](../docs/climate/thermal-runtime-control.md)和[休眠生命周期](../docs/climate/thermal-residual-lifecycle.md)。

## 验证

基线 Gradle 离线无界面测试 22/22。并行负载下两次 frameSwapConcurrencyTorture 超时（623、1808 次，要求 5 秒 2000 次），未改判据。最终对所有修改的 Java 文件用 javac -proc:none、原构建类和项目运行类路径单独编译，独占本次测试任务运行 java -ea ThermalHeadlessValidationMain 23/23，通过背景突变、正反向边界账、跨 Section 同温及冻结相变检查。未跑完整 Forge 世界、磁盘往返或多人压测。

临时基准及原始输出在本机 build/thermal-ab/（Bench.java、Cold.java、quiet、verified.log）。两版交替各 3 次，Java 17，ActiveProcessorCount=2，256–512 MiB 堆，求解线程 CPU 时间，不含服务器其他线程。固定 32 个互不相邻 Section，八分之一石材，其余空气，空气初始高于自然温度 20 至 22°C，步长 1 tick，预热 25 步，后 41 步中位数再取三轮中位数。每 Section 1、24、64 Brick 分别为 0.350→0.369、5.796→5.306、15.339→14.106 ms。24 Brick 有一次新版 8.355 ms，短测有波动。

单 Section 以中心 8 Brick 常驻，手动根据求解器面摘要在本 Section 内增删邻格，未模拟整套区块接纳。每步 20 tick，预热 60 步，测 300 步均值再取三轮中位数。恒温 0.1016→0.1045 ms。-10→-40°C 突降 0.0647→0.5597 ms，新版首轮请求 24 个 Brick，峰值 8→64，平均 63.7，累计新增 56。另测倍率 1 峰值仍为 64。不能据此外推整服 TPS、跨区扩张上限或长期回收。保留既有扩张阈值，后续优先实测连续寒潮和加载压力。
