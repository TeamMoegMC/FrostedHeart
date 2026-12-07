# 想法活性保障与梦境/讨论引导强化实施计划

- Time: `2026-12-06 21:25:00 -06:00`
- Authors: 项目所有者提出核心不变量与引导要求；Antigravity（Gemini 4 Neon）核对双仓源码、数据与交互入口并整理实施计划。
- Status: `completed`（2026-12-06 22:16 -06:00 双仓实施完成并通过 35 项真实 Forge 服务端 GameTest；三项旋钮均按项目所有者确认落地）
- Scope: `FrostedHeart` 知识系统（`com.teammoeg.frostedresearch.knowledge`）与城镇居民/难民交互（`com.teammoeg.frostedheart.content.town`），以及配套整合包 `The Winter Rescue` 的知识数据包（`kubejs/data/the_winter_rescue/frostedresearch/knowledge/`）与本地化资源。
- Related: [知识系统设计](../design/knowledge_research.md) · [状态、API 与生命周期](../docs/knowledge/state-and-api.md) · [定义与联络规则](../docs/knowledge/definitions.md) · [知识札记界面](../docs/knowledge/workbench.md) · [个人精力](../docs/research/player-energy.md) · [共享知识与研究员流程](2026-12-05_18-35-15_shared-knowledge-and-researcher-experiments.md)

## Goal

在**完全没有城镇研究所**（包括 Day 0 开荒、单人白天、无床、无队友）以及后期知识库膨胀的任意情况下，每时每刻严格维持以下**想法活性不变量（Liveness Invariant）**：

> 只要当前数据包中仍存在该队伍未完成、且前置非观察知识已就绪的新研究/新想法（即「可达前沿」非空），在任意时刻都必须成立：
> 1. 队伍至少有 **1 个可推进的开放想法/研究**；
> 2. 若上述数量为 0，则队伍「随想」中**立刻存在至少 1 条仍有效（未解决）的新想法获取提示**。

同时全面加强**梦境、讨论（含居民/难民交互与单人绘图台细想）和随想界面**，让玩家始终能够通过主动思考将模糊线索逐级推进至明确解法，绝不出现“卡想法、干等天黑、或翻 Wiki”的真空期。

## Verified Current State

2026-12-06 核对 `FrostedHeart` 源码与 `TWR-1.20-Dev/.minecraft` 正式包 18 项知识内容，确认当前存在 6 个直接破坏不变量的现状：

1. **空档案与 `findFirst()` 死锁**（`KnowledgeService.java:1195-1200`）
   - TWR 当前未配置 `initial/` 初始知识，新队伍档案为空；此时 `dream()` 选出的 `topic == null`，直接返回 `NOT_FOUND`。
   - 玩家未显式设置睡前主题时，`dream()` 固定取 `state.archive().entries().keySet().stream().filter(...).findFirst()`。一旦档案第一条旧观察对应的提示给完，后续每一晚睡眠都重复落到这条死条目上（回想旧思路、烧掉每日额度），永远不会切到其他知识。
2. **联想匹配面过窄，漏掉前置成果与纯行为想法**（`KnowledgeService.java:1170-1193`、`IdeaDefinition.java`）
   - `associate()` 仅筛选 `inputs` 槽位直接命中 `topic` 的 `LinkRule`，既不检查 `required_knowledge` / `optional_knowledge` / 所属项目 `access` 关联，也不按“已命中槽位数”排序，只按规则 ID 字典序取第一条。
   - 例如 TWR 的 `links/fluid_transport.json` 三个槽位均为物品观察，`bronze_cogwheel_design` 仅写在 `projects/fluid_transport.json` 的 `start_all` 中；选齿轮设计做梦或讨论无法命中流体运输。
   - `IdeaDefinition` 当前没有 `hints` 字段。TWR 中 `ideas/generator_t1.json` 无对应 `LinkRule`（仅由获得铜锭触发），`links/material_mixing.json` 的 `hints` 为空数组，其余 16 条 `LinkRule` 均只有 **1 级单条提示**，没有递进层次。
3. **随想不区分“活跃线索”与“已过时历史”**（`KnowledgeView.java:82-92`、`KnowledgeJournalData.java:262-267`、`KnowledgeLayer.java:527-533`）
   - 视图层仅平铺所有已揭示文本，无法判断某条提示对应的想法是否早已学会，也无法告诉玩家当前是否处于“无开放想法”状态或已有几项相关观察。
4. **单人模式下「讨论」完全不可用**（`KnowledgeDiscussion.java`、`CitizenMenuClient.java`、`C2SCitizenActionPacket.java`、`WanderingRefugeeClientHelper.java`）
   - 全代码库中仅双人联机的 `KnowledgeDiscussion.accept()` 调用 `KnowledgeService.discuss()`；城镇模拟居民与流浪难民的交互菜单均未接入讨论动作。
5. **白天存在无解空窗**（`KnowledgeRuntime.java:83-92`）
   - 梦境仅在 `SleepFinishedTimeEvent` 触发。若玩家在白天刚完成手里最后一个研究，身边无队友且天未黑，会出现长时间“0 开放想法 + 0 有效新提示”的空窗。
6. **研究所兜底随机抽样易撞空**（`KnowledgeService.java:1142-1149`）
   - 研究所无满配可联络规则时，仅从全档案随机抽取最多 8 条尝试 `associate()`，档案条目增多后极易全抽到旧条目并返回 `NOTHING`。

## Decisions

### 1. 核心不变量的精确判定口径

新增纯服务层模块 `KnowledgeGuidance`（位于 `com.teammoeg.frostedresearch.knowledge`，不引用城镇类型），对外提供统一的判定与前沿计算：

- **可推进的开放想法/研究（`hasOpenIdea(service)`）**：满足以下任一条件即为 `true`：
  1. 存在至少 1 条处于活跃状态（`service.runActive(run)`）的未完成研究启动记录；
  2. 存在至少 1 个启用、拥有需求或阶段、且尚未完成（非 `ResearchRuns.completed` 且非 `legacyCompleted`）的项目，满足以下之一：
     - `service.projectAccess(projectId).startStatus() == LEARNABLE`（既包含已掌握想法的普通项目，也兼容如 `transmission_machinery` 这样由成果直接开放的项目）；
     - 该项目仅因缺少某项已位于 `state.inbox()` 且当前 `learnStatus == LEARNABLE` 的想法/观察而未 `LEARNABLE`（玩家只需在来件区记入档案即可开启）。
  - **关键边界**：若玩家提前通过低概率事件获得了某个想法（例如 T0 打水获得 `fluid_transport` 想法），但其项目 `start_all` 还缺未解锁的成果前置（`bronze_cogwheel_design`），此时该项目 `startStatus != LEARNABLE`，**不计入**“可推进的开放想法”，避免阻碍 T0/T1 正常主线的提示发放。
- **有效活跃提示（`hasActiveHint(service)`）**：
  - `state.hints()` 中存在至少 1 条非空提示记录，其指向的目标想法 `targetIdea` 满足：**尚未进入档案**（也不在可立即学习的来件中），且该目标想法仍位于当前**可达前沿**（关联项目未全部完成、定义启用）。
- **活性不变量**：
  - 当且仅当 `reachableFrontier(service)` 非空时，系统必须保证 `hasOpenIdea(service) || hasActiveHint(service)` 恒成立。

### 2. 统一提示源标识与零 Schema 迁移

- 保持 `KnowledgeState.SCHEMA_VERSION = 5` 与现有 `Map<ResourceLocation, List<String>> hints` 持久化结构不变，旧存档零破坏无缝升级。
- 为 `IdeaDefinition` 增加严格可选字段 `hints: List<String>`（默认 `List.of()`），用于纯行为想法（如 `generator_t1`）或未单独写 `LinkRule` 提示的想法。
- **防命名冲突约定**：TWR 中 `ideas/X.json` 与 `links/X.json` 共享同一个 `ResourceLocation`（如 `the_winter_rescue:fluid_transport`）。因此：
  - `LinkRule` 的提示键继续使用原 `<ruleId>`；
  - `IdeaDefinition` 级提示键使用确定性前缀 `new ResourceLocation(ideaId.getNamespace(), "idea_hint/" + ideaId.getPath())`（由 `KnowledgeGuidance.ideaHintKey(ResourceLocation)` 生成与反解）；
  - 在 `KnowledgeDefinitions.validate` 中禁止普通 `LinkRule` 路径以 `idea_hint/` 开头。
- 扩展 `KnowledgeState.reconcileHints(rules, ideas)`，在读档与重载时同步校对两类提示源的翻译键迁移与去重。

### 3. 「可达前沿（Reachable Frontier）」筛选与排序

前沿候选由两类来源合并构成：
1. **联络规则候选（`LinkRule`）**：目标 `idea` 启用、不在档案/来件、关联项目未全完成、存在可用提示文案（优先 `rule.hints()`，为空时回退 `idea.hints()`）。
   - **非观察前置可达判定**（防止跨时代剧透）：
     - `rule.requiredKnowledge().orElse(idea.acquisition().required())` 中所有 `kind != OBSERVATION` 的条件已在活跃档案中满足；
     - `rule.inputs()` 中所有 `kind != OBSERVATION` 的槽位已在活跃档案中满足；
     - 若该 `idea` 关联了项目，至少存在 1 个未完成项目，其 `access.start_all` 中除本 `idea` 与 `OBSERVATION` 外的所有 `IDEA`/`RESULT` 条件已在活跃档案中满足（例如阻止 T0 阶段提前提示需要齿轮设计的 `fluid_transport`）。
2. **行为想法候选（`IdeaDefinition`）**：启用、不在档案/来件、关联项目未全完成、`!idea.acquisition().triggers().isEmpty()` 且 `!idea.hints().isEmpty()`；所有非观察前置（`acquisition.required` 及至少 1 个未完成项目的非观察 `start_all`）已满足。

**单次扫描与确定性排序**（计算前只扫描一次活跃档案，不在循环里重复 `query()`）：
1. 仍有未揭示的下一级提示（`revealedCount < totalHints`）优先；
2. 若调用方传入偏好 `topic`：与 `topic` 关联的候选优先（命中 `inputs`、`required_knowledge`、`optional_knowledge`、`acquisition.required/optional`，或同属 `topic` 所触发/参与项目的关联规则）；
3. **连贯深化优先**：当某前沿候选已经揭示了低级提示（`revealedCount > 0`）且未到顶，优先将其深化到下一级（1 → 2 → 3 级），避免在「随想」中同时铺开过多零散的 1 级模糊提示；
4. **满配可联络优先**：`LinkRule` 的全部输入槽已在活跃档案中找到合法绑定（玩家只差摆上桌面）；
5. **接近度优先**：已披露项目的想法优先；随后缺失槽位数 `missingSlots` 越少越优先（只差 1 个观察 > 差 2 个）；同缺失数时命中比例更高优先；
6. **基础层级优先**：非观察前置数更少（更贴近当前时代根部）优先；
7. 字典序（`sourceKey.toString()`）兜底，保证 100% 确定性。

### 4. 第一道防线：零空窗自动兜底（`ensureGuidance()`）

在 `KnowledgeService` 中增加幂等方法 `boolean ensureGuidance()`，**绝不每 tick 轮询**，仅在确定的状态转移点调用：
- `initialize()` 末尾（覆盖新建队伍、读档、登录、`/reload` 重载）；
- `finishResearch()`、`completeResearch()`、`abandonResearch()` 末尾；
- `learn()` 末尾（当学习成果使某进行中/开放项目关闭，或外部学完最后一个开放项时）；
- `forget()` 与 `merge()` 末尾；
- `KnowledgeWorkbenchActionPacket.Action.REFRESH`（打开绘图台时兜底一次，兼顾存量存档首次升级）。

执行规则：
1. 若 `KnowledgeDefinitions.current().revision() == 0`、`hasOpenIdea()` 为真、或 `hasActiveHint()` 为真，立即返回 `false`（快速路径）；
2. 否则从 `reachableFrontier(null)` 选取第 1 名，调用 `revealNextHint(candidate)` 写入其第 1 级提示进 `state.hints`（**不占用梦境/讨论/细想的每日额度**），触发 `notifyChanged()` 并返回 `true`。
3. 客户端收到新活跃线索且队伍无开放想法时，在知识札记「随想」书签亮起活跃计数角标；完成研究触发兜底时，操作回复附带提示文案（如「手头的研究暂告一段落，札记「随想」中记下了一个新方向」）。

### 5. 第二道防线：加强梦境、讨论与绘图台细想

三套主动入口共享 `KnowledgeGuidance.advance(service, topic, day, opportunity, options)`：

| 入口 | 适用场景 | 触发方式与成本 | 提示推进能力 |
|---|---|---|---|
| **梦境（Dream）** | 任意阶段，每日睡满 100 tick | `SleepFinishedTimeEvent`，每人每日 1 次（`dream:<player>`） | 优先围绕 `dreamTopic`（空档/未选/已耗尽时自动回退全队最高优先级前沿，彻底修掉 `findFirst()` 死循环）；推进下一级提示。**空窗顿悟**：当 `hasOpenIdea() == false`、前沿存在已满配可联络规则且其全部提示均已揭示时，直接通过 `link()` 梦中顿悟产出该想法（通过 `FHConfig.SERVER` 布尔开关控制，默认开启）。聊天消息直接告知具体进展（新线索 / 线索深化 / 梦中顿悟）。 |
| **绘图台细想（Ponder）** | 单人、白天、无床无镇时的即时救场 | 绘图台「随想」页或档案「细想一会儿」按钮（新增 `Action.PONDER`）；复用 `PlayerEnergy` | 正常有开放想法时：每人每日 1 次（`ponder:<player>`），消耗 `2,000` 精力；**当 `hasOpenIdea() == false` 且存在可深化的活跃线索时，允许将当前线索深化至最高级，且精力消耗降为 `0`（或极低保底，确保精力为 0 时绝不锁死）**，每日最多额外深化 2 次（防止瞬间一键全剧透，又保证白天就能把 1 级推到 3 级明牌）。 |
| **居民/难民讨论（Discuss）** | 野外偶遇难民或已建基础茅屋（**无需研究所！**） | 模拟居民菜单新增 `C2SCitizenActionPacket.DISCUSS = 3`；流浪难民对话新增 `WanderingRefugeeDiscussMessage`；幼儿禁用 | 复用现有 `KnowledgeService.discuss(player, partnerUuid, topic, day)`（每人对每名居民/难民每日 1 次，`topic` 默认取玩家当前 `dreamTopic`，可为空自动走前沿）。学历 0–1 常规推进至 2 级（空窗期允许推至 3 级兜底）；学历 ≥ 2 可直推至 3 级明牌提示。聊天气泡以 `<居民姓名>` 语气呈现并自动同步进「随想」。 |
| **联机队友讨论** | 多人同队或跨队 | `KnowledgeDiscussion.invite/accept` | 放宽限制：支持“无固定主题，直接探讨下一步”（`topic == null`），各自沿自己队伍的前沿推进 1 级提示，不再因选错条目轻易返回 `NO_HINT`。 |
| **研究所联想（附带统一）** | 已建研究所的中后期 | `KnowledgeService.instituteAssociation` | 满配直出新想法逻辑保持不变；无满配时，把原“随机抽 8 条旧档案试提示”替换为调用 `KnowledgeGuidance.advance(..., "institute")`，消除后期档案膨胀后研究所空转 `NOTHING`。 |

### 6. 「随想」视图与界面优化

不改变存档结构，仅扩展同步快照 `KnowledgeView` 中 `hints` 条目的只读派生字段：
- `source`（提示源 ID）、`text`、`level`（1-based）、`max_level`；
- `active`（目标想法尚未入档且关联项目未全完成）；
- `matched_slots`、`total_slots`（仅 `LinkRule` 提供进度数字，例如「相关记录 2/3」，**严守设计文档红线：绝不向客户端下发未发现规则的具体槽位条件**）；
- 快照顶层新增 `guidance` 小复合标签：`has_open_idea`、`can_ponder`、`ponder_cost`。

客户端 [KnowledgeJournalData.java](file:///Users/wyc/Development/FrostedHeart/src/main/java/com/teammoeg/frostedresearch/knowledge/client/KnowledgeJournalData.java) 与 [KnowledgeLayer.java](file:///Users/wyc/Development/FrostedHeart/src/main/java/com/teammoeg/frostedresearch/knowledge/client/KnowledgeLayer.java)：
- 「随想」书签的未读/待办角标仅统计 `active == true` 的线索数（同源多级提示合并为 1 张线索卡，展开显示各级渐进提示，最新一级置顶高亮）；
- 左侧列表分为「当前线索」与折叠的「已印证随想」两组；
- 右侧「随想」阅读页底部放置「细想深化」主按钮（发 `Action.PONDER`，悬停说明精力消耗或免费救场状态），并在有 `matched_slots/total_slots` 时显示进度徽章。

### 7. 重载与构建期「活性静态校验」

为防止后续扩充到 80–150 个想法时遗漏提示或写断前置链，新增 `KnowledgeLivenessValidator`：
- 静态检查 1：每个启用的 `IdeaDefinition` 至少有 1 条获取途径（`LinkRule` 或 `acquisition.triggers` 或 `experiment_review.failure_idea` 或 `initial`），且至少存在 1 条非空提示（来自指向它的 `LinkRule.hints()` 或自身 `IdeaDefinition.hints()`）；
- 静态检查 2：从 `initialKnowledge` 出发做不动点可达性模拟（假设所有观察与行为均可达成，仅追踪 `Idea`/`Result` 依赖边），验证所有启用想法与项目均可达，且不存在无任何提示覆盖的前沿断点；
- 在常规 `KnowledgeDefinitions.reload` 中记录清晰日志警告（不粗暴拒绝最小的测试/示例数据包）；在专用 GameTest 与数据包校验命令中作为**强断言**对正式包 `TWR` 执行零错误验收。

## Steps

### Phase 1：核心前沿引擎与不变量兜底（`FrostedHeart` 服务端）

1. **定义与状态小扩展**
   - [IdeaDefinition.java](file:///Users/wyc/Development/FrostedHeart/src/main/java/com/teammoeg/frostedresearch/knowledge/definition/IdeaDefinition.java)：增加可选 `List<String> hints`（默认空，保留旧构造器兼容）。
   - [KnowledgeDefinitions.java](file:///Users/wyc/Development/FrostedHeart/src/main/java/com/teammoeg/frostedresearch/knowledge/definition/KnowledgeDefinitions.java)：校验普通 `LinkRule` ID 不占用 `idea_hint/` 前缀；提供按 `output` 索引规则的只读缓存（随快照一次构建，避免重复遍历）。
   - [KnowledgeState.java](file:///Users/wyc/Development/FrostedHeart/src/main/java/com/teammoeg/frostedresearch/knowledge/state/KnowledgeState.java)：扩展 `reconcileHints(rules, ideas)` 兼容 `idea_hint/` 键。
2. **实现 `KnowledgeGuidance`**
   - 新建 `com.teammoeg.frostedresearch.knowledge.KnowledgeGuidance`：实现 `hasOpenIdea`、`hasActiveHint`、`reachableFrontier`、`ensureGuidance`、`advance`、`ideaHintKey` 与 `HintMeta`。
   - 接入 `KnowledgeService` 状态转移点：`initialize`、`finishResearch`、`completeResearch`、`abandonResearch`、`learn`、`forget`、`merge`，以及 `dream`、`discuss`、`ponder`、`instituteAssociation`。
   - 在 `KnowledgeRuntime.slept` 中根据梦境结果发送更明确的玩家反馈（新提示 / 深化提示 / 梦中顿悟），并保留 `SleepFinishedTimeEvent` 每日结算语义。
   - 在 `FHConfig.SERVER` 注册少量可调参数（如 `ponderEnergyCost = 2000`、`dreamEpiphanyWhenStuck = true`）。
3. **接入 `Action.PONDER` 与放宽 `KnowledgeDiscussion`**
   - [KnowledgeWorkbenchActionPacket.java](file:///Users/wyc/Development/FrostedHeart/src/main/java/com/teammoeg/frostedresearch/knowledge/network/KnowledgeWorkbenchActionPacket.java)：新增 `Action.PONDER`（校验精力并通过 `PlayerEnergy#spend` 在成功推进提示后扣费；`REFRESH` 时复核 `ensureGuidance()`）。
   - [KnowledgeDiscussion.java](file:///Users/wyc/Development/FrostedHeart/src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeDiscussion.java)：支持可选主题（允许 `null` 表示通用探讨），按前沿规则分别推进双方提示。

### Phase 2：居民与难民讨论接入（`FrostedHeart` 城镇侧）

4. **模拟居民讨论**
   - [C2SCitizenActionPacket.java](file:///Users/wyc/Development/FrostedHeart/src/main/java/com/teammoeg/frostedheart/content/town/citizen/sync/C2SCitizenActionPacket.java)：新增 `public static final byte DISCUSS = 3` 与 `handleDiscuss(...)`，解析居民身份与学历后调用 `KnowledgeService.discuss(...)`，发送带居民姓名的对话反馈并刷新队伍快照。
   - [CitizenMenuClient.java](file:///Users/wyc/Development/FrostedHeart/src/main/java/com/teammoeg/frostedheart/content/town/citizen/client/CitizenMenuClient.java)：在交互叠层新增「探讨思路」按钮。
5. **流浪难民讨论**
   - 新增轻量 `WanderingRefugeeDiscussMessage`（模仿 `WanderingRefugeeOpenTradeGUIMessage`，校验距离 ≤ 8 格与非幼儿），服务端调用 `KnowledgeService.discuss(...)` 并给出对话反馈；在 [WanderingRefugeeClientHelper.java](file:///Users/wyc/Development/FrostedHeart/src/main/java/com/teammoeg/frostedheart/content/town/resident/WanderingRefugeeClientHelper.java) 注册对应按钮（幼儿禁用）。

### Phase 3：「随想」视图与界面升级（`FrostedHeart` 客户端）

6. **快照与客户端模型**
   - [KnowledgeView.java](file:///Users/wyc/Development/FrostedHeart/src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeView.java)：为 `hints` 补充 `active`、`max_level`、`matched_slots`、`total_slots`，并写入顶层 `guidance` 摘要。
   - [KnowledgeJournalData.java](file:///Users/wyc/Development/FrostedHeart/src/main/java/com/teammoeg/frostedresearch/knowledge/client/KnowledgeJournalData.java)：将 `List<Component> hints` 升级为结构化 `HintGroup` 列表（按 `source` 合并同源多级提示，分活跃与已印证两区）。
   - [KnowledgeLayer.java](file:///Users/wyc/Development/FrostedHeart/src/main/java/com/teammoeg/frostedresearch/knowledge/client/KnowledgeLayer.java)：「随想」书签角标改计活跃线索数；列表分区展示；阅读页接入「细想深化」按钮（`Action.PONDER`）与进度显示；`Mode.THINK` 页补充即时「细想」与更清晰的睡前主题反馈。
   - 更新 `FrostedHeart` 模组中英文语言文件（新增按钮、提示反馈、居民讨论回复文案）。

### Phase 4：配套整合包 `TWR` 数据补齐与分级提示

7. **补全 18 项正式内容的递进提示与漏项**（仓库：`TWR-1.20-Dev/.minecraft`）
   - `kubejs/data/the_winter_rescue/frostedresearch/knowledge/ideas/generator_t1.json`：补充 2–3 级 `hints`（解决无 `LinkRule` 的纯行为想法无提示缺口）。
   - `kubejs/data/the_winter_rescue/frostedresearch/knowledge/links/material_mixing.json`：补齐缺失的 `hints`（当前为 `0` 条）。
   - 其余 16 条 `links/*.json`：统一扩充为 **2–3 级递进提示**（1 级方向感 → 2 级观察对象/行为指向 → 3 级明确联络组合或触发操作），并确保 `required_knowledge` 与所属项目 `start_all` 一致不串阶。
   - 同步补充 `kubejs/assets/kubejs/lang/zh_cn.json` 与 `en_us.json` 的全部新翻译键。

### Phase 5：活性校验器与回归测试

8. **静态校验与真实 Forge GameTest**
   - 新增 `KnowledgeLivenessValidator` 与 `src/gametest/java/com/teammoeg/frostedresearch/knowledge/KnowledgeGuidanceGameTests.java`。
   - 单独维护两仓变更记录、同步文档并追加开发日记。

## Validation

验证分三层执行，均使用真实 Forge 服务端与客户端（不使用已移除的 JUnit）：

1. **服务端 GameTest（`KnowledgeGuidanceGameTests`）**
   - **Day 0 空档案不变量**：新队伍初始化后无任何观察/想法，立即断言 `hasOpenIdea() == false && hasActiveHint() == true`，且该提示属于 T0 无前置前沿（不泄露 T2 `fluid_transport` 等高阶项目）。
   - **研究完成零空窗过渡**：从 `earthen_smelter` 启动到 `finishResearch()` 完成后只剩 0 开放想法的瞬间，断言自动补发下一条可达前沿的 1 级提示；随后获得 `iron_smelting` 想法时旧活跃提示自动转为已印证。
   - **跨前置想法不误判**：提前授予 `fluid_transport` 想法但未学 `bronze_cogwheel_design` 时，断言 `hasOpenIdea() == false` 仍触发 T0/T1 主线提示。
   - **梦境修复与递进**：连续多天睡眠（含空档案、未设 `dreamTopic`、设为已耗尽旧条目三种情况），断言不再卡死在 `findFirst()`；连续推进 1 → 2 → 3 级提示；满配且零开放想法时验证梦中顿悟产出想法。
   - **绘图台细想与精力边界**：验证正常扣费、精力为 0 且零开放想法时的免费/低耗救场、每日次数上限。
   - **居民/难民讨论**：模拟 `C2SCitizenActionPacket.DISCUSS` 与流浪难民讨论，验证幼儿拒绝、超距拒绝、每人每居民每日 1 次限制、低学历 vs 高学历推进深度。
   - **研究所联想接管**：大档案（含 50 条已耗尽旧观察）下调用 `instituteAssociation`，断言不再随机撞空返回 `NOTHING`。
   - **旧档与重启恢复**：验证 `SCHEMA_VERSION = 5` 旧档读入、`idea_hint/` 键持久化、独立进程重启后活跃/已印证状态和每日额度完整保留。
   - **正式包全量活性断言**：加载 `TWR` 真实 18 项数据包运行 `KnowledgeLivenessValidator`，断言 0 缺提示、0 不可达节点、模拟单人无研究所从 Day 0 推进至全部 18 项完成期间每一步不变量均成立。
2. **双仓验证**
   - `FrostedHeart` 仓库运行现有知识 GameTest 集合与新增 `KnowledgeGuidanceGameTests`；
   - `TWR-1.20-Dev/.minecraft` 仓库运行数据包重载校验与语言键完整性检查，并在实机客户端检查「随想」分区列表、角标计数、绘图台「细想深化」按钮及居民/难民「探讨思路」交互。

## Documentation Impact

实施完成后需同步更新以下文档并记录开发日记：
- [docs/knowledge/state-and-api.md](../docs/knowledge/state-and-api.md)：更新「梦境、讨论与暗示」「研究所人力」与不变量兜底说明；
- [docs/knowledge/definitions.md](../docs/knowledge/definitions.md)：补充 `IdeaDefinition.hints` 字段与 `idea_hint/` 命名边界；
- [docs/knowledge/workbench.md](../docs/knowledge/workbench.md)：更新「随想」分区展示与「细想深化」操作；
- [docs/research/player-energy.md](../docs/research/player-energy.md)：补充绘图台细想的精力消耗与零精力救场规则；
- [diary/](../diary/)：按规范追加带实测结果的开发日记条目。

## Open Questions

实施前提出的三项轻量旋钮均已由项目所有者确认并落地：
1. **梦中顿悟开关** → 已确认采用直接梦中顿悟（`FRConfig.SERVER.knowledgeDreamEpiphanyWhenStuck = true`）。
2. **绘图台细想的救场频率** → 已确认空窗期允许同一游戏日免费连续深化当前活跃线索至最高级。
3. **流浪难民/普通居民讨论的提示上限** → 已确认常规状态学历 0–1 推至 2 级、学历 ≥ 2 推至 3 级，无开放想法空窗期放开至最高级兜底。

## Outcome

- **实现完成**（2026-12-06）：跨 `FrostedHeart` 与 `TWR-1.20-Dev/.minecraft` 双仓完成全部 5 个阶段，详见开发日记 [想法活性保障与梦境/讨论引导强化](../diary/2026-12-06_22-16-00_knowledge-idea-liveness-and-guidance.md)。
- **与原计划的细节微调**：
  - 服务端配置键命名为 `FRConfig.SERVER.knowledgePonderEnergyCost`（默认 `2000`）与 `FRConfig.SERVER.knowledgeDreamEpiphanyWhenStuck`（默认 `true`），与现有 `knowledge*` 配置命名一致。
  - `WanderingRefugeeDiscussMessage` 交互距离沿用现有难民招募距离上限 `16.0` 格；寒潮幸存者按学历 2、普通流浪难民按学历 1 参与讨论。
  - `KnowledgeView` 根部 `guidance` 写入 `has_open_idea` 与 `ponder_cost`（客户端由活跃线索与 `has_open_idea` 直接判定是否可免费连续深化）。
  - 行为想法候选 `Candidate.missingSlots()` 在 `totalSlots <= 0` 时按 `fullyLinkable ? 0 : 1` 计算，避免 Day 0 零槽位行为想法（`idea_hint/generator_t1`）压过 1 槽联络入门线（`earthen_smelting`）。
  - 配套整合包 18 项知识的翻译键位于 `kubejs/assets/frostedresearch/lang/{zh_cn,en_us}.json`（而非原计划误写的 `kubejs/assets/kubejs/lang/`）。
- **验证结果**：真实 Forge GameTest 服务端执行 `frostedresearch_guidance` 及回归套件（含 `frostedresearch_knowledge_login`、`frostedresearch_energy`、`frostedresearch_m2`、`frostedresearch_locked_hints`、`frostedheart_institute`），**35/35 通过**，其中 `realTwrDatapackPassesLivenessAndDayZeroInvariant` 直接加载正式包 18 项 JSON 验证静态活性零警告与 Day 0 首条提示排序。客户端手账界面与居民/难民对话按钮已编译通过并核对快照字段，尚未做实机渲染截图验收。
- **已更新文档**：[state-and-api.md](../docs/knowledge/state-and-api.md)、[definitions.md](../docs/knowledge/definitions.md)、[workbench.md](../docs/knowledge/workbench.md)、[player-energy.md](../docs/research/player-energy.md)、[src/gametest/README.md](../src/gametest/README.md)。
