# 空间站补给

- Status: Current
- Last verified: 2026-12-02
- Scope: recipe 定义、独立站点账户、队伍库存、礼包入队、非物品栏购买页及空投交付
- Code anchors: `StationSupplyRecipe`, `StationSupplyPage`, `StationSupplyService`, `StationCredits`, `StationAirdropQueue`

空间站操作菜单中的“购买补给”切换到独立的整屏页面；返回按钮保留之前选择的空间站。商品卡片只显示最多四种物品图标、价格、剩余库存及购买按钮，完整礼包物品名称和数量放在 tooltip。余额不足或售罄时按钮不可用；成交失败通过短暂游戏提示反馈，不添加说明段落或副文本。每页最多六个礼包，超过后可翻页。

## 数据包定义

配方位于 `data/<namespace>/recipes/<path>.json`，类型 `frostedheart:station_supply`。配方 ID 由文件路径决定，库存消费记录跟随该 ID。

```json
{
  "type": "frostedheart:station_supply",
  "station": "columbiat",
  "price": 20,
  "stock": 8,
  "contents": [
    { "id": "minecraft:bread", "Count": 8 },
    { "id": "minecraft:torch", "Count": 16 },
    { "id": "minecraft:charcoal", "Count": 8 }
  ]
}
```

- `station`：对应 `StationDirectory` 的站点标识；配方本身不自动创建新的站点。
- `price`：每包价格，非负 long；0 表示免费，仍消耗库存。
- `stock`：该队伍在该站点最多可购买的包数，非负 int；0 为售罄。
- `contents`：可选的物品堆列表，复用 Chorda `ITEMSTACK_STRING_CODEC` / Minecraft ItemStack 格式，支持 `id`、`Count` 和 `tag`；仅写物品 ID 字符串时数量为 1。条目数量可以超过单堆上限，交付时自动拆分到背包。

当 `contents` 省略或为空时，必须至少提供 `prefabs`、`population` 或 `station_frames` 中的一种输出。新增字段的共享仓库交付及建站方式见[玩家创建与预制件](station-management.md#玩家创建命名与共享仓库)。购买页用“物资补给 / 舱室预制件 / 建站与人口”三个分类展示商品。

模组提供 `station_supplies/basic.json`、`materials.json`、`provisions.json` 三个初始配方，均可由数据包覆盖或移除。使用 `/reload` 更新，购买列表和成交读取当前服务端配方。

## 库存及成交

余额、已购包数按“队伍 × 空间站”分别保存。每个配方的剩余库存为 `max(0, stock - 已购包数)`。重进游戏或 `/reload` 不重置库存；降低配方 stock 不回退已购数，提高 stock 只增加差额；删除并恢复相同配方 ID 也不会补满。当前没有定时补货规则。购买不会创建 NPC 名下的可建造空间站。通讯折扣取队伍已有空间站最高有效折扣，上限25%。

每次点击买一包，信用点扣自该空间站的账户，普通物品以购买时的实际内容加入队伍空投队列，预制件与人口直接进入队伍共享仓库，并在消息栏提示。服务端重新读取当前价格、内容和库存；余额不足、售罄、配方被移除或站点不可联系时不成交。购买不直接修改背包，背包满不阻止入队。已排队礼包不受之后的配方变更影响。空投交付规则见 [补给空投](airdrops.md)。

购买页每 20 tick 更新当前队伍余额及商品库存。队友共用库存；其他队伍有独立额度。

## 验证入口

```text
./gradlew --offline compileJava compileGameTestJava
./gradlew --offline runGameTestServer -PgameTestNamespaces=frostedheart_station_supplies -PgameTestDirectory=build/station-supply-gametest
```

GameTest 覆盖礼包完整入队、售罄、背包满时入队、站点资金隔离、免费限购、队伍组件 NBT 往返、旧余额迁移、实际 recipe 加载与网络数量、物品 NBT 与大数量拆分，以及空投区域规划、队列冷却与实体降落领取。真实磁盘重启和多人客户端需另行验证。
