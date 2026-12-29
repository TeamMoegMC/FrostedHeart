# 矿脉探测工具
- Author: OpenAI Codex
- Time: 2026-12-29 UTC
- Status: 定向编译、算法与模拟粒子验证通过，未实机验证

## Completed
探矿镐、地质锤共用 OreSeam.nearest。按玩家方块坐标计算计划中心水平距离，不加载区块，采空矿点仍可命中。镐 800 格，200 格以内提示附近。锤初始 200 格，每级增加 100 格，使用 16 方位粒子箭头。更新中英文消息和 docs/world-generation.md。

## Validation
本地 Forge 依赖 javac 通过。build/prospect-check 下 5 万次随机最近点查询对照、距离边界、1681 个模拟粒子方位及等级检查通过。中英文 JSON 和 git diff --check 通过。未实测客户端显示、Tetra 联动及完整构建。
