# 补给空投

- Status: Current
- Last verified: 2026-12-01
- Scope: 队伍空投队列、领地筛选、投放冷却、实体降落与领取
- Code anchors: `StationAirdropQueue`, `AirdropDispatcher`, `SupplyAirdropEntity`, `SupplyAirdropRenderer`, `StationSupplyService`

购买 [空间站补给](supplies.md) 后，礼包加入队伍的 FIFO 队列。所有站点共用该队伍的投放队列和冷却，但信用点、礼包额度仍按空间站分别计算。队列存于 Chorda 队伍组件 `station_airdrops`，保存已冻结的物品堆（包括 NBT）、购买者 UUID、来源空间站及订单 UUID。

## 选址与等待

调度器每 20 tick 尝试一次，优先围绕仍在本队且在线的购买者；购买者不在线或已离队时，使用一名在线队友。队伍无人在线则继续等待。

在目标玩家当前维度，以所在区块为圆心，区块偏移满足 `dx² + dz² ≤ 9`（最多半径 3 区块，共 29 个候选区块）。候选顺序随机。只有 FTB Chunks 未声明的区块，或声明给当前队伍的区块才能投放；不会使用其他队伍的领地。选址还须位于世界边界内且有可落地表。

没有合适落点时，队首保留、不退款、不消耗冷却，在消息栏提示一次；后续每秒重试，不重复刷屏。成功投出一个实体后，队伍需等待 400 tick（正常 20 秒）才可投下一个。冷却时间随队列保存，重新登录不会清零。投放通知给出目标区块坐标，作为大致降落区域。

## 箱体与降落伞

实体为 `frostedheart:supply_airdrop`。在世界建筑高度上限上方 32 格投放（主世界为 Y=352），以每 tick 0.15 格缓降，客户端插值平滑移动。模型包含像素木箱、金属束带、绳索和条纹降落伞；下降时轻微摆动，落地后约 12 tick 收起伞面。

箱体与货物使用原版实体 NBT 保存，区块卸载后重新加载继续下降或等待领取。落地前不能打开放货；落地后玩家左键攻击即可打破并掉出完整礼包，重复攻击不会再次领取。大数量条目在入队时拆成合法物品堆，保留总数与 NBT。未增加队伍专属拾取限制，物品按普通掉落物拾取规则处理。

## 验证

与补给配方使用同一 GameTest 命名空间：

```text
./gradlew --offline runGameTestServer -PgameTestNamespaces=frostedheart_station_supplies -PgameTestDirectory=build/station-airdrop-gametest
```

测试覆盖区域半径及领地归属判定、无可用候选、队列顺序与提示去重、冷却保存、实体下降、落地 NBT 及一次性左键领取。降落伞的最终视觉效果需客户端验证。

## 调试投放

需 OP 2 级权限，使用现有 `fh` / `frostedheart` / `twr` 命令根：

- `/fh debug airdrop`：在玩家水平方向前方 8 格、世界建筑高度上限上方 32 格直接投放测试空投。
- `/fh debug airdrop ~ ~24 ~`：在执行位置正上方 24 格投放。
- `/fh debug airdrop 100 90 100`：在指定坐标投放，服务端控制台也可使用。

每箱固定包含面包×8、火把×16、铁锭×12。测试投放不扣信用点、不消耗商品库存、不进入队列；箱体沿用实际降落伞动画和落地左键领取逻辑。
