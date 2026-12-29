# 难民与左轮

- 状态｜现行定义
- 最后核对｜2026-12-28
- 范围｜《冬季救援》五项故事研究的想法、做法和判定：难民的语言、救援物资、纪念碑、易容面具、左轮手枪；难民和村民对玩家的看法怎样算；旧档承接
- 代码锚点｜`the_winter_rescue:refugee_language`、`the_winter_rescue:relief_supplies`、`the_winter_rescue:memorial`、`the_winter_rescue:changing_mask`、`the_winter_rescue:revolver`、`TradeTalk`、`RefugeeObservationFields`、`KnowledgeViews.speaksRefugeeLanguage`、`KnowledgeModifiers`、`FHVillagerData.getRelationShip`

这五项都不在主线上。前四项讲的是怎么和人打交道，都从难民的一次谈话开始。

| 研究 | 想法 | 什么时候想到 | 要先学会 | 可以联络的两条观察 |
|---|---|---|---|---|
| 难民的语言 | 他在说什么？ | 找难民或村民说话，一句也没听懂 | 无 | 流浪难民、书 |
| 救援物资 | 后面还有人 | 谈得成买卖 | 难民的语言 | 流浪难民、难民爱吃的熟食 |
| 纪念碑 | 他们记得 | 对方还记得死在玩家手里的人 | 难民的语言 | 无 |
| 易容面具 | 他们绕着我走 | 听得懂，但对方不肯交易 | 难民的语言 | 无 |
| 左轮手枪 | 旧时代的左轮 | 拿到一把左轮手枪 | 燃烧室设计 | 无 |

纪念碑和易容面具写了 `hinted: false`：没杀过人的玩家不会在梦里或闲聊时听说它们。左轮手枪有两句随想，说的是去哪儿找枪。

「流浪难民」一栏也认村民，标签是 `#the_winter_rescue:research/refugees`。「难民爱吃的熟食」是 `#frostedheart:refugee_needs`。

## 谈话留下的想法

难民对话里选交易，或者右键村民，服务端在对方说完话之后调用 `TradeTalk.happened`。它按谈话结果发出事件：

| 事件 | 什么时候发出 |
|---|---|
| `frostedheart:language_barrier` | 队伍不会难民的语言。找难民「探讨思路」也算一次 |
| `frostedheart:trade_refused` | 会难民的语言，好感低于 −25 |
| `frostedheart:trade_welcomed` | 会难民的语言，好感不低于 −25 |
| `frostedheart:killings_remembered` | 会难民的语言，还有没被原谅的人命。和上面两个之一同时发出 |

婴幼儿不谈交易，也不发事件。

难民谈不拢就不开交易界面。村民的界面总会打开，好感不高于 −25 时货架是空的。

## 做法

| 研究 | 第一步 | 第二步 | 第三步 | 成果 |
|---|---|---|---|---|
| 难民的语言 | 拿着吃的、喝的、能烧的，各检视一次难民 | 演算 4 级 | | 难民的语言 |
| 救援物资 | 用完零件的拼图 | 实验 2000 刻：熟食 32 份、羊毛 8 块 | | 救援物资 |
| 纪念碑 | 填满的拼图 | 检视立好的雕纹石砖一类的方块 | | 纪念碑 |
| 易容面具 | 反光镜 2 级 | 实验 1000 刻：皮革帽子、白色和红色染料各 4 份 | | 易容面具 |
| 左轮手枪 | 实验 1000 刻：拆掉一把左轮手枪 | 图纸 `revolver_cylinder` | 检视制成的左轮手枪 | 左轮手枪设计 |

碑石认 `#the_winter_rescue:research/memorial_stones`，共七种雕纹方块，玩家自己放下的才有意义，但不检查是谁放的。

转轮有八个弹膛，和左轮手枪的装弹界面一致。图纸上量角器停在 45°，点八下正好一圈。

画完转轮后借出六条配方：左轮手枪、枪管、转轮、击锤、空弹壳，以及子弹蓝图 `twr:blueprint_bullet`。拆掉的那把枪拿不回来。

第一把左轮手枪只能捡到。掠夺者前哨站的箱子（`minecraft:chests/pillager_outpost`）有 25% 会多出一把，灯塔的箱子和木桶（`the_winter_rescue:chests/lighthouse`）是 15%。

## 他说的是哪个词

检视难民或村民时，`RefugeeObservationFields` 写入 `context.refugee_word`：

| 值 | 玩家手里 | 札记 |
|---|---|---|
| `bread` | 吃的 | 看见吃的，他说：“Khleb。” |
| `water` | 装着饮料的容器或药水瓶 | 看见喝的，他说：“Wasser。” |
| `fire` | 能当燃料的东西 | 看见能烧的，他说：“Fuego。” |
| `none` | 空手或别的东西 | 他摊开手，没明白我们想问什么。 |
| `too_young` | 对方是还不会说话的孩子 | 他还小，只会咿咿呀呀。 |

主手优先于副手。空的保温杯不算吃的。三个词来自三种语言，难民的话是一路拼起来的。

## 他们怎么看玩家

`FHVillagerData.getRelationShip` 把下面各项加起来。总和低于 −25 时不交易，不低于 40 时可以还价（`TradeConstants`）。

| 项目 | 数值 |
|---|---|
| 异乡人 | −10 |
| 语言 | 会 +10，不会 −20 |
| 救援物资 | `frostedheart:villager_relationship`，学会「救援物资」后 +10 |
| 死在玩家手里的人 | 每人 −5，按玩家自己的击杀统计，算村民、流浪难民和流浪商人 |
| 当面杀人 | 每次 −25，只有看见的那几个记得 |
| 打伤过这个村民 | −10 |
| 村庄英雄状态 | +10 |
| 刚还过价 | 每次 −10 |
| 和这个人的交易等级 | 每级 +5 |
| 最近的买卖让他赚了多少 | 按货值加 |

`frostedheart:villager_forgiveness` 是可以抵掉的人数。「纪念碑」和「易容面具」各 +5。抵掉的人数不会超过实际杀的人数。

会不会难民的语言看 `frostedheart:refugee_language` 这个视野（`KnowledgeViews.speaksRefugeeLanguage`）。没有任何成果声明它时，所有人都听得懂。它不受信息锁开关影响，创造模式也一样。

## 旧研究

| 旧研究 | 旧效果 | 新成果 |
|---|---|---|
| 语言修习 `villager_language` | `eeab036539724864` | 难民的语言。旧研究附送的 6 本书只发给旧档里做过它的队伍 |
| 救援计划启动 `rescue_plan_initiated` | `64a6d42356b84621` | 救援物资 |
| 有利于我的宣传 `propaganda` | `62f73ac0febc4571` | 纪念碑 |
| 易容之术 `changing_mask` | `bca5e148a828478b` | 易容面具 |
| 左轮手枪 `revolver` | 四项 | 左轮手枪设计 |

旧档里的好感和原谅次数留在 `ResearchVariant` 的 `vlg_relationship` 和 `vlg_forgive`。`KnowledgeModifiers` 取新旧两边较大的一个，不相加。后两项旧研究可以反复做，次数多的旧存档不会变少。新研究只能做一次。

## 自动检查

- `StoryStudyGameTests`（命名空间 `frostedresearch_story_studies`）用真的难民和村民检查四种谈话结果、三个词、好感的加减，走完五项研究，并照标注画完转轮。

2026-12-28 在装有整个整合包的客户端里走完五项研究。难民、材料和场地用指令给出，谈话、举东西问话、绘图台的题、实验台、合成和检视都用鼠标键盘操作。

后来又补了四样：

- 两张战利品表各开 60 次，前哨站开出 17 把左轮，灯塔开出 12 把。又走了 12 座自然生成的前哨站，在最后一座的箱子里翻出一把。一座自然生成的灯塔也去过，箱子和木桶用的都是上面那张表，这次没有枪。
- 用子弹蓝图在工程师装配台做出 8 发子弹，装满八个弹膛，打了三枪。
- 转轮改成八个弹膛以后，在英文界面里从拆枪到检视成品重做了一遍。
- 对村民说话：没学会语言时听不懂，货架是空的，得到想法「他在说什么？」；举着面包检视，他说“Khleb。”；学会以后摆出货物，得到想法「后面还有人」。

[项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/) · [定义与联络规则](definitions.md) · [炼钢坩埚](power-and-steel.md#炼钢坩埚)
