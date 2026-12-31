# 观察、实物检索与研究笔记

- Status: `Current`
- Last verified: `2026-12-30`（观察结束后的记录页）；`2026-12-28`（寒潮与暖流的身份、供暖建筑的札记）；`2026-12-14`（汤锅、多方块、城镇建筑与观察记录）
- Scope: 世界、手持与容器观察、放大镜、间接记录预览、研究笔记身份和物品检索；不包含后续研究项目的证据提交规则。
- Code anchors: [
  `ObservationSampling`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/observation/ObservationSampling.java)、[
  `ObservationSessions`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/observation/ObservationSessions.java)、[
  `ObservationClient`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/observation/ObservationClient.java)、[
  `InventoryObservationOverlay`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/observation/InventoryObservationOverlay.java)、[
  `Observation`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/model/Observation.java)、[
  `ResearchNotes`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/item/ResearchNotes.java)、[
  `ItemRetrieval`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/item/ItemRetrieval.java)。

## 主动观察

观察键源码默认 **N**；读取玩家实际配置，也可在物品栏与容器中使用。每次按住只尝试一次，中断后需要松开再按。

| 场景 | 操作与目标 | 时长（20 TPS） |
|---|---|---|
| 世界 | 对准方块、普通实体或掉落物，长按观察键 | 60 tick，3 秒 |
| 世界，准星没有目标 | 长按观察键检视主手物品；主手为空则副手 | 60 tick，3 秒 |
| 玩家背包、箱子及其他容器 | 鼠标悬停实际物品槽，长按观察键 | 60 tick，3 秒 |
| 主手或副手拿放大镜 | 长按使用键（默认右键，支持 Shift），优先观察世界目标；无目标时检视另一只手 | 物品 30 tick，1.5 秒；方块和普通实体 60 tick |
| 背包或容器中，光标拿放大镜 | 在实际物品槽上长按右键，支持 Shift | 30 tick，1.5 秒 |

放大镜为 `frostedresearch:magnifying_glass`，tooltip「长按右键，凑近了看。」，堆叠上限 1，无耐久或使用消耗。配方为各一件玻璃板、铜锭、木棍的无序合成，亦在研究创造栏中。其物品半时长由 `ObservationSessions.MAGNIFIED_ITEM_TICKS = DURATION_TICKS / 2` 决定；物品以外不加速。服务器 TPS 下降时实际等待会变长。

掉落物使用额外射线选取，因为原版 `ItemEntity` 不参与普通准星实体选取；只在最近世界命中之前寻找掉落物。观察锁定该掉落物 UUID，最终生成 `Observation.Type.ITEM`，采用与手持、容器、绘图台相同的 `ItemRetrieval.observe` 采样。观察研究笔记载体仍被排除，应读取其内容。

容器观察保持原菜单打开，以覆盖层显示进度与记录。鼠标移开原槽、槽内物品的种类或数量改变、移走光标放大镜或关闭菜单都会取消；物品自己的数据变化不打断，例如穿着的加热背心在耗汽、暖手石在变凉，记录取最后一刻的状态；取消的放大镜右键不会向槽位放置工具。记录卡片上点「留下记录」或「舍弃」时，卡片在按下鼠标时关闭，随后的松开也由覆盖层吃掉，不会落到容器界面上。否则生存模式下光标上的放大镜会被当成丢出。创造模式只映射玩家已有的实际物品槽，创造目录与 JEI 虚拟条目不作为实物；创造光标由客户端维护，服务端依据创造模式和实际目标槽处理该入口。

服务端锁定世界方块位置与类型，或实体 UUID。开始时沿用玩家的实际触及范围并留 1
格移动余量，不再向方块中心重新发射射线；因此准星框中的目标不会因为中心射线撞到邻块而被拒绝。持续期间距离为
`max(MAX_DISTANCE = 8, 当前触及距离 + 2)`，兼容扩展触及距离。

观察期间世界继续运行。世界观察的半透明暗色逐渐覆盖目标之外的区域，开口随被锁定目标的屏幕投影移动；手持物品使用完整屏幕遮罩，不保留中央开口，容器使用窗口底部进度条。一次长按只启动一次；操作系统的按键重复不会重开界面。中途松开立即取消，不显示记录预览；晚到的主动观察完成消息同样受该手势状态约束。取消确认前的下一次按压会等待确认再启动，避免关闭前一轮时干扰下一轮。进度和提示抬到物品栏及状态球上方，不再需要
Esc。

目标方块被移除或换成不同类型、实体消失、目标越界、玩家受到实际伤害或切换维度时，服务端也会取消。手持或掉落物的种类或数量改变、手持检视时切换快捷栏槽位、移走正在使用的放大镜，也会取消。实体移动不会切换观察目标；同一方块类型的状态变化在完成时被采样。放大镜使用会拦截本次普通右键，不会同时开箱、放置副手物品或与实体互动。间接观察仍使用独立的
`PREVIEW` 消息，不要求接收者按住观察键；主动完成使用 `OBSERVED` 消息。

当前源码的轮盘默认键为 **G**；已有玩家保存的按键配置不会被覆盖，观察时的提示始终显示实际设置。

完成时服务端只采样一次，随后显示「观察记录」窗口。玩家选择收入队伍来件区或舍弃。收入来件区不等于学习。容量等接收条件不满足时，窗口显示原因并保留待确认记录，可重试或舍弃。断线清理未确认的临时预览。

## 记录内容与单位

每条新观察使用独立随机 UUID 作为 `record_id`。`Observation` 及其字段映射不可变；NBT 快照在传入和读取时复制。传播使用完整原始记录，不重新采样或换
ID。

| 字段                             | 采样依据及适用范围                                                                                       |
|--------------------------------|-------------------------------------------------------------------------------------------------|
| `object` / `type`              | 实际方块、实体或物品注册 ID；`block` / `entity` / `item`                                                     |
| `dimension`, `x`, `y`, `z`     | 目标采样位置；方块使用整数坐标，实体使用实际小数坐标，单位格                                                                  |
| `time`                         | 所在维度 `getGameTime()`，单位游戏刻，20 游戏刻 = 1 正常运行秒                                                     |
| `year`, `month`, `day`, `hour` | 由采样时的 `WorldClimate.getSec()` 建立 `WorldClockSource` 时间快照，再用 `getGameCalendar()` 获取显示日期；月份为 1–12 |
| `biome`                        | 目标采样方块坐标的生物群系注册 ID                                                                              |
| `climate`                      | `WorldClimate.getClimate(new ChunkPos(target))`，包含目标附近白幕影响；明确无事件为 `none`                        |
| `temperature`                  | `WorldTemperature.getTempAtBlock(world, targetBlockPos)`，有效读数为有限的摄氏度数值                                    |
| `climate_event`, `climate_level`, `climate_event_start` | 读目标所在区块预报栏当前格的色带（`WorldClimate#forecastBandNow`），冷色段为寒潮 `cold_wave`，暖色段为暖流 `warm_current`，其余为 `normal`。开始时间是预报栏上这一段冷色或暖色开始的时间（`WorldClimate#forecastBandStart`），平常天气不适用。记录窗口在寒潮或暖流期间多显示一行 |
| `temperature_type`             | 与数值温度同一次采样；分类阈值见下文                                                                              |
| `time_period`                  | 由 `WorldClockSource` 的小时加六得到钟表上的钟点再分类：气候时钟的 0 时是日出，相当于早上六点                                                                   |
| `block_state.<property>`       | 仅方块观察，完成时实际 `BlockState` 每个属性的名称和值                                                              |
| `entity_instance`              | 仅实体观察，目标实体 UUID；不与记录 ID 混淆                                                                      |
| `item_block`                   | 仅方块物品检索，对应方块类型；不推断放置后的状态                                                                        |

`temperature_type` 的当前源码默认范围：`extreme_cold` < −20°C；`cold` [−20, 0)°C；`comfortable` [0, 30)°C；`hot` [30, 45)°C；
`extreme_heat` ≥ 45°C。这些是观察分类规则，不代替玩家健康或植物生长温度规则。

`time_period` 当前按小时分段：0–3 / 21–23 `midnight`，4–5 `predawn`，6–8 `dawn`，9–11 `morning`，12–13 `noon`，14–17
`afternoon`，18–20 `dusk`。

没有气候能力的维度中，日期、气候与时段是 `UNKNOWN`，不会伪造零或借用接收者的位置。`Observation.value(path)` 将未采集字段表示为
`UNKNOWN`，将该类型不适用的字段表示为 `NOT_APPLICABLE`。物品观察与方块、普通实体共享现场环境字段。掉落物取观察完成时的实体位置，手持、背包和容器槽取当时的玩家位置，绘图台实物检索取台子坐标。旧物品记录缺少的环境值读作 `UNKNOWN`。

`Observation.Source` 分开保存来源机制 `kind`、实际观察者 `originalObserver`、组织 `organization` 和记录生成位置。主动观察机制为
`player_observation`；物品检索为 `item_retrieval`。队伍本次接收方式保存在 `AcquisitionSource`，不覆盖原始来源。

## 观察字段贡献者

方块和实体观察在采样末尾依次调用已注册的贡献者，由它们补充 `context.<id>`（字符串）和 `field.<id>`（数值）字段。

- **注册。** 用 `ObservationContributors.registerBlock(id, contributor)` 或 `registerEntity(id, contributor)` 注册，`unregister(id)` 注销；同一 id 再次注册会替换旧的贡献者。
- **写入。** 方块贡献者拿到观察者、位置、方块状态和该处已有的方块实体，实体贡献者拿到观察者和目标实体。两者都通过 `FieldSink.text(id, v)` 和 `number(id, v)` 写字段，前缀自动补上，所以写不出非法字段名。空文本和非有限数值记为未知。
- **失败隔离。** 每个贡献者先写进自己的缓冲区，成功后才合并进记录。中途抛异常的贡献者一个字段也不留，异常每个 id 只记一次日志，不影响其他贡献者和观察本身。
- **开销。** 方块点击和攻击触发的观察也走这里，所以贡献者只应做方块实体类型判断之类的轻量查询。
- **显示。** 记录窗口只列出有语言键 `knowledge.frostedresearch.field.<字段>` 的扩展字段。字符串值若有 `<字段键>.<值>` 的语言键，就显示为翻译后的文字。整数显示不带小数。

`FHMain.setup` 注册了多方块、城镇建筑和汤锅的观察字段。

| 字段 | 来源与含义 |
|---|---|
| `context.stew_pot` | 汤锅正在烧开水时记作 `boiling_water`，在观察摘要中显示 |
| `context.multiblock` | 任意已成形 IE 多方块的部件：多方块唯一名，如一级能量塔为 `frostedheart:multiblocks/generator`；按 `IETemplateMultiblock#getBlock()` 从成形方块反查，焦炉、合金炉等也适用。成形后的塔每个位置都是方块 `frostedheart:generator_t1`，瞄准任何部位都能读到。不显示 |
| `context.multiblock_owner` | 有归属的多方块：`own`（观察者所在队伍）、`other` 或 `none`（无人成形，如假玩家）。本模组的结构和 16 种工业机器都记得由哪个队伍搭成，机器的名单见 `OwnerableStateMixin`。加入这项记录以前搭好的机器是 `none` |
| `context.generator` | 能量塔：`burning`、`idle`、`broken`（损坏）或 `overdrive`（过载） |
| `context.heating` | 能量塔以外的供暖结构，目前是蒸汽加热器：`active`（正在散热）或 `idle`。断汽后 2 秒内仍算 `active`。摘要写成「当时通着汽，烫手。」或「当时没通汽，冰凉。」 |
| `field.machine_runs` | 加工机器搭成以来跑完配方的次数，拆掉重搭从零算起。16 种工业机器里有 13 种计数，见 `MachineRunStateMixin`、`IndustryMachineRunMixin`、`SawmillRunMixin` 和 `RotaryKilnRunMixin`；装配机、改良高炉和工业蒸汽轮机没有这一项。摘要写成「它还没开过工。」或「它已经干完3回活了。」 |
| `field.generator_temperature_level`、`field.generator_range_level`、`field.generator_radius` | 能量塔的温度等级、范围等级和当前供暖半径（格） |
| `context.town_building` | 城镇建筑核心方块：建筑类型 ID，如 `house`、`warehouse`、`mine`、`huntingBase` |
| `context.town_owner` | 城镇建筑核心：`own`、`other` 或 `none` |
| `context.town_workable` | 建筑当前能否工作：`true` 或 `false` |
| `field.town_temperature` | 有室温的建筑：有效室温（摄氏度） |
| `field.town_residents`、`field.town_capacity` | 住宅和工作建筑：现有住户或工人数、容量 |
| `field.town_malnourished` | 仅住宅：有营养通道低于严重储备（`residentNutritionSevereReserve`）的住户数。不显示 |
| `field.town_lowest_nutrition` | 仅住宅：住户四项营养里的最低值，无住户时未知。不显示 |
| `context.refugee_word` | 流浪难民和村民：他管玩家手里的东西叫什么，`bread`、`water`、`fire`、`none` 或 `too_young`。摘要写成「看见吃的，他说：“Khleb。”」一类的话，见[难民与左轮](refugees-and-stories.md#他说的是哪个词) |

标「不显示」的字段只供研究条件判断：多方块唯一名是内部 ID；两项营养字段不显示，是为了保留营养视野的锁定。`block_state.lit` 平常写成「当时正燃着火。」或「当时没有燃火。」。`block_state.state=extended` 和 `block_state.extended=true` 写成「活塞杆伸在外面。」。不靠火发亮的东西另有说法：城镇建筑核心写「当时屋里通着蒸汽，挺暖和。」，这时不再写四周的冷热和测得的气温，因为那是没算上供暖的读数，室温另有一行；蒸汽核心写「当时正转着。」。要给别的方块换说法，在语言文件里加 `gui.frostedresearch.journal.observation.lit.<命名空间>.<路径>` 和对应的 `unlit` 两行。城镇字段只在观察核心方块时出现，观察房间里的其他方块读不到所属建筑。居民目前不能被观察。

### 汤锅里的水正在沸腾

玩家照常烧水，瞄准放好的汤锅按住观察键。普通观察与放大镜共用完成时的服务端采样。
装有 Caupona 时，`frostedheart:stew_pot` 通过 `ObservationContributors.registerBlock` 复用采样时读取的方块实体。Caupona 1.20.1-0.4.14 的
`StewPotBlockEntity` 必须同时满足 `working`、`proctype == StewPotBlockEntity.BOILING` 和
`getTank().getFluid().getFluid() == Fluids.WATER`。判定取决于工序，不推算水温。

满足时只增加字符串 `context.stew_pot = boiling_water`，`ObservationPresentation.summary` 在观察记录和绘图台笔记中显示“锅里的水正在沸腾。”
停火、煮牛奶、做汤、观察锅的物品以及缺少该字段的旧记录均不匹配。已记录的现象随笔记保留，联络时无需锅仍在工作。

下例可作为联络规则 `inputs` 中的一个槽位。项目的 `KnowledgeCondition` 可复用同一对象并省略 `name`。

```json
{
  "kind": "observation",
  "name": "pot",
  "observation_type": "block",
  "conditions": [
    {
      "field": "context.stew_pot",
      "operator": "eq",
      "value": {"state": "known", "type": "string", "text": "boiling_water"}
    }
  ]
}
```

## 间接观察接口

NPC、对话或遗迹系统调用 `ObservationSessions.preview(player, observation, acquisitionSource)`
，复用上述记录窗口。调用者提供已有记录便保留该记录的身份和未知字段；只有真正新生成原始记录时才创建新
UUID。方法本身不填充历史记录的缺失信息，也不自动收入来件区。

## 笔记载体与录入录出

物品 ID 为 `frostedresearch:research_note`，配方 [
`research_note.json`](../../src/main/resources/data/frostedresearch/recipes/research_note.json) 使用两张
`minecraft:paper` 无序合成一份空白笔记。空白笔记堆叠 64；含内容的笔记堆叠 1。

内容存储在 `KnowledgeNote` NBT：可选 `original_source` 保存知识的来源元数据，缺失时保持未知；连续转抄使用
`KnowledgeEntry.originalSource()` 传递原始来源，队伍本次接收的 `source()` 独立记录；`element` 是 `KnowledgeElement.CODEC`
编码，`title` 和 `remarks` 仅属于这份笔记。观察保存完整快照；想法和成果保存定义 ID 及已有标题、正文摘要。标题最多
`ResearchNotes.TITLE_LIMIT = 128` 字符，备注最多 `REMARKS_LIMIT = 2048` 字符。空标题通过知识类型与对象或定义 ID
生成确定性的可翻译标题。定义缺失时笔记仍可保存，载体不会授予权限。

绘图台调用 `ResearchNotes.read(stack)` 读取 `Content(element, title, remarks, originalSource)`，将 `element` 交给统一
`KnowledgeService.receive`；检索不消耗笔记。重复身份由来件区与档案统一处理。`ResearchNotes.create`
只创建结果，不直接扣材料；绘图台在检查权限、空白笔记和输出位置后，同时完成一份空白笔记消耗和成品写入。档案与来件区中的可录出内容均可抄录，未学习的内容保持未学习。

`ResearchNotes.canExport` 和解码入口均排除物品观察，因此不能通过制造或检索笔记绕过持有实物的要求。

## 实物检索

`ItemRetrieval.observe(player, stack)` 复制数量为 1 的实物快照，不消耗或修改原物品。默认记录物品类型，方块物品额外记录
`item_block`。完成检视时同时采集现场环境。物品数量和未经允许的 NBT 不进入快照。来件区对同一实物内容复用研究用途的等价判定。例如，有严寒条件时可以同时保留常温和严寒两份观察；若没有用途区分游戏刻，仅时间流逝不会多占来件槽位。学习时沿用已有的用途与独立记录数量规则。

其他模组可在初始化时用 `ItemRetrieval.registerField(itemId, field, collector)` 显式注册该物品允许采集的 `item.<field>`
字符串字段；每个采集器读取独立的数量为 1 的副本。绘图台检视直接收入来件区；世界、手持和容器长按完成后先显示记录预览，选择保留才收入来件。新增入口不修改用途、差异、理解和学习判定，观察本身不保证能够记入档案。

数据包 `data/<namespace>/frostedresearch/knowledge/item_retrieval/*.json` 经
`KnowledgeDefinitions.current().itemRetrievalRules()` 的匹配规则可通过 `nbt_keys` 明确允许复制指定顶层附加 NBT
键；匹配规则的允许键取并集。选中的内容保存为独立 `itemData` 副本，并以 `item.<key>` 的 SNBT 字符串参与条件匹配，不包含物品堆数量。

检视非空流体容器、药水瓶或装有内容的桶时，`item.filled_container` 记录字符串 `true`，可用于流体运输联络，摘要写成「里面装着东西。」。旧记录或空容器的该字段为未知。

`CarriedItemObservationFields` 登记了两种随身物品：加热背心的 `item.steam_charge`（`filled` 或 `empty`，写成「里面还有蒸汽。」或「里面没有蒸汽了。」），笼子的 `item.caged_animal`（里面动物的实体 ID，空笼是 `none`，写成「里面关着一只野鸡。」或「笼子空着。」）。用法见[出行、牧养与动态结构](survival-gear.md#物品的观察内容)。

## 玩家展示（2026-09-08 CUI 更新）

观察聚焦与记录预览使用 Chorda `PrimaryLayer` / `CUIScreenWrapper`，纸页和按钮框沿用研究 UI 素材。按键提示读取实际
KeyMapping，并以物理按住状态驱动手势。纸页先写物件译名、合并的日期与地点和少量环境描述，接着写精确位置与温度，不显示原始
UUID、游戏刻或 NBT。笔记物品名也使用可读的知识或物件名称。界面细节与缓存策略以 [workbench.md](workbench.md) 为准。

## 项目知识条件与任务观察的边界（M1）

`KnowledgeCondition.pattern()` 为一项存在性条件提供单槽用途。Snapshot 遍历所有项目的 access.conditions，
不按项目可见性过滤；隐藏的后续用途仍可使观察入档并保留有意义的差异。同一观察可同时满足不同前置，
无需提交多份。原有 evidence 多槽、distinct 与跨字段规则继续控制独立证据。

完成观察动作不等于知识已入档；任务使用的观察副本也不授予知识。以后阶段系统应从有效采样动作读取任务上下文，
不能仅监听 learn 成功；本阶段未新增任务事件总线或阶段加载器。后续系统须在加载定义时注册全部潜在观察用途，
可复用 KnowledgeCondition.pattern 或已有 registerObservationUse，不等到阶段解锁才登记。

M2：ObservationSessions 完成采样就独立派发 observation_completed，重复记录、容量或学习失败不抹去已发生的动作。
行为事件的物品上下文使用 ItemRetrieval.behaviorSample，只采集实物字段，可描述笔记物品本身；主动观察资格和笔记内容研读不受影响。
IdeaAcquisition 的所有 required / optional / trigger.subject 观察条件也参与用途索引。

## M5 耐火制品与试验砖

新鲜采样的普通信号与 `frostedresearch:refractory_component_observed` 合并一次派发，保持 M2 每个实际动作最多一次想法概率。受控炉成功砖复用 M4 实物 binding 观察任务，不提交、不消耗、不复制 BE。最终 reload 的一跳产品索引与用途休眠见 [控温实验炉](controlled-furnace.md)。
