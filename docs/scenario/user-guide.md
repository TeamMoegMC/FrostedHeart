# Scenario 使用指南

> 状态：Partial（源码核对，未做游戏实测）
> 核对日期：2026-12-16（任务专注、个人选择、团队投票与标题）
> 范围：阅读剧情、编写文本与选择、控制画面和声音。
> 核对依据：ScenarioParser、ControlCommands、ActCommand.end、TextualCommands、ClientControl、ImageScreenDialog、FHKeyHandler。

## 1. 只想阅读剧情

剧情可能显示在游戏画面上，也可能打开独立剧情屏幕。看到可点击的选项文字时，直接点击文字；点击空白处不等于选择。

默认 Z 是“跳过对话”按键，可以在游戏的按键设置中更改。它发送继续请求；遇到必须选择、等待事件或等待动画的段落，不保证能跳过去。不要把它理解为跳过整章。独立剧情屏幕与普通游戏画面的输入方式可能不同，优先使用屏幕上的选项。关闭屏幕不等于完成剧情。

### 专注当前任务

按 **O** 打开任务日志，在个人任务详情中勾选「专注此任务」。勾选可以提前保存，追踪这条任务时才生效。此时其他任务不会插播，队友也无需等你翻页或投票。要在团队剧情中切回个人任务，先勾选该任务，再点「切换追踪」。

「任务强制专注」是只读勾选。你仍可切换或取消追踪。若有强制专注的团队任务，切到普通任务会很快被拉回。想先处理个人任务，可在切换前勾选它的专注选项。退出个人专注后，你会从当前团队剧情段的开头加入。

## 2. 写出第一段剧情

需要能编辑游戏文件，并在测试存档中使用管理员命令。多人游戏的脚本放在服务器侧。用纯文本编辑器建立 `config/fhscenario/hello.ks`，保存为 UTF-8；不要保存成 `hello.ks.txt`。

```text
@hudDialog show=1
欢迎来到营地。[r]
这是你的第一段剧情。[l]
@er
祝你旅途顺利。[l]
@end
```

进入游戏后输入 `/frostedheart scenario jump hello`。需要权限等级 2；聊天栏输入命令时带斜杠，文件内容不带斜杠。名字不带 `.ks`。`[l]` 是小写字母 L，表示等待读者继续；`[r]` 表示换行；`@er` 清除文字；`@end` 结束剧情。

脚本修改后重新跳转到该脚本试读。若没有变化，检查是否有语言版本覆盖：系统优先找 `config/fhscenario/<语言代码>/hello.ks`，找不到才用上面的通用文件。

## 3. 语法只需记住这些

普通文字就是剧情内容。文件中的回车不应当作画面换行，需要换行时写 `[r]`。

- 单独一条指令：`@指令 参数=值`。
- 夹在文字里的指令：`[指令 参数=值]`。
- 有空格的参数加英文双引号，例如 `@showTitle t="第一章 营地"`。
- `#` 后是注释，不显示。要显示特殊字符，用反斜杠转义，例如 `\#`、`\[`、`\@`。
- 参数名按示例的大小写书写。指令建议统一小写，尤其是 if、eval、call 等。
- 不认识的指令可能直接显示成文字；看到指令原样出现，应先检查拼写。

## 4. 翻页、等待与结束

| 写法 | 效果 |
|---|---|
| `[r]` | 换行 |
| `[l]` | 等待继续，保留当前文字 |
| `[p]` | 等待继续后清除这一页；静默等情况下可能直接清除 |
| `@er` | 立即清文字 |
| `@delay t=20` | 等待计时；时间由游戏 tick 推进，正常 20 tick 约 1 秒 |
| `@nowait` / `@endnowait` | 开始／结束不等待文字模式 |
| `@end` | 结束剧情。任务剧情由[任务配置](stages.md#结束一段剧情)决定后续，普通剧情也兼容旧写法 `@s` |
| `@return` | 从 call 调用的段落返回，不是普通结尾的替代品 |

`@wt`、`@wa`、`@wr`、`@wtr` 分别涉及事件、动作、绘制或过渡等待。初学者不用这些来实现普通翻页；没有对应事件时可能一直等待。

## 5. 制作两个选择

个人必选项用 `@wa`。团队选择改用 `@wc id=route` 发起投票，详见[团队剧情与投票](cookbook.md#第四章-团队剧情与投票)。

标签是段落的名字。推荐用 `@label name=...`，跳转时照抄名字。

```text
@fullScreenDialog show=1
你要去哪里？[r]
[link l=camp]返回营地[endlink][r]
[link l=road]沿路前进[endlink]
@wa
@label name=camp
@er
营地里升起炊烟。[l]
@fullScreenDialog show=0
@end
@label name=road
@er
你走进了风雪。[l]
@fullScreenDialog show=0
@end
```

`link` 与 `endlink` 之间是可点击的文字。个人剧情里的 `@wc` 可能自动继续，`@wa` 会等待读者点击。每个分支末尾加 `@end`，避免接着读到另一个分支。

跳到另一个文件用 `@jump s=文件名 l=段落名`；只跳本文件用 `@jump l=段落名`。需要读完后回来，用 `@call s=文件名 l=段落名`，被调用的段落末尾写 `@return`。`queue` 是排队执行，不等同于立即跳转。

另一种标签写法是 `*camp`，星号本身属于标签名字，目标也应写 `l=*camp`。不要混用两种名字。

## 6. 数字、文字和条件（按需阅读）

```text
@eval v=score exp="2+3"
分数：[emb exp="2+3" format="%.0f"][r]
@if exp="2+3>4"
条件成立。[r]
@else
条件不成立。[r]
@endif
```

`eval` 保存值；`v` 是存放位置，`exp` 是计算式。保存原样文字用 `@eval v=nickname s="旅人"`，显示保存的文字用 `[emb var=nickname]`。条件使用下文的真值规则，负数也成立；可插入 `@elsif exp="..."`，最后必须写 `@endif`。这不是 JavaScript，不要直接粘贴 JavaScript 程序。

## 7. 屏幕、文字速度与声音

| 写法 | 用途 |
|---|---|
| `@hudDialog show=1` | 在游戏画面显示对话 |
| `@hudDialog show=0` | 关闭当前对话 |
| `@fullScreenDialog show=1 x=0.1 y=0.7 w=0.8` | 打开独立剧情屏幕并指定文字区域 |
| `@fullScreenDialog show=0` | 关闭当前剧情对话 |
| `@speed v=1` | 设置文字速度；效果需试读调整 |
| `@showTitle t="第一章" st="出发"` | 标题和副标题。当前实现未应用 `in/show/out` 时间参数 |
| `@bgm n=命名空间:声音名` | 播放背景音乐 |
| `@stopbgm` | 停止背景音乐 |
| `@sound n=命名空间:声音名 repeat=0` | 播放声音 |
| `@stopAllsounds` | 停止声音 |

文字区域的 x、y、w 使用相对屏幕比例。声音名是游戏注册的声音资源名，不是电脑上的 MP3 路径。使用资源包已有名称，缺少资源时先请资源作者确认。

## 8. 加图片与转场（进阶）

画面按“开始编辑一层—放内容—显示这一层”组织。先打开剧情屏幕，再成对使用 startLayer 与 showLayer：

```text
@fullScreenDialog show=1
@startLayer
@ImageLayer n=background s=example:story.png z=0 opacity=1
@FillRect n=shade x=1024 y=0 w=1024 h=1152 z=1 clr=0x80000000
@TextLayer n=title text="第一幕" x=1120 y=540 w=864 h=90 resize=72 z=2
@showLayer trans=crossfade t=20 x=0 y=0 w=1 h=1
```

`example:story.png` 对应资源包里的 `assets/example/textures/gui/story.png`。请替换成实际图片。示例会铺满背景，在右半屏加一层半透明黑色遮罩，并在遮罩上写标题。

每层使用 **2048 × 1152** 的逻辑画布。左上角是 (0, 0)，向右为正 X，向下为正 Y，中心是 (1024, 576)。图片、文字、矩形和线段共用这套坐标。省略图片或矩形的 w、h 时，分别使用画布的全宽、全高。ImageLayer 的 sx/sy/sw/sh 按原图像素截取。showLayer 的 x/y/w/h 按父层比例指定位置和大小，顶层以屏幕为准。画布沿两个方向分别缩放以填满所在区域。

TextLayer 和 textElement 的 `resize` 是逻辑行高，默认 9。宽度不足时自动换行，超出文字框的部分会被裁剪。DrawLine 使用起点 sx/sy、终点 dx/dy 和线宽 w，默认线宽 1。FillRect 和 DrawLine 的 `clr` 使用 0xAARRGGBB，最高两位表示透明度。

`opacity` 从 0（透明）到 1（不透明）；z 是前后顺序。转场名称包括 crossfade、fadein、fadeout、up、down、left、right。`t` 是过渡时间。添加文字可用 TextLayer，矩形用 FillRect，线条用 DrawLine；精确参数见开发指南。复杂画面建议由开发者先做可复制模板。

## 9. 常见问题与试读清单

没有文字：检查路径、扩展名、语言版本和显示对话指令。服务器日志中搜索 `Loading scenario`、`not found` 或 `Exception loading scenario`。

文字挤在一起时，加 `[r]` 换行和 `[p]` 分页。选项点不到时，确认 link/endlink 成对并点击文字本身。个人必选用 `@wa`，团队投票用 `@wc id=...`。一直停住时，检查当前等待的事件是否有对应的触发条件。

试读时逐项检查：两种分支都能进入；每页都能继续；声音能停止；关闭画面后能继续游戏；重新进入世界后进度符合预期。本文示例已按源码核对，尚未在客户端实际运行。

## 用 JSON 接管剧情等待（2026-12-15）

在脚本中写 `@flag name=player_start`，需要等待时下一行写 `@wt`。玩家移动超过半格或交互后，内置定义将剧情送到同文件的 `*st` 标签。使用前确保目标标签存在。

自定义例子可放在 `data/example/player_triggers/arrival.json`，脚本使用 `@flag name=arrival`。

```json
{
  "flag": "arrival",
  "condition": {
    "type": "all",
    "conditions": [
      {"type": "delay", "ticks": 20},
      {"type": "advancement", "id": "minecraft:story/mine_stone"}
    ]
  },
  "scene": "chapter2",
  "label": "*arrival"
}
```

`scene` 省略时沿用当前脚本，`label` 省略时从指定场景开头执行。至少提供一项。条件支持 `move`（distance，方块）、`interact`、`delay`（ticks）、`advancement`（id）、`quest_ready`（满足前置）、`quest_start`（可积累进度）和 `quest_complete`（quest 为 FTB 十六进制 ID）、`task_complete` 和 `task_team_complete`（另填从 0 起计的 task 序号）。`any` 和 `all` 通过 conditions 嵌套，同一次检查分别要求任一或全部成立。默认交互只在当次检查有效。触发一次后自动移除。

### 脚本目录与任务显示

同一份 JSON 可从数据包或脚本目录加载。执行 `/reload` 会一起刷新定义。已经启动的等待保留原条件、显示文本与跳转目标，下一次启动使用新定义。

| 路径 | 触发器 ID |
|---|---|
| `data/example/player_triggers/chapter/wait.json` | `example:chapter/wait` |
| `config/fhscenario/player_triggers/example/chapter/wait.json` | `example:chapter/wait` |
| `config/fhscenario/player_triggers/wait.json` 或 `config/fhscenario/wait.json` | `frostedheart:wait` |

同 ID 优先使用 player_triggers 目录中的有效定义，其次是脚本根目录，最后是数据包。脚本根目录仅登记含 condition 的 JSON 对象。移除覆盖文件后重新加载可恢复数据包定义。

例如在 `config/fhscenario/wait.json` 中写入以下内容，在有 `*ready` 标签的脚本中设置 `@flag name=rescue`。

```json
{
  "flag": "rescue",
  "name": "等待救援",
  "progress": "已等待 {seconds} / 30 秒",
  "condition": { "type": "delay", "ticks": 600 },
  "label": "*ready"
}
```

name 缺省或空白时显示 ID，progress 可省略或填固定文本。`{ticks}` 表示登记后经过的游戏刻，`{seconds}` 按每 20 刻计一整秒，`{distance}` 为当前位置到登记位置的三维直线距离，单位为格，保留一位小数。

## 玩家 flag 和过程式脚本（2026-12-15）

JSON 顶层 flag 指定监听名称，省略时使用完整资源 ID。多个定义可以共享同名 flag。脚本只设置状态，条件、显示文本和跳转目标交给 JSON。设置后脚本继续，只有需要等待时才加 @wt。触发后续段落进入所属章节队列。重复置真不会重启等待，置假取消未完成项，再置真可重新触发。

```text
@eval v=bag exp="{items:[null,'2',3],total:0}"
@for v=i from=0 to=bag.items.length
@if exp="bag.items[i] == null"
@continue
@endif
@eval v=bag.total exp="bag.total + Number(bag.items[i])"
@endfor
@flag name=rescue value="bag.total >= 5"
@if exp=flags.rescue
@wt
@endif
```

- @flag 的 value 默认 1。简单名称还可用 @eval v=flags.rescue exp=0 清除。名称带冒号时用 flags['example:arrival'] 读取。
- @for v=i from=0 to=5 step=1 遍历 0 到 4，to 不包含在内。允许负步长，禁止零步长。@while exp="i < 5" 配 @endwhile，循环内用 @break 退出或 @continue 进入下一轮。循环变量与其他剧情变量同作用域。每条指令计入执行预算。
- 类型为 null、string、number、object、array。用 typeof(x)、Number(x)、String(x) 查看或转换。对象用点或下标访问，数组从 0 开始，支持 length、混合类型和末尾下标追加。赋值按值复制。表达式含空格时用双引号包参数，里面的字符串可用单引号。
- 假值为 null、缺失变量、0、NaN 和空字符串。负数、非空字符串（包括 '0'）、空数组及空对象都为真。比较与 true/false 用 1/0 表示。&&、|| 短路并返回选中的操作数。== 允许数字字符串与数值比较，=== 同时检查类型。+ 遇字符串会拼接，其他算术按数字计算，缺失值和 null 转为 0。^ 保留原有乘方含义。
- 支持原有数学内置操作，不支持自定义函数、类和方法定义。

## 字符串指令与多行脚本（2026-12-15）

短脚本写成 `@eval exp="score = 0; items = [1, 2, 3]"`。不指定 v 或 var 时，exp、script、code、s 均可传入脚本文本。保留 `@eval v=score exp=0` 和原来的 str、v2 赋值语法。

```text
@eval exp="score = 0; items = [1, 2, 3]"
@script
for (let i = 0; i < items.length; i++) {
    score += items[i];
}
if (score >= 6) {
    flags.rescue = 1;
}
@endscript
得分 [emb exp="score" format=%03d]
```

上例显示 006。@script 和 @endscript 分别独占一行，也可用 [script] 和 [endscript]。块内直接写过程式语句，字符串中的 @、#、方括号不作为剧情标记。用 // 注释，用分号或换行分隔语句。支持 let、var、赋值、复合赋值、后置自增自减、if/else、for、while、break、continue。声明与外层共用玩家变量。脚本块中不使用剧情命令，结束后再写 @wt 等指令。

emb 接受 exp、v 或 var，支持下标和对象字段。默认输出文本，%03d 补齐整数，%.2f 保留两位小数，%b 按脚本真值格式化。

## 必做条件与任选条件（2026-12-15）

下面的 condition 要求至少等待 100 刻，同时从交互、移动超过 5 格和取得石器时代进度中任选两项。任选项可以在等待期间完成。

```json
{
  "type": "and",
  "conditions": [
    {"type": "delay", "ticks": 100},
    {
      "type": "at_least", "count": 2, "accumulate": true,
      "conditions": [
        {"type": "interact"},
        {"type": "move", "distance": 5},
        {"type": "advancement", "id": "minecraft:story/mine_stone"}
      ]
    }
  ]
}
```

and 与 all 等价，any 要求满足一项。at_least 的 count 必须是 1 到本组直接子项数之间的整数。每个嵌套组对父组算一项。默认按同一次检查判定，各组可单独设置 accumulate 为 true 来记住已满足的子项。同一子项反复达成只计一次。累计进度仅在本次等待期间保留，取消或重连后重新开始。

## 任务变量作用域（2026-12-16）

由[阶段表](stages.md)调度脚本。同一 ID 的各阶段共享局部变量，不同 ID 相互隔离。

```text
@script
found = (found || 0) + 1;
global.totalFound = (global.totalFound || 0) + 1;
if (found >= 3) global.flags.rescue_ready = 1;
@endscript
当前任务 [emb v=found]，累计 [emb exp=global.totalFound]
```

这段示例用于个人任务，`found` 属于本任务，`global.totalFound` 属于玩家。个人任务读 `global.flags.x` 时，个人或团队任一为真即可。写入和 `@flag` 只改个人。只查个人用 `personal.flags.x`。

团队任务默认把局部变量、`global` 和 `@flag` 写到团队。若上面的计数在团队脚本中只应执行一次，放到临界区内。可用 `personal.totalFound` 读写当前执行人的累计值，用 `flagCount('rescue_ready')` 统计所有现有队员中已准备的人数，离线成员也计入。

团队脚本中用 `@personal s=roster l=night_shift` 插入个人剧情。个人选择独立生效，以 `@end` 返回原团队脚本。详见[完整示例](cookbook.md#让每位队员单独回答)。

## 全屏对话期间的玩家保护

`@fullScreenDialog show=1` 打开时暂停移动、阻止世界交互并临时免伤。玩家会下坐骑并停止使用物品。对话翻页和选择仍可操作。按原有方式快速连按五次 Esc、执行 `@fullScreenDialog show=0`、切换至 HUD 或退出服务器都会解除保护。普通 HUD 对话不锁定玩家。

保护不写入玩家存档，玩家原有无敌设置保持不变。服务器连续 200 tick 未收到界面保活消息时解除临时保护。
