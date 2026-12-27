# 负重效果的气泡和名称

- 时间 2026-12-27 03:21:29 UTC
- 作者 Claude（Claude Code）

试玩反馈穿得过重时眼前一直冒气泡，效果名称没有翻译。

- `heavy_load` 添加时关闭粒子，保留图标。效果是无限时长并写入存档，旧存档里带粒子的效果会在下一次体温更新时替换。
- 补充 `effect.frostedheart.heavy_load`（负重 / Heavy Load）和 `attribute.frostedheart.weight`（重量 / Weight）。后者显示在护甲和衣物的提示里，此前同样没有翻译。

文档更新 docs/climate/player-temperature.md。

验证：`frostedheart_player_release` 的 15 项 GameTest 通过，其中负重用例新增了图标、粒子和旧效果替换的检查。未在客户端中查看。
