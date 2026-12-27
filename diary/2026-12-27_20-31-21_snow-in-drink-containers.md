# 生水惩罚与容器装雪

- 时间 2026-12-27 20:31:21 UTC
- 作者 Claude（Claude Code）

## 生水惩罚

喝生水不再中毒，改为与腐肉相同：80% 概率获得 30 秒饥饿 I。原来是 5 秒中毒 II 加 20 秒饥饿 II，保温杯装的生水只有饥饿 II，现在统一。口渴效果保留，整合包任务文本仍以它作为喝热水的理由。

`frostedheart:water_level_and_effect` 的 `mob_effects` 条目新增可选字段 `probability`，默认 1。配方同步包随之多一个 float，客户端和服务端需同版本。

## 容器装雪

- 新增只作内容物的流体 `frostedheart:snow`，加入 `hidden_drink` 和 `wooden_cup_drink` 标签。所有 `DrinkContainerItem`（木杯、流体瓶、皮水袋、金属杯、各色保温杯）右击雪、雪块、细雪即可装入，每层雪 250 mB，只消耗需要的层数，剩余部分留作雪层；下方没有支撑时剩余部分消失。
- 雪不能喝，不与其他液体混装，潜行右击可倒掉。
- 按用户要求，桶不装雪：原版桶右击细雪仍得到细雪桶，陶瓷桶拒绝 `frostedheart:snow`。

## 烧水

配方在整合包的 `campfire.js`（卡式炉也用营火配方）和 `smoking.js`，需要装满才能烧，雪的耗时是生水的两倍。所有饮水容器都能烧生水和雪，生水的营火耗时：250 mB 容器 200、1000 mB 600、保温杯 900、高级保温杯 1800 tick。烟熏炉只有木杯，生水 100、雪 200 tick。

`thermos` 和 `advanced_thermos` 由研究 `thermos_T1` / `thermos_T2` 按产物锁定配方，烧水配方也包含在内，未完成研究时放不上营火；染色保温杯不受限。

## 原版玻璃瓶

- 右击雪、雪块、细雪得到装雪的 `fluid_bottle`（`PlayerInteractEvent.RightClickItem`）；右击水仍由原版给出水瓶，酿造等用途不变。
- 水瓶可在营火烧成一瓶热水，喝完返还玻璃瓶。
- 修复水瓶喝下后既不补水也没有惩罚：`potion.json` 要求流体，而药水物品没有流体能力，配方从不匹配。现在用 `forge:partial_nbt` 只匹配 `minecraft:water`，`WaterLevelAndEffectRecipe.conform` 改为调用 `Ingredient.test`。
- `fluid_bottle` 模型补上内容着色层，否则装了东西也和空瓶一样。

## 已知情况（未改）

`probability: 75` 大于 1，口渴必定触发。

## 验证

- GameTest `frostedheart_drink_containers` 五项通过：生水（木杯、保温杯、水瓶）的饥饿概率与等级，其他药水不受影响，各容器和玻璃瓶消耗的层数，不混装与倒空，桶不装雪。
- 开发客户端（临时加载整合包脚本）：舀雪、放上营火后的总耗时；木杯和金属杯的雪完整烧成热水；皮水袋、两种保温杯、水瓶的生水和红色保温杯、玻璃瓶的雪，把烧制进度调到最后 10 tick 后得到热水；烟熏炉木杯烧成。普通难度下喝水瓶和热水瓶，水分都从 5 到 9，不喝时保持 5。
- 未测：卡式炉、多人服务器。

文档：`docs/` 没有饮水系统文档，未新增。
