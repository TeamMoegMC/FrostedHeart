# S04 螺旋钻头采速翻倍

- 时间 `2026-11-29 22:56:44 +08:00`
- 作者 `OpenAI Codex`

## 改动

- `StrataDrillItem#nominalHeadSpeed` 对螺旋钻头使用 `(efficiency + 3) × 2`。蒸汽、柴油与 Tetra 工作台标称头型采速共用这项调整。柴油倍率和硬岩加成在基础采速上继续叠加。
- [S04 钻机文档](../docs/stratadrill.md) 更新了速度表、公式与破坏进度示例。

## 验证

- Java 17 离线 Forge GameTest `frostedheart_stratadrill_harvest` 12/12 通过。用例验证铁制蒸汽与柴油螺旋、钢制柴油螺旋、铁制蒸汽宽幅、附魔和每格扣费。
- 原版破坏进度换算为铁制蒸汽螺旋挖石头 3 tick，挖深板岩 4 tick。日志 `build/stratadrill-spiral-speed-gametest.log`。
