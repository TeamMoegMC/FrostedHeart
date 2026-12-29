# 矿层模板
- Author: OpenAI Codex
- Time: 2026-12-29 UTC
- Status: 编译和隔离测试通过，未实机验证

## Completed
FHBlocks.ORE_SEAMS 集中定义 Java 模板，统一注册标记与 POI。docs/world-generation.md 记录参数、标准模型及石镐限制，新增类型需生成资源。

## Validation
离线 compileJava 成功。build/seam-template 测试旧版与模板版 52829 个方块完全一致，另一组负高度模板副矿占 19.67%。未运行数据生成或客户端。
