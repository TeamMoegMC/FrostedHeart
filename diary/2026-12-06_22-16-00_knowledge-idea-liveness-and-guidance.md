# 想法活性保障与梦境/讨论引导强化

- 时间｜2026-12-06 22:16:00 -06:00
- 作者｜Antigravity（Gemini 4 Neon），实施与服务端 GameTest 验证；核心不变量与三项设计旋钮由项目所有者确定
- 状态｜已实施，未提交（双仓均未提交）
- 范围｜`FrostedHeart` 知识系统与城镇居民/难民交互、配套整合包 `TWR-1.20-Dev/.minecraft` 18 项知识数据包与本地化。计划见[想法活性保障与梦境/讨论引导强化实施计划](../plans/2026-12-06_21-25-00_knowledge-idea-liveness-and-guidance.md)。

## 实现与取舍

### 1. `FrostedHeart` 核心引擎与不变量兜底

- **统一前沿引导引擎 `KnowledgeGuidance`**：
  - 精确定义 `hasOpenIdea(service)`（存在活跃未完成研究，或存在 `startStatus == LEARNABLE` / 仅缺可立即学习来件的未完成启用项目；提前拿到高阶想法但仍缺未解锁前置成果时不计入）与 `hasActiveHint(service)`（存在未入档且仍在可达前沿的提示）。
  - 仅在确定状态转移点触发幂等 `ensureGuidance()`：`initialize`、`learn`、`forget`、`deleteInbox`、`merge`、`abandonResearch`、`completeResearch`（批量操作经 `deferGuidance` 合并在末尾执行一次）与绘图台 `Action.REFRESH`，**不做每 tick 轮询**，自动补发第 1 级提示且不占用每日额度。
  - `reachableFrontier` 合并 `LinkRule` 与带行为触发器的 `IdeaDefinition`，检查规则 `required_knowledge`、想法 `acquisition.required`、非观察输入槽以及关联未完成项目 `start_all` 中的非观察条件，防止 Day 0 跨时代剧透（例如未学 `bronze_cogwheel_design` 前不提示 `fluid_transport` 或 `mechanical_saw`）。
  - `Candidate.missingSlots()` 在 `totalSlots <= 0`（纯行为想法）时按 `fullyLinkable ? 0 : 1` 计，避免 0 槽纯行为想法 `idea_hint/generator_t1` 在 Day 0 压过 1 槽联络入门线 `earthen_smelting`。
- **零 Schema 迁移的提示键隔离**：
  - 维持 `KnowledgeState.SCHEMA_VERSION = 5`，在 `IdeaDefinition` 增加严格可选 `List<String> hints`（保留旧构造器兼容）。
  - 想法级提示以 `idea_hint/<path>` 前缀写入 `state.hints`，`KnowledgeDefinitions` 校验拒绝普通 `LinkRule` 使用该前缀，并预建 `linksByOutput` 与 `projectsByIdea` 只读索引；`KnowledgeState.reconcileHints(rules, ideas)` 同步校对两类提示的翻译键迁移。
- **梦境、细想、讨论与研究所统一**：
  - **梦境（`dreamDetailed` / `KnowledgeRuntime.slept`）**：修复空档案返回 `NOT_FOUND` 与未选主题卡死 `findFirst()` 的缺陷；当 `!hasOpenIdea()`、`FRConfig.SERVER.knowledgeDreamEpiphanyWhenStuck` 为真（默认）且满配规则提示穷尽时，直接梦中顿悟产出想法（`Outcome.EPIPHANY`），并发送区分新线索/深化/顿悟的聊天反馈。
  - **绘图台细想（`ponderDetailed` / `Action.PONDER`）**：无开放想法时免费连续深化当前活跃线索至最高级（不锁每日额度，精力为 0 亦不锁死）；常规状态每人每日 1 次，成功推进后经 `PlayerEnergy.spend` 扣除 `FRConfig.SERVER.knowledgePonderEnergyCost`（默认 `2000`）。
  - **队友与居民/难民讨论（`discussDetailed`）**：`KnowledgeDiscussion` 支持省略主题（`topic == null`）泛化探讨；城镇模拟居民新增 `C2SCitizenActionPacket.DISCUSS = 3`、`CitizenContainer.residentAt`、`TownSimData.residentAt` 与 `CitizenMenuClient`「探讨思路」按钮；流浪难民新增 `WanderingRefugeeDiscussMessage`（已注册至 `FHNetwork`）与 `WanderingRefugeeClientHelper` 按钮（幼儿禁用，16 格内有效；寒潮幸存者按学历 2、普通难民按学历 1）。常规状态学历 0–1 推至 2 级、学历 ≥ 2 推至最高级，空窗期放开兜底。
  - **研究所联想（`instituteAssociation`）**：无满配可联络规则时，将原“随机抽 8 条旧档案试提示”替换为 `KnowledgeGuidance.advance(..., "institute")`，日报 `subject` 仅返回已知档案条目，不提前剧透未发现想法。
- **「随想」快照与界面升级**：
  - `KnowledgeView` 为每条提示补充只读 `active`、`max_level`、`matched_slots`、`total_slots` 并在根部写入 `guidance`（`has_open_idea`、`ponder_cost`），不下发未发现规则槽位条件。
  - `KnowledgeJournalData` 新增按源聚合的 `HintGroup`（活跃在前、已印证在后，保留旧 `hints` 兼容）；`KnowledgeLayer` 改「随想」角标仅计活跃线索数，展示层级与相关记录进度，并在「随想」与「细想一会儿」接入「细想深化」按钮。
- **静态活性校验器 `KnowledgeLivenessValidator`**：
  - 重载时以非阻断警告检查每个启用且非纯旧档桥接的想法是否具备获取途径与至少一条提示，并从 `initialKnowledge` 做非观察前置可达性不动点模拟。

### 2. `TWR-1.20-Dev/.minecraft` 正式数据包与语言

- 为全部 17 条 `kubejs/data/the_winter_rescue/frostedresearch/knowledge/links/*.json`（含原为空数组的 `material_mixing.json`）补全 3 级递进提示，同时完整保留全部既有 1 级翻译键以兼容旧档。
- 为纯行为想法 `kubejs/data/the_winter_rescue/frostedresearch/knowledge/ideas/generator_t1.json` 新增 3 级 `hints`。
- 在 `kubejs/assets/frostedresearch/lang/{zh_cn,en_us}.json` 补齐全部新增中英文翻译键并通过 JSON 解析校验。

## 验证

- **编译与真实 Forge 服务端 GameTest**（在 `FrostedHeart` 仓库运行）：
  ```bash
  ./gradlew --offline runGameTestServer \
    -PgameTestNamespaces=frostedresearch_guidance,frostedresearch_knowledge_login,frostedresearch_energy,frostedresearch_m2,frostedresearch_locked_hints,frostedheart_institute \
    -PgameTestDirectory=build/knowledge-guidance-gametest --console=plain
  ```
  结果：**35/35 全部通过**（`BUILD SUCCESSFUL`）。新增 `frostedresearch_guidance`（`KnowledgeGuidanceGameTests`，4 项用例）覆盖：
  1. Day 0 空档案自动补发 T0 提示、完成研究零空窗切入下一条前沿、跨前置不可推进想法不阻断主线、`idea_hint/` 与状态读写往返；
  2. 梦境修复 `findFirst()` 死循环、连续推进分级提示、空窗满配梦中顿悟产出想法；
  3. 零精力空窗免费连续深化、常规状态下 2,000 精力扣费与余额不足拒绝、居民低/高学历讨论上限与空窗兜底、50 条旧观察大档案下研究所前沿回退；
  4. 直接加载配套仓真实 `TWR` 18 项数据包，断言 `KnowledgeLivenessValidator` 零警告、Day 0 首条活跃提示指向 `the_winter_rescue:earthen_smelting`（非 T2 剧透且非 `idea_hint/generator_t1`）。（注：独立测试服务端未加载可选模组 `charcoal_pit`，用例仅过滤 `unknown space block charcoal_pit:` 这一跨模组方块校验项。）
- **配套仓 JSON 检查**：全部修改的 18 个知识 JSON 与 2 个语言文件通过 Python `json.load` 语法检查，新增翻译键中英文成对完整。
- **验证边界 / 待人工实机确认**：客户端绘图台「随想」分区列表/角标/「细想深化」按钮以及模拟居民/流浪难民的「探讨思路」按钮界面已通过编译和服务端快照断言，但**尚未启动图形客户端做实机截图与人工交互验收**。
- **并发工作区说明**：本仓库同时存在另一位代理（Claude）尚未提交的「研究员布置实验空间」改动（详见 `diary/2026-12-06_21-40-00_experiment-site-preparation.md`），本轮操作保持隔离，未触碰无关改动。

## 文档

- [知识状态、API 与生命周期](../docs/knowledge/state-and-api.md)：更新「研究所人力」前沿回退与「梦境、讨论与暗示」（含活性不变量、`ensureGuidance`、`dreamDetailed` 顿悟、`ponderDetailed`、居民/难民讨论与配置键）。
- [知识定义、观察快照与联络规则](../docs/knowledge/definitions.md)：补充 `IdeaDefinition.hints`、`idea_hint/` 保留前缀、`reconcileHints(rules, ideas)` 与 `KnowledgeLivenessValidator`。
- [知识札记：界面与交互](../docs/knowledge/workbench.md)：更新「随想」分组、活跃角标、槽位进度与「细想深化」入口说明。
- [个人精力与绘图台](../docs/research/player-energy.md)：补充绘图台细想的 `knowledgePonderEnergyCost`（默认 `2,000`）与零开放想法免费连续深化规则。
- [GameTest 说明](../src/gametest/README.md)：新增 `frostedresearch_guidance` 回归说明与命令。
- 计划 [想法活性保障与梦境/讨论引导强化实施计划](../plans/2026-12-06_21-25-00_knowledge-idea-liveness-and-guidance.md) 已更新为 `completed` 并记录结果。
