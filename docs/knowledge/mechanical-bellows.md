# 机械风箱

- Status: 齐备，正式整合包生存游玩待验
- Last verified: 2026-12-28（在整合包客户端里照本页走过一遍。细节按 2026-12-20 的源码核对）
- Scope: 《冬季救援》机械风箱研究与旧档接续
- Code anchors: `BlockBellowsMixin_ResearchTrial`、`IdeaAcquisitionService.fire`、`frostedheart:manual_bellows_blow`、`the_winter_rescue:effective_airflow`、`the_winter_rescue:mechanical_bellows`

用手动风箱经鼓风口实际向冶铁炉送风，可取得队伍发现「有效送风」。队伍学会该发现时直接得到机械风箱想法。也可在绘图台联络普通风箱和普通活塞的观察获得想法。两者都可从物品或已摆放方块观察，同一对象的两种观察共用一个联络槽。齿轮设计可降低联络难度。

手动风箱兼容层在调用 `Level.scheduleTick` 时读取实际延迟，给这次按压记下第一位玩家。`TileBloomery.blow` 返回时消费这条记录，并对仍在同一维度的在线操作者发送 `frostedheart:manual_bellows_blow`。`IdeaAcquisitionService.fire` 根据该信号记入对应队伍的发现。

队伍同时掌握想法和齿轮设计（`the_winter_rescue:bronze_cogwheel_design`）后可开题。先在绘图台完成一局
`frostedresearch:nesting_pack` 零件排样，无物品消耗。推进后，在实验台周围 5×5、高 5 的实验空间里摆放普通风箱和普通活塞各 1
个，这片空间要在封闭房间里（`exposure: enclosed`，规则见[实验台与实验空间](experiment-table.md)）。实验持续 400 游戏刻（20 TPS
时为 20 秒），两个方块保留在原位。

完成研究取得 `the_winter_rescue:mechanical_bellows_design`。手工配方 `the_winter_rescue:research/mechanical_bellows` 用 6 石头、1 普通活塞和 1 普通风箱。接好红石后通电送风，断电复位，再通电可再次送风。

旧研究完成效果 `b814b77435e341c5` 承接到图纸。已投入旧研究的队伍获得入口想法。旧研究线索已扣除的活塞未纳入本次迁移。
