# Scenario Cookbook · 剧情任务创作手册

> 版本　Current · 2026-12-31 补充方块交互筛选、生物图层与 NPC 动作包。七号站示例已在开发客户端验证，其他示例未逐一实测。
>
> 范围　Frosted Heart 的个人任务、团队剧情、KS 语言、演出与 FTB Quests 联动。`Scripts/town_scenarios` 属于独立的城镇模拟系统。
>
> 主要依据　`ObjectiveRegistry.parse`、`ObjectiveManager.Instance`、`PlayerTriggers.parse`、`ScenarioParser`、`Act`、`TeamObjectives`、`QuestConditions`、`ClientControl`、`LayerManager`、`RenderParams` 与 `Transition`。

一列夜车停在白桦站外。值班员可以去坡顶举灯，也可以留在站台等灯芯烧亮。司机收到信号后，扳道工开始预热道岔。最后，全站要决定先放哪一班车。

这段故事有三种节奏。**任务表**决定玩家什么时候能做什么，**剧情脚本**决定玩家看到什么，**执行器**记住每个人读到哪里。全书沿着这趟列车讲述三者如何配合。前半部讲写法，后半部按名称查语法和参数。

| 创作篇 | 参考篇 |
| --- | --- |
| [第一章　从一封信到两条路线](#第一章-从一封信到两条路线) | [第六章　文件与任务参数](#第六章-文件与任务参数) |
| [第二章　阶段、时间与复合条件](#第二章-阶段时间与复合条件) | [第七章　触发器与进度](#第七章-触发器与进度) |
| [第三章　追踪、存档与恢复点](#第三章-追踪存档与恢复点) | [第八章　KS 语言特性](#第八章-ks-语言特性) |
| [第四章　团队剧情与投票](#第四章-团队剧情与投票) | [第九章　指令集与参数](#第九章-指令集与参数) |
| [第五章　联动与补完剧情](#第五章-联动与补完剧情) | [第十章　渲染与界面动画](#第十章-渲染与界面动画) |
| [旧版脚本迁移对照](#11-版脚本迁移对照) | [第十一章　调试与故障定位](#第十一章-调试与故障定位) |

**参数速查**　[任务字段](#任务-json) · [条件类型](#条件类型) · [进度模板](#进度文本) · [变量](#变量作用域与类型) · [等待](#文本链接与等待) · [跳转](#流程与任务) · [声音](#对话框标题与声音) · [游戏操作](#游戏操作和客户端记录) · [管理命令](#管理命令)

**脚本与演出**　[文本样式](#翻译键颜色与文本分段) · [参数插值](#在正文和参数中代入数值) · [宏](#宏与参数表-mp) · [图层参数](#图层指令与默认值) · [图片裁剪](#图集裁剪与子图层) · [转场方向](#十五种转场) · [连续过场](#连续演出-白桦站放行) · [进度动画](#局部动画-跟随进度增长的条形)

---

## 第一章 从一封信到两条路线

一条任务可以只用两个 UTF-8 文件。JSON 写阶段和转移，KS 写对白和演出。下面两份文件构成完整的个人任务 `lantern:01_signal`，不依赖额外场景、图片或 FTBQ 数据。路径从游戏实例的服务端根目录算起。`/reload` 加载任务定义，默认按 **J** 查看任务日志。

### 任务表里的路线

```text
拆信 letter ── 等 2 秒，读信，选择地点
                  ├─ 去坡顶 hill ───── 离开起点超过 6 格 ──┐
                  └─ 留站台 platform ── 等 3 秒后交互 ─────┤
                                                        读到回信，完成
```

每一阶段都有自己的 `triggers`。条件命中时，`script` 给出要播放的片段，`next` 给出片段结束后的去向。这里把站台设成默认路线，只有选择坡顶时才由脚本改变去向。

**`config/fhscenario/objectives/lantern/01_signal.json`**

```json
{
  "name": "雪夜信号灯",
  "category": "夜班",
  "icon": "minecraft:lantern",
  "description": "末班车还没进站，值班室里只剩一盏提灯。",
  "hint": "读完留言，决定到哪里打信号。",
  "initial": "letter",
  "stages": {
    "letter": {
      "description": "拆开值班员的信",
      "triggers": [
        {
          "id": "open", "name": "等电台接通",
          "condition": {"type": "delay", "ticks": 40},
          "script": "signal#choose", "next": "platform"
        }
      ]
    },
    "hill": {
      "description": "到开阔处举灯",
      "triggers": [
        {
          "id": "walk", "name": "离开起点超过 6 格",
          "condition": {"type": "move", "distance": 6},
          "script": "signal#reply", "next": "$complete"
        }
      ]
    },
    "platform": {
      "description": "在站台发送信号",
      "triggers": [
        {
          "id": "ring", "name": "等 3 秒，再右键方块",
          "condition": {
            "type": "all",
            "conditions": [
              {"type": "delay", "ticks": 60, "display": "等灯芯烧亮"},
              {"type": "interact", "display": "发出信号"}
            ]
          },
          "script": "signal#reply", "next": "$complete"
        }
      ]
    }
  }
}
```

### 剧本里的选择

`signal#choose` 指向 `signal.ks` 的 `choose` 标签。标签标出剧本中的位置，阶段标出任务中的步骤。多个阶段可以播放同一段剧本，例如两条路线共用的 `reply`。

**`config/fhscenario/signal.ks`**

```text
@label name=choose
@fullScreenDialog show=1 y=0.65
信封背面画着两道短线，一道长线。[r]
“看见车头的灯，就照这个节奏回信。”[l]
@er
@save name=choose_place
@fullScreenDialog show=1 y=0.65
风把站牌吹歪了。你要在哪里举灯？[r]
[link l=take_hill]去坡顶，司机看得远。[endlink][r]
[link l=stay_here]留在站台，等灯芯烧亮。[endlink]
@wa

@label name=take_hill
@er
@fullScreenDialog show=0
@eval exp="route = 'hill'"
@objectiveHint text="带上灯，离开现在的位置超过 6 格。"
@end next=hill

@label name=stay_here
@er
@fullScreenDialog show=0
@eval exp="route = 'platform'"
@objectiveHint text="等 3 秒，再右键任意方块发信号。"
@end

@label name=reply
@hudDialog show=1
@if exp="route == 'hill'"
坡下的车灯转过弯，照亮了你留在雪里的脚印。[r]
@else
灯芯噼啪响了一声。车窗上一只手正擦去白霜。[r]
@endif
两短，一长。司机也看见你了。[l]
@er
@hudDialog show=0
@flag name=lantern_signal_sent
@objectiveHint text="司机已经看见信号，列车正慢慢进站。"
@end
```

`[r]` 换行，`[l]` 等待读者继续，`@er` 清页。全屏选择页上的 `link` 把文字连接到标签，`@wa` 让个人剧情停下来等一次真正的选择。普通翻页可能自动继续，不能代替必选项。

站台分支用 `@end`，按表进入 `platform`。坡顶分支用 `@end next=hill`，只覆盖这一次转移。两边都把选项写进任务变量 `route`，回信便能根据来路换一句对白。最后的 `@flag` 告诉其他任务，司机已收到信号。

**一段剧情通常只用 `@end` 收尾。** 标签不会自动阻止上一段继续向下执行。关闭对话框、清除文字、结束剧情各有独立指令。

## 第二章 阶段、时间与复合条件

列车停在信号外，道岔需要预热 12 秒。其间，扳道工可以操作开关、到远处看灯，或等备用电源接通，三件事任选两件。第 6 秒响起一声汽笛，预热结束后还要等锁销落底。

三处时间关系决定了写法。**同时进行**的要求放进同一组，**中途插播**的剧情写成事件，**先后发生**的步骤拆成两个阶段。

### 第二条任务的阶段表

**`config/fhscenario/objectives/lantern/02_switch.json`**

```json
{
  "name": "冻住的道岔",
  "description": "末班车停在信号外，扳道工需要一双帮手。",
  "hint": "预热 12 秒，同时完成下方三项中的两项。",
  "icon": "minecraft:lever",
  "visible_when": {"type": "flag", "name": "lantern_signal_sent"},
  "initial": "warm",
  "stages": {
    "warm": {
      "description": "融化锁销上的冰",
      "triggers": [
        {
          "id": "whistle", "name": "第一声汽笛",
          "mode": "event", "priority": 10,
          "condition": {"type": "delay", "ticks": 120},
          "script": "switch#whistle"
        },
        {
          "id": "heat", "name": "让道岔升温",
          "condition": {
            "type": "all",
            "conditions": [
              {"type": "delay", "ticks": 240, "display": "加热器预热"},
              {
                "type": "at_least", "count": 2, "accumulate": true,
                "display": "任选两项",
                "conditions": [
                  {"type": "interact", "display": "扳一下开关"},
                  {"type": "move", "distance": 10, "display": "离开起点超过 10 格"},
                  {"type": "delay", "ticks": 600, "display": "等备用电源接通"}
                ]
              }
            ]
          },
          "script": "switch#thawed", "next": "lock"
        }
      ]
    },
    "lock": {
      "description": "等锁销落底",
      "triggers": [
        {
          "id": "check", "name": "等 3 秒再确认",
          "condition": {"type": "all", "conditions": [
            {"type": "delay", "ticks": 60},
            {"type": "interact"}
          ]},
          "script": "switch#locked"
        }
      ]
    }
  }
}
```

**`config/fhscenario/switch.ks`**

```text
@label name=whistle
@hudDialog show=1
汽笛短短地响了一声。扳道工把耳朵贴到铁杆上。[r]
“他在问我们还要多久。”[l]
@er
他敲了两短一长。“我跟他说，咱们还在这儿。”[l]
@er
@hudDialog show=0
@end

@label name=thawed
@hudDialog show=1
冰壳裂开，底下露出半截铜销。[r]
“往后站，等它落到底。数三下，再试把手。”[l]
@er
@hudDialog show=0
@objectiveHint text="等 3 秒，再右键方块确认道岔已锁好。"
@end

@label name=locked
@hudDialog show=1
咔哒。两道铁轨终于合拢，车窗一扇扇从你跟前滑过。[r]
最后一扇窗里，有个孩子朝你举起一张车票。[l]
@er
@hudDialog show=0
@objectiveHint text="道岔已锁好，等站长发车。"
@flag name=lantern_switch_ready
@end
```

### 时间从哪里算起

`visible_when` 首次满足后任务解锁。条件后来失效也不会重新隐藏。进入 `warm` 时阶段计时归零，第一次检查计 1 tick。正常 20 tick 约 1 秒。解锁前等了多久、何时打开日志，都不会让预热提前完成。

| 阶段用时 | 任务此时记住的事 |
| --- | --- |
| 第 2 秒 | 右键了一次。内层 `accumulate` 记住开关，任选组完成 1 项 |
| 第 6 秒 | 汽笛命中。待播和阅读期间整条任务暂停检查，其他任务照常推进 |
| 汽笛读完 | `event` 默认返回 `$resume`。预热仍差 6 秒，汽笛已经消费 |
| 第 8 秒 | 离开起点超过 10 格，任选组达到 2 项。走回原点也保留 |
| 第 12 秒 | 预热达标，播放 `thawed`。如果只做过开关一项，第 30 秒备用电源也能补足第二项 |
| 读完 `thawed` | 进入 `lock`，重新等 3 秒。这里没有累计，提前交互无效 |

两个延时子项并行起算，所以备用电源在第 30 秒接通。若设计要求预热结束后再等 30 秒，第二个延时应属于下一阶段。

### 隐藏结局与优先级

下列条目与 `check` 并列时，锁销阶段就多了一个超时结局。它省略了 `script`，命中后直接失败。

```json
{
  "id": "missed", "name": "错过末班车",
  "priority": 100, "visible": false,
  "condition": {"type": "delay", "ticks": 600},
  "next": "$fail"
}
```

如果第 30 秒才交互，两个条目同时命中，优先级 100 的超时胜出。同优先级按书写顺序。每轮只执行一个胜者。若胜者返回 `$resume`，其他已命中的条目仍可在下一轮被选中。互斥结局应离开当前阶段。

## 第三章 追踪、存档与恢复点

### 玩家眼里的任务

默认 **J** 打开 Chorda UI 任务日志。左栏选择预览，右栏显示提示、阶段和条件树，底部按钮负责追踪、切换和归档。左上角 HUD 显示当前待办。归档只收起已结束的任务，可从归档记录恢复。

同一时间只追踪一条。没有追踪时，新解锁的个人任务自动补位，同时解锁多条取完整 ID 升序的第一条。已有追踪不会被普通新任务抢占。完成、失败或取消后，若没有新任务出现，也没有强制专注的团队任务，就保持空位。重登和打开日志不算新解锁。

想先读完站台上的个人剧情，可以在它的详情中勾选「专注此任务」。选择随玩家存档，追踪时生效，包括等待触发器的时间。其他任务照常记录进度，个人补完剧情留待稍后播放。其他团队任务会跳过你的对白、投票和补完，队友无需等你。作者在任务顶层写入 `"force_focus": true` 后，勾选变为只读。两种专注都允许主动切换或取消追踪。

| 情形 | 仍在推进的内容 |
| --- | --- |
| 个人任务未解锁 | `visible_when` 正常接收移动和交互 |
| 已解锁的个人任务未追踪 | 时间、标记、进度等被动条件继续。移动冻结，交互不补记。切回时平移起点，保留原有位移 |
| 条目已命中脚本 | 本任务暂停判定。未追踪时显示待播放，切换过去才播放 |
| 团队任务 | 任一队员都能触发，与个人追踪无关 |

日志把播放中和待播的剧情按触发顺序列在前面，再列其他进行中任务、调试预览的未解锁任务、已完成或失败的任务。非队列分组内按完整 ID 排序。待播顺序、触发条目、脚本入口和去向都会存档。`@queue` 及已触发的外部回调另存于所属执行器的队列。

### 书签应放在建页之前

切换追踪会收起旧对白，暂停原任务，转到新任务的待播剧情。切回或重新登录时，任务从最近执行到的 `@save name=...`、`@label name=...` 或 `*标签` 恢复，同时还原该处的调用栈。没有有效恢复点时从当前条目的 `script` 入口重读。省略 `@save` 的名字会依赖行号。

第一章的 `choose_place` 在打开窗口和生成链接之前。如果书签紧贴 `@wa`，恢复时只剩等待，玩家看不到选项。

下面是发车票的写法。恢复点后的动作会重播，变量和背包不会回滚。局部标记避免在同一轮任务里重复发票。

```text
@if exp="!ticketGiven"
@giveItem i=minecraft:paper c=1
@eval exp="ticketGiven = 1"
@endif
@save name=ticket_back
@hudDialog show=1
“收着吧，回程还要用。”[l]
@er
@hudDialog show=0
@end
```

重置任务会清掉局部标记。需要跨重置保留的个人记录可写入 `global`。累加计数和 `@queue` 同样要考虑重读的影响。

## 第四章 团队剧情与投票

道岔已经锁好。最后一张发车单需要全站商议，但只应交到一个人手中。第三条任务用 `team: true` 共享阶段和结果。第二条任务写入的是个人标记，所以这里用 `scope: count` 检查队中是否至少有一人锁好道岔。即使他已经下线，也能发车。

**`config/fhscenario/objectives/lantern/03_departure.json`**

```json
{
  "name": "最后一张发车单",
  "team": true,
  "visible_when": {"type": "flag", "name": "lantern_switch_ready", "scope": "count", "min": 1},
  "initial": "dispatch",
  "fallback": "departure#relieved",
  "stages": {
    "dispatch": {
      "description": "决定发车顺序",
      "triggers": [{
        "id": "bell", "name": "任一队员交互",
        "condition": {"type": "interact"},
        "script": "departure#vote", "next": "signal"
      }]
    },
    "signal": {
      "description": "等待回铃",
      "triggers": [{
        "id": "answer", "name": "等待 5 秒",
        "condition": {"type": "delay", "ticks": 100},
        "script": "departure#answer"
      }]
    }
  }
}
```

**`config/fhscenario/departure.ks`**

```text
@label name=vote
@fullScreenDialog show=1 y=0.65
站长摊开时刻表。“两班车，一条线。”[l]
@er
@save name=dispatch_choice
@fullScreenDialog show=1 y=0.65
先放哪班车？[r]
[link l=local]先让夜班工人回家。[endlink][r]
[link l=mail]先送走积压的邮袋。[endlink]
@wc id=dispatch_order

@label name=local
@objectiveHint text="客车先行，等待回铃。"
@jump l=sign

@label name=mail
@objectiveHint text="邮车先行，等待回铃。"

@label name=sign
@fullScreenDialog show=1 y=0.65
@critical id=dispatch_slip
@giveItem i=minecraft:paper c=1
@endcritical
站长在发车单上盖了章。[l]
@er
@fullScreenDialog show=0
@end

@label name=answer
@hudDialog show=1
铃响了两声。车尾的红灯消失在弯道后。[l]
@er
@hudDialog show=0
@end

@label name=relieved
@hudDialog show=1
“总台已经放行，今晚辛苦了。”[l]
@er
@hudDialog show=0
@end
```

### 谁触发，谁参加，谁收尾

队伍沿用 Chorda 的团队归属。阶段、时钟、条件进度、提示、结果和默认变量共用。每人保留自己的阅读位置、追踪和归档。位移从各自起点算，团队时钟每 tick 只走一次。累计组可以分工，非累计组要由同一人一次满足。

普通团队剧情触发时记录在线、已就绪且未专注其他任务的成员。中途离线、退队或转去专注其他任务时，会从当前段和已排队的段落中移除该成员及其投票。后来加入或重连的人从下一次新触发的段落参与。

如果只有读完个人序章的队员可以参加，任务顶层可加 `"participant_flag": "lantern_switch_ready"`。触发时只让已有该玩家标记的人阅读、投票和参与补完剧情。其他队员仍可触发，共享进度照常推进。无人符合时跳过脚本，普通段按配置的 `next` 转移。必须有人阅读的段落应在触发条件里也检查该标记。

**普通团队任务在开播时临时切换参与者的追踪。** 原个人剧情暂停，普通对白各自翻页。最后一人读完盖章对白，才开始 `signal` 的 5 秒。队列播空后恢复原来仍有效的追踪。连播时也可以主动切到一条专注任务。

团队任务不提供手动专注。若同时配置 `"team": true` 和 `"force_focus": true`，任务从解锁起持续吸纳符合参与条件、没有专注其他任务的队员。只切到普通任务会被拉回，先勾选个人任务的专注再切换即可暂离。中途上线或解除专注的队员从当前段开头读，先前投票已经决定的分支会自动跟随，尚未结束的投票可以参加。新成员到达前暂停计时，抵达后重新计算无新增票的 10 秒。

### 一次投票怎样结束

团队有选项的页面用 `@wc id=dispatch_order`。每人第一票有效。所有语言版本要保持投票 ID 和选项目标一致，票按目标脚本和标签合并。省略 ID 时使用文件名和节点位置。只有部分人能进入的分支里不宜安排全员投票。

| 当前状态 | 处理方式 |
| --- | --- |
| 零票，或还有读者没到同一选择点 | 等待，尚未倒计时 |
| 全员到达且至少一票 | 进入 200 个服务端 tick 的等待期，正常约 10 秒。每张新票重新计时 |
| 全员投完 | 立即结算 |
| 等待期满仍有弃权 | 按已有票数结算 |
| 最高票并列 | 并列选项中最早收到票的获胜 |

所有人一起跳到胜出分支。若成员脚本最终提交不同的 `@end next=...`，`$fail` 优先，否则取最先提交的显式去向。把共同去向写回 JSON 可以避免这种分歧。

### 让每位队员单独回答

发车顺序要投票，是否留下值夜可以各自决定。在团队脚本里用 `@personal` 调入一段个人剧情。下面两段可放在同一个文件中。团队条目从 `register` 进入。

```text
@label name=register
@personal l=night_shift
@hudDialog show=1
你的登记是「[emb exp=personalTask.choice]」。[l]
@er
@hudDialog show=0
@end

@label name=night_shift
@fullScreenDialog show=1 y=0.65
今晚，你打算留在哪里？[r]
[link l=stay]守在站台[endlink][r]
[link l=rest]回宿舍休息[endlink]
@wa
@label name=stay
@set v=choice val=值夜
@flag name=night_watch
@jump l=registered
@label name=rest
@set v=choice val=休息
@flag name=night_watch value=0
@label name=registered
@er
@fullScreenDialog show=0
@end
```

个人段里的选项只决定本人的去向。`choice` 是该玩家在本任务中的局部变量，`night_watch` 写入个人标记。每人读完后从自己的 `@personal` 下一行继续。若个人段在另一个文件里，可用 `@personal s=roster l=night_shift`。同一段中较早返回的人仍须等其他人读完，团队才会进入下一阶段。

回到团队脚本后，`@flag name=ready` 会写入团队。若只登记本人，可写 `@eval exp="personal.flags.ready = 1"`。用 `@if exp="personal.flags.night_watch"` 判断执行人是否值夜，用 `@if exp="flagCount('night_watch') >= 2"` 判断已登记的队员是否够两人。人数取求值当时的记录。若要统计全员最终答案，把判定放到下一阶段。

### 临界区里只放一次性操作

`@critical id=dispatch_slip` 与 `@endcritical` 之间的指令只由本段首位进入者执行，其余人直接跳到块后。示例中的一张纸归执行者。全队只加一次的共享计数也放在块内。人人都要得到的奖励应放在块外。

同段重复进入或重播不会再次执行同一 ID，新触发的段落重新计数。归属在进入时登记，执行者中途离开也不会有人接手。临界区宜短，选项和等待读者的对白放在外面。个人剧情会照常执行整个块。

## 第五章 联动与补完剧情

总台有时会通过另一套任务系统放行列车。这时发车已经是既定结果，剧情只需要交代谁接手了夜班。

第四章已配置 `"fallback": "departure#relieved"`。若要与 FTB Quests 双向同步，在同一任务顶层再加入 `"ftb_quest": "0123456789ABCDEF"`，示意值换成实际 Quest 的十六进制 ID。

| 事件 | Scenario 结果 | 后续 |
| --- | --- | --- |
| 正常走到 `$complete` | 完成 | 回写绑定的 FTBQ 任务，本任务不播补完剧情 |
| 走到 `$fail` | 失败 | 不回写，不播补完剧情 |
| FTBQ 任务先完成 | 尚未结束的绑定任务立即完成，包含隐藏任务 | 自动播放已配置的 `fallback` |
| 管理员 `complete` 或脚本 `@forceObjective` | 强制完成指定 Scenario 任务 | 同样播放 `fallback`，该路径不主动回写 FTBQ |
| 调试面板点某条件的「完成」 | 只跳过该条件 | 仍走正常脚本和阶段转移 |

强制完成会取消被替换的等待、投票与待播内容，保留任务局部变量，**先写入结果，再播放补完剧情**。补完脚本以 `@end` 收尾，不能重写结果。已结束的任务不会重复播放。个人补完自动执行，遇到团队连播或正在专注其他任务时会延后。团队补完由符合参与条件的在线成员共同执行，一次性操作仍放进临界区。

绑定后，已解锁任务的详情可通过「查看任务书」打开对应页面。内联的 FTBQ 条件（含嵌套组）省略 `quest` 时继承 `ftb_quest`，显式指定时以该值为准。例如 `"visible_when": {"type":"quest_ready"}` 沿用任务书前置关系。独立 `player_triggers` 文件仍需写明 `quest`。

FTBQ 进度属于队伍，绑定个人任务也可能使队友的对应任务完成。登录和重载会补查先前的完成记录。重置 Scenario 不会清掉 FTBQ 记录。未安装 FTBQ 时忽略绑定，独立的 `fallback` 仍可用。只想检查外部进度而不联动结算时，用第七章的条件。

---

## 第六章 文件与任务参数

### 目录与加载顺序

下表的 `config/` 在服务器上，`data/` 相对数据包根目录，`assets/` 相对每个客户端使用的资源包根目录。任务 ID 按相对路径生成，文件里无需填顶层 `id`。资源 ID 用小写英文、数字、下划线等合法资源路径字符。

| 文件 | 在配置或脚本中怎么写 |
| --- | --- |
| `config/fhscenario/objectives/lantern/ch1/signal.json` 或 `data/lantern/scenario/objectives/ch1/signal.json` | 任务 `lantern:ch1/signal` |
| `config/fhscenario/objectives/signal.json` | 任务 `frostedheart:signal` |
| `config/fhscenario/player_triggers/lantern/ring.json` 或 `data/lantern/player_triggers/ring.json` | 条件引用 `"trigger": "lantern:ring"` |
| `config/fhscenario/player_triggers/ring.json` 或 `config/fhscenario/ring.json` | 条件引用 `frostedheart:ring`。脚本根目录只读取直接放在这里、含 `condition` 的 JSON 对象 |
| `config/fhscenario/ch1/signal.ks` | 任务入口 `"script": "ch1/signal#reply"`，脚本跳转 `@jump s=ch1/signal l=reply` |
| `config/fhscenario/zh_cn/ch1/signal.ks` | 简体中文玩家优先使用的同名脚本 |
| `assets/lantern/textures/gui/night.png` | `@ImageLayer n=sky s=lantern:night.png` |

- 同 ID 的有效任务定义优先取 `config/fhscenario/objectives/`。外部触发器依次优先取 `player_triggers/`、脚本根目录、数据包。覆盖以整份定义为单位。
- `/reload` 重新登记 JSON。客户端就绪后自动检查各任务，包括未解锁任务。无需在 `init.ks` 登记。改 KS 后让脚本重新加载，正在播放的页可能仍用旧内容。同文件跳转可复用已加载脚本。
- `FHScenario.loadScenario` 先查询已注册的场景提供器，再找玩家语言目录，最后找通用 KS。`empty` 是内置空场景。翻译时保留相同的入口、恢复点、选项目标、投票 ID 和临界区 ID。
- 名称、分类、说明、提示、阶段说明、条件文字和进度可以写原文，也支持 `{翻译键}`。例如 `"name": "{lantern.signal.title}"` 由每位玩家的客户端资源包翻译。
- `script` 与 `fallback` 省略 `#标签` 就从文件开头开始。任务入口 `signal#reply` 先找 `@label name=reply`，再试 `*reply`。脚本内 `l=` 和外部定义的 `label` 按原名精确匹配，星号标签要写 `l=*reply`。建议统一使用 `@label name=...`。

### 任务 JSON

| 层级 | 键与默认值 | 用途 |
| --- | --- | --- |
| 任务 | `initial`、`stages` 必填 | 起始阶段名必须存在。`stages` 是以阶段名为键的对象 |
| 任务 | `name` 默认完整 ID，`icon` 默认 `minecraft:book` | 日志标题和物品图标 |
| 任务 | `category`、`description`、`hint` 默认空串 | 分类、简介、初始提示 |
| 任务 | `visible_when` 默认成立，`team` 默认 `false` | 首次显示条件、是否共享团队进度 |
| 任务 | `force_focus` 默认 `false` | 个人任务在追踪时强制专注，团队任务从解锁起持续吸纳未专注的合资格队员 |
| 任务 | `participant_flag` 默认空串 | 团队剧情参与者所需的玩家标记，空串表示不要求标记 |
| 任务 | `ftb_quest`、`fallback` 默认空串 | 联动任务 ID、强制完成后的脚本入口，两者可以单独配置 |
| 任务、触发条目 | `rewards` 默认空数组 | 任务完成或条目被选中时写入同一任务的[奖励收件箱](stages.md#任务和触发器奖励)，支持 `experience`、`item`、`command` 混排 |
| 任务、触发条目 | `reward_mode` 任务默认 `per_player`，条目默认沿用任务 | 团队任务按当时成员每人一份，或用 `team_once` 让全队共享一份 |
| 阶段 | `description` 默认空串，`triggers` 必填 | 当前步骤说明和非空数组 |
| 条目 | `id` 必填 | 阶段内唯一的非空字符串，存档据此区分进度 |
| 条目 | `condition`、`trigger`、直接写 `type` 三选一 | 内联条件、复用已登记定义、平铺条件。推荐前两种 |
| 条目 | `name`、`progress`、`icon` | 名称默认条目 ID。直接引用时默认沿用引用的名称和进度模板。条目图标优先于条件图标 |
| 条目 | `visible: true`、`priority: 0` | 隐藏仍会判定。优先级大的先选，同值取数组中靠前者 |
| 条目 | `script` 默认空串，`mode` 默认 `branch` | 要播放的片段，以及省略 `next` 时采用的规则 |
| 条目 | `next`、`once: true` | 结束去向，以及恢复本阶段时是否消费该条目 |

### `next` 的取值

| `next` | 提交后发生什么 |
| --- | --- |
| `"platform"` 等已定义阶段名 | 进入该阶段，清空阶段进度并重新取起点。任务局部变量保留 |
| `"$resume"` | 继续本阶段，保留其他条目的计时、命中和累计进度。`mode: "event"` 的默认值 |
| `"$reset"` | 重新进入本阶段，清空本阶段所有条目的进度。任务局部变量仍保留 |
| `"$complete"` | 正常完成。`mode: "branch"` 的默认值 |
| `"$fail"` | 记为失败，停止推进 |

`$resume` 时，`once: true` 消费本条目，`once: false` 则重开本条目的计时和累计记录。已成立的 flag 和仍超出起点的位移可以马上再次命中。若要连同测距起点一起换掉，可进入新阶段。

## 第七章 触发器与进度

### 条件类型

以下对象适用于 `visible_when`、条目的 `condition` 和组合的 `conditions`。`display` 为子项说明，`icon` 为物品 ID。外层条目显示 `name`。

| 写法 | 判定 |
| --- | --- |
| `{"type":"delay","ticks":60}` | 本轮已过至少 60 个服务端 tick。填正整数，正常 20 tick 约 1 秒 |
| `{"type":"move","distance":6}` | 当前位置到起点的三维直线距离**严格大于** 6 格。默认 0.5，允许 0，不能为负 |
| `{"type":"interact"}` | 本轮服务端收到玩家的 `PlayerInteractEvent`，包括一般交互。加上可选的 `"block":"minecraft:stone_button"` 后只接受该方块的右击。任务可用 `@npcPoint id=key from=trigger` 绑定实际点击的方块，见[七号站的回铃](npc-performance.md)。 |
| `{"type":"flag","name":"lantern_signal_sent"}` | 个人任务检查个人或团队任一为真。团队任务只检查团队。加 `"value":false` 对最终判定取反 |
| `{"type":"flag","scope":"personal","name":"ready"}` | 只检查当前采样队员。换成 `"team"` 只查团队 |
| `{"type":"flag","scope":"count","name":"ready","min":2}` | 当前队伍中至少两人有该个人标记，包括离线成员。`min` 默认 1 |
| `{"type":"advancement","id":"minecraft:story/mine_stone"}` | 玩家已完成指定原版进度，先前取得也算 |
| `{"type":"quest_ready","quest":"0123456789ABCDEF"}` | FTBQ 队伍已满足前置依赖，使用 `areDependenciesComplete` |
| `{"type":"quest_start","quest":"0123456789ABCDEF"}` | FTBQ 队伍可开始积累进度，使用 `canStartTasks`。在 `flexible` 模式下无需完成前置 |
| `{"type":"quest_complete","quest":"0123456789ABCDEF"}` | FTBQ 的 Quest 已满足 `isCompletedRaw` |
| `{"type":"task_complete","quest":"0123456789ABCDEF","task":0}` | FTBQ 子任务的 `isCompletedRaw(team)` |
| `{"type":"task_team_complete","quest":"0123456789ABCDEF","task":0}` | FTBQ 队伍记录 `team.isCompleted(task)` |

FTBQ 条件需要安装 FTB Quests，否则含这些条件的定义无法加载。`task` 是从 0 起算的子任务序号，默认 0。条件在本轮第 1、11、21…刻采样。与瞬时交互并用时，累计组可以记住两者在不同刻的命中。

| 组合 | 直接子项的完成要求 |
| --- | --- |
| `all` 或 `and` | 全部 |
| `any` | 至少一项 |
| `at_least` | 至少 `count` 项，整数范围为 1 到直接子项数 |

每组需要非空 `conditions`。默认 `accumulate: false`，同一次检查就要满足要求。改成 `true` 后记住已满足的子项，同一项重复做只算一次。子组在父组只算一项。每组独立决定是否累计，即使外层尚未满足，内层仍会接受操作。

两次相同的 `interact` 写在一组会读到同一次交互。需要连续两次交互时用两个阶段。

### 进度文本

省略 `progress` 时，等待显示用时和目标秒数，到目标封顶。移动显示例如 `5.2/6.0 m`，组合显示已满足数和所需数。累计组内已完成的移动项保留满进度。常规快照每 10 tick 检查一次。

| 条目的 `progress` 模板 | 结果 |
| --- | --- |
| `"已等待 {seconds} 秒（{ticks} 刻）"` | 本轮触发器从开始到命中的时间。整秒向下取整，等待其他子项时可能超过某个延时子项的目标 |
| `"距离 {distance} 格"` | 直接 `move` 给出 `当前/目标`，不用手写第二个分母。组合外层给出实际位移 |
| `"已满足 {count}/{required}"` | 最外层组合本次满足的子项数和门槛。嵌套示例中外层预热和任选组各占一项 |

`@objectiveHint text="等待回铃"` 替换当前任务提示，`text=""` 清空。修改跨阶段和重登保留。团队任务共用该提示。

### 一份条件的两种用法

独立定义可以被任务引用，也能在玩家标记置真后监听并安排回调。以下文件登记为 `lantern:ring`。

**`config/fhscenario/player_triggers/lantern/ring.json`**

```json
{
  "name": "等候回电",
  "flag": "lantern_call",
  "progress": "已等 {seconds} 秒",
  "condition": {"type": "delay", "ticks": 100},
  "scene": "radio_call",
  "label": "answer"
}
```

**任务引用**　`{"id":"ring","trigger":"lantern:ring","script":"departure#answer"}` 复用条件，直接引用的条目还可继承名称和进度模板。此时不要求设置 `lantern_call`，也不会自动执行 `radio_call`。任务条件树可嵌套 `trigger`、`condition` 或直接写 `type`。独立定义自身的条件树使用 `type`。

**独立回调**　同一份定义也可配合下面的 `config/fhscenario/radio_call.ks` 使用。

```text
@flag name=lantern_call
@wt

@label name=answer
@flag name=lantern_call value=0
@hudDialog show=1
电报机又响了。“这里是白桦站，收到。”[l]
@er
@hudDialog show=0
@end
```

`@flag` 本身不会等待。`@wt` 把执行权交给队列，命中后从回调入口接着读。`flag` 省略时使用完整资源 ID。`scene` 省略时沿用当前文件，`label` 省略时从指定文件开头读。两者都省略的定义只供引用。内置 `player_start` 标记在移动超过半格或交互后回到同一文件的 `*st`。

一个标记可以启动多个监听。每个定义命中一次，重复置真不重启，置假取消未命中项，再置真才开启新一轮。活动监听保留登记时的定义。**外部监听重连后重新计时、测距和累计**，只恢复未消费的监听。任务阶段的进度则随存档延续。外部 `progress` 仅支持 `{ticks}`、`{seconds}` 和一位小数的实际 `{distance}`。

## 第八章 KS 语言特性

### 一段脚本怎样运行

`.ks` 是场景文件。`Act` 是玩家读这一段故事时的执行状态，里面有当前位置、返回路径、排队片段和正在组织的对白。普通剧情可以从文件开头进入，任务则由触发条目的 `script` 指定入口。换到另一个文件不会自动换任务，也不会新建一份任务变量。

每位玩家同一时间只有一个前台在读。服务端按顺序执行指令，直至遇到等待、结束或用完这一刻的执行预算。移动、时间等任务条件由任务系统另行检查。一条支线可以在玩家读主线时命中，成为待播剧情。

| 需要的效果 | 脚本怎样安排 |
| --- | --- |
| 等玩家读完再说下一句 | `[l]` 等继续，`[p]` 继续后清页。两者都留在当前剧情 |
| 让一段文字一次出现 | `@nowait` 与 `@endnowait` 包住这段文字，再单独决定是否等待 |
| 让角色停顿半秒 | `@delay t=10` 暂停当前脚本，恢复时执行下一条 |
| 等外部事件，先让其他剧情播放 | 先登记监听，再 `@wt` 交出前台。命中后从回调目标开始 |
| 读完来信才开始计时 | 本段 `@end`，让下一阶段的 `delay` 条件开始计时 |

下面的 `config/fhscenario/night.ks` 是一段独立对白。它不需要任务变量，也可以作为任务的 `"script": "night"` 使用。

```text
@hudDialog show=1
@nowait
&6白桦站&r  23:40[r]
@endnowait
电报机吐出一张窄纸条。[p]
@save name=night_message
@hudDialog show=1
“末班车已过北坡。”[l]
@delay t=10
[r]“请留一盏灯。”[l]
@er
@hudDialog show=0
@end
```

站名立即显示，纸条的内容另起一页。第二页第一句读完后停顿，再在同一页另起一行。`[l]` 保留文字，后面的 `[r]` 才决定换行。`[p]` 要跟在有待显示文字的地方，写在 `[r]` 或 `[endlink]` 之后可能没有剩余文字可等。

### 两种命令写法与转义

`@` 从命令名读到行末，同一行不能再接对白。`[...]` 在右方括号处结束，可以连续书写。文件里的回车用来组织源代码，画面换行用 `[r]`。正文中的空格会作为文字保留。注释从 `#` 开始，适合单独成行。

```text
# 名字和内容放在同一行，末尾等待
@eval exp="speaker = '夜班站长'"
&6[emb exp=speaker]&r：“这里是白桦站。”[l]
[er][hudDialog show=1]值班记录 [sharp]17[r]
原文写着 \[已签收]，落款是 \@北坡。[l]
```

命令参数含空格、井号或行内右方括号时用英文双引号。参数内部的双引号写成 `\"`。KS 外层的反斜杠只让下一个字符失去特殊含义，`\n` 不会令对白换行。字符串进入表达式或客户端富文本时还要经过各自的解析。

| 需要显示的内容 | KS 正文写法 |
| --- | --- |
| `#17` | `[sharp]17` 或 `\#17` |
| 字面量 `[l]`、`@end` | `\[l]`、`\@end` |
| 一个 `&` | `&&`，由客户端文本解析器处理 |
| 字面量 `{station}` | `\\{station}`，第一层留下一个反斜杠，第二层把左花括号当普通文字 |

`if`、`eval`、`emb`、`call`、`label` 等解析关键字按小写写。普通注册命令名忽略大小写，参数名区分大小写，例如 `hideIcon`。布尔参数用 `1` 和 `0`。JSON 布尔量用 `true` 和 `false`。

### 翻译键、颜色与文本分段

服务端先把相邻正文、`emb` 的结果和条件分支选中的文字拼在一起。客户端收到一段后，再解释其中的 `{翻译键}` 和 `&` 样式。`[r]`、`[l]`、`[p]`、`[link]`、`[endlink]` 以及切换 `nowait` 等操作会提交或分隔文本，翻译键与样式码应在同一段内写完整。

例如资源包 `assets/lantern/lang/zh_cn.json` 含有两个词条。

```json
{
  "lantern.route.hill": "北坡信号已收到。",
  "lantern.route.platform": "站台信号已收到。"
}
```

第一章已把路线存入 `route`。下面两行是同一效果的两种写法，变量取 `hill` 时都显示“北坡信号已收到。”。

```text
&6{lantern.route.[emb exp=route]}&r[l]
&6{[if exp="route == 'hill'"]lantern.route.hill[else]lantern.route.platform[endif]}&r[l]
```

`{lantern.route.[l]hill}` 会在键名中间等待，客户端拿到两段不完整的文字。链接同理，译文应整个放在 `[link l=take_hill]{lantern.route.hill}[endlink]` 里面。翻译词条可以带样式，剧情命令仍写在 KS 里。

| 写法 | 效果 |
| --- | --- |
| `&0` 至 `&9`、`&a` 至 `&f` | Minecraft 预设颜色。例如 `&6` 金色，`&c` 红色 |
| `&l`、`&o`、`&n`、`&m`、`&k`、`&r` | 粗体、斜体、下划线、删除线、混淆、重置 |
| `&\#F6C971白桦站&r` | 正文中转义井号。双引号参数可直接写 `text="&#F6C971白桦站&r"` |
| `{\@font F204 chorda:default -44224}` | 正文中指定字形、字体和颜色。四位十六进制按字符编码读取，字体资源需含对应字形 |

### 在正文和参数中代入数值

正文用 `emb`，普通命令的参数用 `@表达式;` 或 `$表达式;`。完整脚本放在 `@{脚本};` 或 `${脚本};` 内，用 `return` 返回结果。

```text
@eval exp="station = '白桦站'; arrived = 2; total = 5;"
@showTitle t="$station;" st="还差 @total-arrived; 人"
已到 [emb exp="if (arrived < 10) return '0' + arrived; return arrived;"] 人，共 [emb exp=total] 人。[l]
```

副标题为“还差 3 人”，正文为“已到 02 人，共 5 人。” 同一规则也可驱动数值参数，例如 `@delay t="@{let ticks = 2 * 20; return ticks;};"` 等待 40 刻。单写 `t=2*20` 不会触发计算。

### 变量、作用域与类型

`eval` 和 `emb` 都只接受一个非空的 `exp` 参数。把赋值、复制和格式化写进表达式。旧脚本中的 `v`、`var`、`s`、`v2` 和 `format` 等额外参数会导致解析失败。

| 写法 | 含义 |
| --- | --- |
| `@eval exp="total = 2 + 3"` | 计算表达式并赋值 |
| `@eval exp="route = 'hill'"` | 保存字面文本 |
| `@eval exp="copy = route"` | 复制变量的值 |
| `@eval exp="a = 2; b = a + 1"` | 依次执行多条语句 |
| `[emb exp="String(total).padStart(3, '0')"]` | 把非负整数转成文本，左侧补零至至少三位 |
| `route`、`ticket.rows[0]` | 当前任务局部变量，跨阶段保留。团队任务内全队共享，个人任务与个人插段中各自保存 |
| `global.route`、`global['route']` | 团队脚本使用团队全局，个人脚本使用玩家全局。不同任务共享各自的全局表 |
| `global.flags.x` | 团队脚本只读写团队标记，也可用 `flags.x`。个人脚本读取个人或团队任一为真，写入只改个人。个人任务中单写 `flags.x` 仍是局部字段 |
| `personal.x`、`personal.flags.x` | 显式读写当前执行人的个人全局变量和个人标记。名称含冒号可写 `personal.flags['lantern:x']` |
| `personalTask.route` | 当前执行人在本任务内的个人局部变量，与 `@personal` 插段中的 `route` 共用 |
| `flagCount('ready')` | 当前队伍中个人标记为真的人数，含离线成员。每人最多计一次，团队标记不计入 |

类型为 `null`、`number`、`string`、`object`、`array`。数组可混合类型，从 0 开始，向 `a[a.length]` 赋值可追加。字符串也支持下标和 `length`。对象支持点号和方括号。赋值按值复制。对象键应避开内部使用的 `$fh:value` 和 `$fh:null`。

### 表达式

- 假值包括缺失变量、`null`、0、NaN、空字符串。负数、非空字符串（包括 `'0'`）、空数组和空对象都为真。比较结果和 `true`、`false` 用 1、0 表示。
- `!` 取反，`&&` 和 `||` 短路并返回选中的操作数。`==`、`!=` 允许数值与数字字符串比较，`===`、`!==` 同时检查类型。`< <= > >=` 比较两个字符串时按字典序。
- `+` 遇字符串会拼接。`- * / %` 按数字运算。`**` 为乘方，`^` 为按位异或。除数可能为零时可写 `b === 0 ? 0 : a / b`。
- `typeof(x)`、`Number(x)`、`String(x)` 查询或转换类型。数学函数包括 `abs`、`sqrt`、`ceil`、`floor`、`round`、`log`、`log10`、`exp`、`sin`、`cos`、`tan`、`sinf`、`cosf`、`rad`、`deg`、`min`、`max`。`if(x,a,b)` 按 `x > 0` 取值，`evl(x,b)` 在 x 非有限时返回 b。

### 分支、循环与脚本块

剧情中穿插对白时用 `@if exp=...`、`@elsif exp=...`、`@else`、`@endif`。循环可用 `@while exp="i < 5"` 配 `@endwhile`，或 `@for v=i from=0 to=5 step=1` 配 `@endfor`。`from` 默认 0，`step` 默认 1，可为负，不能为零。`to` 不含终点。`@break` 退出，`@continue` 进入下一轮。

集中计算时用 `@script` 和 `@endscript`，也支持 `[script]` 与 `[endscript]`。两端各自独占一行。下面这张车票有三排有效孔，输出 `006`。

```text
@script
ticket = {rows:[2, null, '1', 3], total:0};
for (let i = 0; i < ticket.rows.length; i++) {
    if (ticket.rows[i] === null) continue;
    ticket.total += Number(ticket.rows[i]);
}
@endscript
票孔总数 [emb exp="String(ticket.total).padStart(3, '0')"][l]
```

脚本支持 `//`、`/* ... */`、函数和流程控制。花括号内的 `let` 仅在当前块及其闭包中可见，`var` 属于所在函数或顶层。字符串中的剧情标记按原文处理，块内不执行剧情指令。

## 第九章 指令集与参数

下表使用实际的脚本参数名。尖括号表示待填参数，方括号在参数列表示可选。无参数指令可独占一行，如 `@er`，也可夹在正文中写成 `[er]`。变量、分支和循环语法见[第八章](#第八章-ks-语言特性)。

### 现场演出与动作包

用 `@npcBegin` 建场，`@npcPoint` 和 `@npcCast` 声明站位与演员。在 `@npcBlock` 与 `@npcPlay` 之间写 `@npcAction id=twr:gesture/wave who=lin` 即可挥手。场次结束用 `@npcEnd` 释放演员。站位、走位和等待见[演出手册](npc-performance.md)，制作动作、分轨、变速、触键与递物见[动作包手册](npc-actions.md)。

### 文本、链接与等待

| 指令 | 参数 | 行为 |
| --- | --- | --- |
| `r`、`sharp` | 无 | 换行、输出 `#` |
| `l`、`p`、`er` | 无 | 普通继续、继续后清页、立即清页。`p` 在无待发正文或不等待时可能直接清页 |
| `nowait`、`endnowait` | 无 | 开始、结束文字不等待模式 |
| `link`、`endlink` | `[s=文件] l=标签 [lid=链接标识]` | 包住可点击文字，省略 `s` 指当前文件。`endlink` 无参数 |
| `nolink` | 无 | 清除当前登记的链接 |
| `choice` | 从 1 连续编号的 `text1`、`l1`，可选跨文件目标 `s1` 和团队投票标识 `id` | [单选弹窗](user-guide.md#5-制作两个选择)，自带等待，替换当前链接。例 `@choice text1="返回营地" l1=camp text2="沿路前进" l2=road` |
| `wa` | 无 | 等个人选项点击，普通继续不能代选。选项后需保留分支代码 |
| `wc` | `[id=投票名]` | 客户端等待。有链接的团队剧情进入投票，个人剧情可能自动继续 |
| `wt` | 无 | 等待排队目标或外部回调 |
| `delay` | `t=正整数` | 脚本内停顿，单位 tick，可被跳过。硬性限时用任务条件 |
| `wr`、`wtr` | 无 | 等图层提交、等转场结束。`wr` 不保证图片已绘制到屏幕 |

默认 **Z** 请求继续。`autoModeInterval` 默认 40 tick，范围 0–500。个人必选用 `wa`，团队投票用 `wc`。团队普通翻页前应清掉上一组选项，避免残留链接使普通页进入投票。

### 流程与任务

| 指令 | 参数 | 行为 |
| --- | --- | --- |
| `label`、`save` | `name=名字` | 标签与恢复点。`save` 可省略名字 |
| `jump` | `[s=文件] [l=标签]` | 直接跳转，只有文件时从头开始 |
| `call`、`return` | `[s=文件] [l=标签] [n=调用点名]` | 调用片段并返回下一条指令。`s/l/n` 别名为 `storage/label/name`。`return` 无参数 |
| `queue` | `[s=文件] [l=标签]` | 排入所属执行器，等其可接收队列工作时取出。相对标签入队时绑定当前文件 |
| `end` | `[next=阶段或特殊去向]` | 结束当前段并清空任务调用栈。普通剧情用无参数形式 |
| `flag` | `name=标记 [value=表达式]` | 默认真，`value=0` 清除。团队脚本写团队，个人脚本写个人 |
| `personal` | `[s=文件] [l=标签]` | 团队脚本调用个人插段，至少给一项。省略文件时使用当前文件。以 `@end` 返回 |
| `objectiveHint` | `text=提示` | 覆盖正在播放的任务提示 |
| `forceObjective` | `id=完整任务ID` | 强制完成指定任务，按配置播放补完剧情 |
| `critical`、`endcritical` | `[id=临界区名]` | 成对包围团队一次性操作。省略 ID 时按文件与节点位置区分 |

### 跳转、调用和排队的区别

同一段口令可以被多处复用。`jump` 改变下一条指令的位置，`call` 额外记住返回地址，`queue` 只登记以后要去的入口。下面的独立脚本把三种情况放在一起。

```text
@hudDialog show=1
@call l=sign_on n=night_call
“末班车已到站。”[l]
@er
@queue l=receipt
“等总台回执。”[l]
@wt

@label name=sign_on
“这里是白桦站。”[r]
@return

@label name=receipt
@er
@hudDialog show=1
“收到，可以交班。”[l]
@jump l=close

@label name=close
@er
@hudDialog show=0
@end
```

实际读序是“这里是白桦站” → “末班车已到站” → “等总台回执” → “收到，可以交班”。`@queue` 这一行已经把回执排好，`@wt` 一交出前台便可取出它。需要真正等五秒时，用[外部回调](#一份条件的两种用法)代替预先入队。`@wt` 不会自动从下一行往下读。

跨文件调用写 `@call s=common l=sign_on n=night_call`。`s` 省略表示同文件，`l` 省略表示从开头读。`n` 给调用点命名，供返回定位。未命名时保存节点序号，更新调用者脚本可能使旧存档的返回位置偏移。需要在子程序内放恢复点时，宜保留唯一且稳定的调用点名。普通跳转精确匹配标签，`*sign_on` 要写 `l=*sign_on`。

### 宏与参数表 mp

宏让一小段脚本可以像指令一样接受参数。`@macro` 在执行到这一行时登记宏入口，随后仍会走进宏体。`@endmacro` 会清除 `mp` 并返回调用者。因此定义段本身也要有返回地址。下面用一次 `call` 登记，第一次经过时没有 `mp.text`，跳过输出。

```text
@call l=define_radio
@hudDialog show=1
@radio who="总台" text="请报站名。"
@radio who="值班员" text="白桦站。"
@er
@hudDialog show=0
@end

@label name=define_radio
@macro name=radio
@if exp="mp.text"
&6[emb exp=mp.who]&r　[emb exp=mp.text][l][r]
@endif
@endmacro
```

宏参数按字符串存入当前作用域的 `mp`，参与计算时可用 `Number(mp.count)`。嵌套调用会覆盖同一个 `mp`。宏登记在运行上下文中，不随任务调用栈保存。需要跨重登恢复的长对白宜用具名 `call`，宏适合短格式化片段。`@include s=...` 当前没有展开文件的实现。

### 对话框、标题与声音

| 指令 | 参数与默认值 | 行为 |
| --- | --- | --- |
| `hudDialog` | `show=1/0` | 显示 HUD 对白或关闭当前对话，不锁定移动 |
| `fullScreenDialog` | `show=1/0`，新窗口 `x=0.1 y=0.85 w=0.8` | 全屏对白，文字区域按屏幕比例。`m` 写入对齐标记，当前绘制仍居中 |
| `speed` | `v=正数` | 乘客户端 `textSpeed`，后者默认 1。初始速度约每 2 tick 一字。`space` 当前未使用 |
| `actTitle` | `[t=标题] [st=副标题]` | 章节 HUD 标题，可传空串清除 |
| `showTitle` | `[t=标题] [st=副标题]` | 游戏标题。当前实现接收 `in/show/out`，但没有应用这三个时长 |
| `displayTip` | `id=提示ID` | 发送已定义的通用提示 |
| `bgm`、`stopbgm` | `n=声音ID` | 播放已注册的背景音乐、停止背景音乐。停止指令无参数 |
| `sound`、`stopAllsounds` | `n=声音ID [repeat=0]` | 播放音效，正值循环。停止指令无参数，只停止剧情记录的音效 |

声音的 `n` 也可写 `name`，例如 `@sound n=minecraft:block.bell.use`。全屏对话期间玩家下坐骑、停止使用物品，移动和世界交互暂停并临时免伤。关闭、切回 HUD、快速连按五次 Esc、离线或服务器连续 200 tick 未收到保活都会解除保护。退出画面本身不会替任务提交选择。

### 游戏操作和客户端记录

| 指令 | 参数 | 说明 |
| --- | --- | --- |
| `giveItem` | `i=物品ID [c=数量] [n=SNBT]` | 给当前执行者物品，数量未填或为 0 时给 1 |
| `mobEffect` | `e=效果ID a=增幅 t=刻数 [hide=0] [hideIcon=0]` | 增幅从 0 开始，两开关分别隐藏粒子、图标 |
| `setResearchAttribute` | `k=键 v=数值` | 写入研究系统的数值属性 |
| `gameCommand` | `cmd="命令" [asPlayer=0] [op=0]` | `cmd` 别名 `command`。默认服务端执行，可改为玩家源。`op=1` 临时授予玩家 OP。`@p` 替换为本人名字，`@x @y @z` 替换为方块坐标 |
| `completequest` | `q=任务ID` | 直接完成 FTBQ Quest |
| `completetask`、`showTask` | `q=任务ID t=序号` | 分别完成、显示 FTBQ 子任务，序号从 0 起 |
| `setCookie`、`sendCookie` | `k=键` 和 `var/str/exp` 之一 | 批量暂存客户端记录，再用无参 `sendCookie` 发送 |
| `getCookie`、`requestCookie` | `k=键` | 登记待读的键，无参 `requestCookie` 请求并等待客户端回包。返回值写到玩家全局 `client.键`，任务中读 `personal.client.键` |

## 第十章 渲染与界面动画

### 画布、对白和点击区域

一幅画面可以同时包含背景、发光的线路、站牌和可点击的对白。前三者属于图层，最后一项由对话框排版。**画在图层里的字不会自动变成选项。** 有交互的文字写在正文的 `[link]` 与 `[endlink]` 之间。

| 显示方式 | 画面与输入 |
| --- | --- |
| 未打开对话框 | 正文可以进入聊天栏。图层需要先有 HUD 或全屏对话框 |
| `@hudDialog show=1` | 画布叠在游戏画面上，正文沿用聊天栏排版。玩家可以行动，适合路标和电台字幕 |
| `@fullScreenDialog show=1 x=0.1 y=0.72 w=0.8` | 独立剧情屏幕。先绘图层，再绘对白和链接。对白框从屏幕高度 72% 处开始，左右各留 10% |
| `@er` | 清对白和已登记的链接，保留画布 |
| `@fullScreenDialog show=0` 或 `@hudDialog show=0` | 关闭当前对话及其画布。再次打开需要重建内容 |

全屏对白框按实际行数向下长高，默认行距为 9 个 GUI 单位。选项多时把 `y` 调小，为下面几行留出空间。`z` 只决定同一图层内的顺序，再大的值也不能把站牌盖到全屏对白上。切换 HUD 与全屏会关闭原画布。

### 三套坐标

| 用途 | 单位 | 例子 |
| --- | --- | --- |
| `fullScreenDialog` 的 `x y w`、`showLayer` 的 `x y w h` | 比例，通常取 0 到 1。对话框相对屏幕，图层相对父视口 | `x=0.5 y=0 w=0.5 h=1` 占右半边 |
| 图片目标、文字框、填充、线段 | 每一层独立的 **2048 × 1152** 逻辑画布 | 左上角 `(0,0)`，中心 `(1024,576)`，X 向右、Y 向下 |
| `ImageLayer` 的 `sx sy sw sh` | 原图像素，以左上角为起点 | `sx=512 sy=0 sw=512 sh=256` 取从第 512 列开始的 512 × 256 区域 |

设图层在缩放后的游戏界面里，左上角为 `(L,T)`，宽高为 `W,H`。逻辑点 `(x,y)` 的 GUI 坐标是 `(L + x × W / 2048, T + y × H / 1152)`。例如一个占屏幕右半边的子层，其中心位于整屏宽度的 75%、高度的 50%。

画布横纵分别缩放。相同的正方形画在窄而高的视口里会变瘦。若父视口是 16∶9，子层宽高都取 0.5，就能保留 16∶9。子层超出父层的部分会裁掉。全屏对白的点击位置由 GUI 字体独立计算，不随子层平移。

### 图层指令与默认值

一次 `@startLayer` 开始编辑，`@showLayer` 提交并结束本层编辑。编辑期间修改的是具名元素表。提交时按 `z` 升序绘制，同值按插入顺序。**下一次编辑会保留上一幅画的元素**。同名替换，换名叠加。多个元素都不写名字会共用同一个空键。

| 指令 | 参数 | 默认值与行为 |
| --- | --- | --- |
| `startLayer` | `[n=层名]` | 最外层取当前主画布。嵌套时按名字取子层，不存在则新建 |
| `ImageLayer` | `n s x y w h sx sy sw sh z opacity` | `s` 为图片资源。默认取整张原图，目标铺满画布 |
| `EntityLayer` | `n type x y w h yaw pitch scale z opacity` | `type` 为生物注册名。按矩形适配默认模型，同名替换，`freeLayer` 移除。见[狼与牛的示例](npc-performance.md#在对白里展示生物)。 |
| `TextLayer` | `n text x y w h z opacity shadow resize` | 整数文本框，`resize` 默认 9，`shadow=1` 开阴影 |
| `textElement` | 与 `TextLayer` 相同 | 接受小数坐标，宽或高传 0 时沿用画布相应尺寸 |
| `FillRect` | `n x y w h z clr` | 填充矩形，颜色写 `0xAARRGGBB`，漏写颜色会透明 |
| `DrawLine` | `n sx sy dx dy w z clr` | 从 `(sx,sy)` 画到 `(dx,dy)`，线宽最小 1。方形端头在两端各延伸半个线宽 |
| `freeLayer` | `n=名称` | 从当前编辑层移除该名称对应的元素或整个子层，提交后生效 |
| `showLayer` | `[n] [trans] [t] [x y w h]` | 视口默认 `0 0 1 1`。子层提交时以 `n` 挂到父层。省略 `trans` 立即显示，`nowait` 当前不控制等待 |

- `n` 也写作 `name`。矩形左上角默认 `0,0`，未填的目标宽高取整幅画布的相应尺寸，和当前位置无关。`z` 默认 0。图片与文字的 `opacity` 默认 1，有效范围 0–1。
- 形状用 `clr` 的前两位表示透明度。`0xFF152739` 是不透明深蓝，`0x80000000` 是约半透明黑色。文字颜色写进 `text`，例如 `text="&6白桦站&r"`。当前 `TextLayer` 没有读取 `clr`。
- `resize` 表示逻辑行高。`w=640 h=144 resize=72` 可容纳两行，超宽会换行，超高会裁剪。实际字宽由客户端字体和资源包决定。`TextLayer` 适合固定标题，逐字出现的台词用正文。

### 图集裁剪与子图层

假设 `assets/lantern/textures/gui/lamps.png` 是一张 1024 × 256 的横向图集，左右各一块 512 × 256 的信号牌。下例取右半张，显示在画布中央。若客户端存在 `assets/lantern/textures/gui/zh_cn/lamps.png`，简体中文环境优先使用该图。

```text
@fullScreenDialog show=1 y=0.75
@startLayer
@ImageLayer n=lamp s=lantern:lamps.png sx=512 sy=0 sw=512 sh=256 x=512 y=320 w=1024 h=512 z=1 opacity=1
@showLayer
```

`sx/sy` 决定从哪儿取，`sw/sh` 决定取多大，`x/y/w/h` 决定画到哪儿。上例把 512 × 256 放大到 1024 × 512。将 `sx` 改为 0 并再次提交同名 `lamp` 就能换成左边的图。源矩形越界时只裁掉越界部分，剩余图像不会自动拉满。首次绘制才解码图片，资源重载后会重新读取。

多个元素需要一起移动或缩放时，可以组成子层。下面的站牌不需要图片。

```text
@hudDialog show=1
@startLayer
@startLayer n=board
@FillRect n=panel x=0 y=0 w=2048 h=320 clr=0xDD102337
@TextLayer n=title x=96 y=70 w=1856 h=180 resize=144 z=1 text="&6白桦站&r  23:40"
@showLayer n=board x=0.05 y=0.06 w=0.5 h=0.5
@showLayer trans=nleft t=12
@wtr
```

内层 `showLayer` 把 `board` 放进父层，外层提交后才上屏。这里父层只有站牌，它从左边滑入。若父层还有背景，父层的滑动也会带着背景一起走。子层在父层中按 `z=0` 排序，背景可用 `z=-1`。子层内的 `z` 只参与子层自己的排序。

要换站名，再次进入主层和同名 `board`，重写 `title` 即可。每次提交子层时都要重写视口参数，否则会回到默认全屏。整块撤下只需在外层编辑时执行 `@freeLayer n=board` 再提交。

### 十五种转场

每次提交会保留上一幅和新一幅画面。转场按客户端 tick 推进，`t=20` 通常约 1 秒。指定转场后，`t` 省略或不大于 0 时取 10 tick。只写 `t` 而没有 `trans` 仍是立即显示。以下各方向按玩家看到的新旧画面描述。

| `trans` | 新画面 | 旧画面 |
| --- | --- | --- |
| `fadein` | 淡入，适合添加内容 | 逐渐退去 |
| `fadeout` | 逐渐显现 | 淡出，适合移除内容 |
| `crossfade` | 淡入，适合整幅替换 | 同时淡出 |
| `up` | 从下边进入 | 向上退出 |
| `down` | 从上边进入 | 向下退出 |
| `right` | 从右边进入 | 向左退出 |
| `left` | 从左边进入 | 向右退出 |
| `nup`、`ndown` | 分别从下边、上边进入 | 静止 |
| `nright`、`nleft` | 分别从右边、左边进入 | 静止 |
| `overup`、`overdown` | 分别从底向顶、从顶向底揭开 | 静止 |
| `overright`、`overleft` | 分别从左向右、从右向左揭开 | 静止 |

`right` 把整幅新画面从右边推入，`overright` 让新画面的左半边先露出来。后者只改变裁剪范围，画面中的字不会移动或压缩，适合表现路线逐渐点亮。

三种淡变使用相同的整幅画面混合规则，名称表达脚本意图。每帧先在同一背景上分别合成前后两幅画面，再按进度混合。令 `p` 为已过客户端 tick 数（含帧间小数）除以总时长，范围为 0 到 1。每个颜色通道的结果是 `旧画面 × (1 − p) + 新画面 × p`。元素的 `opacity`、遮挡和裁剪在各自画面内生效。两幅画面中相同的像素会保持原色。

分格揭幕时保留底图和其他遮罩，只用 `@freeLayer` 移除要揭开的遮罩，再用 `@showLayer trans=fadeout t=20` 提交。若要淡回游戏世界，先移除所有元素再提交。需要让前一句对白与淡变同时进行时，可以在提交后写对白，下一次 `@startLayer` 前写 `@wtr`，避免玩家快速翻页时截断前一镜。

### 画面与脚本怎样同步

| 写法 | 下一条指令的时机 |
| --- | --- |
| `@showLayer trans=up t=20` 后直接写对白 | 转场和打字可以同时进行 |
| 提交后接 `@wr` | 客户端已提交绘制列表。图片可能还没有绘制第一帧 |
| 提交后接 `@wtr` | 等转场结束。没有转场时立即就绪 |
| `@delay t=20` | 等待服务端脚本时间，允许跳过，不能确认客户端动画已结束 |
| `[l]` 或 `[p]` | 等正文继续或翻页，和动画完成是两个条件 |

同一层再次提交会接替未完成的转场。连续镜头之间用 `@wtr`，否则前一镜可能只闪一帧。渲染与转场通知由客户端场景共用，没有按层名分别等待的接口。子层提交后再提交无动画的父层，可能立刻发出完成通知。需要精确衔接的演出宜把转场放在最外层提交上。

### 连续演出 白桦站放行

下面是一份完整的 `config/fhscenario/clearance.ks`，可以独立播放，也能用 `"script": "clearance#board"` 作为任务片段。画面只用形状、字体和原版钟声。四次提交依次负责开场、点亮线路、切换发车牌和退场。

```text
@label name=board
@fullScreenDialog show=1 x=0.1 y=0.76 w=0.8
@startLayer
@FillRect n=sky clr=0xFF102031 z=-1
@TextLayer n=station text="&6白桦站&r　23:40" x=256 y=192 w=1536 h=120 resize=88 shadow=1 z=1
@DrawLine n=track sx=272 sy=532 dx=1776 dy=532 w=12 clr=0xFF52677B z=1
@FillRect n=west x=248 y=508 w=48 h=48 clr=0xFFFFCA66 z=2
@FillRect n=east x=1752 y=508 w=48 h=48 clr=0xFF52677B z=2
@TextLayer n=caption text="北坡" x=212 y=596 w=320 h=84 resize=56 z=2
@showLayer trans=fadein t=16
@wtr
“北坡发来信号。”[l]
@er

@startLayer
@DrawLine n=track sx=272 sy=532 dx=1776 dy=532 w=12 clr=0xFFFFCA66 z=1
@FillRect n=east x=1752 y=508 w=48 h=48 clr=0xFFFFCA66 z=2
@showLayer trans=overright t=24
@wtr
@sound n=minecraft:block.bell.use

@startLayer
@freeLayer n=track
@freeLayer n=west
@freeLayer n=east
@freeLayer n=caption
@TextLayer n=station text="&6白桦站&r　23:41" x=256 y=192 w=1536 h=120 resize=88 shadow=1 z=1
@FillRect n=notice x=256 y=424 w=1536 h=236 clr=0xFF18493F z=1
@TextLayer n=status text="&a准许发车&r" x=336 y=482 w=1376 h=128 resize=96 z=2
@showLayer trans=nright t=12
@wtr
“线路已空，准许发车。”[l]
@er

@startLayer
@freeLayer n=sky
@freeLayer n=station
@freeLayer n=notice
@freeLayer n=status
@showLayer trans=fadeout t=16
@wtr
@fullScreenDialog show=0
@end
```

第二镜只换掉同名的 `track` 和 `east`。底色、标题和左端点在两幅画面中完全相同，裁剪边界从左向右扫过时，视觉上只有线路和右端点发生变化。第三镜移除线路，把新的发车牌从右侧推入。最后一镜提交空画面，等旧画面淡完才关窗口。

四段动画共 68 个客户端 tick，正常约 3.4 秒，另加两次读对白的时间。这里把恢复点放在开场。若要从第三镜恢复，该入口也要重新打开窗口并补画 `sky` 等沿用的内容，否则重登后只会得到局部画面。

### 局部动画 跟随进度增长的条形

内置转场作用于整次提交。只想改变一个元素的坐标、宽度或透明度时，可以用循环重写同名元素。下面的 HUD 连续显示十个进度档，其他内容保持不动。

```text
@hudDialog show=1
@startLayer
@FillRect n=base x=384 y=140 w=1280 h=28 clr=0xBB162433
@showLayer
@for v=step from=1 to=11
@startLayer
@FillRect n=bar x=384 y=140 w="@step*128;" h=28 clr=0xFFF6C971 z=1
@TextLayer n=readout text="@step*10;%" x=1696 y=124 w=256 h=72 resize=52 z=1
@showLayer
@delay t=4
@endfor
@hudDialog show=0
@end
```

`step` 依次取 1 到 10，进度条从 128 增至 1280，读数从 10% 增至 100%。没有 `delay` 时多次提交可能赶在同一帧前执行。这里每档等 4 刻，适合短促的分段指示。连续平滑的推入、揭示和渐变宜用客户端转场，避免每帧从服务器重发绘制指令。这个百分比由脚本模拟，真实任务进度应使用[条件进度模板](#进度文本)。

### 画面异常速查

| 现象 | 原因与处理 |
| --- | --- |
| 只有对白，没有画面 | 确认先开对话框，每层都有对应的 `showLayer`，最后一次提交的是主层 |
| 只剩最后一个元素 | 检查是否重名或都没填 `n`，以及是否被更高 `z` 的不透明矩形挡住 |
| 图片空白或只有一角 | 核对 `textures/gui/`、语言覆盖、扩展名和原图裁剪范围。日志检索 `Could not load scenario image` |
| 字太小或末行被截 | `resize` 是逻辑行高。增加 `w/h`，给换行和不同语言留空间，确认子层视口没有再次缩小 |
| 点不到图层里的文字 | 点击命中只属于对白链接。把选项移到正文，给全屏对白留足下方高度 |
| 转场被跳过或等待不结束 | 核对 `trans` 拼写、`@wtr` 是否跟在有效提交之后，以及是否有新提交覆盖转场 |
| 重登后只剩标题 | 恢复点落在增量更新之前。把打开窗口、基础背景和必要图层放回该恢复入口 |

渲染实现见 [ClientControl](../../src/main/java/com/teammoeg/frostedheart/content/scenario/commands/client/ClientControl.java)、[LayerManager](../../src/main/java/com/teammoeg/frostedheart/content/scenario/client/gui/layered/LayerManager.java)、[RenderParams](../../src/main/java/com/teammoeg/frostedheart/content/scenario/client/gui/layered/RenderParams.java)、[Transition](../../src/main/java/com/teammoeg/frostedheart/content/scenario/client/gui/layered/Transition.java) 和[字体渲染说明](../scenario-font-rendering.md)。

## 第十一章 调试与故障定位

### 1.1 版脚本迁移对照

旧版《Scenarios 系统说明书 1.1》中的幕、触发器和保存点已有部分改动。下表左栏仅用于识别旧稿。

| 旧稿写法或约定 | 当前写法 |
| --- | --- |
| `init.ks`、`@startSystem` | 客户端就绪后自动调度任务，序章由 `initial` 阶段的触发条目进入 |
| `@startAct c=... a=...`、`@queueAct`、`@endAct` | 独立任务使用各自的任务 ID、`visible_when` 和阶段表。任务段以 `@end` 结算。同幕内排队用 `@queue` |
| `@p` 同时保存、清屏 | `[p]` 只控制翻页。下一页的恢复点写 `@save name=...` 或标签。保存点不替代清屏，也不撤销已发奖励 |
| 只有大于 0 才为真 | `if` 和循环采用脚本真值，负数也为真。旧稿需要严格正数时显式写 `exp="x > 0"` |
| `@waitQuestStart`、`@waitQuestComplete` | 任务 JSON 条件 `quest_start`、`quest_complete`，目标文件和标签合写到条目的 `script` |
| `@waitTaskComplete`、`@waitTaskCompleteShow` | 条件 `task_complete`，原 `q`、`t` 分别改成 `quest`、`task`。日志说明用 `name/display`，另需在对白展示时用 `@showTask q=... t=...` |
| `@s`、`@objectiveReturn`、`@objectiveGoto stage=reply` | `@s` 仅保留普通停止语义。任务统一用 `@end`，覆盖去向写 `@end next=reply` |
| `@objectiveResume`、`@objectiveReset`、`@objectiveComplete`、`@objectiveFail` | 分别对应 `@end next=$resume`、`@end next=$reset`、`@end next=$complete`、`@end next=$fail`。JSON 已配置去向时只写 `@end` |
| `TextLayer clr=...`、任意声音都可直接当背景音乐 | 文字用 `text` 内的颜色码。`sound` 使用客户端声音资源，`bgm` 还要能查到注册的 `SoundEvent` |

例如，旧稿用 `@waitTaskCompleteShow` 等待任务书的第一个目标，随后进入回信。当前可以将等待写成以下阶段条目。这里没有绑定整个任务，只观察指定子目标。

```json
{
  "id": "wait_ticket",
  "name": "交齐车票",
  "condition": {"type": "task_complete", "quest": "0123456789ABCDEF", "task": 0},
  "script": "departure#answer",
  "next": "$complete"
}
```

`quest` 使用实际 Quest 的十六进制 ID。若目标是“外部任务一完成就跳过原剧情”，应使用第五章的 `ftb_quest` 与 `fallback`。两种机制的结算时机不同。

### 管理命令

以下命令使用前缀 `/frostedheart scenario`，要求权限等级 2。`jump` 操作当前剧情，只适合独立片段。包含 `@objectiveHint` 或 `@end next=...` 的片段需要任务上下文。

| 子命令 | 用途 |
| --- | --- |
| `jump <脚本> [标签]` | 立即跳转，例如 `/frostedheart scenario jump radio_call`。星号标签写成 `"*st"` |
| `queue <脚本> [标签]` | 将指定入口排入当前执行器 |
| `run "<短脚本>"` | 调用一段字符串脚本，末尾自动追加 `@return` |
| `pause` | 暂停当前章节。旧 `continue` 的参数注册不匹配，任务恢复走追踪切换 |
| `debug true`、`debug false` | 开关当前玩家本次会话的日志调试界面 |
| `complete lantern:03_departure [玩家名]` | 立即完成，按配置播放补完剧情。控制台必须指定在线玩家 |

调试界面右上角只有「可见」和「全部」。后者额外展示未解锁、已归档任务和隐藏条目。查看未解锁任务只预览起始阶段。

- **完成** 跳过一条触发器的所有条件，正常执行剧情和转移。未解锁的任务先进入初始阶段。
- **重置** 只重新登记当前阶段的一个触发器，清掉命中、消费和累计记录，重新计时测距。已成立的 flag 可以再次命中。
- **重置任务** 清除阶段、结果、覆盖提示、局部变量、待播内容、追踪和归档，重新检查解锁条件。团队任务重置影响全队。播放中的任务、待播的团队段落等状态会限制可用按钮。

重置不回收物品，不清玩家全局标记和 FTBQ 进度。更新已有存档时保留任务 ID、阶段名、触发器 ID、累计子项顺序和恢复点名字。重载时已有条目延续进度，新增条目从登记时计时。

### 常见现象

| 现象 | 优先检查 |
| --- | --- |
| 日志没有任务 | 服务端 `enableScenario` 默认开启。检查 `visible_when`、命名空间和 `/reload` 日志中的 `Invalid objective`、`Invalid script trigger`、`Invalid datapack trigger` |
| 刚播放就失败或回到开头 | 查看 `Missing objective script`、`Exception loading scenario`、`Loading scenario from`，核对实际语言文件和标签星号 |
| 指令作为正文显示 | 未注册命令可能回显原文。核对关键字大小写、引号、可选模组和拼写 |
| 走够了仍不触发 | 检查追踪、起点和严格大于的门槛。显示只保留一位小数，判断用实际距离 |
| 选项自己跳过或全队卡住 | 个人用 `@wa`，团队用 `@wc id=...`。确认有人投票、读者都在同一选择点，恢复后仍会创建链接 |
| 回调一直没来 | 检查 `@wt` 之前的标记、回调目标和是否已经消费。外部监听重连后重新起算 |
| 剧情反复鸣笛 | 检查 `once: false` 与持续成立条件，或用了 `$reset` 使整个阶段反复重开 |
| 长脚本分多刻执行 | `scenarioNodesPerTick` 为每玩家每 tick 节点预算，默认 1000，范围 1–1000000。连续耗尽时检查循环退出条件 |

### 进一步查阅

现成示例有[个人电台](examples/radio.json)与[剧本](examples/radio.ks)、[团队电台](examples/team_radio.json)与[剧本](examples/team_radio.ks)、[白桦站三任务变体](examples/birchline/)。它们独立于书中的 `lantern` 系列，均未自动启用。

实现入口为 [ObjectiveRegistry](../../src/main/java/com/teammoeg/frostedheart/content/scenario/objectives/ObjectiveRegistry.java)、[ObjectiveManager](../../src/main/java/com/teammoeg/frostedheart/content/scenario/objectives/ObjectiveManager.java)、[PlayerTriggers](../../src/main/java/com/teammoeg/frostedheart/content/scenario/trigger/PlayerTriggers.java)、[ScenarioParser](../../src/main/java/com/teammoeg/frostedheart/content/scenario/parser/ScenarioParser.java) 和 [ScenarioCommand](../../src/main/java/com/teammoeg/frostedheart/infrastructure/command/ScenarioCommand.java)。扩展命令与执行器实现见[开发指南](developer-guide.md)。
