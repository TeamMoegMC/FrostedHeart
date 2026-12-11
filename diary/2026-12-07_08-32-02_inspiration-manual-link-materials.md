# 灵感主动联络中间产物实现

- 作者：OpenAI Codex
- 时间：2026-12-07T08:32:02.636620+00:00
- 状态：实现、编译和44项GameTest通过；未提交、未推送。
- 基线：e60091d7c，feat/knowledge-link-material-tags。

## 行为

每队每种inspiration最多持有一份，预留输入与正在制作的产出也占名额。永久Idea/Result/观察与灵感身份分离，不扩展KnowledgeKey.Kind，不支持笔记复制。灵感定义、typed link输出、直接与统一标签输入、标签贡献数字、独立材料历史、绘图台选择、网络快照已接入。所有涉及灵感的配方只允许玩家主动联络，自动联想与直接普通link入口排除。

开始预留，成功或小游戏失败都消耗；无合法操作和重置作为失败。取消/离开/断线、重载或无效会话退款。成功输出Idea不能学习时可收入来件；学习和接收都被扩展事件拒绝时退款，不绕过取消事件。已结算后重复完成/关闭不重复扣除或退款。制作可在消耗后重复，记录最近时间与成功次数；不把材料伪造成知识关系。

KnowledgeState.schema6独立存held/reserved/history；读档时对未决预留只退回输入、释放未完成产出。旧档为空，缺失/禁用定义保留持有。显式队伍合并退款、去重、转移源持有并同步来源；正常换队不复制。FrostedResearch协议增加inspiration-links-1，客户端/服务端需一起更新。

数字说明按本轮明确采用的含义：tag_requirements是可选数字门槛，没有配置就不判定；标签count表示贡献，不是叠加持有量。未额外添加灵感自身的number属性。用户澄清问题未返回其它定义，因此沿用此前标签数字语义。

## 验证与边界

最终命令：bash gradlew --offline compileJava compileGameTestJava runGameTestServer -x cleanResearchGameTestWorld -PgameTestNamespaces=frostedresearch_inspiration,frostedresearch_knowledge_element_tags,frostedresearch_m1,frostedresearch_guidance,frostedresearch_m2,frostedresearch_matching -PgameTestDirectory=build/inspiration-gametest --console=plain。
日志build/inspiration-release-validation.log：BUILD SUCCESSFUL in 2m4s；All 44 required tests passed。
覆盖灵感链、实际棋盘解法、无操作失败、重置失败消耗、取消退款、输出/输入竞争、自动入口排除、消费后重新获得、重载退款、NBT恢复、schema5读取、合并去重、贡献门槛可选、同种重复槽拒绝与事件拒绝退款，并回归普通联络已拥有/已收到状态及旧小游戏。

开发中修复了网络候选字段名的编译错误、测试状态类型错误及旧UI重复联络状态码回归；最终均通过。首轮22项、扩展43项通过记录分别在build/inspiration-validation.log和build/inspiration-complete-validation.log；含失败记录的上一轮日志不可替代最终结果。

JSON与空白检查完成。可选示例9份JSON及pack.mcmeta不自动加载，只作作者演示，不改TheWinterRescue正式内容。NBT往返不声称独立进程重启，未做客户端视觉或完整整合包验收。原docs/knowledge/research-disciplines.md为已有未跟踪文件，本轮未改。

## 文件清单

- docs/knowledge/README.md
- docs/knowledge/definitions.md
- docs/knowledge/inspiration-example/
- docs/knowledge/inspiration.md
- docs/knowledge/state-and-api.md
- docs/knowledge/workbench.md
- plans/2026-12-07_05-34-09_knowledge-inspiration-manual-links.md
- src/gametest/README.md
- src/gametest/java/com/teammoeg/frostedresearch/knowledge/InspirationGameTests.java
- src/gametest/java/com/teammoeg/frostedresearch/knowledge/KnowledgeElementsTagsGameTests.java
- src/main/java/com/teammoeg/frostedresearch/FRNetwork.java
- src/main/java/com/teammoeg/frostedresearch/gui/drawdesk/game/ResearchGame.java
- src/main/java/com/teammoeg/frostedresearch/knowledge/InspirationLinks.java
- src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeGuidance.java
- src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeLinkSessions.java
- src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeService.java
- src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeView.java
- src/main/java/com/teammoeg/frostedresearch/knowledge/client/KnowledgeJournalData.java
- src/main/java/com/teammoeg/frostedresearch/knowledge/client/KnowledgeLayer.java
- src/main/java/com/teammoeg/frostedresearch/knowledge/definition/InspirationDefinition.java
- src/main/java/com/teammoeg/frostedresearch/knowledge/definition/KnowledgeDefinitions.java
- src/main/java/com/teammoeg/frostedresearch/knowledge/definition/KnowledgeLivenessValidator.java
- src/main/java/com/teammoeg/frostedresearch/knowledge/link/LinkMatcher.java
- src/main/java/com/teammoeg/frostedresearch/knowledge/link/LinkRule.java
- src/main/java/com/teammoeg/frostedresearch/knowledge/network/KnowledgeWorkbenchActionPacket.java
- src/main/java/com/teammoeg/frostedresearch/knowledge/state/InspirationState.java
- src/main/java/com/teammoeg/frostedresearch/knowledge/state/KnowledgeState.java
- src/main/resources/assets/frostedresearch/lang/en_us.json
- src/main/resources/assets/frostedresearch/lang/zh_cn.json

当前行为文档更新到docs/knowledge/inspiration.md及definitions/state-and-api/workbench；README增加入口，plans标记完成并同步ai_files副本。历史设计日记不重写。
