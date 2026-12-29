# 树苗的分叉高度和成熟时间

- 作者 OpenAI Codex
- 时间 2026-12-29 15:35:02 UTC
- 状态 已完成服务端验证

## 实现

CultivatedNativeTrunkPlacer 按实际放置高度判断。低于 2 格只生成直干和一个顶部树冠连接点，达到 2 格沿用对应树种的原版算法。CultivatedTreeYield 按 1 格直干计 1 块原木，保留樱花最低预算 8。

CultivatedOakBlockEntity 按离散钟形权重计算首次成熟时间，标准周期前的权重乘 0.8，分布宽度取周期的 0.12。按周期和步长校准中心并缓存条件概率，保留 75% 进度内禁熟、150% 强制成熟和现有存档。默认无加速提前成熟率从 43.31% 降到 38.92%，平均仍为 16 次生长机会。

同步 docs/climate 下的 cultivated-oak.md、cultivated-species.md、cultivated-tree-shapes.md、两张累计概率图和 Scripts/plot_sapling_maturity_cdf.py。

## 验证与剩余工作

旧测试假定固定成熟时刻和固定树高，提前生成后曾继续访问已移除的树苗。更新对应场景，补充 1 格直干、2 格起原版树形对照及四档概率检查。

离线运行 frostedheart_cultivated_oak 的 Forge GameTest，32/32 通过，日志 build/sapling-height-rerun.log。绘图脚本两种模式通过，另用生产概率方法核对 127 种周期和四档步长共 508 组组合的边界、概率总和与可达均值。未做客户端目视验收。
