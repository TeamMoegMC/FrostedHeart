# Scenario 日志重置与白桦站任务示例

作者 Codex

## 实现

调试日志显示当前筛选「可见」或「全部」。任务重置重新检查显示条件，清空任务局部变量，保留玩家全局状态。单条重置按当前阶段的触发器 ID 单独清除累计条件、命中及一次性事件消费记录，并保存独立的计时与测距起点。脚本执行期间不提供重置。

新增白桦站三条连贯任务，共用 birchline.ks 和交互触发器。仓库样例放在 docs/scenario/examples/birchline/，另放入本机 run/config/fhscenario/，保留原有 snowline。更新 docs/scenario/stages.md 和 developer-guide.md 的操作说明与存档约定。

## 验证与剩余工作

首轮 frostedheart_scenario 的 15 项 GameTest 通过。后续调整单条重置位置、坐标读取和重复点击断言。用户要求停止测试，未继续确认最终客户端交互及复跑结果，新增三任务数据未运行。整项重置不回滚全局 flag，完整重走解锁链可使用新存档。
