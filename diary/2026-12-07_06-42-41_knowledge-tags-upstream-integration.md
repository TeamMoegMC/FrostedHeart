# KnowledgeElementsTags 提交前整合远端研究引导

- 作者：OpenAI Codex
- 时间：2026-12-07 06:42:41 UTC
- 状态：整合与验证完成，随后并入本次标签提交并正常推送。

用户授权提交推送。首次推送因远端新增21607a3d7及414a97741而被非快进拒绝；已fetch并rebase，无强推。远端新增的KnowledgeGuidance与KnowledgeLivenessValidator只识别直接输入，需补齐共享tag的OR替代前置判断，否则标签链接会从提示前沿中消失。

新增Slot.nonObservationPrerequisitesMet供两者复用；观察作为可继续搜集的输入，非观察替代项需已有知识；空标签不满足。数量仍由实际绑定检查，零输入规则也不能绕过数量门槛。新增sharedTagsRemainReachableInMergedGuidance，验证静态可达、弱贡献时可引导但不可联络、足够贡献时选用正确原料。同步definitions与测试README。

验证：先在整合后的原代码上运行18项回归通过，再编译兼容修正并运行最终19项通过。
最终命令：bash gradlew --offline compileJava compileGameTestJava runGameTestServer -x cleanResearchGameTestWorld -PgameTestNamespaces=frostedresearch_knowledge_element_tags,frostedresearch_m1,frostedresearch_guidance -PgameTestDirectory=build/knowledge-elements-tags-integration --console=plain。
日志build/knowledge-elements-tags-integration-final.log：BUILD SUCCESSFUL in 2m1s；All 19 required tests passed。复用上一轮已生成的测试世界，测试自身重置知识快照。包含8项标签专项、7项M1及4项引导回归；引导测试的完整整合包检查在默认外部数据目录不存在时会自行跳过，因此不宣称真实整合包验证。未做客户端视觉验收。git diff --check通过。

原inspiration草案与对应历史日记保持本地，未纳入本次标签提交。
