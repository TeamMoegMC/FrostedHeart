# 枪械分支整理与合并验证

小怪，2026-12-11（UTC+08:00）。将枪械改动整理到缓存的 `origin/master`（`1f1d2094d`）。`FHNetwork` 保留 `station-supplies-2` 和 `station-plan-2`，枪械协议收敛为 `firearms-8`。保留了上游棉花、太空站和其他注册改动。

提交内容保留运行代码、随包资源、Blockbench 源文件、导出与 GameTest。短期草稿归档，现行维护说明和艺术验收记录分别位于 [firearm-greybox.md](../docs/firearm-greybox.md) 与 [woodtrim-chamber-motion.md](../art/woodtrim-chamber-motion.md)。开发用固定仓示例定义随其物品打包，使开发客户端与 GameTest 采用同一配置。

已在整合后的源码中通过 69 项 Forge 枪械专项，并由仓库内 WoodTrim 源工程重现 26 项导出资源。独立卡宾枪和联机动画以现行文档所列的测试范围为准。
