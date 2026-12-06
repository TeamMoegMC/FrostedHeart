# 用 Forge 事件验收手动风箱送风

- Time: `2026-12-06 16:36:00 +08:00`
- Authors: 小怪（OpenAI Codex）
- Status: `abandoned`。取证探针已经通过，声音事件方案止于验证。生产方案评估结果见文末。一次性探针已移出测试源码，原验证记录保留。
- Scope: 普通手动风箱向块炼炉送风时自动授予 `the_winter_rescue:effective_airflow`。
- Related: [手动风箱生产回归](../src/m4/java/com/teammoeg/frostedresearch/knowledge/TuyereResearchGameTests.java)、[`BlockBellowsMixin_ResearchTrial`](../src/main/java/com/teammoeg/frostedheart/mixin/charcoalpit/BlockBellowsMixin_ResearchTrial.java)、[机械风箱](../docs/knowledge/mechanical-bellows.md)、[验证记录](../diary/2026-12-07_02-06-06_research-workshop-and-knowledge.md#风箱挂点)。

## 结算方式

1. 服务端监听 Forge `RightClickBlock`，给有资格的普通风箱按压记下玩家 UUID 和位置。同一风箱已有待执行按压时，后续点击沿用第一位操作者。按压记录用短期内存表保存。
2. Forge `NeighborNotifyEvent` 报告该风箱进入压下状态时，记录已加载风口邻接的块炼炉及其公开储气量 `TileBloomery.airBuffer`。
3. Forge `PlayLevelSoundEvent.AtPosition` 在当前 Charcoal Pit 的普通风箱完成 `blow()` 后派发。在同一位置、同一游戏刻读回同一个接收炉的储气量，任何一个接收炉确实增加储气就确认有效送风。事件提供同步读取时机，储气差值提供成败条件。声音事件即使被取消也可用于读取。
4. 使用既有队伍成果发放和首次获取提示链路。手动送风的 `use`、`blow` 调用之后与 `tick` 返回三个注入点可退役。试验风口的 `blow` 入口用于让试件实际生效，独立核对。

小窗口的事件获取仍依赖 Charcoal Pit 3.12.0 风箱的压下、送风、播放声音顺序。兼容代码需要按块位置过滤事件，过期后清除记录，并在无候选时立即退出。正式接入时测试完整队伍发放、多接收炉以及两台风箱共用接收炉。

## 验证结果

探针使用真实风箱、Forge 服务器交互路径和当前 Charcoal Pit 依赖，覆盖空吹、正常送风、同位置争抢、满炉、被取消的点击、缺少手动操作的送风以及静音和同刻耗气。最后一组用测试监听器模拟 `LevelTickEvent.END` 前消耗 1 单位空气。声音事件内读到 `1199→1200`，同刻结束读到 `1199`，因此优先采用动作结束时的读数。

## 评估结果

声音探针证明了该版本中风箱能通过外部读数取证。正式使用这一方案会把研究依赖绑在播放音效的顺序上，不适合推广到其他设备。即使比较储气量，音效调用变动也会使成功的操作漏判。游戏刻末的差值可能漏掉同刻已经被消耗的产出，也可能混入其他来源。本次回归记录保留为事件时序证据。

其他设备复用可验证的结果边界。比如一个绑定实验轮次的流体接收槽记录实际接收量，能够接入同一能力的泵可以共用验收。混合、加工等实验可以用同一实物提交或实验台结算路径。具备公开完成事件的设备通过事件提供操作主体及结果。研究配置引用证据并最终发放队伍知识，接入设备代码无需理解各项知识定义。按需读取仅针对当前实验的参与设备。

保留原手动风箱体验时，现有 `TileBloomery.blow` 回调能直接确认送风调用的完成。研究发放可通过已有 `frostedheart:manual_bellows_blow` 接入，把具体知识从设备兼容层移出。Charcoal Pit 若提供语义等价的完成事件，可替换该设备兼容入口。试验风口使用单独的试吹行为接入。若多种设备需要围绕计划方块刻取证，可另评估 `ServerLevel.tickBlock` 的统一回调，只有其中一类机器时继续使用窄范围的兼容路径。
