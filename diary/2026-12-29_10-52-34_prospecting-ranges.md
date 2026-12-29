# 探矿工具等级范围
- Author: OpenAI Codex
- Time: 2026-12-29 UTC
- Status: 定向编译和范围测试通过

## Completed
探矿镐从 800 格起每级增加 100 格，地质锤从 200 格起每级增加 50 格。更新 docs/world-generation.md，Tetra 分别读取对应工具等级。

## Validation
本地 Forge 依赖定向编译、build/prospect-ranges 中 0 至 4 级公式测试及 git diff --check 通过。未实机测试。
