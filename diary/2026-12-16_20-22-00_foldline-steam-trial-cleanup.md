# 转镜子与蒸汽输热实验清理

- 时间｜2026-12-16 20:22:00 +08:00
- 作者｜OpenAI Codex
- 范围｜FrostedHeart 绘图台、装置匹配与测温。TheWinterRescue 的项目和文案无需改动。

## 决定与改动

所有转镜子图纸用边缘入口推导方向，删除中央双向源、双头箭头和可变达标段数。图纸、界面和定稿共用出口判定。保留现有 97 张题图的镜位编号。普通题和 U 形管共用一键完成，优先保存玩家已经摆对的解。新纸和不兼容布局在打开时初始化。

`ResearchRig.matchesDevice` 统一备料、放置和巡检，铸铁燃烧室允许转向，红石锁定仍会阻止实验。管道连接、火焰与开阀在运行时检查。`SteamHeatTrial` 先结算上次供热，再决定是否需要下一份蒸汽。玩家和研究员共用这一步。

## 验证

- `build/tower-foldline-review/cleanup-rerun.log` 记录 44 项 Forge GameTest 全部通过，包括 531,441 种镜片布局、两类图纸的一键完成与精力、红石锁定、断管后只靠 100 mB 存汽完成实测、居民代做与交接。
- 首轮扩展测试中，水泵交接用例在镇仓容量为零时接手。检查测试存档确认供水箱已空、接收箱有 1,000 mB 水，空桶落在实验台旁。用例现在等待镇仓有空位再交接，保留原水量与空桶断言。水泵和仓库的交付逻辑未改。
- 独立 Prism 客户端新存档验证两类图纸的一键完成与重开、二级塔定稿及三项权限。测试工具提供开题条件、输热记录和方块拼图胜局。截图在 `build/tower-foldline-review/cleanup-*-reopen.png`。未使用玩家存档。

更新[编写指南](../docs/knowledge/authoring-guide.md)、[蒸汽能量塔](../docs/knowledge/generator-t2.md)、[实验台](../docs/knowledge/experiment-table.md)、[精力](../docs/research/player-energy.md)及 [GameTest 索引](../src/gametest/README.md)。
