# 内置矿脉预设
- Author: OpenAI Codex
- Time: 2026-12-29 UTC
- Status: 定向编译、资源和模拟验证完成，未实机测试

## Completed
保留铁铜并新增 12 种矿层。FHBlocks.ORE_SEAMS 使用延迟获取的原版、FH、Create 和 IE 方块，模型和掉落跟随主矿，采掘等级与主矿匹配。docs/world-generation.md 列出 13 套参数。未联网，按本地矿种、整合包盐卤配方和游戏平衡做近似。新旧区块交界的矿种可能不连续。

## Validation
Forge 和 Lombok 定向编译通过。核对本地依赖及项目模型、掉落表、双语名称和采掘标签。build/builtin-seams 使用实际模板数值、模拟方块和区块抽样 100000 个中心，13 种均命中，826 个含矿区块的标记数量、厚度和副矿比例通过。未启动客户端、完整打包或运行数据生成。
