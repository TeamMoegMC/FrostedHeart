# 知识状态、API 与生命周期

- Status: `Current`（源码与本轮自动化测试核对；游戏内视觉与多人联机流程尚未人工验收）
- Last verified: `2026-12-30`（编辑模式与成果内容的同步、触发想法的来源，按源码与自动化测试核对。图标的种类和前置的 `key` 按源码核对，并在客户端里看过。泵送和输热的状态与同步核对于 2026-12-21）
- Scope: 队伍知识身份、档案、来件、学习与忘记、理解与休眠、联络、历史、联想、想法活性引导、队伍迁移、权限桥接及同步
- Code anchors: [`KnowledgeService`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeService.java)、[
  `KnowledgeGuidance`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeGuidance.java)、[
  `KnowledgeState`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/state/KnowledgeState.java)、[
  `KnowledgeAvailability`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeAvailability.java)、[
  `KnowledgeView`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeView.java)、[
  `KnowledgeOperationEvent`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/event/KnowledgeOperationEvent.java)、[
  `KnowledgeRuntime`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeRuntime.java)、[
  `FRConfig`](../../src/main/java/com/teammoeg/frostedresearch/FRConfig.java)

## 所有权与存储

`FRSpecialDataTypes.KNOWLEDGE_DATA` 继续使用 Chorda 组件地址 `frostedresearch:knowledge`，存于队伍的
`chorda_data/<内部队伍 UUID>.nbt`。`data/TeamKnowledgeData` 是已有调用位置的薄封装，其实际状态由
`knowledge/state/KnowledgeState` 保存。`TeamResearchData` 继续独立保存旧研究进度。

存储格式为 `schema_version: 6`（`KnowledgeState.SCHEMA_VERSION`；`TeamKnowledgeData.CURRENT_SCHEMA_VERSION` 引用同一常量），重新定义了原有
knowledge 结构，没有从旧版四个 acquired-ID 集合迁移的逻辑。新源码中的 `findingIds()` 等旧式访问器从档案派生，不再形成另一份成果权威。
`KnowledgeState.read` 先读取 `schema_version` 并交给 `KnowledgeState.upgrade`，这是存储格式迁移的唯一入口；版本 2 是知识系统的第一版布局；版本 3 把研究记录的单个 `idea` 迁移为去重排序的 `origins` 列表，保留 UUID、时间、结果与全部进度。迁移在副本上执行，已有 origins 优先；缺版本也兼容旧 idea。缺少来源而其他字段可读时保留进度与空来源。版本号高于当前值时按现有格式解码，`write()` 始终写入当前版本。

| 保存项            | 含义                                           |
|----------------|----------------------------------------------|
| `archive`      | `KnowledgeArchive` 已学习条目，按 `KnowledgeKey` 索引 |
| `inbox`        | `KnowledgeInbox` 已收到、尚未学习的条目，独立于档案           |
| `links`        | 以规则 ID 去重的首次实际联络，保存输出、命名输入绑定和时间              |
| `research`     | 每次启动的 UUID、项目定义 ID、实际来源知识列表 `origins`、完成状态与输出            |
| `acquisitions` | 实际获得经历；不会补造外部知识的推导关系                         |
| `hints`        | 已揭示的提示键或原文，同一内容不重复累计                         |
| `daily`        | 梦境及玩家与讨论对象的逐日额度                              |
| `dream_topics` | 玩家选择的队伍知识主题                                  |
| `labor_report` | 研究所最近一天的人力分配与联想结果，可选                          |
| `initialized`  | 初始知识是否已经发放；重新加入队伍不重复发放                       |

`KnowledgeKey` 将类型和身份一起保存。观察身份是原始记录 UUID，想法与成果身份是数据包 `ResourceLocation`。`KnowledgeEntry`
保存内容、当前队伍实际获得来源 `source`、沿笔记保留的最初来源 `originalSource`、学习时间及成果类型摘要。观察本身的原始观察者、组织与来源位置在不可变
`Observation.Source` 中，接收笔记不会改变它。

原始记录、知识摘要和实际历史不因数据包重载改写。`KnowledgeState` 的存储写方法供知识服务和持久化桥接使用，游戏系统应通过下述服务提交操作。

### 无法解码的条目

`KnowledgeState.read` 不抛出异常，单条记录无法解码不会再让整个队伍文件加载失败。`archive`、`inbox`、`links`、`research`、`acquisitions`
逐条解码；`hints` 的规则键（须为 `ResourceLocation`）与 `dream_topics` 的玩家键（须为 UUID）连同各自的值逐键解码。无法解码的条目以原始 NBT
按原分区保存在 `KnowledgeState` 内部的 `unreadable` 中：

- 不进入档案、来件或其它运行时状态，因此不参与查询、学习、联络、同步视图与权限；
- `write()` 将其原样写回原分区：列表条目追加在有效条目之后；键值条目只在同一键没有有效条目时写回，有效条目优先；
- 随保存/加载往返、`replaceState`（包括 `TeamKnowledgeData.CODEC` 解码与 `copy()`）和 `merge` 保留，合并时相同的原始条目只保留一份；
- 每次加载最多一条 `FRMain.LOGGER` 警告，给出条数以及第一条的位置（如 `archive[1]`、`hints[<键>]`）和原因。

以后能解码它们的版本会在原位置重新读到这些条目。分区本身不是预期的 NBT 类型时（只可能来自手工编辑），列表分区整体作为一条保留，键值分区按空处理。

MC 1.20.1 使用的 DFU 6 会把 `optionalFieldOf` 中“存在但解码失败”的值当作缺失。为免一条观察因单个值无法读取而被清空全部值、再按清空后的样子写回，
`KnowledgeElement.observation` 与 `Observation.values` 使用 `KnowledgeKey.strictOptionalField`：编码不变，存在但无法解码的值使整条记录进入
`unreadable`，日志给出的也是内层的真实原因。

`Observation` 紧凑构造器执行与解码相同的规则：字段已知且类型一致；不适用的字段只能记为 `not_applicable`；值的载荷与状态、类型一致且数值有限；
只有物品观察可以带 `item_data`。违反时抛出 `IllegalArgumentException`，非法观察在产生处就被拒绝，不会写进存档；解码同样经过构造器，失败时返回
codec 错误而不是异常。`ObservationSampling` 把非有限的坐标与温度记为未采集。

知识组件因此不再触发 Chorda 的整队丢弃。但 `CTeamDataManager.load` 在任一组件加载失败时仍会跳过该队伍文件，`save()` 随后删除没有已加载队伍的
`.nbt` 文件；这属于 Chorda，尚未改动。

## 统一操作

玩家入口为 `KnowledgeService.forPlayer(ServerPlayer)`；城镇、研究或队伍机制使用 `forTeam(TeamDataHolder, gameTime)`
。两者均针对服务端当前队伍。时间参数的单位是游戏 tick，用于获得与历史排序；每日梦境和讨论额度另用统一世界日期。

| 方法                                             | 行为                                        |
|------------------------------------------------|-------------------------------------------|
| `receive(element, source)`                     | 收入来件；同一身份在档案或来件中已经存在时返回所在状态，不新增           |
| `receive(element, receipt, originalSource)`    | 传播内容时，分别保存接收来源和最初来源                       |
| `learnInbox(key)` / `learnInbox(Collection)`   | 从来件尝试学习，每条分别返回 `OperationResult`          |
| `learn(element, source, Grant)`                | 普通或显式特殊学习；成功加入档案并移除同身份来件                  |
| `produce(element, source)`                     | 联络或研究产出的正常学习；想法、成果未能学习时仍保存来件              |
| `forget(key)`                                  | 移除档案中的指定知识，保留实际历史，不沿推导关系级联                |
| `deleteInbox(key)` / `deleteInbox(Collection)` | 只删除选定来件，不销毁物品、档案和历史                       |
| `query(key)`                                   | 分别返回 `inArchive`、`inInbox`、`active` 与状态原因 |
| `isActive(key)`                                | 当前是否具有有效的档案知识；不使用来件或历史替代                  |
| `canExport(key)`                               | 检查源条目、可传播性及扩展权限；不消耗笔记                     |
| `previewLinks(keys)`                           | 返回当前选择完整命中且输出想法不在档案/来件的规则及实际绑定，不修改状态 |
| `link(ruleId, keys)`                           | 内部完成接口；匹配指定规则的桌面输入，记录实际关系并产生想法                      |
| `candidateLinks(limit)`                        | 面向研究所的候选查询；过滤档案/来件已有的输出想法，只用有效档案输入，每条规则返回首个可行绑定 |
| `merge(sourceState)`                           | 由队伍系统明确发起的知识合并；加入、退出队伍不调用                 |

`Grant.NORMAL` 检查独立理解条件。`Grant.INITIAL` 与 `Grant.COMMAND` 明确标记特殊来源，跳过理解条件，仍经由定义/用途判断、状态提交、事件与同步。初始知识来自
`frostedresearch/knowledge/initial/*.json`，每个队伍初始化一次。缺失或停用的知识定义不能正常学习。

物品观察的 `receive` 另按 `Observation.sameItemContent` 比较物品类型、采集字段和允许的附加数据；来件中已有相同内容时返回其已有身份和
`ALREADY_RECEIVED`，不产生新来件或获得事件。该比较忽略新 RecordId
和记录者，不改变普通世界观察的独立身份规则。研究笔记物品不能作为物品观察录入，其已有内容仍可通过笔记研读收入来件。

常用失败状态为 `ALREADY_OWNED`、`ALREADY_RECEIVED`、`NO_NEW_DIFFERENCE`、`NO_USE`、`NOT_UNDERSTOOD`、
`DEFINITION_UNAVAILABLE`、`CAPACITY`、`CANCELLED` 与 `NOT_FOUND`
。重复学习不会产生成功事件；被拒绝或取消的学习不改动原有来件。批量学习/删除分别执行条件判断与事件，并将队伍同步合并为一次。

普通玩家界面没有档案删除按钮；忘记由游戏系统或行政指令调用。

## 学习条件与休眠

想法、成果的 `understanding` 是学习时检查的基础知识集合，全部成员都必须是当前有效档案知识。它与联络输入、研究生产路径独立。学习后不重复检查理解条件，因此忘记基础知识不会自动撤销已学习的其他知识。

观察只要可能匹配任一当前注册用途，就有学习用途，不要求队伍已经收集完整组合。观察重复判断由
`KnowledgeDefinitions.Snapshot.addsObservationDifference` 执行，同时考虑原始身份、规则槽位、跨记录字段、独立数量以及外部
`ObservationUse`。无法证明可替代的记录保留为不同记录。

想法、成果的定义缺失或停用时，档案身份仍然保留，但 `active=false`
。观察没有当前注册用途时同样休眠。定义或用途恢复会自动恢复有效性，不要求重新学习。单独删除生产规则不让仍存在的想法定义休眠。

观察容量 = 服务器配置的基础值 + 其他系统通过 [`KnowledgeCapacity`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeCapacity.java)
登记的扩展：

| 配置键                            | 源码默认值 | 单位与范围                                  |
|--------------------------------|------:|----------------------------------------|
| `knowledgeArchiveObservations` |   128 | 每队档案原始观察条数的基础值，`0..Integer.MAX_VALUE` |
| `knowledgeInboxObservations`   |    64 | 每队来件原始观察条数的基础值，`0..Integer.MAX_VALUE` |

2026-11-09 起默认值由 4096 / 512 降为 128 / 64，容量改由城镇研究所的书架扩展（见 [town-model.md §24](../town/town-model.md)）；已有服务器配置文件保留原值。
`KnowledgeCapacity.register(id, provider)` 登记的 `Provider` 按队伍返回 `Extension(archive, inbox)`，在服务器线程调用，只读取已保存状态；抛出异常的扩展记一次错误并按 0
计。`KnowledgeService.forTeam/forPlayer` 构造时计算一次上限，`archiveLimit()`、`inboxLimit()` 与 `archiveBase()`、`inboxBase()`
分别给出含扩展的上限与配置基础值。扩展变小（例如研究所变冷）时与降低配置相同：已保存的记录不删除，只拒绝新增。

分组不减少数量。达到容量会返回原因，不删除已保存记录。降低配置、合并队伍都保留超过容量的已有记录，随后限制新增。想法和成果没有观察容量限制，因此已完成联络和研究的产出不会因观察区满而丢失。

## Forge 事件

`KnowledgeOperationEvent.Check` 可取消，`Committed` 只在操作实际提交后发布。事件包含队伍 UUID、可选操作者、操作名称、知识元素与获得来源。

操作名包括 `receive`、`learn`、`learn_initial`、`learn_command`、`forget`、`delete_inbox`、`export`，以及产出保留通知
`receive_produced`。其中 `export` 是复制前的权限检查，实际物品提交由绘图台槽位操作完成；`receive_produced`
保证已经形成的产出被保存，不是第二次普通学习。

默认允许当前成员共同处理来件和笔记，绘图台另要求队伍归属。其他系统可通过前置事件提供具体权限或学习限制；观察的原始来源、实际获得来源和特殊授予方式均可区分。

## M2 行为事件与短联络

代码锚点：[IdeaAcquisitionService](../../src/main/java/com/teammoeg/frostedresearch/knowledge/IdeaAcquisitionService.java)、
[KnowledgeBehaviorBridge](../../src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeBehaviorBridge.java)、
[KnowledgeBehaviorEvent](../../src/main/java/com/teammoeg/frostedresearch/knowledge/event/KnowledgeBehaviorEvent.java)、
[KnowledgeLinkSessions](../../src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeLinkSessions.java)。

| 服务器配置（源码默认） | 含义 |
|---|---|
| knowledgeBehaviorChance = 0.15 | 未指定 chance 的行为基础概率，0–1 |
| knowledgeBehaviorOptionalBonus = 0.1 | 每项已掌握 optional 的加概率，0–1 |

行为基础概率 q = min(1, p0 + n × bonus + Σw)。p0 为想法 chance 或基础配置，n 为有效档案中满足的 optional 项数，Σw 为满足的 `weighted_bonuses` 加成之和。玩家事件使用 p = min(1, q × 个人精力 / 25,000)。显式 `chance: 1` 表示必得。没有玩家来源的团队事件按基础概率结算。见[个人精力](../research/player-energy.md)。
单入口的每次动作概率为 `1 − (1 − p)^(1/k)`。其中 `k` 是该 trigger 的 `actions_per_batch`（正整数，默认 1），`p` 是上式包含观察加成、精力修正后的概率。条件恒定时，连续 k 次至少成功一次的概率仍为 p。同一操作命中同一想法的多个入口时取最小 k，仅判定一次。

联络辅助来自所选`LinkRule.optional_knowledge`，省略才继承想法`acquisition.optional`；显式空列表代表没有辅助条件。`missingOptional(service, rule)`数有效档案尚未满足的条件，`numbers(service, rule)=min(7, missingOptional)`选择实际顺序数字数。每项条件最多计一次，tag内多个形态不会叠加；来件不算掌握。联络的必需知识由桌面 `inputs` 声明。

`KnowledgeLinkSessions.start`生成可解的`ResearchGame`，本局数字数固定；`reset`按当前档案重新生成，`play`使用普通配对/结束牌规则，只有获胜时调用`KnowledgeService.link`，不抽概率。`check`只重检有效性，不随时间推进。`Update.payload`包含`link_state`及运行时的`link_missing/link_numbers/link_title/link_game`。

`KnowledgeService.linkOptionalKnowledge`统一解析联络辅助条件，供难度计算及`previewLinks`/`matchLink`的`bindWithOptional`匹配使用。桌面额外札记须属于该规则辅助条件；回溯时仍完整满足互异必要槽和跨槽条件。会话`keys`与最终`LinkDiscovery.inputs`只保留必要槽见证，因此放到桌面的辅助知识不会变成硬前置；中途失去辅助不取消本局，重排时按当前档案重算难度。研究证据提交继续使用严格`bindExact`。

物品获得桥接只有两处：实际 ItemPickupEvent 的取得堆叠，以及 AbstractContainerMenu.clicked 前后背包＋光标＋玩家工作网格原料的
物品/NBT 净增量（同次点击聚合）。因此制作、熔炉输出、外部容器普通/快捷取出可触发，背包内部、背包/光标/玩家工作网格原料之间的
单纯搬动不触发；不再同时监听 crafted/smelted 抽第二次。一次 shift-click 的批量产出是一次操作，非每个物品一次。
这是玩家实际取出路径；绕过这些原版入口的其他模组直接物品授予可主动调用公开 API。

useItem 仅在服务器接受的成功动作触发（食物在开始使用时，非每个持续 tick）；实际 ItemStack.useOn 的成功物品使用
与成功 useItemOn 方块交互按同一操作合并再评估，失败/PASS 不触发。空手开关方块只有 block_interacted。
左击方块使用 Forge `PlayerInteractEvent.LeftClickBlock.Action.START`。只有服务端起手判定一次，松开与持续按住不会重复计数。方块、操作手、潜行和装料按同一次起手匹配。精确加工产物和研究实验仍可使用各自的完成事件。[方块交互条件](definitions.md)
行为物品载荷取样用 ItemRetrieval.behaviorSample，允许研究笔记物品本身，不解析或学习其内含知识；
主动检视仍走 observe/canObserve 和既有笔记研读规则。

ObservationSessions 完成有效采样时直接发 observation_completed，早于接收/学习；即使档案已有等价记录或来件不能接收，
动作仍可供行为和后续任务监听。仅从旧记录学习不会补发观察动作。KnowledgeService 实际 learn/learn_INITIAL/learn_COMMAND
提交后独立发 knowledge_learned；同一线程用队列排空级联，每个队伍/想法在这次级联中最多尝试一次，且档案/来件已有输出
直接跳过，防止 A 学到 B、B 又学到 A 的无限触发。事件 ID 索引在定义加载时生成，不逐事件扫描全想法目录。

外部服务器调用（Java/KubeJS Java.loadClass 也可用）：

```java
IdeaAcquisitionService.emit(player, new ResourceLocation("example:field_work"), Optional.empty());
// 或传 Optional.of(KnowledgeElement.observation(record)) / idea / result 作为有类型上下文。
```

API 携带真实玩家、队伍与事件 ID；KnowledgeBehaviorEvent 提供 team() / actor() / id() / subject()，供实际采样动作的
其他消费者监听；不是通用脚本执行器。fire(service, signals, random) 是一次操作的批量入口，同操作多个 signal 对同想法只抽一次。

KnowledgeLinkSessions 是每玩家临时联络棋盘，不写存档。关闭绘图台、离线、换队、必要知识/规则失效或队友已取得输出会取消；在同一容器中`REFRESH`恢复原局。必要输入与队伍归属在每次操作前重新判定，tick只处理容器离开和每秒重检，不会自动产出想法。内部`KnowledgeService.link`仍供其它系统及历史路径记载调用；玩家界面的游戏代价由会话层负责。

## 实际联络与研究历史

联络使用作者显式配置的 0–5 个不同身份、当前有效的档案元素。输入顺序无关，永久知识不消费，也不忽略额外输入；主动灵感联络的消耗见[inspiration](inspiration.md)。匹配规则与槽位条件见 [定义文档](definitions.md)
。玩家预览可得到多个输出，确认一条后服务端重新匹配并开始短计时，完成时再次校验；不是立即发放。

每队每条规则默认只保存首次成功绑定。既有不同规则的替代路径历史保留；手动联络仍允许输出已在档案或来件的规则形成新路径，同一规则反复请求保留首次绑定，不追加历史或再次产出。外部学习不创建本队未执行的联络。

### 研究启动记录

[现场电路](electron-tube.md#数据和计时)另以研究轮次 UUID 关联 `TeamExperimentData.circuits`。设备角色、通过状态和最近的测量记录属于队伍。研究快照的 `field_trials` 供绘图台和记录本同时读取。玩家拨杆后若还需等待，`FieldUpdatePacket.measuring` 只发送本轮 UUID，临时收起队友的拨杆提示。此时打开的完整快照也带有该轮的 `measuring` 标记。登记、单次测量完成或中断时用 `FieldUpdatePacket` 刷新现场数据。等待标记不写入存档。普通阶段结果、定稿与放弃仍走完整知识同步。

现场泵送与蒸汽输热以同样的轮次 UUID 关联 `TeamExperimentData.measurements`。队伍存档保存设备位置、泵送累计量或已测得的气温基准。泵送的上一次采样、输热的连续达标次数和局部热场随测量中断而失效。记录本物品只保存选中的 `field_run` 与待替换角色 `field_role`。同一个 `field_trials` 快照也反映主实验台的委托批次及接手状态。 [FieldMeasurement](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/FieldMeasurement.java) · [FieldExperiments](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/FieldExperiments.java)

`ResearchHistory` 是一次启动：实际来源知识列表 `origins`、启动时间、`completed` / `abandoned` 状态、完成时的成果，以及按需求 `id` 保存的进度——
`calculation_numbers` 记录每局获胜时的罗马数字牌数。加载旧 `calculations` 胜局列表时，按旧编号换算每局的牌数，`evidence` 记录每个槽位提交的观察副本，`experiments` 记录每项实验完成的次数，`labor` 记录研究所投入的人·天（小数）。空进度不写入存档；进度存在但无法解码时整条启动记录按
[无法解码的条目](#无法解码的条目) 隔离，不会以丢失证据的样子加载。

| 方法                                                     | 行为                                                                                                        |
|--------------------------------------------------------|-----------------------------------------------------------------------------------------------------------|
| `researchStartStatus(project)` / `projectAccess(project)`                   | 返回 `LEARNABLE` 或不能开始的原因：定义不存在、未发现或缺少开始知识、已有进行中的启动（`ACTIVE`）、已完成且全部成果都在档案中（`ALREADY_OWNED`）                |
| `startResearch(project)`（旧起源参数重载仅为兼容）                         | 状态为 `LEARNABLE` 时记录新启动并返回 UUID。普通开始入口不重复创建 open run；显式 merge 可保留同项目多份记录。真实完成且全部成果有效已学时优先完成，否则可继续已有进度或按正常规则重开                         |
| `openRun(project)`                                     | 按创建时间、UUID稳定排序的首份可推进记录；`openRuns(project)` 返回全部可推进记录                                      |
| `submitEvidence(run, requirement)`                     | 在档案与来件的全部观察中寻找一组满足该证据需求的互异记录，并保存其副本。搜索至多尝试 `EVIDENCE_SEARCH_STEPS = 20000` 个候选，找不到返回 `NO_MATCH`         |
| `submitEvidence(run, requirement, keys)`               | 按给定记录精确绑定，每个槽位一份                                                                                          |
| `calculationLevel(run, requirement)`                   | 该计算需求仍需要的连连看难度；玩家这边已无需再做（含研究所代劳的份数）或启动已结束时为空                                                                |
| `recordCalculation(run, requirement, level)`           | 记录一局胜利；难度低于要求返回 `INVALID_INPUT`，玩家这边已无需再做返回 `ALREADY_OWNED`                                                     |
| `experimentRequirement(run, requirement)`              | 进行中启动里玩家还需在实验台完成的实验需求定义；无需再做、启动已结束或不是实验时为空。实验台据此选用和运行                                                      |
| `recordExperiment(run, requirement)`                   | 记录一次完成的实验；无需再做返回 `ALREADY_OWNED`，没有这项实验或启动已结束返回 `NOT_FOUND`                                           |
| `playerDone` / `playerRemaining(run, requirement)`     | 玩家完成的局数或实验次数；扣除可选协作份数后仍需玩家完成的次数                                                                          |
| `laborDone` / `laborShares` / `laborRemaining(run, requirement)` | 研究所已投入的人·天；可选协作已完成的份数；人力还能推进这项需求的人·天                                                      |
| `workLabor(pool, supplies)`                            | 一天的研究所人力分配，见[研究所人力](#研究所人力)                                                                                   |
| `instituteAssociation(random, day)`                    | 研究所居民的联想，见[研究所人力](#研究所人力)                                                                                     |
| `recordLaborReport(report)`                            | 保存当天的研究所日报                                                                                                |
| `requirementMet(run, requirement)` / `requirementsMet(run)` | 按当前定义重新判断。没有需求的项目对 `requirementsMet` 永远不成立                                                              |
| `finishResearch(run)`                                  | 玩家路径：全部需求满足时调用 `completeResearch`，否则返回 `REQUIREMENTS_UNMET`                                                  |
| `abandonResearch(run)`                                 | 结束进行中的启动，清空已提交进度；记录保留为已放弃，脉络打开「也翻看旧记录」可见                                                                        |
| `completeResearch(run)`                                | 研究系统接口与开发指令使用，不检查需求。使用项目定义的成果集合；带显式列表的重载要求与声明集合相符                                                         |

进度每次按当前定义判断：证据副本必须仍能完整绑定当前槽位与条件，计算只计难度不低于当前 `level` 的胜局，实验按完成次数与当前 `count` 比较。作者修改需求后，玩家可能需要重新提交。
证据可以来自档案或来件，提交不消耗观察；之后删除来件或忘记档案条目不影响已提交的副本。同一观察可以用于不同项目，同一需求内各槽位必须是不同记录。

计算写了 `labor` 时：可选协作每完成一份（`workers × days` 人·天）抵一次玩家的演算，玩家次数加份数达到 `count`
即满足；必须协作要求玩家次数达到
`count`（可以为 0）且人力达到一份。实验不接受 `labor`（读取时舍去），只按实验台完成的次数与 `count` 比较；需要研究员的实验写
`space.researchers`，由研究所的实验操作岗位完成，见[实验台与实验空间](experiment-table.md#研究所的实验操作岗位)。

每个启动记录只有一个实际来源知识列表 `origins`，完成重复调用不会重新产出。获得成果失败时保留来件，研究关系仍属于实际历史。改良成果的数值见[定义与联络规则](definitions.md#改良成果)。

### 研究所人力

城镇研究所的研究员分为两种岗位：做「实验操作」的人在实验台的场地上工作，不产出这里的人力；其余做「理论推导」，每天清晨把研究人力交给知识系统（见 [town-model.md §24](../town/town-model.md)
）。实验操作岗位经 [
`ExperimentStaffing`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentStaffing.java)
扩展点与 [
`ExperimentTableIndex`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentTableIndex.java)
衔接：实验台只挂出岗位需求并读取研究所的安排，知识模块不引用城镇类型。下面是理论推导的部分。知识侧只接收两个接口：

- [`ResearchLaborPool`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/labor/ResearchLaborPool.java)：按教育等级 0–5 分级的人力，以标准研究员计。需求要求教育等级 ≥ E 时，可以使用等级 ≥ E 的人力；取用时先用满足条件的最低等级。
- [`ResearchSupplies`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/labor/ResearchSupplies.java)：每天物品的来源。`share` 给出现有库存能满足的比例，`take` 要么全部扣除、要么不动。城镇实现从仓库取用，与住宅取食物相同。

`workLabor(pool, supplies)` 的规则：

1. 收集全部可推进启动（`runActive`：不含待机与已被旧档取代的记录）里写了 `labor` 的演算需求，当天想要
   `min(workers, laborRemaining)` 人·天。已满足的需求、可选协作中玩家已经做完的部分不再要人力。
2. 按所需教育等级从高到低分配，同级按启动时间、需求顺序。
3. 实际投入 = min(想要的, 合格人力)；物品按投入比例取用：`count × 投入 / workers`。库存不够时按 `share` 缩减当天投入并记为物品不足；共同取用失败（重叠标签）时减半重试，最多 4 次。
4. 投入记入启动记录的 `labor`，从 `pool` 中扣除；剩余的就是当天的空闲人力。返回每项需求的 `Allocation(run, requirement, wanted, given, itemsShort)`。

`instituteAssociation(random, day)` 只在调用方判定当天联想成功后调用。它先在有效档案中寻找能完整绑定、输出想法既不在档案也不在来件且定义可用的联络规则（每条规则回溯至多
`CANDIDATE_SEARCH_STEPS = 20000` 步，按规则 ID 顺序至多取 `CANDIDATE_LIMIT = 64` 个候选），随机选一条按正常联络流程记录发现并 `produce` 想法，获得来源为
`institute:link:<规则>`，札记显示「研究所的同伴想到的」。没有可产出的新想法时，不再从档案随机抽样，而是直接调用
`KnowledgeGuidance.advance(..., "institute")` 沿全队可达前沿给出一条提示（每天一次），并在日报主题中返回与该前沿相关的已知档案知识（不提前剧透未发现想法）。
仍没有则返回 `NOTHING`。

`recordLaborReport(report)` 保存 [`LaborReport`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/labor/LaborReport.java)：结算日、分配前各级人力、各项需求的投入、剩余人力，以及联想的人力、概率与结果（`NONE` 没有合格空闲人力，`QUIET` 未成功，
`IDEA`、`HINT`、`NOTHING`）。它存为 `KnowledgeState` 的 `labor_report`，只保留最近一天；读取失败时原样写回，直到新日报替换。城镇某天清晨没有任何研究人力时，仍记着人力投入的日报会被换成一份当天的空日报（只换一次）。

## 梦境、讨论与暗示

### 想法活性不变量与可达前沿

[`KnowledgeGuidance`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeGuidance.java) 为无研究所与有研究所阶段统一维护**想法活性不变量**：只要当前数据包仍存在该队伍尚未完成且非观察前置已就绪的可达前沿（`reachableFrontier` 非空），系统保证任意时刻满足 `hasOpenIdea() || hasActiveHint()`：

- **`hasOpenIdea()`**：存在至少一条活跃未完成研究（`runActive`），或至少一个未完成、非空、启用的项目当前 `startStatus == LEARNABLE`（或仅缺已位于来件且可立即学习的知识）。若提前取得高阶想法但项目仍缺未解锁的成果前置，不计入可推进的开放想法。
- **`hasActiveHint()`**：`state.hints` 中存在至少一条已揭示提示，其目标想法尚未入档（也不在可立即学习的来件中）且仍处于可达前沿。
- **零空窗兜底（`KnowledgeService.ensureGuidance()`）**：不在每刻轮询，仅在 `initialize`、`learn`、`forget`、`deleteInbox`、`merge`、`abandonResearch`、`completeResearch` 以及绘图台 `Action.REFRESH` 等确定状态转移点触发（批量操作通过 `deferGuidance` 合并在末尾执行一次）。当 `hasOpenIdea()` 与 `hasActiveHint()` 同为假时，自动沿最高优先级可达前沿补发第 1 级提示，**不占用**梦境、讨论或细想的每日额度。
- **前沿筛选与排序**。前沿合并启用的 `LinkRule` 与带行为触发器的 `IdeaDefinition`。项目 `start_all`、理解条件和行为 `acquisition.required` 仍检查非观察前置。普通规则要求非观察输入已掌握。[自动随想](definitions.md#自动随想)允许提示尚缺的直接想法输入，前提是已有至少一项匹配，且每个缺少的想法都能独立进入当前前沿或已在可学习的来件中。这些补充候选不能递归解锁后续提示。成果前置仍须满足。排序依次优先考虑未揭示的分级、主题匹配、已有提示、可联络、已披露项目、缺少记录较少、命中率较高、前置较少和键名。
- **记录与存档**。`LinkMatcher.partial` 给每个输入分配互不重复的有效档案记录。跨记录条件、标签总量仍由完整匹配确认。自动随想在 `state.hints` 的规则 ID 下保存 `@auto_link/<规则 ID>/<层级>`，想法级手写提示沿用 `idea_hint/<path>`。存档版本不变。生成的文字只出现在 `GuidanceResult.hintMessage()` 和快照的 `component` 字段中。手写提示快照沿用 `text`。重载后同一规则改写为手写提示时，按已揭示层级替换，超出文案条数的自动标记清除。
- **客户端快照投影**：`KnowledgeView` 为每条提示附带只读派生字段 `active`、`max_level`、`matched_slots`、`total_slots`（不下发未发现规则的槽位条件），并在根部写入 `guidance`（`has_open_idea`、`ponder_cost`、`ponder_days`）。

### 梦境、细想与讨论入口

日期统一使用主世界 `WorldClimate` 的 `WorldClockSource` 秒数除以 `secondsPerDay=1200` 得到，不直接用玩家所在地的 `/time` 值。`KnowledgeState.addHint` 全局去重同一提示键/原文；初始化与重载时 `reconcileHints(rules, ideas)` 同时校对联络规则与 `idea_hint/` 想法提示的翻译键迁移。

- **梦境（`dream` / `dreamDetailed`）**：`setDreamTopic(playerUUID, key)` 仅保存有效档案主题。`KnowledgeRuntime.slept` 在 `SleepFinishedTimeEvent` 中，对实际睡眠且达到 100 tick 的玩家触发 `dreamDetailed`，每人每日一次成功梦境机会（`dream:<player>`）。未设主题、档案为空或所选主题已无新提示时，自动回退至全队最高优先级可达前沿，不再卡死在档案首条旧记录。当队伍无开放想法（`!hasOpenIdea()`）、`FRConfig.SERVER.knowledgeDreamEpiphanyWhenStuck` 为 `true`（默认）且前沿存在已满配可联络规则且其全部提示均已揭示时，梦境直接触发**梦中顿悟**（`Outcome.EPIPHANY`），经 `link()` 产出该想法（来源 `dream:link:<rule>`）。若仅剩已全部掌握的提示，梦境仍可回想旧思路并更新每日额度，不追加副本。
- **绘图台细想（`ponderDetailed` / `Action.PONDER`）**：供单人、白天或无床场景主动深化线索。
  - 当 `!hasOpenIdea()` 时，可免费且无每日次数锁定地将已激活的前沿线索连续深化至最高级；若尚无活跃线索则免费立即补发；活跃线索已达最高级时，当天仍可免费另开 1 条前沿线索（记 `ponder:<player>`）。
  - 当队伍已有开放想法时，每人每日 1 次（`ponder:<player>`），成功推进提示后扣除 `FRConfig.SERVER.knowledgePonderEnergyCost`（默认 `2000`，范围 `0..100000`）个人精力；精力不足返回 `Status.INSUFFICIENT_ENERGY` 且不扣费。
- **队友与居民/难民讨论（`discuss` / `discussDetailed`）**：每人对每个讨论对象每日 1 次（`discuss:<player>:<partner>`）。
  - 联机 `KnowledgeDiscussion.invite` 要求双方在同一维度、相距不超过 8 格；主题可省略（`topic == null` 表示泛化探讨下一步方向），指定主题时仍要求双方都掌握。60 秒内由接收者执行 `/knowledge discuss accept` 确认，双方各自沿自己队伍的前沿推进提示，不复制知识。
  - 城镇模拟居民经 [`C2SCitizenActionPacket`](../../src/main/java/com/teammoeg/frostedheart/content/town/citizen/sync/C2SCitizenActionPacket.java)（`DISCUSS = 3`）、流浪难民经 [`WanderingRefugeeDiscussMessage`](../../src/main/java/com/teammoeg/frostedheart/content/town/network/WanderingRefugeeDiscussMessage.java)（16 格内，寒潮幸存者按学历 2、普通难民按学历 1）接入 `discussDetailed`，幼儿均拒绝讨论。常规状态下学历 0–1 最多推进至 2 级提示、学历 ≥ 2 可推至最高级；队伍无开放想法时放开学历上限，允许任意非幼儿居民/难民兜底推至最高级。

客户端仅看到已揭示文本与只读进度数字，不会下发未发现规则的判定细节。

## 权限桥接与旧研究

`TechnologyAccessResolver` 合并新知识成果和旧研究已完成效果：Design 对应配方，Construction 对应多方块成型，Procedure
对应方块操作。新权限只读取档案中当前可解析、启用的成果；来件、笔记摘要、获得历史和忘记后的引用均不授予权限。Finding
的信息查询同样来自有效成果。

现有 `ResearchResultCatalog` 的成果仍可作为定义后备；同 ID 的新 `ResultDefinition` 优先，明确停用会覆盖后备。旧研究的效果、完成条件和小游戏没有改为新知识前提。

新 Prototype 学会后提高队伍的数值，重复学习只算一次。`TechnologyAccessResolver.projectKnowledge` 把各项相加，放进按队伍缓存的 `KnowledgeProjection`，机器每刻读取只查一次表。旧研究留下的同类数值由 `KnowledgeModifiers` 比较，取较大的一个。已有 `/research result grant`
的旧物理原型制造分支仍独立保留；`/knowledge grant result <id>` 授予知识身份，不制造额外原型物品。

## 生命周期、同步与命令

队伍创建和读取时初始化知识；玩家登录、换队、知识状态变更以及数据包重载后标签最终同步时发送对应队伍的可见状态。队伍成员变化只改变查询归属，不自动复制档案。
`merge` 按知识身份、规则 ID 和实际研究 UUID 合并，重新按当前定义计算有效性，保留超容量内容。

`TeamResearchService.sync(team)` 只把队伍标记为待同步，并丢弃该队伍缓存的权限投影。知识服务的每次提交、旧研究访问效果的授予或重置、换队与
`/reload` 都只做这一标记。`KnowledgeRuntime` 在 `TickEvent.ServerTickEvent` 的 `END` 阶段调用 `TeamResearchService.flush()`
，按接收者的创造模式、信息锁和编辑模式为每个待同步队伍构造对应快照，每种组合本轮最多构造一次，发给已建立网络连接的在线成员；无人在线的队伍只清除标记，不构造快照。某个队伍构造失败只记录错误，不影响其他队伍。
批量学习/删除、联络产出、研究完成和初始知识发放因此各只发送一次快照。

两条路径不等 tick 结束：

- 登录与绘图台 `REFRESH` 调用 `TeamResearchService.send(player, team)`，立即给该玩家发送当前快照；队伍正待同步时，也按接收者模式向其他在线成员发送并清除标记。
- 绘图台其他操作在发送回复前调用 `TeamResearchService.flush(team)`。客户端总是先装入更新后的视图再处理回复，例如 `RETRIEVE` 按
  `retrieved_key` 聚焦新来件。

首次登录的知识初始化与同步在 `PlayerLoggedInEvent` 的 `LOWEST` 优先级执行，晚于 Architectury/FTB Teams 建立玩家队伍；登录只发送这一份知识快照。
`OnDatapackSyncEvent` 携带单个玩家时属于更早的登录阶段，不在此处读取队伍；其玩家参数为空时才标记 `/reload`
后已在线的队伍。更早运行的 `ResearchHooks.ServerReload` 此时标签尚未最终安装，只清除权限投影缓存，不为任何队伍构造快照。新世界中首次进入的玩家因此不需要预先存在队伍或知识存档。

服务端权限投影按队伍缓存：`TechnologyAccessResolver.project(team)`、`projection(teamId)` 及其布尔适配器读取同一份缓存，没有队伍的假玩家和机器共用一份。
缓存项记下构造时的 `KnowledgeState` 实例与 `mutationRevision()`、`TeamResearchData` 实例，以及 `ResearchResultCatalog`、
`KnowledgeDefinitions` 的当前快照，任一不同即重建。因此知识变更（包括 `TeamKnowledgeData` 的旧式直接写方法）、成果目录与知识定义安装不需要另行失效。
旧研究进度没有修订号，由上述同步标记失效；`ResearchHooks.reload`、`FHResearch.reindex`（效果重新声明全局锁定列表）以及 `ServerReload`
末尾（重新核对各队旧研究进度之后）清空全部缓存。队伍待同步期间的读取每次重新计算、不写入缓存，直到 flush，以免缓存同一操作的中途状态，例如可重复研究在授予后立即重置。
快照构造复用这份缓存投影。

服务端 `KnowledgeView`
包含档案、来件、已揭示暗示、实际联络、实际研究和获得经历。未发现规则的全部输入条件不进入快照，只有[编辑模式](workbench.md#编辑模式)的接收者例外。联络记录的 `active` 表示历史绑定是否仍满足当前规则、实际输入与输出是否有效；脉络按当时发生的画，后来忘掉的输入画成「曾经留下的记录」。数据包重载不重新编造历史绑定。

快照的 `capacity` 给出档案与来件的已用条数、上限和配置基础值；`labor_report` 是附上项目与需求标题的研究所日报；进行中启动的计算与实验需求另带
`player_done`、`player_remaining`，写了人力协作的需求带 `labor`（人数、天数、教育等级、物品，以及已投入、仍可推进的人·天和已完成份数）。

可见快照还包含 `projects`：列出当前 access 发现的项目，以及已有历史的项目；active 只表示当前发现或存在 open run，纯历史项目在普通视图隐藏。包含经过组披露裁剪的 sources、access_conditions、groups 与成果说明，供未启动项目展示。它与 `research`
中的实际启动/完成记录分开。项目完成后的多项成果共用一次最终快照，分别保留其学习事件和结果。

研究页、档案和脉络另用下面这些字段，见[研究页](workbench.md#研究页)：

- 图标：想法与成果条目带 `icon`，项目带 `icon`，项目的每个开始条件带 `icon`（它点名的知识、满足它的记录，或观察条件要求的对象）。点名想法或成果的开始条件始终带 `key`，观察条件有记录满足时才带，客户端凭它翻到那条知识；是否满足看 `met`。格式为 `kind`（observation/idea/result/project；触发条件里的物品和方块不是知识，写 item）、`items`（一到两个物品）与成果的 `badge`（成果类型），由 [`KnowledgeIconView`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeIconView.java) 生成。观察条目不带，客户端按所记的东西画。
- 项目的每项 `outputs` 带 `body`、`type`（finding/design/construction/procedure/prototype）、`icon`（物品）与 `known`（队伍已掌握）。`stage_plan` 列出定义里的全部阶段，状态都是 upcoming，只有编号和标题。`creative_projects` 里的项目把每个阶段写全（`planned` 为真）：`objective`、`method`、`conclusion`、`requirements`（另带 `optional`、任务自己的 `method`、证据每条记录的条件 `observed`），借出的 `recipes` 与 `multiblocks`，给出的 `findings`，复审条件 `review_any` / `review_idea` 和通过后转到的 `review_step`。`variants` 每项写要具备的知识 `when`，再写 `skipped`，或只写与原来不同的 `method`、`requirements`、`recipes`。
- 每份研究的 `stage.stages` 按顺序列出全部阶段与状态（done/current/upcoming/skipped），已完成的阶段带 `conclusion`、`objective`、`method` 和交上的证据记录 `records`。进行中的研究和每个项目最近一次完成的研究，已完成的阶段还带 `requirements`：各任务结束时的进度，格式同当前阶段的需求。其余历史研究不带，免得快照过大。
- 进行中的阶段若要先取得其它研究成果，`stage.waiting_for` 列出可完成的研究或可取得的成果。等待期间保留 `stage.stages` 的历史，当前步骤只提示所需研究，取得成果后恢复任务和临时配方。
- 证据需求带 `slot_preview`，按记录位给出 `reason`（filled/none/shared/conflict）、会用上的记录 `record`、不能用的记录 `candidate`，冲突时还有 `kind`、`field`、`operator` 和冲突的位 `other`。`ready` 表示全部记录位都能填上。已完成的证据需求按位给出用上的记录。

成果的详情页、脉络和编辑模式另用下面这些字段：

- 成果条目带 `effect`，即 `ResearchResult.CODEC` 编出的完整效果，[详情页](workbench.md#条目的详情页)据此画出它解锁的内容。定义不在或停用的成果不带。
- `idea_origins`：由行为触发得到的想法各一项，写明 `required` 与 `triggers` 里队伍已有的是哪些知识。存档只记「由行为触发」，这里由 [`IdeaOriginView`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/IdeaOriginView.java) 对照想法的定义推出；一条都对不上时附上定义的触发条件。
- 每个项目带 `openers`：除想法以外引出它的成果与观察。
- 编辑模式的接收者另有 `editing`（真）、`undiscovered`（队伍没有的全部想法与成果，格式同档案条目，没有来源与时间）、`idea_definitions`（每个想法定义的联络、触发、概率、加成、会给出它的实验和它开启的研究），以及下文的 `creative_projects`。这些内容按接收者生成，不算队伍的发现，也不写入存档。

这些字段里的记录都是精简视图：键、类型（block/item/entity）、对象 ID 和群系。已交的证据只保存副本，原记录可能已被丢弃，所以记录内容随快照下发，客户端不靠键查档。

`archive_view` 的 `locked_recipes`
列出队伍仍不能使用的受管配方及解锁条件；只有队伍已发现对应项目时才带知识名，规则见[锁定配方提示](../research/results-and-access.md#locked-access-hints)
。创造模式和编辑模式接收者的 `archive_view` 额外含 `creative_projects`，由 `KnowledgeView.create(service, creative, editing)`
生成：完整项目目录、未裁剪的开始条件、各阶段的完整内容与成果。普通 `projects`
仍保持队伍真实状态；该目录不写入存档。创造模式不改变知识/权限投影，编辑模式的接收者收到两份空投影，也没有 `locked_recipes`，因为[没有锁对他生效](../research/results-and-access.md#edit-mode)。创造模式只在「研究目录」里用它，编辑模式的研究页和脉络也用它。进入总览的新研究页签时 `REFRESH`
重新按服务端当前游戏模式生成视图；同队生存玩家收到的快照不含此目录。退出创造模式时客户端移除入口并关闭预览。

`KnowledgeSnapshotPacket` 将 `KnowledgeSyncSnapshot`（`catalog_revision`、含受管视野的发现投影 `knowledge`、权限投影 `technology`、可见视图
`archive_view` 以及每玩家 `info_lock_mode` / 服务器总开关 `info_locks_enabled`；网络协议版本追加 `:knowledge-views-1`）的 NBT 压缩后按 128 KiB 分片。持久化的队伍状态不进入快照，客户端也不保存它的镜像。客户端收齐一轮后一次替换两份投影、信息锁状态和可见视图；传输期间继续显示上一份完整状态。这样容量配置允许的观察档案不会被普通单包
NBT 大小限制截断。绘图台回复只携带本次操作结果与联络候选，不再次复制整个档案。

行政操作：

```text
/knowledge grant idea|result <定义ID>
/knowledge forget observation|idea|result <记录UUID或定义ID>
/knowledge status observation|idea|result <记录UUID或定义ID>
/knowledge merge <来源队伍UUID>
/knowledge research complete <项目ID> [起源想法ID]
/knowledge info_locks [auto|bypass|enforce] [目标玩家]
/knowledge edit [on|off] [目标玩家]
```

授予、忘记、合并、`info_locks` 与 `edit` 均需要权限等级 2。`edit` 开关札记的[编辑模式](workbench.md#编辑模式)，同时放行这名玩家的全部研究锁，不写开关时切换自己的状态；目标玩家没有 2 级权限时拒绝打开。开关存于 `PERSISTED_NBT_TAG`（键 `frostedresearch:journal_edit_mode`），每次构造快照和判锁都再看一次权限，失去权限的玩家登录时清掉。`info_locks` 持久化于玩家 `PERSISTED_NBT_TAG`（键 `frostedresearch:info_locks_mode`），失去 2 级权限登录时自动回落 `auto`；服务端总开关为 `FRConfig.SERVER.enableKnowledgeInfoLocks`（默认 `true`）。普通成员可用 `/knowledge dream <类型> <身份>` 设置主题，用
`/knowledge discuss invite <玩家> <类型> <身份>` 邀请并通过 `/knowledge discuss accept` 确认。想法与成果按定义 ID
读取，即资源位置，不需要引号，并补全已加载的定义；观察按记录 UUID 读取。项目不是知识身份，不能授予或忘记；要重新开始已完成的项目，
忘记它的一项成果即可。指令生成历史观察由 `Observation` API 明确提供内容和 `command_generated`
来源，不会使用一个缺乏历史内容的裸 UUID 伪造观察。

`research complete` 是权限等级 2 的开发命令，跳过项目需求。它沿用该项目进行中的启动；没有时检查正常 access；纯成果入口无需想法参数，再调用
`startResearch` / `completeResearch`，不会把研究项目当作新的知识元素或直接伪造成果权限。项目已完成且成果都在档案中时提示无法开始。示例操作见
[playthrough.md](playthrough.md)。

## M3-A 实物进度（schema 4）

ResearchHistory.samples 为可选任务回执映射，记录 sample.experiment 与 sample.item；旧 v3 缺席读为空，既有进度不变。
KnowledgeService.sampleTargets(experiment) 只列当前开放且未满足的 sample 任务；submitSample(run, requirement, stack)
检查真实物品和 ResearchSampleBinding 后消耗1件并写回执；重复/错误样品不扣物。finishResearch 继续统一检查所有任务。
`submitSample(run, requirement, deskStack, inventory)` 为绘图台入口增加候选集合：先尝试桌面物品，仅在物品不匹配时继续查找玩家主背包/快捷栏实际堆栈。首次成功、任务已完成或run不可用时立即返回，不继续扣其它物品。原单堆栈接口保留；没有新增存档或网络请求字段。
更改绑定语义、设备生命周期与绘图台操作见[小炉与实物提交](trial-kilns-and-samples.md)。

## 旧研究承接与完成等价查询（M3-B）

0.7 研究系统的存档兼容范围为 0.6 存档。0.7 开发期间的研究数据格式可以随实现调整。

[`LegacyResearchBridge`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/LegacyResearchBridge.java)
仅在当前有效 `legacy_replacement` 存在时接替旧入口。`KnowledgeService.initialize` 在队伍加载、登录和最终数据包
同步时执行 reconcile；没有逐 tick 重试。最终 OnDatapackSyncEvent 全局分支先刷新映射有效性，即使零在线玩家也执行；
ServerStarted 也刷新最终目标，ServerStopped 清理静态缓存。配方可用性改变不需要知识定义 revision 改变。
旧定义 JSON 可以继续保留，桥接不删除定义或旧记录。

- 旧 raw finished=true：使用正常 `KnowledgeService.learn` 和来源 `legacy_research:<旧ID>` 承接两成果，
  不要求旧 effectData 已领取；不会调用 grantEffects 或创建 ResearchHistory。
- 旧研究附送的物品和经验（`EffectItemReward`、`EffectExperience`）完成后没领的，由 `LegacyResearchBridge.handOverGifts` 在 `KnowledgeRuntime.login` 里交给队伍中先登录的人，写入旧效果的领取记录，只给一次。
- 仅有某个 effectData=true：只导入对应成果，不宣告项目完成。
- 未完成但 active=true、committed>0 或有已完成 clue：原材料投入、点数和线索全保留，一次 produce 新想法，
  正常入档失败时保留来件；不折算为实验、样品或新项目完成。
- `TeamResearchData.variants["frostedresearch:legacy_replacements"][<项目ID>]` 保存 imported_results 字符串集合、
  completed_credit 与 partial_idea_granted。成果仅在成功/确实已入档后写回执，取消的成果在下次生命周期重试；
  已导入再主动遗忘不会重新强发。completed_credit 只来自旧 finished，是承接凭据，不能当作实验历史。
- 多项旧研究并入同一项目时，`completed_researches` 按旧 ID 记录完成资格，全部映射均有效且记为完成时才覆盖新项目。每项旧成果仍单独导入，完成其中一项也可取得新项目的想法。此前已有真实完成记录时，新增加的有效映射成果补入该记录，产出或进入来件。已记录的产出遵循正常遗忘规则。

带 completed_credit 的当前有效替换项目可见，`start_status=LEGACY_COMPLETED`、`completion_source=legacy`，
即使没有想法也显示“旧研究承接完成”并免重复启动。已有真实 open run 保留，视图状态为 legacy_superseded；
它不再接受计算、实验、样品或证据提交，也不能伪造完成。原始历史不会删掉。

旧项目的 commitItem、服务端 setCurrentResearch、doResearch、两种 setClueCompleted、checkResearchComplete
统一拒绝正常推进；初始化/重载清除旧当前选择并解除线索订阅，但不清 active/committed/clueData。
显式行政 setResearchFinished 仍保留原语义。

`isPrerequisiteCompleted(team, legacyId)` 判定为旧 raw finished，或当前有效映射的真实 completed run 加该旧项映射的成果
均有效入档。单靠外来两成果只能获得技术权限，不能伪装完成来开旧后继。旧 Research.isUnlocked 和 commitItem
都用这一等价查询；客户端消费服务端 legacy_replacements 中的 effective_completed，不自行推断。
新成果遗忘/学习和真实完成通过 TeamResearchService.sync 使权限与旧父项投影一起刷新；真实旧来源仍独立保留。

移除映射/新包后，旧入口与原进度恢复；回执保留但当前不投影为新完成，不做反向迁移。
`KnowledgeService.merge(TeamDataHolder)` 同时合并知识和这一个回执子键的集合/布尔并集，管理 merge 命令使用此入口。
仅合并 KnowledgeState 的重载不带旧数据，供已有纯知识调用使用。其它 variants 不受回执合并影响。

## 阶段状态与新鲜观察（M4）

ResearchHistory新增stage_state（StageRunState），保存order/current/visits/completed_tasks；旧四类进度maps和samples不变。
KnowledgeState.upgrade对schema4及更早记录补main占位，定义暂缺时延后填任务；read/write不会靠缺内容删进度。
有序多阶段旧存档首次采用首阶段，只有同ID任务保留原进度，不按进度百分比跳过；保存顺序不跟随定义重排。

KnowledgeService统一当前选定任务的计算、证据、实验和样品提交；新recordMinigameWin/recordObservationTask也走同一进度更新。
任务成功同次服务操作记录ready及completion_recipes；`completion_multiblocks` 不另存，由ready和当前定义推出。advanceStage(run,expectedStage)单独手动推进，最后finishResearch产出成果。
临时来源TemporaryResearchSource按project/run/stage归属，与成果/旧来源/其它run取并集，结束只撤自身。

ObservationSessions完成真实采样后，在preview/receive之前调用observeResearchTarget；现场BlockPos或已核验ItemStack只用于本次动作。
试验样品读取既有ResearchSampleBinding；世界试件查询PendingResearchProofs，均核对当前队伍/run/task/experiment。
无需接受或学习观察，重复记录、主动丢弃或来件容量不决定任务成功。详见 [阶段与风道](stages-and-airflow.md)。

旧平铺run改成多阶段时，仅首阶段同ID任务进入活动进度。其余旧计算/证据/实验/样品原值存于可选
stage_state.legacy_progress（LegacyStageProgress），不改写原任务ID，不把它们算成未来阶段的新工作；codec往返保留。
这是schema5引入、schema6沿用的迁移档案字段，不新增TWR定义字段。legacy_superseded既有run及合并承接回执都会清本run的pending proof。

## M6 合并记录排序与备用进度

`ResearchRuns.ORDER` 统一按 `ResearchHistory.time` 升序，再按 UUID 字符串升序；`KnowledgeService.openRun/openRuns`、snapshot、`KnowledgeJournalData`、sampleTargets/observationTargets使用同一规则。显式 merge 仍按 UUID 保存全部不同记录，不重排持久存储、不改 schema 5，不新增持久序号。

`ResearchRuns.completed(state,project)` 要求已有该项目的真实 completed run，且当前项目全部成果为档案中有效已学知识。外来成果即便全部学会也不伪造完成。此时 `projectAccess` 优先 ALREADY_OWNED，其余原有 open run 由统一 `standby`/`runActive` 规则暂停：不能提交任务、推进/完成阶段或获得临时来源。历史数据和已提交进度原样保留；snapshot 状态为 standby，仍包含阶段/进度供历史展示；项目 completed 标志与当前有效完成规则一致，遗忘/失效后不再以历史完成标志盖住恢复的阶段，客户端不将其视为 open 任务。遗忘任一成果或成果定义失效时，同一备用记录和临时来源恢复；恢复定义后若成果又有效，备用进度再次暂停。

研究页只在多份可推进记录时提供本地选择。序号从全部同项目记录的同一排序派生，无 UUID 文案；选择 ID 仅存在客户端，操作仍携带已有 run UUID。缺失/放弃的选择稳定回退到首份，暂时没有可推进记录时保留本地选择以便恢复。放弃只作用于明确选中的 run，不批量清除其它记录。旧 legacy_completed/legacy_superseded 回执仍优先，故意遗忘旧承接成果不重导入。

知识 merge 不搬迁世界设备，不重写未提交样品的 team/run/task/experiment。旧队伍绑定不能当作新队伍实物使用，须重新绑定或制作；已提交到研究历史的进度随 UUID 保留。设备的具体选择和已投料批次见 [控温炉](controlled-furnace.md) 与 [小炉样品](trial-kilns-and-samples.md)。

## 灵感独立状态（schema 6）

KnowledgeState.inspirations()保存独立InspirationState；不添加KnowledgeKey类型。预留/成功/失败/退款与队伍同步、schema和重启恢复契约见[inspiration](inspiration.md)。旧schema缺字段初始化为空，原知识与研究历史保持原义。
