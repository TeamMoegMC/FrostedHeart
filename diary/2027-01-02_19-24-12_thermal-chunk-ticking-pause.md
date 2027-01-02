# 区块停止更新时保留可读温场

2027-01-02 19:24:12 UTC，OpenAI Codex

按维度实际方块实体更新和区块更新资格暂停物理热源，保留已经支付的热量。主线程在工作线程空闲后冻结区段。邻区可读旧帧，已驻留的冻结边界暂停换热。恢复时对齐求解时钟，跳过暂停期间，真正卸载仍走原有存档流程。冻结区段继续占用原分配的内存。更新[运行说明](../docs/climate/thermal-runtime-control.md)和[暖炉说明](../docs/climate/stoves.md)。

离线 `validateThermalInvariants` 最终 24/24。首次新增断言直接比较浮点温度，改用 1e-9 容差后通过。独立运行的 `frostedheart_stove_chunk_ticking` 通过。联合 Forge 回归运行 `frostedheart_thermal_behavior`、`frostedheart_stoves`、`frostedheart_stove_chunk_ticking` 以及此前的 `frostedheart_stove_unforce_probe`，结果 66/70，Gradle 退出码 1。`build/thermal-pause-regression.log` 与改动前 `build/thermal-relogin-check-0102/gradle.log` 的四条失败名称、断言和读数完全相同，涉及旧休眠半衰期和冻土重新接纳预期。未改休眠配置或这些断言。

真实暖炉从第 8575 到 8755 刻燃料保持 3399，空气格温度保持 -1.010831°C，传感器与同位置查询均为 -2.827863°C。恢复及卸载重载后均达到 10 kW。旧探针的边界房间从第 6576 到 7095 刻保持 -5.236350°C 和 3414 刻燃料。

`build/thermal-freeze-solver/` 的 32 区段微基准每段 24 个 Brick。全活跃改动前后和新版本半冻结时的求解线程 CPU 分别为每步 5.426、5.280、2.777 ms。未测整服多人负载和主线程状态检查的独立成本。
