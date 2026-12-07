# 统一联络原料标签实现

- 作者：OpenAI Codex
- 时间：2026-12-07 05:51:09 UTC
- 状态：实现、编译及10项服务端GameTest通过；未提交、未推送。
- 基线：FrostedHeart origin/research-261108@555b9e74c；本地开发分支 feat/knowledge-link-material-tags。

## 行为与范围

新增统一 data/<namespace>/tags/frostedresearch/link_materials/<path>.json。观察谓词、Idea和Result（包括Finding）共用目录和标签ID；成员保留类型，支持混合替代、嵌套引用、多包追加与replace。links输入可写name/tag选择器，一份有效档案知识填一槽，身份不重复使用且不消耗。

标签与links在候选快照内解析和校验，失败保留旧快照；匹配条件绑定不可变快照。标签观察进入用途与差异索引，避免入档遗漏。既有直接槽位兼容，原生物品/方块标签仍作为观察谓词使用。无客户端协议变更，手动联络、研究所及提示逻辑复用已有匹配入口。

没有实现inspiration、库存、数量槽或失败扣除，也没有修改整合包正式内容。扩展点为独立LinkMaterialTags加载器和Slot标签分支，未新增KnowledgeKey类型。

## 文件

- src/main/java/com/teammoeg/frostedresearch/knowledge/link/LinkMaterialTags.java
- src/main/java/com/teammoeg/frostedresearch/knowledge/link/LinkRule.java
- src/main/java/com/teammoeg/frostedresearch/knowledge/definition/KnowledgeDefinitions.java
- src/gametest/java/com/teammoeg/frostedresearch/knowledge/LinkMaterialTagGameTests.java
- src/gametest/README.md
- docs/knowledge/definitions.md
- plans/2026-12-07_05-34-09_knowledge-inspiration-manual-links.md（仅追加分阶段进展）

## 验证

首轮离线 compileJava compileGameTestJava 通过，日志build/link-material-tags-compile.log。
最终命令：bash gradlew --offline compileJava compileGameTestJava runGameTestServer -PgameTestNamespaces=frostedresearch_link_tags,frostedresearch_m1 -PgameTestDirectory=build/link-material-tags-gametest --console=plain。
日志build/link-material-tags-validation.log：BUILD SUCCESSFUL in 2m57s；All 10 required tests passed。包含3组新增专项和7项项目条件回归。

覆盖混合观察/Idea/Finding、同ID不同类型、标签观察用途和等价记录判重、输入不消耗、实际服务层联络产出、标签编码往返、独立身份绑定、嵌套、多包追加/replace、空标签、旧快照不变、缺失/循环引用、坏字段、未实现类型拒绝、失败重载保留现状与旧格式。资源栈由内存ResourceManager提供，不声称完整KubeJS整合包或客户端视觉验收。构建有既有弃用和模组启动警告，未影响测试完成。

git diff --check通过；新增文件另检查尾随空白。运行代码测试后仅更新文档，无需重复编译。后续可继续实现inspiration；正式整合包配置保持未改。
