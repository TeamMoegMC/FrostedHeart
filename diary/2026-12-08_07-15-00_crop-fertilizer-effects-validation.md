# 作物肥料其他效果验证

作者：Codex
创建时间：2026-12-08 07:15 UTC
状态：完成，5/5 GameTest通过。

入口：./gradlew --offline runGameTestServer -PgameTestNamespaces=frostedheart_fertilizer -PgameTestDirectory=build/fertilizer-effects-gametest
日志：ai-fertilizer-effects.log，明确 All 5 required tests passed，Gradle退出0。

增产完整周期基准7，三档实际14/21/28；部分周期只计最后三个阶段；成熟后施肥不补记；预览不消费记录；NBT恢复、年龄回退清除旧记录；甘蔗及IE大麻根部定位；Create公共掉落和三轮收获补种通过。
新增 consumptionAcrossTypesAndGrades，三类三档各1600次成功生长结算，本轮扣费185～219次，落在1/8概率预设容差140～260内；未变化不扣费，每次至多扣1，储量耗尽恢复原版耕地并保留水分7。

首次三档增产测试在原场景失败；移至Y200露天并增加产量/方块诊断后全通过，未修改业务逻辑。前次失败与场景有关，未单独隔离其全部条件。

范围：增产/消耗用例在真实服务端世界手动推进年龄并调用生长结算；Create部分使用实际收割逻辑。这不是自然全生命周期或客户端验收；未测试树苗专项、全部特殊作物完整生长增产。文档影响：现有作物肥料规则未变，无需修改现行机制文档；测试源保留新增覆盖。
