# KnowledgeElementsTags 命名与数字数量门槛

- 作者：OpenAI Codex
- 时间：2026-12-07 06:31:51 UTC
- 状态：实现、编译与14项GameTest通过；未提交、未推送。
- 分支：feat/knowledge-link-material-tags，基于已推送的af32e823f继续修改。

## 行为

LinkMaterialTags重命名为KnowledgeElementsTags，统一数据目录迁移为data/<namespace>/tags/frostedresearch/knowledge_elements/<path>.json。标签ID和引用不变，旧link_materials目录不再加载，迁移说明已更新。测试类改名为KnowledgeElementsTagsGameTests，命名空间frostedresearch_knowledge_element_tags。

标签成员的正整数count表示一份知识的标签贡献，默认为1。links用tag_requirements: {"example:drive": 3}声明最低总量，达到或超过即满足，不配置比较符或operator。仅对实际绑定的不同原料求和，额外required_knowledge和未绑定的optional_knowledge不计入；输入仍不消耗。多槽绑定、自动联想和手动联络都检查总量；历史路径有效性也重检。观察的贡献数量差异接入用途及去重，避免高贡献观察被低贡献记录覆盖。

嵌套标签count为倍率，重叠成员取最大贡献，避免同一知识重复计数。阈值允许0，count必须大于0，均在int可表示范围内；总量用long累加。修复JsonOps把布尔值true解成1的问题，数量现在只接受数值整数，字符串/布尔值/非整数/越界拒绝。嵌套倍率溢出保留旧快照。

本轮不实现inspiration及消耗逻辑。更新definitions和测试README，并同步灵感计划与ai_files同名副本，历史日记保持不改。

## 改动文件

- src/main/java/com/teammoeg/frostedresearch/knowledge/link/KnowledgeElementsTags.java（由LinkMaterialTags.java改名）
- src/main/java/com/teammoeg/frostedresearch/knowledge/link/LinkRule.java
- src/main/java/com/teammoeg/frostedresearch/knowledge/link/LinkMatcher.java
- src/main/java/com/teammoeg/frostedresearch/knowledge/definition/KnowledgeDefinitions.java
- src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeService.java
- src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeView.java
- src/gametest/java/com/teammoeg/frostedresearch/knowledge/KnowledgeElementsTagsGameTests.java（测试类改名）
- src/gametest/README.md
- docs/knowledge/definitions.md
- plans/2026-12-07_05-34-09_knowledge-inspiration-manual-links.md及ai_files副本

## 验证

最终命令：bash gradlew --offline compileJava compileGameTestJava runGameTestServer -PgameTestNamespaces=frostedresearch_knowledge_element_tags,frostedresearch_m1 -PgameTestDirectory=build/knowledge-elements-tags-gametest --console=plain。
日志：build/knowledge-elements-tags-validation.log，BUILD SUCCESSFUL in 3m35s；All 14 required tests passed。包含7项统一标签/数量专项与7项M1回归。原料同名不同类型、标签混合、嵌套/覆盖、空标签、旧快照、旧直接槽位、服务层发放与不消耗、数字阈值、精确边界、不同原料总和、重复身份排除、optional回溯、观察贡献差异、严格数量解析及旧目录拒绝均有覆盖。

中断前旧版数量测试曾因true被当成1失败，日志build/link-tag-counts-validation.log；该问题已修复并包含在最终通过的用例中。最终只写数字阈值，不延用旧gt/gte格式。构建存在既有弃用和模组启动警告，但正常退出。未做完整KubeJS整合包和客户端视觉验收，内存ResourceManager用于资源栈测试。最终运行后只补文档，无需重编译。

文档3段新增JSON示例解析通过；git diff --check及重命名文件空白检查通过；ai_files副本存在且与计划一致。
