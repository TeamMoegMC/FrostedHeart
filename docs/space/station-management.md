# 空间站经营与舱室规划

- Status: Current（实现契约；验证结果另列）
- Last verified: 2026-12-02
- Scope: 服务端经营模拟、数据包舱室、无线电终端规划页及队伍持久化。
- Code anchors: `SpaceStation`, `SectionDefinition`, `SectionDefinitions`, `StationSection`, `ConstructionSite`, `TeamStations`, `StationRuntime`, `StationPlanService`, `StationPlanPage`。

## 终端与建造

使用 `frostedheart:radio_telegraph`，从左侧底部进入“我的空间站”，选择玩家创建的空间站后进入规划页，不需要放置方块。中央是环形 room plan；左上队列可定位及取消任务；左下信息可收起，翻页查看产耗、材料、相邻条件和效果，选中已建舱后可逐级升级、维修、停用、二次确认拆除。右侧切换仓储、统计和事件，资源行可选择每次进口 20 单位；底部可打开按十类角色筛选的建筑菜单、共享预制仓库及升级项目。选择类型、点击起始槽，再确认建造；右键取消选型。预览显示整片连续槽的合法或冲突状态。

`StationShape.playerStation()`（`StationShape.of(64,3,24,24)`）定义新建站初始几何，参数单位为方块。第 L 层半径 `64 + L*24`，槽数 `floor(2πr/24)`，槽中心角为 `phase + 2π*(index+.5)/count`。`StationLayout#footprint` 在同环顺时针占 N 个连续槽，可跨首尾接缝但不能跨环或超过一圈。相邻只认同环角度边界，不认径向接近。默认三圈槽位由原25/34/43（共102）调整为16/23/29（共68），每槽弧长从16改24，总槽位减少三分之一；已有存档继续使用保存的弧长，不重排占位。队列立即预留框架，整个片区原子检查；任一占用槽都能查询到同一舱体，计数和结算只执行一次。

等级升级必须同 ID、下一等级、原始起始槽及相同占槽数；施工期原舱停机，完成后替换规格。建造材料在入队时扣除，研究点是解锁门槛，不是消耗品。默认工期为 `槽数 + 等级 - 1` 个空间站日。拆除回收当前级材料的一半，容量下降后超额物资会被清出；取消退款受当前库存空位限制。

## 舱体数据

`data/<namespace>/station_sections/<id>.json` 定义 `levels` 数组，等级从 1 连续递增，同 ID 所有等级占槽数必须相同。类型键为 `namespace:id@tier`。新增同类行为舱体只加数据，不加 Java 分支。

字段：`role` 为十类角色之一；`tier` 等级；`slots` 连续槽数；`ring` 为 `any/inner/outer`；`days` 工期；`workers` 岗位；`research` 解锁阈值；`inputs/outputs/materials/capacity` 用 `SpaceResource` 小写键映射整数数量；`tags` 供邻舱引用；`requires` 中 `role:storage` 按角色、其他字符串按 tag 匹配；`effects` 是共享行为参数。所有产耗按空间站日计，`capacity` 为库存缓冲单位数。

内置 30 种舱体均有三级；一级数据如下，完整数值以 JSON 为准。二三级产耗通常为一级的 1.5/2 倍，水回收率为 .80/.88/.96，储能容量为 1000/2000/3000。

| ID | 名称 | 角色 | 槽 | 一级解锁研究点 |
|---|---|---|---:|---:|
| `assembly_factory` | 装配厂 | `manufacturing` | 3 | 100 |
| `atmosphere_processor` | 大气处理舱 | `life_support` | 1 | 0 |
| `battery_bank` | 储能舱 | `power` | 1 | 0 |
| `cargo_port` | 货运港 | `port` | 2 | 0 |
| `cold_storage` | 冷链仓 | `storage` | 2 | 40 |
| `communications` | 通讯舱 | `port` | 1 | 0 |
| `dense_apartments` | 密集公寓 | `residential` | 3 | 50 |
| `dormitory` | 宿舱 | `residential` | 1 | 0 |
| `dry_storage` | 干仓 | `storage` | 1 | 0 |
| `electronics_workshop` | 电子工坊 | `manufacturing` | 1 | 80 |
| `fission_reactor` | 裂变反应堆 | `power` | 3 | 120 |
| `fungal_culture` | 菌类培养舱 | `agriculture` | 1 | 0 |
| `fusion_reactor` | 聚变堆 | `power` | 4 | 600 |
| `greenhouse` | 小型温室 | `agriculture` | 1 | 0 |
| `habitat` | 生活舱区 | `residential` | 2 | 0 |
| `hazardous_storage` | 危化仓 | `storage` | 1 | 0 |
| `hydroponics` | 水培层架 | `agriculture` | 2 | 40 |
| `ice_processor` | 冰处理舱 | `refining` | 1 | 0 |
| `infirmary` | 医务舱 | `medical` | 1 | 0 |
| `machine_shop` | 机械车间 | `manufacturing` | 1 | 0 |
| `observatory` | 观测舱 | `research` | 1 | 30 |
| `ore_processor` | 矿石处理舱 | `refining` | 1 | 0 |
| `protein_synthesizer` | 蛋白合成舱 | `agriculture` | 2 | 120 |
| `quarantine` | 隔离舱 | `medical` | 2 | 60 |
| `radiator` | 散热舱 | `life_support` | 1 | 0 |
| `research_lab` | 研究舱 | `research` | 2 | 0 |
| `smelting_complex` | 冶炼复合体 | `refining` | 3 | 80 |
| `solar_array` | 太阳能阵列 | `power` | 1 | 0 |
| `spaceport` | 航天港 | `port` | 4 | 160 |
| `water_recycler` | 水循环舱 | `life_support` | 2 | 0 |

## 结算与资源链

`SpaceStation.DAY_TICKS=1200`，即正常 20 TPS 下每 60 秒一个空间站日。`StationRuntime` 在服务端每秒检查已经建立的队伍模拟；关闭终端继续运行，关闭服务器不累计离线生产，跳时不批量补算。各舱按能源、生命维持、精炼、农业、居住、医疗、仓储、港口、制造、科研顺序结算。可用岗位为 `floor(人口*max(.25,健康/100))`；每个工作舱必须有足够完整输入和岗位才扣款及生产。太阳能按内/中/外圈为 .03/.45/1 倍输出；缺少运行中的相邻散热舱时，产热舱输出降到 .4 倍。

- 冰处理舱：冰→水、氧气；人口消耗水产生废水，水循环回收；人口呼吸产生二氧化碳，大气处理转回氧。
- 矿石处理：矿石→金属；机械车间消耗金属产金属件、组件；装配厂用金属件与金属产组件、设备，电子工坊补充高价值组件。
- 农业产食物；人口每天各消耗 1 食物、水、氧，产生废水、二氧化碳及有机物；有机物可供菌类舱。健康影响岗位，岗位影响生产。缺少一环会导致短缺与健康下降。

通用仓储基础总量 2000，干仓、冷链、危化仓扩充共享总量；电力单独基础缓冲 100，储能舱扩充但不发电；研究点、情报不占物资仓位。输出受容量限制，多产物配方允许排弃超额副产物；全无输出空间时停机。普通食物每次结算腐坏未保鲜部分的 `max(1,floor(数量/20))`；运行且相邻能源舱的冷链仓按其食物容量保护食物。

缺口量乘 2 扣健康，疾病每级扣 3；医务舱恢复健康并降低事故死亡，隔离舱持续运行若干日后消去疾病等级。士气向公共空间、密集住宅、拥挤、疾病及短缺修正后的目标值靠拢。

## 故障、情报与交易

每舱有持久化故障、磨损及启停状态。默认每运行日基础故障率 .002，加磨损*.00003；缺散热额外 .04，危化仓邻堆额外 .06，生活舱的适当邻舱降低风险。故障会停机，并以每日 .2 概率向相邻舱传播。维修消耗每槽 2 组件，至少 1。医疗降低故障事故死亡概率；故障和资源短缺会沿生产依赖造成停机。

通讯舱的折扣用于真实补给购买和模拟资源进口，上限 25%；补给购买使用队伍已有空间站的最高通讯折扣，进口使用当前空间站折扣。货运港限制该空间站每日资源进口吞吐；普通地面物资由 NPC 补给方空投，不再为了交易在 NPC 联系人名下生成经营模拟。观测舱每五日记录一个地球观测区域序号及主世界实际天气。在线成员的既有剧情变量 `station.<id>.surveyed_region/intelligence/intel_range/weather` 跟随队伍数据更新；事件页显示观测及事故记录。

## 玩家创建、命名与共享仓库

哥伦比亚特是 NPC 通讯和补给来源，不能改名或建造；平面图入口禁用并显示“平面图：没有权限”，服务端对 NPC 站点的平面图请求返回 `no_permission`。`StationOwnedPage` 独立列出队伍拥有的空间站，玩家必须从 `StationWarehouse` 消耗 1 个空间站预制件才能创建。`TeamStations#create` 分配稳定 UUID 作为 ID；中文名称可创建及改名，要求去除首尾空白后 1–40 个字符且不含控制字符。改名不改 ID、不重新付预制件。队伍成员共享自己的空间站和仓库，其他队伍的 ID 不能作为操作目标；没有站时不会免费生成。

建站预制件内含 8 名初始乘员、宿舱、冰处理、大气处理、水循环、温室、矿石处理、机械车间、干仓和货运港，以及初始物资。初始只开放最内圈（16 槽），其余环层置灰且服务端拒绝普通建造及预制件部署。框架自带每空间站日 60 电力的初始供能；不再在锁定外圈放置太阳能舱。

`StationSupplyRecipe` 仍使用 `frostedheart:station_supply`，新增可选字段：`station_frames`（建站预制件数量）、`population`（待部署人口）、`prefabs`（`namespace:type@tier` 到数量的映射）。`contents` 可省略，但整个礼包至少有一种输出。建站、人口和舱室预制件成交后直接进入队伍共享仓库；只有 `contents` 中的普通物品进入空投队列。支付、限购与仓库可接收条件在服务端一起检查；失败不扣款、不扣额度。默认提供 30 种一级舱室预制件、500 信用点/件的建站预制件及 160 点/4人的人口补给，数值以 `recipes/station_supplies` 为准。

`StationWarehousePage` 显示共享库存和当前部署目的地。选择舱室批次后回到该玩家空间站的规划图，选槽确认即消耗一件，省去制造材料、施工时间和科研门槛，但必须满足相邻、内外圈、连续槽、占用及环层开放条件。购买时冻结具体规格；同类型但不同数据版本保留独立批次，已经买到的内容不因 `/reload` 被替换。无效或重复部署不消耗库存。

人口先保存在待接收名单，不自动加到空间站。可部署 1 或 4 人；需要运行中的航天港、足够空床位，每人支付 2 食物、2 水、2 氧气的接收物资，并占当天航天港的人员吞吐。没有免费生成人口的入口；失败保留共享待部署人口及原有资源。

## 升级项目与逐圈解锁

`data/<namespace>/station_projects/<id>.json` 的 `levels` 数组定义 `tier/days/research/materials/effects`。项目必须逐级完成，同 ID 不能重复排队；科研是门槛，材料入队扣除，施工每天推进一次。`StationProjectOrder` 保存稳定任务 ID、剩余日数及规格快照，可从规划队列或项目页取消。完成后替换该项目此前等级，效果不重复叠加。

内置 `ring_expansion` 两级：一级 2 日、60 金属+20组件，开放第二圈；二级 4 日、研究点100、120金属+40组件+4设备，开放第三圈。`effects.rings` 表示在最内圈之外额外开放的完整环数（1/2）。未到完工时不解锁，不能跳级，已开放环层不会因读取或取消项目回退。

内置 `external_solar` 三级：每级材料 40×等级金属及15×等级组件，工期等级+1日，科研门槛为0/80/160；完工后每空间站日追加80/160/240电力，仍受电力缓冲容量限制。项目不占舱室槽位。效果参数也支持 `battery`（电力容量）、`storage`（共享物资容量）以便数据包增加同类项目。

## 存档与验证

`FHSpecialDataTypes.STATIONS` / `space_stations` 复用队伍持久化生命周期，结构为 `stations.<UUID>` 和 `warehouse`。保存名称、开放环数、布局、资源、人口健康士气、人员吞吐、故障磨损、舱室及施工队列、项目等级和项目队列。旧版按 NPC 名称存储的开发数据保留为独立 UUID 的已拥有空间站，维持旧有开放空间和房间，移除以 NPC ID 修改它的途径；迁移不赠送额外预制件。新站按内圈初始规则创建。

`StationPlanRequestPacket` 只传操作意图；服务端按当前队伍拥有的 ID 重新检查。`StationPlanSnapshotPacket` 返回当前站状态、拥有列表、共享仓库、舱室和项目目录；变更向在线队友广播。改名不改变资源、房间或项目。客户端不推进生产，换连接或换队清空缓存。

验证入口：`./gradlew --offline runGameTestServer -PgameTestNamespaces=frostedheart_station_simulation,frostedheart_station_supplies,frostedheart_station_ownership -PgameTestDirectory=build/station-ownership-gametest`。原17项覆盖90个等级规格、资源闭环、跨接缝、同槽升级、故障、冷链、医疗、存档和补给空投；新增9项覆盖新布局及旧存档跨缝保留、自建命名、原子采购与部署、逐圈项目、人口约束、迁移、真实玩家请求及网络往返。最终执行结果记入开发日记。
