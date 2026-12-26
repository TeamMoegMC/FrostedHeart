# 薄冰下的粘土

- 时间 2026-12-26 05:41:46 UTC
- 作者 Claude（Claude Code）

试玩反馈地面上很难找到粘土。统计了整合包存档 20251225-1 的 4,761 个已生成区块（只读）：

- 陆地上有 142 处 `clay_permafrost` 斑块，按规则应有约 277 处。
- 其中 69 处主要在冰下，58 处主要在雪下，13 处大部分露出。
- 70 处平坦的薄冰斑块下面都没有粘土。

`LayeredDiskFeature` 的下层也受 `vertical_span` 限制。高度图给出的是地面上方一格，跨度为 1 时最低只查到地表，平地上放完冰就结束。现在下层直接取冰的正下方一格。薄冰砾石用同一地物，一并修复。

TWR 的 `clay_permafrost_patch` 概率从 1/32 改为 1/16。只影响新生成的区块。

文档更新 docs/worldgen/README.md。

验证：新增 `frostedheart_layered_disk`，覆盖平地、高一格、低一格和下方为石头的列。修复前失败，修复后通过。`frostedheart_garbage_patch` 通过。未在整合包中生成新区块统计密度。

雪仍会盖住斑块，后续见 2026-12-26_06-31-25_riverbank-lowland-clay.md。
