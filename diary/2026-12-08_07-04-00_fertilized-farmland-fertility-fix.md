# 施肥耕地湿润肥沃度修复

作者：Codex
创建时间：2026-12-08 07:04 UTC
状态：完成，GameTest 2/2通过。

Forge IForgeBlock 默认 isFertile 仅识别原版耕地，施肥耕地未覆盖，丢失湿润加成。FertilizedFarmlandBlock 现按 MOISTURE > 0 判定，与原版一致，不改变温度阈值。

离线真实服务端验证入口：./gradlew --offline runGameTestServer -PfertilizerSpeedTest -PgameTestNamespaces=frostedheart_fertilizer_speed -PgameTestDirectory=build/fertilizer-speed-gametest
日志 ai-fertilizer-speed.log 明确报告 All 2 required tests passed。三档保温肥共27个温度点，各12000次随机刻；独立计算阈值预期、验证湿土肥沃及干土不肥沃。普通生长区域266～325次，最适区域881～920次；生长下限以下均零生长。增速对照无肥297、基础601、进阶1183、终极1747，理论292.5/585/1170/1714.29，均在预设25%容差内。终极受概率上限限制。

测试在高空露天固定温度下，反复重置作物年龄与储量，不代表完整自然成熟、消耗、死亡落地效果或客户端验收。温度 Mixin 只在显式参数下启用，并在 finally 恢复。
文档影响：作物肥料文档补充湿润肥沃度规则与复现入口，保留既有棉花修改。此前失败记录保留，用本条目记录最终结果。
