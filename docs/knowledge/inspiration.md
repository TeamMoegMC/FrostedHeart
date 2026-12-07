# 灵感：主动联络的中间产物

- 状态：已实现；2026-12-07 核对源码，编译和45项服务端GameTest通过，已实看客户端想法页、详情和联络预览。
- 范围：灵感定义、队伍唯一持有、主动联络、预留/结算、绘图台选择、同步与存档。
- 代码锚点：InspirationDefinition、InspirationLinks、InspirationState、KnowledgeLinkSessions、KnowledgeElementsTags。

## 玩家操作

在绘图台打开“档案 → 想法”，灵感与永久Idea同页列出，列表副标题统一只显示“灵感”，并用徽章区分；详情中正常状态只显示“灵感”，使用中或不可用时保留状态提示。点击查看说明、可用状态，再“放到桌面”；也可点击底部“灵感”快捷入口选择材料。选中的灵感与知识一起放到桌面，点击“联络”选择配方并完成小游戏。总计最多5份原料，知识输入互不重复，每种灵感最多一份。

灵感不是Idea：Idea是永久知识，可抄录成笔记；灵感是可消耗中间产物，不进入档案、来件、学习、忘记、笔记或技术权限。队伍共享持有状态，不是个人背包物品。没有到期或自然衰减。

同种灵感可用、使用中或制作中时都占据唯一名额，不能另做一份。消耗后可重新制作。不同队伍可分别持有同种灵感；正常换队不携带或复制。模组内置下列7种学科灵感定义；获取与使用配方仍由数据包声明，不会因定义存在而自动授予。可加载的联络例子见[inspiration-example](inspiration-example/README.md)。

## 学科灵感

根据[学科划分](research-disciplines.md)，每个学科对应一种灵感；不是每项研究或每份知识各建一种。定义随模组资源加载，命名空间为`frostedresearch`。

| 学科 | 灵感名称 | 定义ID |
|---|---|---|
| 机械与自动化 | 机械与自动化灵感 | `frostedresearch:mechanical_automation` |
| 能源与热工 | 能源与热工灵感 | `frostedresearch:energy_thermal` |
| 材料与化工 | 材料与化工灵感 | `frostedresearch:materials_chemistry` |
| 电气与信息 | 电气与信息灵感 | `frostedresearch:electrical_information` |
| 生物与营养 | 生物与营养灵感 | `frostedresearch:biology_nutrition` |
| 地学与环境 | 地学与环境灵感 | `frostedresearch:geoscience_environment` |
| 社会与组织 | 社会与组织灵感 | `frostedresearch:society_organization` |

这些定义仅提供身份与中英文说明，沿用队伍每种最多一份、主动联络成功或失败均消耗的规则。本轮未新增获取配方、自动授予或研究前置；数据包可以用这些ID作为links输入或输出。列表副标题仍统一显示“灵感”。

## 数据格式

定义路径为data/<namespace>/frostedresearch/knowledge/inspirations/<path>.json。title必填，body默认空，enabled默认true。

```json
{"title":"Reciprocating drive","body":"A possible way to move a press."}
```

输入使用kind=inspiration和definition；输出采用有类型对象：

```json
{
  "inputs": [{"name":"part","kind":"inspiration","definition":"example:drive"}],
  "output": {"kind":"inspiration","definition":"example:press_concept"}
}
```

旧字符串output仍代表Idea；有类型Idea输出也可写{"kind":"idea","definition":"example:idea"}。
灵感引用必须存在，禁用定义不参与匹配；定义暂时缺失或停用不会删除已持有的身份，恢复定义后继续可用。

灵感与观察、Idea、Result共用KnowledgeElementsTags，目录仍是tags/frostedresearch/knowledge_elements。
标签成员可写{"kind":"inspiration","definition":"example:drive","count":3}，表示这唯一一份灵感贡献3点标签，不是持有3份。

数字门槛是可选的：links没有tag_requirements就完全不检查数字；写了才按实际绑定原料检查“总量达到阈值”。例如：

```json
"tag_requirements": {"example:mechanical": 3}
```

不用写比较符，也不自动补一个隐藏的数字要求。此数字是标签贡献，不是灵感叠加数量；配方槽位仍只使用一种身份一次。

界面简述为“每种灵感最多保留一份。消耗品。”，不展示成功/失败消耗或取消归还的解释；实际结算规则如下。

## 结算规则

- 预览不消耗；开始小游戏时同时预留输入灵感和产出类型。多人同时操作时先预留成功者占用，同种材料不能重复使用。
- 成功：输入消耗，生成灵感或Idea；Idea暂不能理解但已保存在来件区，也算真实产出。
- 失败：没有产出，输入仍消耗。牌局无合法操作算失败；主动重置结算上一局失败，重开需重新投入。
- 未出结果前取消、离开绘图台或断线：退回原输入，释放产出类型名额；已经失败后关闭不会退回。
- 定义重载、原料失效、队伍变化或输出Idea被队友获得：会话作废并退回，不当成小游戏失败。
- 产出不能与本次灵感输入同型，不允许用自我补回抵消消耗。

只有主动联络入口可以执行涉及灵感的配方，包括标签中存在灵感替代项的配方。研究所自动联想、直接KnowledgeService.link、后台候选都排除它们。普通无灵感联络保持原有Idea路径历史，灵感制作的成功次数和最近时间保存在独立材料历史中；不伪造永久KnowledgeKey或发出灵感的knowledge_learned事件。

## 存储与同步

KnowledgeState存档schema为6，新增独立inspirations复合字段，保存held、reserved、history。旧档没有字段时初始化为空。
正在进行的棋盘不持久化：服务器重启后退款未结算预留，仅恢复原输入，不制造未完成产出；已经结算的消耗不退回。
定义缺失时身份仍保留。显式队伍合并先退回双方未决预留，同种持有取并集，清空来源持有，重复合并不复制材料。

队伍快照增加inspirations列表（id、title、body、available），只公开本队已经持有或预留的材料。绘图台C2S操作增加独立灵感ID选择列表，未扩展KnowledgeKey.Kind。Frosted Research网络协议增加inspiration-links-1，客户端和服务端需同时更新。

## 验证边界

InspirationGameTests覆盖独立灵感链、真实棋盘解法、失败和重置、取消、多人竞争、重载、NBT重读、旧存档、合并去重、自动入口排除，以及无数字门槛时不判定。
NBT往返不等于双进程重启验收；本轮服务端测试不替代客户端视觉验收。当前数据格式与实现以源码为准，原plans草案是历史设计背景。
