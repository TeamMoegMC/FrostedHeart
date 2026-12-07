# 联络原料统一标签设计修订

- 作者：OpenAI Codex
- 时间：2026-12-07 05:41:24 UTC
- 状态：仅设计，未实现。

按用户要求，观察、Idea、Result（含Finding）及inspiration共用 data/<namespace>/tags/frostedresearch/link_materials/<path>.json，不按类型分目录。标签支持混合类型成员、观察谓词和嵌套引用；links以统一tag槽选择替代原料。类型仍保留在成员上用于正确匹配和消耗，仅inspiration成功/失败均消耗。含灵感成员的标签配方整体只允许主动联络。同步规定跨槽数量分配、观察用途索引及加载/重载行为。

修改：plans/2026-12-07_05-34-09_knowledge-inspiration-manual-links.md。前次修订日记的06-00-00前缀不代表实际执行时刻，本条按当前实际时间命名，不重写历史。

验证：核对当前Slot与FieldCondition原生tag匹配边界；设计JSON示例解析和空白检查。没有修改运行代码和正式数据，未编译、未跑游戏测试，living docs无现状更新。
