# Inspiration：玩家主动联络的消耗型中间产物

- Time: `2026-12-07 05:34:09 +00:00`
- Authors: `OpenAI Codex；设计与源码调查`
- Status: `completed`
- Scope: `Frosted Research / knowledge / 玩家主动联络`
- Related: `docs/knowledge/README.md`；研究分支 `origin/research-261108@555b9e74c`；整合包 `origin/codex/research-261108@01a02c7`

## 目标与设计结论

核心设计目标是让玩家将灵感与已有研究成果结合，用于解锁支线研究，或提升 Finding 的等级。灵感承担可复用的支线拓展材料角色，已有研究提供相应知识基础，从而不必为每一种支线研究单独设计一个 Idea。具体支线解锁与 Finding 等级提升的接入方式仍待设计；此目标不表示当前方案已支持 links 直接产出 Finding 或直接修改其等级。

用户要求新增 inspiration，作为 links 的合成中间产物，只用于玩家主动联络，使用后扣除。本文件保留设计与用户修订历史；现已完成实现，当前行为以docs/knowledge/inspiration.md及源码为准，不自动迁移原有想法。

建议中文名称为“灵感片段”。它是按类型唯一持有的队伍联络材料：观察、Idea、Finding 等持久知识参与联络，产出灵感片段；后续联络将片段与其他知识或片段组合，最终产出 Idea。允许多级中间产物。知识输入不消耗，每种灵感最多一份，灵感输入使用后消耗。

复用队伍归属、绘图台、LinkMatcher 与现有联络小游戏。灵感不加入 KnowledgeKey.Kind，不进入知识档案、来件、学习、忘记或技术授权体系，避免让消耗品被误当作永久掌握条件。另设小型定义与持有/预留状态；不借用永久知识档案表达可消耗材料。每个队伍对每种灵感任何时刻最多持有一份。

## 已核对的当前实现

- `LinkRule.output` 当前为指向 Idea 的 ResourceLocation，`inputs` 使用知识槽位。
- `KnowledgeService.matchLink` 要求输入来自有效档案，拒绝重复 KnowledgeKey。
- `KnowledgeLinkSessions.start` 当前拒绝输出已存在档案/来件的联络；胜利时调用 `KnowledgeService.link`。
- `KnowledgeService.link` 记录首次 LinkDiscovery，再通过 produce 发放 Idea；首次路径历史与是否已经掌握输出相互独立。
- `KnowledgeService.instituteAssociation` 同样使用 LinkRule 和 link，不能只在 UI 隐藏灵感配方。
- `KnowledgeState` 研究分支当前 schema 为 5；档案、来件、提示和研究历史是独立状态。
- 整合包研究分支现有 18 个 Idea、17 条 link、18 个 project、32 个 result。保留其原有含义与行为。

## 游戏规则

1. 玩家在绘图台的联络材料区选择知识与灵感，查看配方所需、是否持有、消耗和产出。显示名称用 title/body，不暴露内部字段。
2. 涉及灵感输入或灵感输出的规则，一律只能由玩家在绘图台发起并完成主动联络。普通无灵感 link 保持原有研究所联想能力。
3. 预览不扣灵感；开始一局时预留本次使用的各类灵感，联络成功或小游戏判定失败都结算消耗，失败没有产出。失败后重试需要重新投入。主动重置视为放弃本局并结算失败，再按新一局预留；缺少所需灵感则不能重开。未判定结果前取消、断线或离开绘图台退回预留量；已经失败后关闭界面不退回。
4. 同种灵感消耗后可以重新制作；持有、已预留或有制作中的同种产出时不能再次制作。不能沿用“Idea 已拥有即禁止制作”或“已记录此规则即禁止再次产出”的限制。无随机失败、无本轮新增的自然衰减、过期或每日上限。
5. 不消耗观察/Idea/Finding 就能制作灵感，意味着这些配方可以在产出被消耗后再次制作；本方案明确接受玩家付出联络操作后补充材料。不会自动随时间刷出，也不额外设计体力或实物成本。
6. 输出 Idea 时保留普通主动联络的去重规则：档案或来件已有该 Idea，不开启新制作；若完成前被队友获得，则取消本次产出、不扣灵感。不提供“为了补历史而浪费材料”的操作。
7. 研究开始、证据提交、实验、学习前提、行为获取概率、梦境、讨论与研究所自动联想均不读取或扣除灵感。梦境/讨论仍能展示手动规则中的 hints，不会生成灵感或把灵感当成已掌握主题。研究所提示降级路径也只能给提示。
8. 归属建议沿用队伍：同队玩家共享每种灵感的唯一持有状态，由实际操作玩家发起消耗。不是个人背包物品，不自动在换队时携带，也不通过笔记复制、传播或自动同步到另一队。

## 建议的数据包格式

新增 `data/<namespace>/frostedresearch/knowledge/inspirations/<path>.json`，资源 ID 为 `<namespace>:<path>`。

```json
{
  "title": "knowledge.example.reciprocating_drive.title",
  "body": "knowledge.example.reciprocating_drive.body",
  "enabled": true
}
```

`title` 必填，body 默认空，enabled 默认 true。灵感只表达内容，不含 projects、understanding、acquisition、views 或解锁效果。

在 links 中增加灵感槽位；每槽使用一份灵感，不设置 count。知识槽保持现有格式且不增加 consume 开关。灵感不允许 observation_type、观察谓词或跨观察字段比较；不能放进 required_knowledge / optional_knowledge，也不能作为辅助材料被忽略。

```json
{
  "inputs": [
    {"name": "principle", "kind": "result", "definition": "example:slider_crank"},
    {"name": "drive", "kind": "inspiration", "definition": "example:reciprocating_drive"}
  ],
  "output": "example:mechanical_press",
  "required_knowledge": [],
  "optional_knowledge": [],
  "hints": ["knowledge.example.press.hint"]
}
```

上例表示用 Finding 与一份灵感联络出 Idea；每局成功或失败均消耗这一份灵感，失败不产出 Idea。这里的示例 ID 是说明用，非现有正式内容。

旧字符串 output 原样解释为 Idea。为产出灵感新增有类型对象：

```json
"output": {"kind": "inspiration", "definition": "example:reciprocating_drive"}
```

对象式 Idea 输出可写 `{"kind":"idea","definition":"example:mechanical_press"}`，不允许 Idea 数量。此扩展不增加直接产出 Finding 的语义。

任何显式灵感输入、可解析为灵感成员的 tag 输入或灵感输出都使规则派生为 manualOnly，不再添加易与内容矛盾的可写布尔字段。一次联络不能用同一种灵感填充多个槽位；保持知识和灵感输入身份互异及既有总槽位限制。UI 显示是否持有或正被使用，不提供数量选择。

定义加载需验证灵感引用、每种唯一使用、输出种类和不适用字段；使用现有候选快照整体替换及错误汇总方式。多级链可以存在，配方环路不自动执行，不为本轮引入额外图结构限制。

## 统一联络原料 tag（2026-12-07 用户修订）

用户明确要求：观察、想法、成果共用同一套标签体系，不按类型分目录。本设计同时纳入 inspiration，使所有可用于 links 的原料使用同一套 tag ID、定义目录和输入引用格式。

统一目录为 `data/<namespace>/tags/frostedresearch/knowledge_elements/<path>.json`，标签身份为 `<namespace>:<path>`。不另设 observation_tags、idea_tags、finding_tags、inspiration_tags；同一个 tag 可以混合任意支持的原料类型。这里只是联络原料标签，不改 Minecraft 物品、方块、实体或群系原生 tag 目录。

由于观察不是静态注册对象，成员不能只写裸资源 ID；成员携带类型或观察匹配谓词。该目录由知识定义加载器读取，是自定义的统一原料标签，不假定 Vanilla Registry tag 加载器能直接读取这些对象成员。借用熟悉的 replace/values 合并语义，所有资源包同路径按优先级合并：replace=true 清除较低优先级成员，否则追加。成员支持以下形式：

```json
{
  "replace": false,
  "values": [
    {
      "kind": "observation",
      "observation_type": "block",
      "conditions": [
        {"field": "object", "operator": "tag", "tag": "minecraft:planks"}
      ]
    },
    {"kind": "idea", "definition": "example:mechanical_drive"},
    {"kind": "result", "definition": "example:slider_crank"},
    {"kind": "inspiration", "definition": "example:reciprocating_drive"},
    {"tag": "example:other_drive_materials"}
  ]
}
```

示例仅表示格式，不代表木板与上述概念应该在正式内容中互相替代。Finding 使用 result 成员，与其他成果共用 result 身份；成员类型用于匹配和消耗语义，不产生类型专属的标签路径。不同类型即使 definition 字符串相同也不会混淆。

观察成员以当前快照字段匹配，不填写运行时观察 UUID；支持现有 item/block/entity 类型、对象/标签/温度等单记录条件。原生 tag 的条件仍按对应注册表查询，例如上述 minecraft:planks 是方块标签，不是递归引用联络原料标签。成员对象 `{"tag":"example:other_drive_materials"}` 才是引用同一套联络标签。

links 的原料槽统一支持标签引用，省略 kind：

```json
{"name": "drive", "tag": "example:mechanical_drive"}
```

该槽表示从已选择原料中，用任意一个匹配成员填充，不要求同时掌握标签内全部成员。一个槽只能使用直接成员定义或 tag 选择器，不能同时声明 kind/definition 与顶层 tag；旧直接槽位格式仍可使用。原有观察 conditions 内的 tag 不受此互斥规则影响。标签里多条观察谓词是替代成员（OR），每条谓词内部的 conditions 是全部满足（AND）。

每槽固定匹配一个原料，不设置 count。观察、Idea、Result 每个不同 KnowledgeKey 各自占一槽；inspiration 每个不同定义ID各自占一槽，同一身份不能重复充数。多槽引用同一 tag 时可以由不同类型或不同灵感分别满足，匹配器必须跨槽统一分配，不能重复占用同种灵感。实际灵感按定义ID集合预留和结算，知识只作为见证，不被消耗。现有跨观察条件只允许引用明确限定为单份观察的槽，不允许引用未限定类型的 tag 槽以免歧义。

例如同一槽位选中 Idea 就不扣该知识；选中 inspiration 就在成功或失败时消耗所选的那一份。标签不会把 Idea/Finding 转成消耗品。联络预览必须列明实际采用的原料及其中会消耗的 inspiration 种类，小游戏开始后冻结本次分配，不自动替换成另一份原料。

如果一个输入标签递归展开后包含 inspiration，该规则整体派生 manualOnly，即使本次玩家用的是该标签的 Idea 替代物，也不交给研究所自动制作。这样标签替代不会绕过主动联络限定。标签不涉及 inspiration 的旧知识规则继续保留自动联想能力。自动入口依据当前标签快照筛选，不能仅检查 JSON 中有没有显式 kind=inspiration。

本轮只扩展 links 原料选择器；不把 inspiration 开放给项目 access、understanding、行为前置或辅助知识。观察谓词成员要接入现有观察用途索引，避免只能用于 tag 的观察被误判为无用/休眠；递归标签共享匹配结果但不改变观察的独立身份及去重语义。

加载器校验定义引用、成员类型、观察字段与嵌套引用。不存在的嵌套标签和递归引用环汇总为候选加载错误，保留旧定义快照；显式空标签合法，不能满足任何原料。重载统一安装标签与 link 定义，更新用途索引和 manualOnly；进行中会话沿用既定“重载作废退款”规则。缺失/停用知识或灵感不匹配，但既有队伍记录和唯一持有状态仍保留。

新增验证：混合类型标签替代、Finding 按 result 匹配、观察条件与原生标签、多包追加和 replace、递归引用/缺失/环、空标签、同名跨类型身份、跨槽唯一身份分配、实际类型决定扣料、带灵感 tag 排除自动入口、tag-only 观察入档用途、重载退款。所有示例 ID 均为设计示意。

## 存储、扣除与多人行为

建议在队伍 KnowledgeState 独立保存灵感定义ID集合，并另存正在使用和正在制作的预留状态。每种灵感只有缺失、可用、使用中或制作中状态，持有量上限固定为1。使用中的一份仍占持有名额，不能趁预留又制作一份。定义暂时缺失或 disabled 时保留持有记录，恢复后可继续用。

实现时将 schema 从实际基线升级到下一版本：当前基线是 5，若实施前已变化需重查；旧档缺字段初始化为空，不将已有 Idea/Finding 转成灵感。仅更新所属队伍视图，继续复用现有合并同步机制。

小游戏会话记录唯一尝试ID、规则、知识输入、灵感预留ID集合、所属队伍、定义版本和终态。开始时在服务端一次性检查并预留所有材料，预留后其他玩家不能使用同一种灵感。使用中的一份不能同时计入可用原料，也不会释放该类型的持有名额。制作灵感的会话同时预留产出类型，避免多人并行各产出一份。

- 成功：提交消耗、发放和成功历史；失败：只提交消耗，不发放、不记录成功路径。同一尝试至多结算一次。
- 失败后重试、主动重置：上一局消耗已结算，新一局需要重新预留。检查或失败结果预览不自动开启新局，不连续扣料。
- 多人争最后一份：先成功预留的一人开局，后一人提示不足，不启动小游戏；同一种灵感不能填多个槽位，不能通过多个不同tag绕过唯一限制。
- 未出结果就取消、离开或断线：结束会话并退回预留；终态失败先记入服务端后处理关闭，因此关闭不撤销已结算失败。
- 输出 Idea 在开局前已拥有：不开局、不预留；进行中被队友获得则作为作废会话退回，不算玩家小游戏失败。
- 输入失效、队伍变化、重载或扩展事件拒绝产出等非游戏失败：作废并退回预留，不伪装成联络失败。产出可正常保存来件则属于成功。
- 预留及终态必须随队伍状态持久化；重启后未结算会话恢复或明确作废退回，已失败/成功记录不再退款或重复扣除。退回到原所属队伍。

预留、结算和退款集中在服务层，由 KnowledgeLinkSessions 的明确开始、成功、失败、取消、重置分支调用；不能在 UI、matchLink、check 或普通翻牌操作时扣料。持有及预留状态变化同步给队伍，成功历史只在真实成功后写入。当前会话若没有统一失败终态，实施时须补齐小游戏失败到联络失败的映射，不能仅凭会话消失推断失败。

## 研究所、历史与兼容性

现有研究所候选搜索需显式跳过 manualOnly，自动调用入口也不得制作或消耗灵感。实现区分手动完成入口与自动联络入口，不凭 mechanism 文本判断权限。

LinkDiscovery 保留既有普通 link 的首次路径含义。灵感配方允许重复执行，首次历史记录不能挡后续制作；另记录配方最近完成时间与累计成功次数，展示时不声称只拥有知识身份的旧 bindings 能表达材料数量。若需要材料溯源，使用独立的带类型的联络输入记录，旧存档按知识输入读取；不把灵感伪造为 KnowledgeKey。

普通 Idea 产出及获取事件保留；灵感产出不是 knowledge_learned，不触发学会 Idea/Finding 的行为入口。旧配置不涉及灵感时维持现有行为，正式整合包不在本轮强制改配方。

显式队伍合并先作废相关进行中会话并退回预留，再对持有ID集合取并集；双方都有同种灵感时合并后仍只有一份。来源状态清空与目标更新使用同一次合并流程，重复合并不得复制材料。普通入队/退队不携带或复制灵感。实施前核查 Chorda 合并生命周期。

## 实施步骤与预期验证

1. 新增 InspirationDefinition、有类型的 LinkOutput/输入适配与统一 KnowledgeElementsTags 加载器；复用现有观察与知识匹配，避免扩散 KnowledgeKey。
2. 实现独立队伍唯一持有状态存储、旧档读取、定义缺失保留与显式合并。
3. 服务层增加玩家制作提交，接入 KnowledgeLinkSessions；研究所自动入口和候选过滤 manualOnly。
4. 绘图台增加持有/使用中状态、消耗/产出预览、完成消息；快照同步增加该队灵感状态视图。
5. 增加独立示例数据和 Forge GameTest：知识→灵感→灵感→Idea 链、Finding＋Idea 混合、每种持有上限1、重复槽位不能占同一种灵感、持有/预留时拒绝重复制作、消耗后再制作、Idea 去重、失败扣除且无产出、失败后重试再次投入、重置结算上一局、取消退款、失败后关闭不退款、两玩家竞争、事件拒绝退款、重载、带预留重启及自动入口排除。
6. 回归原有17条 link 的加载与普通联络；执行相关编译和知识 GameTest，再做实际绘图台手动验收。

设计阶段验证：已读取最新研究分支源码及整合包数据；未实现运行逻辑，因此本轮不编译、不宣称测试通过。实施后更新 docs/knowledge 的 definitions、state-and-api、workbench，记录实际验证；当前不修改 living docs，避免将方案误写为现状。

## Outcome

设计草案已形成；待实施。归属采用队伍共享、成功和失败都消耗、涉及灵感配方只允许主动联络，是本方案的建议决策，可按后续产品要求调整。没有自动提交或推送本次草案。

## 2026-12-07 用户修订

用户明确要求“联络失败也扣除”。本修订取代最初的成功后才消耗规则；使用每局预留和终态结算，失败、重试与重置均有明确消耗语义。仍是未实现设计。

## 2026-12-07 分阶段实施进展

按用户要求先实施统一标签：观察、Idea、Result共用 knowledge_elements 目录，支持混合成员、嵌套与数据包追加/replace，并接入匹配、观察用途和快照验证。具体当前契约以 docs/knowledge/definitions.md 为准。inspiration及消耗仍未实现，本文件整体保持 draft。测试结果由实施日记记录。

## 每种灵感唯一持有（2026-12-07 用户修订）

用户要求每种灵感任何时刻只能有一个。上限按既定队伍归属计算，不是整个服务器全局唯一。此修订取代早期可堆叠数量方案：输入与产出不写 count；持有或预留时不允许补充同种灵感。成功或失败消耗后可重新制作，未决取消仍只归还原来的一份。

制作开始时需同时占用产出类型名额；其他途径获得同种灵感也遵守此名额。输出已被占用则不开局、不预留任何输入；并行开始只有一人成功。输出灵感不得与本次选中的灵感输入同型，避免自我补回抵消消耗。制作失败释放产出名额但仍消耗已投入灵感；作废/取消则释放产出名额并退回原输入。预留和产出名额都需在重启/重载时统一恢复或清理。

新增验证覆盖并行制作、使用中补产拒绝、多tag同种去重、失败后重新获得、取消只恢复一份、队伍合并去重及重启持有不翻倍。仅修订设计；现有统一标签代码没有增加 inspiration。

## KnowledgeElementsTags 命名与数量修订

按最新用户要求，加载器命名为KnowledgeElementsTags，目录为tags/frostedresearch/knowledge_elements；旧目录不再加载。标签成员count是一份原料的贡献数量，不是灵感持有量。links用tag_requirements写标签ID到数字阈值的映射，达到或超过即满足，不配置比较符。每种灵感最多一份的设计不变，inspiration仍未实现。当前契约及验证范围以definitions和本轮实施日记为准。

本轮验证完成：生产及测试源码编译成功，KnowledgeElementsTags专项与M1回归共14项通过（build/knowledge-elements-tags-validation.log）。只实现知识标签与贡献门槛，灵感本体仍待实施。

## 最终实施结果（2026-12-07 08:32:02 UTC）

状态completed：inspiration定义、唯一持有与预留、主动匹配/小游戏成功失败消耗、取消/重载/读档退款、队伍合并、统一标签、可选数字门槛、绘图台入口与协议均已实现。编译与44项GameTest通过，详见../diary/2026-12-07_08-32-02_inspiration-manual-link-materials.md。未提交/推送，未做客户端视觉或独立进程重启验收。上文“未实现”段落为实施前的历史调查，当前契约见../docs/knowledge/inspiration.md。
