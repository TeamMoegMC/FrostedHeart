# 单个实验多原型的实现

- Time: `2026-12-09 08:27:12 +08:00`
- Author: 小怪（OpenAI，开发与验证）
- Status: `completed`
- Scope: Frosted Research 的设备实验、操作权交接和离线施工。

## 完成

一次授权可串联多台设备，工序按布局中的位置名引用设备。研究员和玩家从主台交接同一批次。沿用 20 刻错峰核验整套器材，仅当前工序累计工作量。施工卸载后沿用已装设备和实物余额，跨区交付按实际水量和试样结算。

现行玩法与字段见[实验台](../docs/knowledge/experiment-table.md#多设备实验和操作权)、[流体运输](../docs/knowledge/fluid-transport.md)和[控温炉](../docs/knowledge/controlled-furnace.md)。

## 验证

- JDK 17 下服务端回归 34/34，正常重启写档与读档各 3/3。覆盖双泵共用缓冲箱、泵送接试烧、离线补装、跨区补箱后单次交付及重复交接请求。独立客户端点通主台授权、接手和交还，之后的施工边界改动由服务端回归覆盖。复跑入口见 [GameTest 说明](../src/gametest/README.md#研究员布置实验空间回归)。
- 已加载台架按 64、16、1、0 个等待输入的批次测量，每批七个位置。64 批整服 P95 为 9.43–11.54 ms，零批为 11.28–12.43 ms。原始日志在本地 `build/lab-multidevice-20261209/`。

## 后续

持续做功、布局增大和千份未用定义的容量对照待测。验收范围见[工程方案](../plans/2026-12-09_01-05-35_research-multidevice-experiment-architecture.md#outcome)。
