# ScenarioScript · 随机场景中的 NPC 演出

- Time: `2026-12-31 05:39:32 UTC+00:00`
- Authors: OpenAI Codex（GPT-6，源码调研、设计、实现与验证）
- Status: `completed`（已实现 NPC 动作块、现场选点和界面生物图层。验证范围见第 6 节）
- Scope: FrostedHeart 的 ScenarioScript（`.ks`），用现场物件、站位和临时演员编排剧情。
- Related: `docs/scenario/cookbook.md`、`docs/scenario/developer-guide.md`、`FHScenario.choice`、`Act.setCurrentLabel`、`ScenarioParser`、`ClientControl.startLayer` / `showLayer`、`PlayerTriggers.interact`、`NpcSite.resolve`、`NpcBlock.plan`、`NpcPlayback.accept`、`ClientControl.EntityLayer`
- Last verified: `2026-12-31`，FrostedHeart 工作区，基线 `0a8e225aa`

## 1. 接入《七号站的回铃》

七号站刚听到一声响。是南谷回电，还是报务员松手时电键回弹？玩家可以让他再敲一下，也可以把操作位空出来。前一条路线要看清**手先离开，铃才响**，后一条要看清**没人碰电键，铃照样响**。两条路线都让玩家亲眼确认南谷还有人值守。

**运行环境**　使用包含本次改动的 FrostedHeart 客户端和服务端。完整脚本见第 2 节，随附的 `lineman.ks` 与代码块逐字相同。现有 ScenarioScript 负责选择、对白、跳转、恢复和结束。

1. 把文件放在 `config/fhscenario/npc/lineman.ks`，在七号站个人任务对应的触发条目中填 `"script": "npc/lineman#dispatch"`。保留原有的到站条件和后续阶段，两个选择都由同一个 `@end` 交回任务流程。
2. 七号站沿用现场的石按钮作为电键。在到站后启用的触发条目中，将交互条件写成 `{"type":"interact","block":"minecraft:stone_button"}`。`block` 是可选过滤参数。它只限定点击的方块种类，站名和到站资格仍由任务决定。现场若已有别的可按压设备，替换对应注册名即可，脚本仍然引用本次点击。无需改建筑结构或登记站位。
3. 演员外观使用 `efe` 和 `kai`，动作使用 `press`、`raise`、`idle`。这些名称由演出模块提供。巡线员手上的 `minecraft:lantern` 只参与表演，任务物品和奖励由原有任务处理。

演出按每位读者独立播放。玩家可以自由观察和移动。演员只在本场显示，不写入世界存档，也不参与碰撞、交易或任务计数。场地变化由解析器处理，脚本不填写世界坐标、固定偏移或朝向角。

试跑时可直接使用 `docs/scenario/examples/lineman.json`，放在 `config/fhscenario/objectives/test/lineman.json`。执行 `/reload`，按 **J** 确认正在追踪《七号站的回铃》。样例允许重复触发，任意石按钮都能启动它。演出中按默认键 **Z** 跳往值班记录。

## 2. 完整脚本 `npc/lineman.ks`

把 `@npcBlock` 和 `@npcPlay` 当作一对括号。和图层的 `@startLayer`、`@showLayer` 一样，先把内容写全，再一次提交。块内直接列出的动作默认同时开始。需要让两个人各做一串动作时，给每个人写一条 `@npcTrack`。各轨同时起算，同一轨依次执行。

```text
# 七号站的回铃
# config/fhscenario/npc/lineman.ks  ·  任务入口 npc/lineman#dispatch
# 七号站任务把本次右键命中的石按钮用作电键。桌旁和入口都从现场求出。

@label name=dispatch
@hudDialog show=1
报务员「按约定，南谷听见咱们叫号，该回两声。刚才那一下……怕是电键回弹。」[l]
@er

# 在演员出场前做决定。读档回到任一分支都能从头布置现场。
@save name=decide
@hudDialog show=1
@choice id=fh7_check text1="再叫一次，这回只敲一下" l1=send text2="把电键空出来，等南谷回话" l2=listen

@label name=send
@hudDialog show=1
@er
@npcBegin site=current skip=report fail=report
@npcPoint id=key from=trigger
@npcPoint id=ring block=minecraft:bell near=key fallback=key
@npcPoint id=work slot=operate near=key
@npcPoint id=desk slot=visitor near=key
@npcPoint id=entry slot=entrance near=desk fallback=desk
@npcCast id=op skin=efe spawn=work face=key
@npcCast id=lin skin=kai spawn=entry face=op hand=minecraft:lantern

# 两条轨同时起算。巡线员实际走到桌边后才转向报务员。
@npcBlock
@npcTrack who=lin
@npcMove to=desk speed=2 max=80
@npcLook target=op t=6
@npcTrack who=op at=6
@npcLook target=lin t=8
@npcPlay wait=0
巡线员「我盯着你的手。你松开以后，咱们再开始数。」[l]
@npcWait
@er

# 报务员看向电键、伸手、触键发声、收手、回头。巡线员同时盯住电键。
@npcBlock
@npcTrack who=op
@npcLook target=key t=6
@npcPose pose=press target=key t=12
@npcSound n=minecraft:block.stone_button.click_on source=key
@npcPose pose=idle t=6
@npcLook target=lin t=6
@npcTrack who=lin at=2
@npcLook target=key t=6
@npcPlay

# 同一块里的独立动作共用起点。两声之间不插翻页。
@npcBlock
@npcSound n=minecraft:block.bell.use source=ring at=10
@npcLook who=lin target=ring at=12 t=6
@npcSound n=minecraft:block.bell.use source=ring at=20
@npcLook who=op target=ring at=22 t=8
@npcPose who=lin pose=raise target=ring at=24 t=12
@npcPlay min=40

# 放下灯和转头同时开始，报务员晚 4 刻回头。
@npcBlock
@npcPose who=lin pose=idle t=10
@npcLook who=lin target=op t=8
@npcLook who=op target=lin at=4 t=8
@npcPlay wait=0
巡线员「你手都收回去了，它才响的。两声，一声没少。」[l]
@npcWait
@jump l=report

@label name=listen
@hudDialog show=1
@er
@npcBegin site=current skip=report fail=report
@npcPoint id=key from=trigger
@npcPoint id=ring block=minecraft:bell near=key fallback=key
@npcPoint id=desk slot=visitor near=key
@npcCast id=lin skin=kai spawn=desk face=key hand=minecraft:lantern

# 操作位留空。举灯指向电键，等玩家看清，再留一秒静默。
@npcBlock
@npcPose who=lin pose=raise target=key t=12
@npcPlay wait=0
巡线员「我把灯举高点。看，谁也没碰它。」[l]
@npcWait
@er

@npcBlock
@npcSound n=minecraft:block.bell.use source=ring at=20
@npcLook who=lin target=ring at=22 t=6
@npcSound n=minecraft:block.bell.use source=ring at=30
@npcPose who=lin pose=idle at=34 t=10
@npcPlay min=48
巡线员「两声！你也看见了吧，咱们这头的电键动都没动。」[l]

# 两条分支、主动跳过和场地失效都到这里。记录单独成页，读档也能看懂。
@label name=report
@npcEnd fade=6
@hudDialog show=1
@er
七号站值班簿　南谷回铃两声，确认有人值守。请带上提灯，沿电线向南谷出发。[l]
@er
@hudDialog show=0
@end
```

### 这份脚本里值得复用的写法

- **先选，再出场。** `@choice` 自带等待。选项前的 `decide` 可以重开选择，选项后的 `send`、`listen` 各自能从空场启动。静听只声明巡线员和访客位。即使电键前面放了箱子，只要桌旁还能站人，这条路线就能演完。
- **让台词和动作各等各的。** 入场块用 `@npcPlay wait=0` 开始走位，紧接着显示台词。`[l]` 等对白翻页，`@npcWait` 等整个动作块演完。读得快也不会在巡线员还没赶到时发报，读得慢也不会多等一次走路的时间。
- **让观众听出先后。** 把按键声写在 `press` 后面，伸手完成就发声。改动伸手时长，音效也会跟着走。报务员收手并回头后，下一块里的两次回铃分别落在第 10、20 刻，阅读速度不影响间隔。
- **只保留一处交接。** `send` 用 `@jump` 越过另一条路线，`listen` 顺序进入 `report`。跳过和失败也指向同一处。先撤演员、清掉上一页，再出示值班簿。玩家即使没看到表演，也知道南谷有人和接下来该去哪。

### 同一场戏如何适应不同布局

| 实际生成结果 | 观众看到的演出 |
|---|---|
| 站房平移、旋转或镜像 | 演员按实际门、地面和设备重新站位，`face` 决定起始朝向。报务员朝实际操作面伸手。 |
| 房间有两台电键 | 只绑定本次点击的设备。另一台设备即使更靠近玩家也不会被选中。 |
| 正门被杂物挡住，侧门可达 | 巡线员从侧门绕行。台词读完仍未站稳时，报务员等他走到桌边。 |
| 找不到可走通的入口，或入场需要超过 80 刻 | `entry` 复用 `desk`，巡线员在桌旁开场。仍保留报务员转头和第一句对白。 |
| 墙上没有独立的铃 | `ring` 复用 `key`。回铃从设备发出，视线和手势跟着同一个引用走。 |
| 只剩访客位 | 重发路线转入值班记录。静听路线照常举灯和回铃。 |
| 电键被拆、访客位全被占用或触发来源已无法复核 | 直接交代值班记录。演员不会出现在相邻房间。 |

## 3. 不给建筑加标记，怎样找到演出位置

**触发事件确定是哪一个方块，现场方块确定房间里有什么，演员体型决定哪里能站。** 整套流程只读取已经加载的世界。新旧存档共用一套规则，不要求结构方块、隐形实体、命名告示牌、模板坐标表或生成时的登记回调。

### 3.1 作者只声明需要什么

| 七号站的声明 | 运行时取值 | 缺失时的处理 |
|---|---|---|
| `@npcPoint id=key from=trigger` | 触发这段剧情的那一颗按钮，连同它朝向室内的接触面 | 走 `fail=report`，不换成身边的另一颗按钮 |
| `@npcPoint id=ring block=minecraft:bell near=key fallback=key` | 同一室内区域中与这台电键能明确配对的钟 | 让声音、视线和手势一并改用电键 |
| `@npcPoint id=work slot=operate near=key` | 报务员能站稳、手能触键的一处脚底位置 | 重发路线走 `report`。静听路线不需要这个位置 |
| `@npcPoint id=desk slot=visitor near=key` | 看得清电键且不挤占操作位的旁观位置 | 两条路线都需要它，找不到就走 `report` |
| `@npcPoint id=entry slot=entrance near=desk fallback=desk` | 能走到访客位的一处门内落脚点 | 巡线员直接在访客位开场，走位时间为 0 |

`from=trigger`、`block`、`slot` 三选一。`near` 引用已声明的目标，`fallback` 复用同类目标。`key` 和 `ring` 都是物件，`desk` 和 `entry` 都是站位。复用引用不会占用第二个位置。所有声明在提交首个 `@npcPlay` 时一起求解，保证两名演员同时有合适的位置才出场。

### 3.2 把点击和本次剧情绑定

七号站用现场已有的石按钮扮演电键。它的用途由这一段剧情赋予。换一座站房，只要任务选中正确的交互对象，下游脚本仍可用 `key` 引用它。

1. **取事件。** 在服务端已获准的 `PlayerInteractEvent.RightClickBlock` 中读取维度、实际命中格、方块注册名、命中面、相对方块的命中点和点击者当时的脚格，按事件顺序收集。忽略被取消的事件，合并同一次操作产生的双手重复事件。点空气、物品或实体不产生方块引用。
2. **选事件。** `interact` 条件支持可选的 `block` 过滤。带过滤时仅接受本次采样中首个满足条件的方块事件。其余点击不消耗触发条目。未写过滤的旧条件保留原行为。若一个组合条件分多次完成，把命中的交互与该条件的进度一起保存。
3. **锁定来源。** 命中时把引用写进该任务、阶段和触发条目的进度。只有胜出条目的引用进入待播剧情，重置条目时一并清除。团队剧情使用实际命中者的那份引用。玩家翻页、做选择或另一个人点了按钮都不能把它换掉。
4. **开演复核。** `@npcBegin site=current` 读取该引用。检查维度、区块、方块类型、安装面和朝向。允许按钮的 `powered` 变化，按当前轮廓重算接触点。双层方块和床按主方块去重，同时保留点中的部件。设备拆除、换型或无法复核时走 `fail`。

命中格由运行时保存，脚本里没有位置常量。若两颗普通按钮在同一格先后替换，且类型和朝向完全相同，单靠当前世界状态无法判断是否换过。首版按同一处设备处理。

没有方块交互的剧情也可按当前房间找物件。例如定时触发时，以触发瞬间玩家的脚格确定房间，用 `@npcPoint id=key block=minecraft:stone_button` 查找唯一候选。若有多颗按钮而没有足够依据，就走声明的回退或 `fail`。七号站采用严格的 `from=trigger`，读档时也不会自动换成这种搜索。

### 3.3 从脚下确定房间

- **先找起点。** 优先使用触发时玩家的脚格。它必须有支撑、身体空间足够，并能从点击的一侧看到命中面。原脚格不可用时，在周围 3 × 3 的范围内查找最近的合法脚格，用视线校验它与点击位置位于同一侧。墙上按钮所在格不作为脚格。
- **再找边界。** 从脚格沿可站立的地面搜索，把门所在截面以及有门楣、两侧有墙且可通行的窄开口视为房间边界，即使门开着也先停止扩展。记录室内脚格、室内非空气方块、紧邻室内的墙面方块及门。楼上和楼下按实际楼板、台阶和遮挡区分。扫描不跨越未知区块，也不请求加载区块。
- **最后缩小范围。** 道具同时接受房间边界、可达距离和可见性筛选。宽敞开间里两张桌子可能属于同一个连通区域，仍要按第 3.4 节配对。扫描边界上的方块必须有朝向室内的可见表面，避免选到薄墙另一面的铃。

**开放、破损或过大的建筑。** 扫描越界、数据不完整或没有闭合房间时，只在能复核点击来源的情况下保留局部演出。以命中面同侧的可站脚格为起点，在已知地形内沿可走地面最多搜索 3 格，要求每个候选能直接看到电键。仅求必要站位，`ring` 和 `entry` 分别退到 `key` 和 `desk`。连这一区域也无法安全放下演员时走 `fail`。没有点击来源时，不能用截断区域断言某件道具是唯一的。

### 3.4 识别物件与操作面

按钮可能没有可用的实体碰撞箱。取触点时使用方块选择轮廓 `getShape`，把点击部位投影到当前可触碰的表面。演员能否站下、手臂是否穿墙则检查实际碰撞形状 `getCollisionShape`。旋转和镜像已反映在世界中的朝向与轮廓里，无需再次套用模板变换。

给电键配铃时，先把两者分别关联到能接近其可见表面的室内脚格，再按脚格间最短可走距离配对。七号站把候选限制在 6 格内，排除穿门、隔墙和跨楼板的结果。只在**双方互为唯一最近候选**时使用独立铃。铃距两颗按钮相等、两只铃同样近、铃明显属于另一张桌子，或看不到声源时，统一用 `fallback=key`。

例如玩家点了乙桌的按钮。甲桌的铃离乙桌只有 2 格，却离甲桌只有 1 格。即使甲桌的铃是房内唯一的铃，本次也从乙桌的电键发声。距离只能说明布局关系，不能证明真实线路相连。首版未读取第三方设备私有的接线数据。

### 3.5 站位与路线一起求解

1. **生成站位。** 从目标周围的地面碰撞面取得实际脚高，半砖和台阶按真实高度处理。用演员包围盒检查头顶、身体、脚底支撑、流体、障碍物和现场占用。把玩家已经站着的位置排除。
2. **选出一组。** 操作位要求肩部到接触面在手臂可达范围内，伸手过程无遮挡。访客位要求眼睛能看到电键，身体不与报务员或手臂轨迹相交。为重发路线枚举可行的两人组合。若最近的操作位堵住唯一的访客位，换一个操作位再试。静听只求访客位。
3. **反向找入口。** 从每个可行访客位反向搜索到门内侧，保留能容纳演员、未经其他房间且不穿过报务员的路线。门上下半部只计一次，门扇、封堵和台阶使用实际碰撞复核。没有门方块时，可把两侧有墙、上有门楣且能通行的窄开口作为低优先级入口。无法确认就用访客位。
4. **按时限选择。** `speed=2 max=80` 在 20 TPS 下最多允许走 8 格。可正常入场的组合优先，再比较手部可达余量、访客视野和实际路长。完全相同的站位按设备朝向建立的局部顺序稳定选择。不同物件身份的歧义仍走回退。
5. **提交和复核。** 开场前一次性确认所有绑定。后续动作块提交前复核绑定，播放中每 3 刻、空闲时每 10 刻重新检查物件和非入口站位。独立铃失效时，把当前块中所有 `ring` 引用一起切换到 `key`。行走中被挡，只在剩余时间内沿原房间图重算到同一终点的路线。演员已出场后不再瞬移到桌边。必要目标失效或改道失败时撤场并跳到 `report`。

### 3.6 开销与存档

每次开场通过 `LoadedTownWorld` 按需读取已加载区块。`NpcRoom` 针对演员尺寸构建本场通行图，水平两轴各限制 16 格，竖直限制 32 格，最多 384 个可站点，组合搜索最多 4096 次。房间越界时按 3 格内的局部规则处理，独立物件配对范围为 6 格。

每位读者在首次提交动作块时同步完成扫描和站位选择。演员、播放进度、跳过状态按读者隔离。存档保留任务命中来源和恢复标签，重新进入时再核实现场。运行中仅复核绑定与当前路线，不逐刻重建房间。首版没有跨玩家共享地形缓存。

## 4. 演出指令与节奏

### 4.1 一个动作块，两种编排方式

| 想要的效果 | 脚本写法 | 时间如何计算 |
|---|---|---|
| 放下灯的同时转头 | 在 `@npcBlock` 后直接列出 `@npcPose who=lin` 和 `@npcLook who=lin`，用 `@npcPlay` 提交 | 每行动作从本块第 0 刻起算，单独的 `at` 可以推迟其中一行。 |
| 巡线员走到桌边再转身，报务员同时看向他 | 在块内用 `@npcTrack who=lin` 和 `@npcTrack who=op` 分别编排两人 | 各轨共用块起点，轨首可以写 `at`。轨内下一步等上一步实际完成，路线绕远只推迟巡线员自己的转身。 |

用第一条指令区分两种写法。以 `@npcTrack` 开头时，直到下一条 `@npcTrack` 或 `@npcPlay` 都属于当前轨。轨内动作继承轨首的演员，动作行省略 `who` 和 `at`。声音仍用 `source` 指定声源，起音后立即执行下一行。同一块只选一种写法。

块内只收集动作，提交前不移动演员、不播放声音。对白、选择、跳转和存档点都放在块外。提交后清空已编排的指令，保留演员最后的位置、朝向和姿态。下一块不会重复播放上一块的声音。首版不嵌套动作块。

### 4.2 指令表

| ScenarioScript 指令 | 实际行为 |
|---|---|
| `@npcBegin` | `site=current` 以本次触发来源确定搜索起点，演出无需命名。`skip` 和 `fail` 分别指定主动跳过和现场条件不成立时的脚本标签，开场绑定失败也走 `fail`。 |
| `@npcPoint` | `id` 为本场名称。`from=trigger` 取点击对象，`block` 查现场方块，`slot` 求站位。用 `near` 和 `fallback` 引用已声明的目标。 |
| `@npcCast` | `id` 为演员名。`skin` 可选 `steve`（默认）、`alex`、`ari`、`efe`、`kai`、`makena`、`noor`、`sunny`、`zuri`。`spawn` 取站位，`face` 朝向已绑定的物件或演员，`hand` 为可选的展示道具。 |
| `@npcBlock` | 开始收集一个动作块，与后面的 `@npcPlay` 配对。 |
| `@npcTrack` | 在块内开启一条顺序轨。`who` 指定演员，`at` 指定相对块起点的延迟，默认 0。 |
| `@npcMove` | 演员沿实际可走路径到达 `to`。`speed` 默认每秒 2 格，`max` 默认 80 刻。同一角色的多次移动按播放顺序写。按路程推进步态，身体朝行进方向。 |
| `@npcLook` | 在 `t` 刻内转向 `target`。演员目标取眼睛位置并跟随更新，物件目标取对应部件。到位后保持，直到换目标。 |
| `@npcPose` | `press` 伸手触碰交互面，`raise` 朝目标举起手持物，`idle` 恢复自然姿态。姿态过渡花费 `t` 刻。 |
| `@npcSound` | 从 `source` 播放一次 `n` 指定的音效。来源可为物件或演员。顺序轨内音效不占用时长。 |
| `@npcPlay` | 提交当前块，默认等所有动作完成。`min` 设置整块最短时长，`wait=0` 允许同时读对白。 |
| `@npcWait` | 等待本场唯一的异步块。若已播完，立即继续。`wait=0` 后须用它收尾，才能打开下一块。 |
| `@npcEnd` | 释放本场演员、占用、动作与声音。可选 `fade` 只改变演员透明度，默认立即撤下。没有活动演出时直接继续，重复调用无副作用。 |

### 4.3 计时与同步

时间均用刻表示，正常 20 TPS 时每秒 20 刻。`at` 和 `min` 为非负整数，默认 0。`t` 是动作持续的刻数，注视和姿态默认 6 刻。走位、视线和姿态可并行，同一演员同一通道的时间区间不能重叠。一个动作结束的同一刻允许下一个动作接手。整块时长取所有动作结束时刻与 `min` 中的最大值。先完成的轨保持终态。

**入场时长由本次布局决定。** 设实际路径长度为 `L` 格，速度为 `v` 格/秒，移动时间为 `ceil(20 × L / v)` 刻。样例速度为每秒 2 格，最多走 80 刻。报务员在第 6 刻开始转头，第 14 刻看向巡线员。巡线员到达桌旁后再花 6 刻转头，整块用时为 `max(行走刻数 + 6, 14)`。走 3 格时用 36 刻，绕行 6 格时用 66 刻。超过移动上限就重选入口或从桌边开场。已经在桌边时走位耗时为 0，整块仍用 14 刻。

| 路线与动作块 | 演出时序（从本块第 0 刻起） | 何时继续 |
|---|---|---|
| 重发 · 入场 | 巡线员边走边说，报务员在第 6 至 14 刻转头。 | 翻页和走位、转头均已完成。 |
| 重发 · 触键 | 报务员先看电键，第 6 刻开始伸手，第 18 刻触键发声并开始收手，第 24 刻开始转头。 | 第 30 刻转向巡线员。 |
| 重发 · 回铃 | 第 10、20 刻响铃，巡线员和报务员分别在第 12、22 刻转头。巡线员第 24 刻举灯。 | 第 36 刻举灯到位，停 4 刻。 |
| 重发 · 对视 | 巡线员放低灯，两人先后转向对方，同时显示对白。 | 第 12 刻对视到位，且玩家已翻页。 |
| 静听 · 举灯 | 巡线员把提灯举向无人操作的电键，保持举灯姿势。 | 举灯的 12 刻和玩家阅读都结束。 |
| 静听 · 回铃 | 前 20 刻保持安静，第 20、30 刻响铃。第 22 刻看向声源，第 34 刻开始放低灯。 | 第 44 刻放下灯，停 4 刻后显示对白。 |

### 4.4 跳过、失效与重读

`@label` 和 `@save` 都会影响现有任务的恢复位置。示例在每条路线的 `@npcBegin` 与最后一个动作之间不插入标签。断线时释放临时演员和站位，再按下表恢复。

| 恢复位置 | 重新进入时执行的内容 |
|---|---|
| `dispatch` | 播放问题背景，再进入选择。 |
| `decide` | 重新打开选项。此时还没有演员，不能用跳过演出代替决定。 |
| `send` 或 `listen` | 只重演已选路线。用保留的点击来源重新求解，原设备失效就走 `report`。 |
| `report` | 幂等执行 `@npcEnd`，重新展示值班记录，关闭对白后结束。 |

主动跳过或场地失效时，先丢弃未提交的块，取消已提交块的所有轨、待播声音、动作等待和旧页等待，随即跳到指定标签。忽略旧场次的迟到应答，避免把值班记录一并翻过。正常结束时，`fade=6` 让演员在 6 刻内淡出。跳过和失败会立即撤场。切换维度、掉线或强制终止时，运行时也要能独立清理。

## 5. 在界面上渲染生物

`@EntityLayer` 使用客户端已注册的生物渲染器。打开 HUD 或全屏对话框后，和图片一样放在 `@startLayer` 与 `@showLayer` 之间。下例先显示狼，翻页后替换成牛，最后清理。保存为 `config/fhscenario/npc_wildlife.ks` 后可用 `/fh scenario jump npc_wildlife` 单独预览。

```text
@hudDialog show=1
@startLayer
@EntityLayer n=animal type=minecraft:wolf x=624 y=64 w=800 h=720 yaw=25 scale=0.68 z=2
@showLayer
巡线员「这种脚印是狼留下的。」[l]
@er
@startLayer
@EntityLayer n=animal type=minecraft:cow x=624 y=64 w=800 h=720 yaw=-25 scale=0.68 z=2
@showLayer
巡线员「牛的蹄印宽得多，前面还分了叉。」[l]
@er
@startLayer
@freeLayer n=animal
@showLayer
@hudDialog show=0
@end
```

| 参数 | 含义 |
|---|---|
| `n` 或 `name` | 图层内的元素名。同名替换，异名可以并排显示。 |
| `type` | 生物的注册名。支持能在客户端创建且有可用渲染器的 `LivingEntity`，包括模组生物。 |
| `x y w h z` | 图层逻辑画布为 2048 × 1152。矩形以左上角和宽高指定，`z` 越大越靠前。这些是界面排版参数。 |
| `yaw pitch` | 模型相对正面的水平角和头部俯仰角，单位度，默认均为 0。 |
| `scale opacity` | `scale=1` 按包围盒等比适配，超过矩形的内容会裁剪。`opacity` 为 0 到 1，默认 1。 |

模型只在客户端创建，使用该类型的默认外观。不会生成世界实体、执行生物 AI 或参与物理碰撞。未知类型、无法创建的生物或不适配的第三方渲染器会在日志里留下原因。

## 6. 实现与验证

| 代码入口 | 职责 |
|---|---|
| `PlayerTriggers.Interaction`、`ObjectiveManager.Instance`、`NpcOrigin` | 把过滤后的交互保存在获选条目的进度中。 |
| `ScenarioParser`、`NpcSyntax` | 在加载阶段检查动作块、角色和目标引用、回退类型、出口标签。 |
| `NpcSite`、`NpcRoom`、`NpcProp` | 解析接触面，查找同室物件，联合计算可站位置与通行路线。 |
| `NpcBlock`、`NpcFlight`、`NpcStage` | 在服务端排出时间表，跟踪异步等待、阻塞改道和退出清理。 |
| `NpcFrame`、`NpcPlayback`、`NpcActor` | 按阅读者下发场次和块序号，绘制临时演员、手持物和声音。 |
| `ClientControl.EntityLayer`、`GLEntityContent` | 在现有图层里绘制生物，按元素名替换或释放。 |

脚本只为物件、站位和演员命名。名称属于当前场次，由解析器检查，运行时按名称查找绑定。独立的场次 UUID 和递增的块序号用于丢弃迟到的网络应答，脚本作者无需声明这两项。

### 实际验证

- 开发客户端使用独立测试世界，房间、按钮、门和钟由命令搭建。右键按钮后点击两条不同的选项，分别检查双人到场、转向、单人举灯和收手。正常收尾与按 **Z** 跳过都进入值班记录。拆去钟后仍能入场。
- 在全屏对白和 HUD 中调用 `@EntityLayer`，确认狼可被同名的牛替换，清理后画面恢复。第 5 节与 `docs/scenario/examples/npc_wildlife.ks` 使用相同的 HUD 示例。
- 剧情 GameTest 通过 25 项，包含 `NpcSiteGameTests.switchboard` 与 `unloadedOrigin`。覆盖触发来源存取、配铃歧义、封门回退、绕过临时障碍、移除物件和避免强加载区块。
- 单独运行 `NpcScriptTest`、`ActReloadTest`、`ScriptValuesIntegrationTest` 和 `LayerFadeTest` 通过。验证了完整脚本解析、分轨时序、非法引用、网络包往返、条件组合以及原有剧情和图层行为。

验证范围限于开发模组。没有在完整整合包中逐个验证第三方生物渲染器、多人并发、断线重入或音频听感。脚本编排与当前参数以 `docs/scenario/npc-performance.md` 和源码为准。
