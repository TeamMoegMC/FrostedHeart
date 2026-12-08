# 肥料真实随机刻测试

作者：Codex
创建时间：2026-12-08 06:52 UTC
状态：已运行，断言失败，未修改业务实现。

新增仅在 -PfertilizerSpeedTest 时加载的 GameTest 温度重定向；finally 恢复真实温度。
入口：./gradlew --offline runGameTestServer -PfertilizerSpeedTest -PgameTestNamespaces=frostedheart_fertilizer_speed -PgameTestDirectory=build/fertilizer-speed-gametest

早期场景零生长，移到 Y=200 后天空光和原始光均为15。每个温度点重置年龄和储量，推进12000次真实小麦 randomTick；不代表自然完整生命周期。
无肥286次（预测292.5）；基础增速281次（预测585），失败。基础保温-10.01/-10/-9.99/-0.01℃均零生长；0℃173次（预测292.5），速度断言失败。其余档位和边界因断言提前终止尚未覆盖。

预测当前统一假设原版年龄推进概率为1/7；需核对施肥耕地是否与普通湿润耕地具有相同肥沃度及原版概率，再判断速度不符属于实现问题还是测试预期问题。不能将当前结果解释为所有肥料通过或全部失效。

未修改正式温度或肥料机制；现有作物文档及棉花相关修改属于此前工作区内容，本轮未改写。新增测试运行方式与范围记录在本条目；现有机制文档暂无新行为需要同步。日志：ai-fertilizer-speed.log。
