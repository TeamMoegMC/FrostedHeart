# 知识定义、观察快照与联络规则

- Status: `Current`
- Last verified: `2026-12-30`（触发动作的名字、联络材料的 `title`。城镇代做表核对于 2026-12-26，记录本适用的任务核对于 2026-12-24。）
- Scope: 知识身份、不可变观察、独立想法/成果定义、项目关系与研究需求、物品检索规则、服务端联络匹配、观察用途判定及活性静态校验。
- Code anchors: [
  `KnowledgeElement`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/model/KnowledgeElement.java)、[
  `Observation`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/model/Observation.java)、[
  `KnowledgeDefinitions`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/definition/KnowledgeDefinitions.java)、[
  `KnowledgeLivenessValidator`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/definition/KnowledgeLivenessValidator.java)、[
  `LinkRule`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/link/LinkRule.java)、[
  `LinkMatcher`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/link/LinkMatcher.java)、[
  `ProjectRequirement`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/definition/ProjectRequirement.java)。

## 行为触发想法（M2）

手持 `#create:sandpaper` 完成打磨时，`KnowledgeBehaviorBridge.polishing` 和 `polished` 对比最后一刻的物品变化。直接送入背包的打磨成品也能触发 `frostedresearch:item_obtained`。砂纸本身的耐久变化和中途停止操作均不计入。

`IdeaDefinition.acquisition` 缺席时保持没有行为入口、没有获取前置。存在时支持：

```json
{
  "acquisition": {
    "required": [{"kind": "idea", "definition": "example:i"}],
    "optional": [{"kind": "result", "definition": "example:smelting_finding"}],
    "chance": 0.15,
    "triggers": [
      {"event": "frostedresearch:item_obtained", "subject": {"kind": "observation", "observation_type": "item"}},
      {"event": "example:field_work"}
    ]
  }
}
```

`required` 和 `optional` 使用 KnowledgeCondition，默认空。每个 trigger 必填 `event`，可选 `subject` 和 `interaction`。同一个 trigger 的条件须全部满足，多个 trigger 任选其一。同一次操作对一个想法只抽一次。
`acquisition.required` 用于行为触发判定。联络的必需知识由 `LinkRule.inputs` 定义，`understanding` 用于学习判定。
subject 描述当次行为载荷，required / optional 查询有效档案；不把两者混成同一种事件判断。
`chance` 和 `optional_bonus` 均可按想法指定 [0,1]。缺省时分别使用服务器的 `knowledgeBehaviorChance` 和 `knowledgeBehaviorOptionalBonus`。可用 `weighted_bonuses` 为单项行为辅助知识指定额外加成，每项包含 `condition`、[0,1] 的 `bonus`，以及可选的 `alternatives`。`alternatives` 中的条件与 `condition` 是同一加成组的 OR 关系；满足任意一个或多个仍只加一次 `bonus`。概率与联络难度公式见 [API 文档](state-and-api.md#m2-行为事件与短联络)。

内置事件使用 `frostedresearch` 命名空间。`item_obtained`、`item_used` 携带物品观察。`block_interacted` 在服务端接受右键操作后携带方块观察，`block_attacked` 在服务端收到一次左键起手时携带方块观察。`observation_completed` 携带当次采样，`knowledge_learned` 携带入档的 KnowledgeElement。
`example:field_work` 这类外部事件可不带载荷，或带同一有类型元素。无联络规则的想法仍可行为获得。

札记写想法怎么触发时，动作的名字取翻译键 `trigger.<命名空间>.<路径>`，例如 `trigger.frostedresearch.item_obtained` 是「得到」，后面接触发对象的名字。后面没有对象的事件，名字要能单独读懂，例如 `trigger.frostedheart.cold_after_copper` 是「得到过铜之后受冻」。整合包用到的事件都有中英文名字，写在发出这个事件的模组的语言文件里，新增事件时一起写。没有这个键的事件，编辑模式显示编号，平时不显示。

`acquisition.hinted` 默认 `true`。写成 `false` 后，梦境、讨论和细想都不会提起这个想法，也不要求写 `hints`。它用在只有一部分玩家才会遇到的事上：杀过人才会有的想法，不该拿去提示没杀过人的玩家。

两种方块事件均支持 `interaction`。必填的 `block` 接受方块 ID 或以 `#` 开头的方块标签。可选的 `sneaking` 匹配潜行状态，`held` 匹配操作手里的物品，`contains` 匹配目标方块无方向 `ForgeCapabilities.ITEM_HANDLER` 中任一非空槽。两个物品条件都使用配方 Ingredient 格式。服务端在交互开始时同时检查这些条件，因此最后一次使用消耗的工具或材料也能匹配。

例如，下面的入口在玩家用锤左击装着铁锭的树桩时判定。可选正整数 `actions_per_batch` 默认为 1。填写 3 会把该入口的概率分摊到三次敲击，每击都有机会获得想法。公式见[行为概率](state-and-api.md#m2-行为事件与短联络)。

```json
{
  "event": "frostedresearch:block_attacked",
  "interaction": {
    "block": "stone_age:tree_stump",
    "held": {"type": "chorda:tool", "tool": "hammer_dig"},
    "contains": {"item": "minecraft:iron_ingot"}
  },
  "actions_per_batch": 3
}
```
全部 acquisition.required / optional / trigger.subject，以及联络的 `optional_knowledge` 观察条件加入单槽用途索引，包括隐藏想法。

知识成果 `Procedure.tool_actions` 可声明由成果控制的 Forge 工具动作。动作执行入口在服务端检查队伍有效成果。基础探矿入口使用 `prospector_pick`。带该动作的物品观察写入 `item.prospector_pick` 字符串 `true`。

## 身份与观察快照

`KnowledgeKey(kind, id)` 使用三个互不混淆的身份空间：`observation` 的 `id` 是原始记录 UUID，`idea` 和 `result` 的 `id`
是资源标识。`KnowledgeElement` 的 `observation` 保存完整原始观察，`title`、`body` 为可选摘要；想法/成果摘要不替代当前定义。

`Observation` 保存 `record_id`、`type`（`block` / `entity` / `item`）、`object`、`values`、`source` 与可选 `item_data`
。映射不可变，NBT 在接收和读取时复制。原始身份与来源不会因为抄录而变化。`source` 的字段为：

| 字段                     | 类型与含义                                                 |
|------------------------|-------------------------------------------------------|
| `kind`                 | 产生机制字符串，例如 `player`、`npc`、`town`、`worldgen`、`command` |
| `original_observer`    | 可选 UUID，实际原始观察者                                       |
| `organization`         | 可选 UUID，组织观察的队伍                                       |
| `dimension`、`position` | 可选来源维度和整数坐标，独立于被描述对象的采样位置                             |

`values` 是有类型的快照字段映射。每个值的结构为 `{ "state": "known", "type": "number", "number": -12.5 }` 或
`{ "state": "known", "type": "string", "text": "minecraft:plains" }`。`state` 还可取 `unknown`、`not_applicable`，这两种状态不带
`text` / `number`。省略适用字段表示未知；通过 `Observation.value(field)` 读取不适用字段总是得到不适用状态。未采集数值不会成为零。

[`ObservationFields`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/model/ObservationFields.java) 定义可查询字段：

| 字段                                                                  | 类型     | 适用范围、语义                                |
|---------------------------------------------------------------------|--------|----------------------------------------|
| `object`、`type`、`record_id`                                         | 字符串    | 从记录身份与对象派生                             |
| `dimension`                                                         | 字符串    | 观察现场的维度                             |
| `x`、`y`、`z`                                                         | 数值     | 观察现场坐标，单位格，实体和玩家保留小数位置                 |
| `time`                                                              | 数值     | 原始世界 tick，供排序与间隔比较                     |
| `year`、`month`、`day`、`hour`                                         | 数值     | 采集时 WorldClockSource 的日期展示快照           |
| `biome`、`climate`、`temperature_type`、`time_period`                  | 字符串    | 观察现场的离散环境上下文                          |
| `temperature`                                                       | 数值     | 观察现场的 `WorldTemperature.block` 温度，摄氏度 |
| `climate_event`                                                     | 字符串    | 现场是否处在寒潮或暖流：`cold_wave`、`warm_current`、`normal`，按预报栏当前格的色带判定，见[天气预报研究](weather-forecast.md#寒潮与暖流的判定) |
| `climate_level`                                                     | 数值     | 现场所在区块预报栏当前格的色带等级，负数为寒潮色段，正数为暖期色段 |
| `climate_event_start`                                               | 数值     | 预报栏当前这一段冷色或暖色开始的时间（气候秒），同一场寒潮或暖流里相同；平常天气不适用 |
| `block_state.<property>`                                            | 字符串    | 仅方块观察，目标方块状态属性                         |
| `entity_instance`                                                   | 字符串    | 仅实体观察，具体实体 UUID                        |
| `item_block`                                                        | 字符串    | 仅物品观察，方块物品对应的方块标识                      |
| `item.<key>`                                                        | 字符串    | 仅物品观察，被检索规则允许的顶层 NBT 值的文本快照            |
| `context.<id>`、`field.<id>`                                         | 字符串、数值 | 扩展上下文和数值场；由观察字段贡献者写入，采集方负责定义单位与含义，现有字段见[观察字段贡献者](observations-and-notes.md#观察字段贡献者) |
| `source_kind`、`original_observer`、`organization`、`source_dimension` | 字符串    | 从原始来源派生；没有实际观察者时仍是未知                   |
| `source_position.x`、`source_position.y`、`source_position.z`         | 数值     | 从原始来源位置派生，单位格                          |

仅关注方块身份的条件可以省略 `observation_type`，使用 `block_object` 配合 `eq` 或 `tag`。该字段从方块观察读取对象 ID，从方块物品观察读取 `item_block`，并在比较标签时查询方块标签。

研究可以用 `observation_type: "item"` 的物品观察配合 `temperature_type eq extreme_cold`（低于 −20°C）或数值温度条件。环境描述检视现场。方块物品只记录 `item_block`，物品观察仍不能录出为研究笔记。`item_data` 不保存物品数量。

方块和实体观察的 `context.*`、`field.*` 由 `ObservationContributors` 注册的贡献者填写。条件对 `context.*` 用 `eq`、`ne`，对 `field.*` 还可以用 `gte` 等大小比较，例如 `context.multiblock eq frostedheart:multiblocks/generator`、`field.town_malnourished gte 1`。`tag` 只适用于 `object`、`block_object` 和 `biome`，不能用于 `context.*`。

烧后小炉物品通过 `TrialKilnSamples.registerObservationFields` 暴露 `item.trial_kiln_variant`，值为 `clay_rich`、`sand_rich`、`balanced`；旧样没有配比则为 `unknown`。试样绑定仍由实际物品检查，不从观察字段或旧档案推断本次研究归属。

## 数据包目录与定义

资源 `data/<namespace>/frostedresearch/knowledge/<kind>/<path>.json` 的标识是 `<namespace>:<path>`。目录分别为 `ideas`、
`results`、`links`、`projects`、`item_retrieval`、`initial`、`inspirations` 和 [`desk_work`](#绘图台的城镇代做)。

[可加载示例数据包](example-datapack/README.md) 演示物品观察、替代联络路径、独立想法、项目关系及两种成果。示例由加载器测试验证，未作为正式游戏内容自动启用。

想法示例：

```json
{
  "title": "knowledge.example.migratory_birds.title",
  "body": "knowledge.example.migratory_birds.body",
  "icon": ["minecraft:feather", "minecraft:compass"],
  "understanding": [
    {
      "kind": "idea",
      "id": "example:seasons"
    }
  ],
  "projects": [
    "example:bird_tracking"
  ],
  "enabled": true
}
```

`title` 与 `icon` 必填；`body` 默认为空；`understanding`、`projects`、`hints` 默认为空；`enabled` 默认为 `true`
。可选的 `hints` 是按递进顺序排列的提示文本或翻译键列表，供纯行为触发想法（无对应 `LinkRule`）或未单独写规则提示的联络路径作为回退提示。写入队伍 `KnowledgeState.hints` 时，想法级提示使用确定性键前缀 `<namespace>:idea_hint/<path>`（`KnowledgeGuidance.IDEA_HINT_PREFIX`），与同名联络规则隔离。理解条件是学习时要求有效掌握的知识身份列表，采用全部满足语义。定义不能引用运行中才产生的观察 UUID。

独立成果示例（文件 `results/bird_map.json`）：

```json
{
  "title": "knowledge.example.bird_map.title",
  "body": "knowledge.example.bird_map.body",
  "icon": "minecraft:map",
  "understanding": [],
  "enabled": true,
  "result": {
    "type": "finding",
    "id": "example:bird_map",
    "views": [
      "example:bird_map"
    ]
  }
}
```

`result` 复用已有 [`ResearchResult`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/ResearchResult.java) 的
`finding`、`design`、`construction`、`procedure`、`prototype` 五类结构，嵌入的 `id` 必须等于资源路径标识。它不需要嵌在旧
research topic 内。类型效果结构见 [成果与权限](../research/results-and-access.md)。

#### 改良成果

`prototype` 让队伍已有的东西变好。`modifiers` 写明提高哪些数值、各提高多少，至少一项，每项在 0 到 100 之间，缺了就报错。学会后全队生效，忘记后收回。

```json
"result": {
  "type": "prototype",
  "id": "example:better_draught",
  "modifiers": { "frostedheart:generator_efficiency": 0.1 }
}
```

同一个键上，学会的改良相加（`KnowledgeProjection.modifier`）。键由使用数值的机器定义，没有机器读的键不起作用。塔的三个键见[能量塔改良](tower-upgrades.md#数值怎样算)，难民好感的两个键见[难民与左轮](refugees-and-stories.md#他们怎么看玩家)。

**图标必填。** 数据包里的想法、成果与研究项目都要写 `icon`，加载数据包时缺了就报错，本次知识定义整个不生效，保留上一份（见 [`KnowledgeDefinitions#iconErrors`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/definition/KnowledgeDefinitions.java)）。物品 ID 不存在只记警告，界面画占位图标。代码里构造的定义不受此限，没写图标的成果按效果推断（设计取第一张配方的产物，建造取多方块触发位置的方块，工法取第一个可用方块，没有方块时取能做该动作的工具，原型取原型物品，见 [`ResultIcons`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/ResultIcons.java)）。

- 想法：一个或两个物品，写成字符串或列表，最多两个。第一个画在左上，第二个叠在右下，表示想法是联络出来的。只写一个时右下画想法徽记。两个物品不必和具体的联络有关。
- 成果：一个物品，画在成果卡片上，右下角加类型角标（发现是眼睛，设计是工作台，建造是锤子，工法是手，原型是实验台上的烧瓶）。
- 研究项目：一个物品，画在研究列表和研究页的标题旁。

档案、研究页、脉络和联络卡片都用这些图标，观察记录仍画所记的东西。

理论性知识使用**发现**，例如 `{"type":"finding","id":"example:heat_transfer"}`。产出它的项目在
`results` 列出该 ID。其他项目用 `{"kind":"result","definition":"example:heat_transfer"}`
引用它，可作为开题条件或阶段变体条件。队伍学会该成果后即满足这项知识条件。

项目定义声明成果关系和研究需求。`body` 是研究页上的概述，写研究要解决的问题和动机，以「我们」为主语，像论文的引言，不写操作步骤（步骤写在各阶段的方法里）。各部分的写法见[给玩家看的文字](authoring-guide.md#给玩家看的文字)：

```json
{
  "title": "knowledge.example.tracking",
  "body": "knowledge.example.tracking.body",
  "icon": "minecraft:spyglass",
  "results": ["example:bird_map"],
  "requirements": [
    {
      "id": "two_sites",
      "type": "evidence",
      "title": "knowledge.example.tracking.two_sites",
      "inputs": [
        {"name": "a", "kind": "observation", "observation_type": "entity",
         "conditions": [{"field": "object", "operator": "tag", "tag": "example:birds"}]},
        {"name": "b", "kind": "observation", "observation_type": "entity",
         "conditions": [{"field": "object", "operator": "tag", "tag": "example:birds"}]}
      ],
      "conditions": [{"kind": "distance", "left": "a", "right": "b", "operator": "gte", "value": 1000}],
      "distinct": [{"field": "biome", "slots": ["a", "b"]}]
    },
    {"id": "tabulate", "type": "calculation", "level": 5, "count": 2},
    {
      "id": "cold_trial",
      "type": "experiment",
      "title": "knowledge.example.tracking.cold_trial",
      "duration": 1200,
      "materials": [{"item": "minecraft:feather", "count": 2}],
      "space": {"site": {"size": 5, "height": 5}, "exposure": "enclosed", "temperature": {"max": 0},
                "blocks": [{"tag": "minecraft:logs", "count": 4}]}
    }
  ]
}
```

`title`、`body` 默认为空；`results` 必填，至少一项且必须存在；`requirements` 默认为空。没有需求的项目只能由研究系统接口或开发指令完成，
玩家在研究页无法开始它。

### 项目发现、开始与披露（M1）

[`KnowledgeCondition`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/definition/KnowledgeCondition.java)
复用 `LinkRule.Slot` / `FieldCondition` 匹配，仅查询有效档案；来件不等于掌握。
条件必填 kind；idea/result 必填 definition；observation 可带 conditions 数组、title 与 hint。用 `block_object` 匹配方块 ID 或标签时可以省略 `observation_type`，其他观察条件需要指定类型。
观察按 item/block/entity 及字段/标签匹配，不接受固定 record_id / entity_instance 作为前置。

项目可选 [`ProjectAccess`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/definition/ProjectAccess.java) `access`：

- `conditions`：局部名 → KnowledgeCondition；相同谓词的别名在加载时合并，文案取局部名字典序第一项。
- `start_all`：开始必须全部掌握的条件名，默认 []；只检查作者列出的条件，不展开想法获取或 understanding 前置。
- `discover_any`：额外发现入口，默认 []；并入 start_all 中的全部 idea 条件形成发现集合，任一掌握即可发现。
- `groups`：`id`、`reveal_any`、`conditions`、可选 `unknown_hint`；组的任一揭示条件掌握后公开组引用的关联。组不添加开始要求。

缺席 access 的旧项目保持任一有效 IdeaDefinition.projects 来源可发现并启动；显式 access 不使用旧 projects 补门槛。
项目的全部 `results` 都已有效入档（经剧情、指令或其他项目获得）且没有进行中的研究时，开始状态为 `ALREADY_OWNED`：研究页显示已完成，不计入未完成的想法，提示也不再指向它。这不算完成了研究，`ResearchRuns.completed` 仍要求实际完成的研究记录；进行中的研究照常为 `ACTIVE`。
显式空 access 无发现入口，不因 start_all 空而公开。字段存在但类型错误会报告加载错误，保留上一份定义快照。
必要条件未被组覆盖时补一个发现集合揭示的组，生成 ID 避开已有 default 名。

所有必要条件逐项显示；未知项各有占位，即使已拥有 C，只属于未揭示 J 组的 C 仍不公开关联。
共享 B 在所有组间只有一行，组引用该行；数量与要求结构可见。公开的非必要条件标为参考，不阻止开始。
观察条件的全部用途（包括未发现项目、参考和揭示条件）逐项注册为单槽 pattern，不增加独立证据份数。
可运行数据见 [joint_study](example-datapack/data/example/frostedresearch/knowledge/projects/joint_study.json)
及 [纯成果 followup](example-datapack/data/example/frostedresearch/knowledge/projects/followup.json)。M2 获取概率与短联络见上文；M4 阶段尚未实现。

每项需求的 `id` 在项目内唯一，是进度身份：增删一项需求不会让其他需求的进度错位。`type` 取（另有独立实物类型 sample，见[小炉与实物提交](trial-kilns-and-samples.md)）：

| 类型            | 字段                                                                     | 含义与校验                                                                                                       |
|---------------|------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------|
| `evidence`    | `title`（必填）、`inputs`、`conditions`、`distinct`                           | 提交一组观察，一份记录占一个槽位。`inputs` 为 1–8 个观察槽位，写法同联络规则；`conditions` 最多 10 条跨条件；不使用 `level`/`count`                   |
| `calculation` | `title`（可选）、`level`（0–7，默认 4）、`count`（1–16，默认 1）、`labor`               | 在绘图台赢下 `count` 局难度不低于 `level` 的连连看；不读取观察                                                                    |
| `experiment`  | `title`（必填）、`count`（1–16，默认 1）、`duration`、`materials`、`result`、`space` | 在实验台完成 `count` 次实验，每次连续运行 `duration` tick（20–72000）；不读取观察，不使用 `level`。不接受 `labor`，研究员写在 `space.researchers` |

[现场电路](electron-tube.md#数据和计时)使用本轮 `observation` 和 `apparatus.steps` 中唯一一道 `redstone` 工序。记录本登记设备，`placements` 为空。研究员的场地边长至少 9 格。三个 `deadlines` 依次给出响应时限，单位为红石刻。

`ProjectRequirement.usesNotebook()` 还识别单道泵送和单道 `steam_heat` 工序。流体运输的 `measurement.type` 为 `pump_delivery`，`target_mb` 为普通水送达量，单位 mB，`researcher_ticks_per_bucket` 为研究员每桶所需工作刻。正式包使用 `1000` 和 `1200`。蒸汽输热使用 `observation`、`team_current_run`、`frostedresearch:steam_heat` 和唯一的 `steam_heat` 工序。现场登记顺序由 `FieldExperiments.WATER_ROLES`（`source`、`pump`、`receiver`）和 `FieldExperiments.HEAT_ROLES`（`inlet`、`sensor`）指定。现场试验按登记位置采样，`space` 和装置绝对摆位供主实验台使用。输热现场按 `apparatus.placements` 的相对位置核对设备。 [流体运输定义](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/fluid_transport.json) · [蒸汽能量塔定义](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/generator_t2.json)

演算的 `level` 等于需要依次与放大镜配对的罗马数字牌数。省略时使用 4 张。显式填 0 时仍要配完图案并点中央论文。纸笔门槛见[完整难度表与调试研究](../research/gameplay-and-integrations.md#theory-card-game)。

`distinct` 中每组的 `field` 必须是已知观察字段，`slots` 至少列出两个不同的已有槽位，表示这些槽位在该字段上两两不同；校验时展开为两两
`ne` 比较，因此未知或不适用的值同样不满足。证据需求的条件不进入客户端快照，玩家看到的是作者撰写的 `title`，所以证据需求必须提供它。

`duration`、`materials`、`result`、`space`
只属于实验需求。材料和产物都放在实验空间里的实验桌上，规则与桌数见[实验桌](experiment-table.md#实验桌)。

- `materials` 至多 16 项。每项写 `item` 或 `tag`（两者都写时都要满足）和 `count`（1–64，默认 1）。`tool_action`
  可作为独立或附加的条件，按实际物品堆的 Forge 工具动作匹配。材料在实验完成时才用掉；加 `"return_on_complete": true`
  的不用掉，连名称、耐久和 NBT 原样留在桌上。默认用掉。
- `result` 是每次成功的固定产物：已注册的具体物品 ID 和数量（1–64，默认 1）。可以写一个对象，也可以写一组（至多 16
  项），产物可以占用多张实验桌。
- 一次实验要摆的实验桌按定义算出，至多 32 张。读取定义时标签还没绑定成员，这条上限按每组 64 个算标签材料。
- 有材料或产物却没写 `space.site` 时，读取时补默认 5×5×5 场地并记一条警告，因为实验桌只在场地里算数。

例如剪刀留在桌上、纸用掉，书放在纸空出的那张桌上，碗另要一张空桌：

```json
{
  "id": "cut_sample", "type": "experiment", "title": "剪切试验", "duration": 200,
  "space": {"site": {"size": 5, "height": 5}},
  "materials": [
    {"item": "minecraft:shears", "return_on_complete": true},
    {"item": "minecraft:paper", "count": 2}
  ],
  "result": [{"item": "minecraft:book"}, {"item": "minecraft:bowl"}]
}
```

`space` 省略时不要求空间；写出时各字段为（规则与界面见[实验台与实验空间](experiment-table.md)）：

| 字段             | 默认    | 含义                                                                                              |
|----------------|-------|-------------------------------------------------------------------------------------------------|
| `site`         | 无     | `{"size": 5, "height": 5}`：以实验台为中心的正方形方框，`size` 为 5–15 的奇数，`height` 为 5–12。写了它才检查基本需求（地面平整、空旷度） |
| `min_openness` | `0.5` | 方框内可通行格的最低占比，0–1；需要 `site`                                                                      |
| `exposure`     | 不限    | `enclosed`（方框所在房间封闭）或 `open_air`（方框顶以上无遮挡）；需要 `site`                                            |
| `room`         | 不限    | 仅 `enclosed`：`max_area`（不小于场地面积）、`max_height`（不小于场地高度）、`min_volume`、`max_volume`（1–4096）        |
| `temperature`  | 不限    | `{"min": .., "max": ..}`，°C；有场地取方框底层最多 9 个站立格的平均，没有场地取实验台处                                      |
| `light`        | 不限    | `{"min": .., "max": ..}`，0–15，`getMaxLocalRawBrightness`（含天光）；取样位置同温度                           |
| `biomes`       | 不限    | 群系 id 或 `#标签` 列表，读实验台所在位置                                                                       |
| `altitude`     | 不限    | `{"min": .., "max": ..}`，实验台的 Y                                                                 |
| `blocks`       | `[]`  | 至多 8 项，每项 `block` 或 `tag` 和 `count`（1–64），计入方框内和底层；不计实验桌，也不能要求实验桌；需要 `site`                     |
| `entities`     | `[]`  | 至多 4 项，每项 `entity` 或 `tag` 和 `count`（1–16），计方框内的非玩家活体；需要 `site`                                 |
| `researchers`  | 无     | `{"count": 1–8, "education": 0–5}`：研究所的实验操作岗位；需要 `site`                                         |

基本需求不满足时方框为红，其余（特殊与研究员）不满足为橙，全部满足为绿；实验桌不改变方框颜色。旧格式继续读取并记一条加载警告：
`enclosed`（旧默认为真）映射为 `exposure`，`min_volume`/`max_volume` 映射为 `room` 体积，`min_temperature`/`max_temperature`
映射为 `temperature`；写了封闭或方块却没写 `site` 时补默认 5×5×5。物品和方块 ID 必须已注册；标签不检查是否存在，空标签永远凑不够数量。需求
id 至多 64 字符。

计算可以写可选的 `labor`，交给城镇研究所做「理论推导」的研究员协作。实验不再接受 `labor`：旧定义里实验的 `labor`
在读取时舍去并记警告，只靠人力的旧实验（`count` 为 0）读作已满足：

```json
"labor": {
  "required": true,
  "workers": 2,
  "days": 3,
  "education": 2,
  "items": [{"item": "minecraft:paper", "count": 2}, {"item": "minecraft:ink_sac", "count": 1}]
}
```

| 字段          | 默认      | 含义                                                                     |
|-------------|---------|------------------------------------------------------------------------|
| `required`  | `false` | 为假时，每完成一份协作抵玩家一局演算；为真时，玩家的 `count` 局与一份协作都要完成，此时 `count` 可以为 0（只靠人力）   |
| `workers`   | `1`     | 每天最多投入的标准研究员，1–32                                                      |
| `days`      | `1`     | 一份协作的天数，1–100；一份协作共需 `workers × days` 人·天                              |
| `education` | `0`     | 研究员的最低教育等级，0–5；高等级研究员也可以做低等级的工作                                        |
| `items`     | `[]`    | 至多 4 项，每项写 `item` 或 `tag` 和 `count`（1–64）：投入满 `workers` 人的一天从城镇仓库取用的物品 |

人力不足时按实际投入的人·天累计；物品按投入比例扣除，可以是小数，物品不够时按最短缺的一项缩减当天投入。证据需求不能写
`labor`。省略 `labor` 时没有每日理论推导订单，仍可在绘图台[委托城镇完成一局](#绘图台的城镇代做)。分配与进度规则见
[状态与 API](state-and-api.md#研究所人力)。

需求与项目字段使用严格可选字段：字段存在但无法解码时报告错误，而不是静默回落到默认值。进度规则见
[状态与 API](state-and-api.md#实际联络与研究历史)。

`initial` 文件内容直接是知识身份数组，例如 `[{"kind":"idea","id":"example:seasons"}]`；所有文件合并并按身份去重，由队伍初始化入口授予。

`item_retrieval` 示例：

```json
{
  "item": "minecraft:potion",
  "nbt_keys": [
    "Potion",
    "CustomPotionEffects"
  ]
}
```

也可使用 `tag` 指定物品标签；同时指定 `item` 与 `tag` 时两者都需满足。`nbt_keys` 默认为空，按顶层键复制匹配物品的附加
NBT。未列出的数据不会进入这次观察，物品本身不被消耗。

### 绘图台的城镇代做

服务端 [`KnowledgeDefinitions.reload`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/definition/KnowledgeDefinitions.java) 读取 `data/<namespace>/frostedresearch/knowledge/desk_work/*.json` 的各张表。内置 [`defaults.json`](../../src/main/resources/data/frostedresearch/frostedresearch/knowledge/desk_work/defaults.json) 中每项是一次小游戏或一局演算的委托。下例摘录 5 数字演算和制图两档。

```json
{
  "cards_5": { "duration": 12000, "researchers": { "count": 2, "education": 1 } },
  "draft":   { "duration": 12000, "researchers": { "count": 2, "education": 1 } }
}
```

| 字段 | 取值 | 含义 |
|---|---|---|
| `duration` | 必填，20–72000 游戏刻 | 满员时的在岗时长，每 20 刻约为正常游戏速度下的 1 秒 |
| `researchers.count` | 1–8，默认 1 | 同时投入的研究员人数上限 |
| `researchers.education` | 0–5，默认 0 | 每名研究员的最低教育等级 |

`researchers` 对象必填，复用实验台的 `ProjectRequirement.Researchers`。每名合格的在岗研究员每游戏刻贡献一个人刻，累计达到 `duration × researchers.count` 即可完成。上例共需 24000 人刻，两人同时上班需 12000 游戏刻，一人需 24000 游戏刻。下班或无人符合条件时保留进度。演算只增加一局，项目另列的 `labor.required: true` 仍需单独完成。

表键取 [`DeskCompletion`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/game/DeskCompletion.java) 的小写枚举名。两种拼图共用 `puzzle`，风道用 `airflow`，汽缸用 `cylinder`，制图用 `draft`。0–2 级转镜子分别用 `mirror_0` 至 `mirror_2`，3 级 U 形管沿用 `mirror_2`。演算按罗马数字牌数使用 `cards_0` 至 `cards_7`。

高优先级数据包按原命名空间和路径覆盖整张表。不同文件可分别提供不同档位。漏掉某档时 [`DeskWork.forPrice`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/game/DeskWork.java) 对该档没有城镇报价，手动和个人精力玩法仍可用。档名未知、数值越界或多个生效文件重复声明同一档位时，按知识定义原有的重载规则保留上次成功的整份快照。

## KnowledgeElementsTags：统一知识元素标签

- 状态：已实现；2026-12-07 核对源码。验证结果见本轮开发日记。
- 代码锚点：`KnowledgeElementsTags`、`LinkRule.Slot`、`KnowledgeDefinitions.reload`。

联络输入可以写成 `{"name":"drive","tag":"example:drive"}`，使用统一目录
`data/<namespace>/tags/frostedresearch/knowledge_elements/<path>.json`，标签 ID 为 `<namespace>:<path>`。
观察、Idea、Result（包括 Finding）与inspiration不按类型分目录，同一个标签允许混合以下成员：

```json
{
  "replace": false,
  "values": [
    {"kind": "idea", "definition": "example:drive_idea"},
    {"kind": "result", "definition": "example:drive_finding"},
    {
      "kind": "observation",
      "observation_type": "item",
      "conditions": [{"field": "object", "operator": "tag", "tag": "minecraft:planks"}]
    },
    {"tag": "example:other_drive_materials"}
  ]
}
```

以上 ID 仅为格式示意，定义引用必须存在。`values` 每个成员是替代项（OR）；观察成员内部 conditions 全部满足（AND）。
顶层成员的 tag 引用同一套联络标签；观察 conditions 里的 tag 仍查询 Minecraft 的物品、方块等原生标签，两者不是同一种查询。
这些带类型对象由知识系统加载器读取，不是 Vanilla 的注册表 tag 成员格式。

一个原料槽匹配一份被选中的有效档案知识，顺序无关，同一 KnowledgeKey 不能重复填充多个槽位；不同类型即使 ID 相同仍是不同知识。
标签槽不能同时写 kind、definition、observation_type 或非空 conditions。跨观察条件不接受混合类型标签槽，需用原有明确观察槽。
旧直接输入格式继续可用。观察、Idea和Result不消耗；inspiration使用独立单份持有和失败消耗，详见[inspiration](inspiration.md)。

同路径资源按数据包优先级由低到高追加；`replace: true` 清除之前的成员。支持嵌套标签；空标签合法但不会匹配。
不存在的标签、循环引用、缺失的 Idea/Result 定义、错误字段类型等会拒绝本次知识定义候选，保留上一份有效快照。
标签和联络一并安装，匹配条件绑定到不可变快照，旧快照不会随重载改变。

含观察成员的标签槽参与观察用途与差异判定，只能用于标签配方的记录也可以学习；同样可替代的观察不会仅因对象不同而无限入档。
手动联络、研究所候选、历史路径有效性以及梦境/讨论提示共用原料匹配，不需要把尚未发现的完整规则发送给客户端。
想法活性校验和提示前沿按标签替代项判断非观察前置；只要存在可达的替代项即可继续提供引导，真正联络仍须满足原料绑定和数量门槛。

### 标签贡献数量与最低总量

标签成员可写正整数count，默认1，表示一份原料对该标签贡献多少点，不是需要几份物品或消耗多少知识。例如：

```json
{
  "values": [
    {"kind": "idea", "definition": "example:drive_idea", "count": 1},
    {"kind": "result", "definition": "example:drive_finding", "count": 3}
  ]
}
```

links的tag_requirements直接写“标签ID → 数字阈值”，总量达到或超过数字即满足，不写比较符：

```json
{
  "inputs": [{"name": "drive", "tag": "example:drive"}],
  "tag_requirements": {"example:drive": 3},
  "output": "example:new_idea"
}
```

此例单独放一份贡献3点的Finding即可满足；贡献1点的Idea不满足。声明多个输入槽时，对实际绑定的不同原料贡献求和。
每槽仍匹配一份不同知识，最多选择5份原料；count不展开成多份身份。额外required_knowledge和未绑定的optional_knowledge不参与总量。
预览、开始、完成、研究所候选及历史关系有效性都检查同一门槛，回溯匹配会寻找真正足量的原料绑定。

同一原料对同一tag命中多个重叠成员时取最大count，不累加重复描述；不同原料的贡献相加。嵌套引用的count是倍率：
子标签贡献3点、引用倍率2，最终贡献6点。同一知识身份不能重复计数；观察贡献不同会作为有用差异保留。

count范围为1～2147483647，阈值范围为0～2147483647，必须是数值整数，布尔值、字符串、小数和越界值均拒绝。
嵌套倍率溢出拒绝本次重载，总量用long求和。未写count与tag_requirements时保持原有行为。count只属于标签成员，不是links输入槽的份数。

目录迁移：原tags/frostedresearch/link_materials改为tags/frostedresearch/knowledge_elements，标签ID及links引用不变，需移动既有文件，旧目录不再加载。
加载器类名为KnowledgeElementsTags。不接受旧的operator条件对象；观察字段自身原有的operator条件不受此改动影响。

## 联络规则

每条 `LinkRule` 都通过 `inputs` 声明必需知识，可用 `optional_knowledge` 配置辅助知识。

- `inputs` 是必填的槽位数组，支持 0–5 槽。每槽匹配一份已学会并摆上桌的不同札记，槽位须有唯一的 `name`，并满足配置的跨槽条件。摆放顺序任意，联络后札记保留。显式 `[]` 表示零输入联络。
- 槽位的 `title` 可选，写文字或翻译键，是这份材料在札记[编辑模式](workbench.md#编辑模式)里的名字。没写时按[自动随想](#自动随想)的句式从条件生成。它不参与匹配，也不发给没开编辑模式的玩家。
- `optional_knowledge` 是 `KnowledgeCondition` 数组。已入档的辅助知识降低连连看难度，也可以摆上桌。省略时继承目标想法的 `acquisition.optional`，显式 `[]` 表示该路径无辅助知识。

旧数据包若使用了 `required_knowledge`，或曾通过它的省略继承 `acquisition.required`，请给原有的必需知识条件增加唯一的 `name` 后放进 `inputs`。项目启动由 `ProjectAccess.start_all` 定义。

手动联络允许桌面比`inputs`多放札记，但每份未绑定札记必须符合本路径生效的`optional_knowledge`条件（包括标签替代物）。必要槽不能被省略，无关札记仍会使该组合不匹配。候选预览与实际开始共用`LinkMatcher.bindWithOptional`；研究证据等用途的`bindExact`仍严格要求每槽一份。

例如砂砖单砖和砂砖方块放入物品标签 `the_winter_rescue:research/sandy_bricks`；观察槽位使用 `object` 的 `tag` 条件即可接受二者任一种。观察只保存对象身份，匹配时查询当前标签，不把标签复制进观察。相同写法适用于触发 subject、辅助知识和项目 access；同一个条件内多个 conditions 是 AND，OR 替代物用同一个标签表达。

```json
{
  "inputs": [
    {
      "name": "a",
      "kind": "observation",
      "observation_type": "entity",
      "conditions": [
        {
          "field": "object",
          "operator": "tag",
          "tag": "example:birds"
        }
      ]
    },
    {
      "name": "b",
      "kind": "observation",
      "observation_type": "entity",
      "conditions": [
        {
          "field": "object",
          "operator": "tag",
          "tag": "example:birds"
        }
      ]
    }
  ],
  "conditions": [
    {
      "kind": "compare",
      "left": "a",
      "field": "object",
      "right": "b",
      "operator": "eq"
    },
    {
      "kind": "compare",
      "left": "a",
      "field": "biome",
      "right": "b",
      "operator": "ne"
    },
    {
      "kind": "distance",
      "left": "a",
      "right": "b",
      "operator": "gte",
      "value": 1000
    }
  ],
  "output": "example:migratory_birds",
  "hints": [
    "knowledge.example.birds.hint1",
    "knowledge.example.birds.hint2"
  ]
}
```

`inputs` 必须显式声明，可有 0 至 5 个槽位；`name` 在规则内唯一。普通 `LinkRule` 的资源路径不得以 `idea_hint/` 开头（该前缀保留给 `IdeaDefinition.hints`），加载校验会直接拒绝。想法/成果槽位写为
`{"name":"idea","kind":"idea","definition":"example:seasons"}`，不能读取观察字段。观察槽位可省略 `observation_type`
，但匹配对象标签时必须声明对象类型。

### 自动随想

普通想法的联络规则只需写好 `inputs` 与 `output`，就能获得三级随想。服务端优先使用规则的非空 `hints`，其次使用目标想法的非空 `hints`。两处都省略或为空数组时，[AutomaticLinkHints](../../src/main/java/com/teammoeg/frostedresearch/knowledge/AutomaticLinkHints.java) 根据必需输入生成提示。手写一条就只显示这一条。纯行为入口、零输入规则、涉及消耗型灵感的规则仍需自行提供文案。

第一级从已有记录引出思路，没有匹配项时建议观察。第二级指出还缺哪类记录。第三级列出已有和缺少的知识，条件满足时改为建议联络。物品、方块、生物的 `object` 等值条件与 `block_object` 可显示对象名称，标签可举出一个例子。温度比较、装有液体的容器和探矿镐有专用表述。自定义字段及复杂条件可能只显示记录类别，需要解释特定原理或操作顺序时可写 `hints`。`optional_knowledge` 不计入缺口。提示在档案更新后重新生成，推进次数与手写提示共用[随想规则](state-and-api.md#梦境讨论与暗示)。

### 输入条件

槽位 `conditions` 与规则级 `conditions` 默认为空，各自采用全部满足语义。单字段操作符包括 `eq`、`ne`、`lt`、`lte`、`gt`、`gte`、
`exists`、`unknown`、`not_applicable`、`tag`。普通比较使用与字段同型、状态为 `known` 的 `value`；区间写为上下界两个条件。有序比较只适用于数值。
`tag` 只适用于 `object`、`biome`，读取当前服务端标签。存在性条件没有 `value` 或 `tag`。

跨输入最多 5 条条件。`compare` 比较 `left.field` 与 `right.right_field`；省略 `right_field` 则使用相同字段名。来源需要明确写出
`source_kind`、`original_observer`、`organization` 或 `record_id`，不存在含义模糊的整体 `source` 比较。`distance`
读取双方维度及三轴坐标，使用欧氏距离，单位格；仅当维度已知且相同、坐标全部已知时成立。未知或不适用的值不会满足普通比较，包括
`ne`。

`LinkMatcher.match` 要求所选全部元素恰好填满全部槽位，每个槽位绑定不同 `KnowledgeKey`
。它先计算每槽候选，再从候选最少的槽位递归绑定，及时判定已具备双方输入的跨条件。匹配结果包含每条成立的规则及实际绑定，供玩家选择产出。
`LinkMatcher.candidates` 给居民等调用者寻找档案中的候选组合，每条规则至多返回一个有效绑定，并受调用方给定结果数量上限约束。

## 当前用途、差异与重载

`Snapshot.hasObservationUse` 判断观察能否匹配任何已注册用途的局部输入：含观察槽位的联络规则、所有项目的证据需求槽位、全部 access.conditions 与 acquisition 的独立单槽用途，或外部
`ObservationUse`。不要求队伍已拥有完整组合。证据需求与联络规则一样参与 `addsObservationDifference`，同一需求中的重复槽位会保留所需数量的独立记录。

`addsObservationDifference` 先排除相同原始 UUID；对不同 UUID
比较所有当前输入条件的匹配结果，以及跨条件所读取字段的准确值，并保留同规则重复槽位需要的独立记录数。位置、时间、原始观察者或记录身份被跨条件使用时，相关差异会被保留。

外部系统通过 `KnowledgeDefinitions.registerObservationUse(id, use)` 登记需求。`ObservationUse.matches` 表示可用输入，
`independentRecords` 默认 1，`equivalent` 默认未知；未知等价性保留记录。只有扩展明确确认记录可互换，才允许它参与观察去重。注销或更新用途递增定义版本，后续状态查询重新判断用途。

重载先解析所有定义并校验数量、名称、字段类型、引用和条件，再整体安装新 `Snapshot`（同时预构建 `linksByOutput`、`projectsByIdea` 只读索引）。错误通过 `ReloadResult.diagnostics`
汇总，原快照继续生效。成功提交递增 `revision`；重载本身不删除任何队伍历史。快照安装完成后，[`KnowledgeLivenessValidator.validate`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/definition/KnowledgeLivenessValidator.java) 会以非阻断警告日志检查每个启用且非纯旧档桥接的想法是否具备获取途径与至少一条提示（`hinted: false` 的不要求提示），并从 `initialKnowledge` 做非观察前置可达性不动点模拟以发现断链或循环死锁；正式数据包可通过 GameTest 对该列表做零警告强断言。`KnowledgeState.reconcileHints(rules, ideas)` 会在读档与重载时同步校对联络规则提示与 `idea_hint/` 想法提示的译键迁移。

想法和成果的内容定义独立于产生路径。删除联络路径不会仅因失去生产者而使仍存在的定义失效；加载器允许这样的存量定义。定义缺失/停用与当前观察用途变化的休眠行为，由统一知识服务查询决定。

## 面向玩家的文案

想法/成果的 `title`、`body`、规则的 `hints` 和项目标题支持翻译键；语言资源由客户端资源包/模组提供。已有键由当前客户端语言解析，普通作者正文使用原文。请不要把定义
ID、字段名或 JSON 规则说明当作玩家正文。示例包使用 `knowledge.knowledge_example.*` 键，模组提供中英文译文；包内 README
保留作者说明，游戏正文只描述玩家看到或想到的内容。

M3-A：ProjectRequirement.type=sample 使用 sample.experiment 与 sample.item，固定消耗1件绑定当前队伍/run/任务的真实物品；它不增加观察用途或模拟实验台计时。完整字段与例子见[小炉与实物提交](trial-kilns-and-samples.md)。

## 旧研究的可选替换映射（M3-B）

`ProjectDefinition.legacy_replacement` 可用一个映射对象或一个映射对象数组。缺席时旧路线保留。单对象示例：

```json
"legacy_replacement": {
  "research": "alloy_kiln",
  "effects": {
    "350c485a4b92425c": "the_winter_rescue:earthen_smelter_design",
    "1bb68ce233ef4f21": "the_winter_rescue:earthen_smelter_construction"
  },
  "partial_idea": "the_winter_rescue:earthen_smelting"
}
```

数组用于多项旧研究并入同一个新项目。每项的 `research` 是旧 JSON 文件名得到的字符串 ID。
`effects` 的键是旧效果 nonce。effects 必须非空，目标属于本项目 results，支持 Design、Construction、带工具动作的 Procedure、改良成果 Prototype，以及至少声明一个视野的 Finding。同一 Design 可承载多条生产配方。
映射成果必须启用、understanding 为空；Design 的每个 recipe 必须在当前服务器 RecipeManager 中存在，
Construction 的每个 multiblock 必须能由 IE `MultiblockHandler.getByUniqueName` 解析；partial_idea 也必须存在且启用。
每个旧 ID 有一个主项目，承担下游前置。其他项目可以通过 `import_only: true` 承接各自的旧配方效果和完成记录。`legacy_replacement.completion_findings` 指定完整旧研究承接的发现。它可以引用项目最终成果或阶段成果。对于改版前已经完成新项目的队伍，旧档桥接只补列在顶层 `results` 的发现。重复的主项目映射会停用该替换。缺任一映射定义或目标时记录诊断，保留旧入口；最终 recipes/tags、
队伍加载与登录重新核对。映射成果/想法引用缺席属于桥接局部不可用，不以保留上一快照的方式留住已失效替换。
其他项目引用错误仍遵守现有原子重载验证。

旧研究附送的实物和经验只归旧档里完成过它的队伍，没领的在登录时补发，不用在数据里写什么。想让新做完项目的队伍也得到这份实物，映射里写 `carry_item_rewards: true`：研究页出现「领取奖励」，领取状态沿用旧项目的效果 nonce，领过的不再给。现在只有 `generator_t1` 这样写。

运行时桥接和回执语义见 [状态与 API](state-and-api.md#旧研究承接与完成等价查询m3-b)。

## 有序阶段（M4）

项目可写 stages，不能同时写非空顶层 requirements。无 stages 的项目继续按 main 单阶段执行。
每阶段声明 id/title/objective/method/conclusion、tasks、variants、completion_recipes，可选 `completion_multiblocks`、`completion_findings`；任务为
`{requirement: ProjectRequirement, optional: false, method: ""}`。任务ID在整个项目内唯一。
变体包含 `id`、可选 `when`、`omit_tasks`、可选 `method`、`skip_stage`（默认 `false`）和可选 `completion_recipes`。变体的配方列表替换阶段默认列表，省略字段时沿用默认列表。`completion_multiblocks` 列出必做任务完成后临时允许搭建的多方块唯一名，例子见[蒸汽加热器](precision-and-steam-heating.md#蒸汽加热器)。
最后无 `when` 的项是默认路径，按作者顺序首命中。条件可用 `knowledge_all`、`tasks_all` 和 `variants_all`。后两者分别引用先前阶段的可选任务和已保存的阶段变体，`variants_all` 写作阶段 ID 到变体 ID 的映射。省略的任务必须属于本阶段。除末阶段外可用 `skip_stage`。首阶段按条件直接跳过，进行中取得相应成果也可跳过首阶段，进入下一项任务。
`stages[].completion_findings` 列出首次通过该阶段玩法验收时产出的队伍发现 ID。每个进入的变体都必须保留至少一个必做 `minigame`，本阶段的必做任务均须为 `minigame`。引用须指向数据包中的 `finding`。最后一个必做任务成功时，`KnowledgeService.recordMinigameWin` 记录阶段就绪后通过 `produce` 取得这些发现。同队已掌握时沿用档案去重。可跳过阶段继续使用现有 `skip_stage`。项目最终奖励仍由顶层 `results` 定义。

全部阶段的证据、观察谓词及变体参考知识都会登记观察用途，不等进入阶段才允许观察入档。

`minigame` 的 `game` 选择[绘图台小游戏](stages-and-airflow.md)。observation 的 observation 包含 condition、可选experiment、
team_current_run（缺省false）。绑定 experiment 的任务要求 team_current_run=true 和新鲜采样。普通观察任务可设 `accept_recorded: true`，自动检查队伍来件和档案中的匹配记录，并把当前阶段的成功记入研究进度。此选项缺省为 false，且只适用于未绑定本次试验的任务。
当前队伍样品沿用ResearchSampleBinding四字段，无个人owner；world试件使用位置proof，不把它塞入知识字段。

铜/青铜和碳燃料任选组仍使用已有物品tag谓词，start_all在两组之间取AND；没有新增OR表达式。
阶段行为、保存与客户端披露见 [阶段与风道](stages-and-airflow.md)。

## M5 自有炉配方与制品用途

`controlled_firing` 小格式及 `RefractoryObservationIndex` 最终 reload 一跳用途见 [控温实验炉](controlled-furnace.md)。只引用 TWR tag 路径，不使某个可选模组成为硬依赖；没有新增知识条件运算符或 KnowledgeState 版本。

## 灵感输入与输出

数据包inspirations目录、kind=inspiration、typed output与主动联络限制见[inspiration](inspiration.md)。
标签数量门槛tag_requirements保持可选；未写时不做数字判断。每种灵感持有一份，与标签成员的贡献count相互独立。
