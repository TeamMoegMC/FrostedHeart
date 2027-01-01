# Scenario 使用指南

> 状态为 Partial。已在开发客户端实测七号站的方块交互、演出与生物图层。
> 2026-12-31 核对上述内容。追踪 HUD、剧情快捷键和画面淡变于 2026-12-22 核对。
> 范围：阅读剧情、编写文本与选择、控制画面和声音。
> 核对依据：ScenarioParser、ControlCommands、ActCommand.end、TextualCommands、ClientControl、ObjectiveScreen.hud、ClientScene.hasHudDialogue、ImageScreenDialog、FHKeyHandler。

## 1. 只想阅读剧情

剧情可能显示在游戏画面上，也可能打开独立剧情屏幕。看到可点击的选项文字时，直接点击文字；点击空白处不等于选择。

追踪任务时，左上角任务卡显示任务名称、提示和当前阶段。首个未完成的触发器及其进度各占一行，长文本自动换行。卡片下方显示打开任务日志的按键（默认 **J**）。

剧情播放时，任务卡下方的两个提示并排显示，左边是「跳过对话」（默认 **Z**），右边是「任务日志」。没有追踪任务时，跳过提示单独显示在左上角。全屏剧情右上角的「跳过对话」左侧显示「[ESC] 关闭对话框」。连续按 5 次 ESC 可关闭，按下后原位显示剩余次数，间隔达到 20 游戏刻后重置。两个按键都可以在游戏的按键设置中更改，提示会跟随当前绑定。

安装 Jade 时，方块信息框若会盖住任务卡、按键提示或幕标题，会自动移到它们下方；下方空间不够时移到右侧。

HUD 剧情的文字显示在聊天栏里。生存模式下聊天栏整体上移，停在温度球和护甲、生命图标上方；创造模式不显示这些图标，聊天栏留在原位。

按「跳过对话」会请求继续当前对白或提前结束可跳过的计时。需要选择时请点击选项，等待事件或动画的段落仍需满足相应条件。关闭屏幕不等于完成剧情。

任务中的临时演员可以向同伴递物或伸手触碰设备。按 **Z** 可跳过这段演出。演员的展示物不会进入你的背包。制作这类演出可参阅[动作包与编辑器](npc-actions.md)。

### 领取任务奖励

按 **J** 打开日志，金色「待领取」任务排在最前。选中任务后，右侧直接列出可领取的物品、经验和指令奖励。点「领取奖励」即可一并领取。任务进行中也能领取触发器奖励。背包装不下的物品可以等腾出空间后再领。

个人奖励只归你领取。全队共享的奖励由第一位成功领取的队员获得，其他队员的共享条目随即消失。还有奖励待领时不能归档。选中任务查看或领取不会改变追踪，已结束的任务不能切换追踪。

### 专注当前任务

打开任务日志，在个人任务详情中勾选「专注此任务」。勾选可以提前保存，追踪这条任务时才生效。此时其他任务不会插播，队友也无需等你翻页或投票。要在团队剧情中切回个人任务，先勾选该任务，再点「切换追踪」。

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

要弹出必须单选的窗口，可以把下例中的两行链接和 `@wa` 一起换成这一行。

```text
@choice text1="返回营地" l1=camp text2="沿路前进" l2=road
```

弹窗会释放鼠标，移动光标时视角保持不变。每个选项单独占一行。点击选项或按主键盘、小键盘的 1–9、0 选择当前可见的前十项（0 对应第十项）。滚动后以行首标号为准。用滚轮或上下箭头浏览更多选项。按 Esc 可暂时收起弹窗，剧情仍等待选择。打开聊天栏，点击同步显示的任一选项可重新打开弹窗并定位到该项，再点击按钮或按弹窗标号确认。聊天栏按原顺序编号，已提交或被新弹窗替换的记录失效。点击空白和跳过对白都不能代选。字号随界面大小调整，长文字会缩小以保持单行。团队任务沿用投票规则，可追加 `id=route`。

使用行内链接时，个人必选项用 `@wa`。团队选择改用 `@wc id=route` 发起投票，详见[团队剧情与投票](cookbook.md#第四章-团队剧情与投票)。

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
@eval exp="score = 2+3"
分数：[emb exp="score"][r]
@if exp="2+3>4"
条件成立。[r]
@else
条件不成立。[r]
@endif
```

`eval` 和 `emb` 只接受非空的 `exp` 参数，传入其他参数会触发解析错误。`eval` 直接执行表达式，赋值也写在表达式里，例如 `@eval exp="nickname = '旅人'"`。`emb` 将表达式的结果插入正文，例如 `[emb exp="nickname"]`。条件使用下文的真值规则，负数也成立；可插入 `@elsif exp="..."`，最后必须写 `@endif`。这不是 JavaScript，不要直接粘贴 JavaScript 程序。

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
@showLayer trans=fadein t=20 x=0 y=0 w=1 h=1
```

`example:story.png` 对应资源包里的 `assets/example/textures/gui/story.png`。请替换成实际图片。示例会铺满背景，在右半屏加一层半透明黑色遮罩，并在遮罩上写标题。

每层使用 **2048 × 1152** 的逻辑画布。左上角是 (0, 0)，向右为正 X，向下为正 Y，中心是 (1024, 576)。图片、文字、矩形、线段和[生物预览](npc-performance.md)共用这套坐标。省略图片或矩形的 w、h 时，分别使用画布的全宽、全高。ImageLayer 的 sx/sy/sw/sh 按原图像素截取。showLayer 的 x/y/w/h 按父层比例指定位置和大小，顶层以屏幕为准。画布沿两个方向分别缩放以填满所在区域。

TextLayer 和 textElement 的 `resize` 是逻辑行高，默认 9。宽度不足时自动换行，超出文字框的部分会被裁剪。DrawLine 使用起点 sx/sy、终点 dx/dy 和线宽 w，默认线宽 1。FillRect 和 DrawLine 的 `clr` 使用 0xAARRGGBB，最高两位表示透明度。

`opacity` 从 0（透明）到 1（不透明），`z` 决定前后顺序。新增内容用 `fadein`，移除内容用 `fadeout`，换图也可以用 `crossfade`。三者都按前后两幅完整画面混合。方向转场包括 `up`、`down`、`left`、`right`。`t` 是转场时长，单位为客户端 tick。详见[创作手册](cookbook.md#十五种转场)。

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

`scene` 省略时沿用当前脚本，`label` 省略时从指定场景开头执行。至少提供一项。条件支持 `move`（distance，方块）、`interact`、`delay`（ticks）、`advancement`（id）、`quest_ready`（满足前置）、`quest_start`（可积累进度）和 `quest_complete`（quest 为 FTB 十六进制 ID）、`task_complete` 和 `task_team_complete`（另填从 0 起计的 task 序号）。`any` 和 `all` 通过 conditions 嵌套，同一次检查分别要求任一或全部成立。`interact` 可以加 `"block":"minecraft:stone_button"` 过滤右击的方块种类。默认交互只在当次检查有效。触发一次后自动移除。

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
@eval exp="bag = {items:[null,'2',3],total:0}"
@for v=i from=0 to=bag.items.length
@if exp="bag.items[i] == null"
@continue
@endif
@eval exp="bag.total = bag.total + Number(bag.items[i])"
@endfor
@flag name=rescue value="bag.total >= 5"
@if exp=flags.rescue
@wt
@endif
```

- @flag 的 value 默认 1。简单名称还可用 `@eval exp="flags.rescue = 0"` 清除。名称带冒号时用 flags['example:arrival'] 读取。
- @for v=i from=0 to=5 step=1 遍历 0 到 4，to 不包含在内。允许负步长，禁止零步长。@while exp="i < 5" 配 @endwhile，循环内用 @break 退出或 @continue 进入下一轮。循环变量与其他剧情变量同作用域。每条指令计入执行预算。
- 类型为 null、string、number、object、array。用 typeof(x)、Number(x)、String(x) 查看或转换。对象用点或下标访问，数组从 0 开始，支持 length、混合类型和末尾下标追加。赋值按值复制。表达式含空格时用双引号包参数，里面的字符串可用单引号。
- 假值为 null、缺失变量、0、NaN 和空字符串。负数、非空字符串（包括 '0'）、空数组及空对象都为真。比较与 true/false 用 1/0 表示。&&、|| 短路并返回选中的操作数。== 允许数字字符串与数值比较，=== 同时检查类型。+ 遇字符串会拼接，其他算术按数字计算，缺失值和 null 转为 0。`**` 为乘方，`^` 为按位异或。旧脚本中的乘方要改用 `**`。
- 保留原有全局数学函数，也可用 `Math.PI`、`Math.pow(2, 3)`、`Math.round(x)`、`Math.random()` 等常量和函数。

## 字符串指令与多行脚本（2026-12-15）

短脚本写成 `@eval exp="score = 0; items = [1, 2, 3]"`。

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
得分 [emb exp="score"]
```

上例算出的得分为 6。@script 和 @endscript 分别独占一行，也可用 [script] 和 [endscript]。块内直接写过程式语句，字符串中的 @、#、方括号不作为剧情标记。用 `//` 或 `/* ... */` 注释，用分号或换行分隔语句。支持 let、var、赋值、复合赋值、前后置自增自减、if/else、for、while、do…while、for…of、switch/case、break、continue。顶层变量由剧情宿主管理。花括号内的 `let` 使用块作用域，`var` 属于所在函数或顶层。脚本块中不使用剧情命令，结束后再写 @wt 等指令。

下面的脚本先把尝试次数增加到 2，再遍历物资，最后得到 5 分。

```text
@script
let attempts = 0;
do { attempts++; } while (attempts < 2);
let score = 0;
for (let item of ["煤", "木材", "铁"]) {
    switch (item) {
        case "煤": score += 3; break;
        case "木材": score += 2; break;
        default: continue;
    }
}
@endscript
```

- 支持十六进制数 `0xFF`、三元表达式、逗号表达式、赋值表达式、位运算和移位（含 `>>>`）。`??` 与 `&&`、`||` 混用时要加括号。可写 `obj?.items?.[0] ?? 0`，也支持逻辑复合赋值。
- `for (let key in obj)` 枚举对象现有键，数组和字符串返回字符串下标。数组空位会跳过。对象枚举顺序由底层存储决定。`in` 检查自身属性，`delete` 删除属性。`instanceof` 仅识别内置类型名，不查原型链。`void` 返回 KS 的 null。
- `do…while` 至少执行一次循环体。`continue` 会先检查末尾的条件。
- `for (let x of values)` 依次取数组元素或字符串中的 Unicode 码点。也可以写 `var x` 或直接写变量名。来源表达式只求值一次。普通对象和空值不能遍历。
- `switch` 只计算一次选择表达式，按 `===` 顺序匹配，未命中时跳到可选的 `default`。省略 `break` 会接着执行后面的分支。
- `break` 退出最近一层循环或 `switch`。`continue` 跳到最近一层循环的下一轮，单独的 `switch` 中不能使用。

在 kscript 内写 `yield` 或 `yield 表达式` 可暂停执行，Scenario 下次调度时从下一条指令继续。`return` 或 `return 表达式` 结束当前脚本块，剧情继续执行块后的内容。两种语句都允许省略值，值提供给调用引擎的宿主，剧情不会自动显示这些值。原有的剧情段落返回指令 `@return` 保持原义。

### 函数和 lambda

在脚本内用 `function` 声明函数，执行到声明后才能调用。箭头函数可以写成 `x => x * 2`、`(a, b) => a + b` 或 `() => { return 42; }`。表达式形式自动返回结果，语句块需要显式 `return`。函数可作为参数传递或返回，支持递归和闭包。

```text
@script
function makeScale(factor) {
    return value => value * factor;
}
let twice = makeScale(2);
let total = [1,2,3].filter(n => n > 1).map(twice).reduce((a,b) => a + b, 0);
@endscript
合计 [emb exp="total"]
```

上例输出「合计 10」。函数参数和函数内用 `let`、`var` 声明的变量仅在本次调用及其闭包内可见。缺少的参数为 null。函数内的 `return` 只结束当前调用，`yield` 会暂停整个脚本并保留调用栈。函数与调用方共用指令预算，最多嵌套 512 层。

同一 Scenario 变量环境的后续脚本可调用已定义的函数。Scenario 只持久化剧情变量。读档按原有剧情存档点恢复，函数和闭包需要重新定义，脚本不会从 yield 处续跑。存档点后的操作可能重复执行，发放奖励时请用变量记录领取状态。

### 数组方法

数组下标从 0 开始。`length` 是属性，`at(-1)` 读取末项，越界返回 `null`。

| 方法 | 修改原数组 | 返回值 |
| --- | --- | --- |
| `push(...)`、`unshift(...)` | 尾部或头部插入 | 新长度 |
| `pop()`、`shift()` | 删除末项或首项 | 被删除项，空数组返回 `null` |
| `splice(start, count, ...)` | 从 start 删除 count 项并插入新元素 | 被删除项组成的数组 |
| `clear()` | 清空 | `null` |
| `reverse()`、`sort()`、`fill(value, start, end)` | 反转、按文本升序排列或填充区间 | 原数组 |
| `slice(start, end)`、`concat(...)` | 否 | 截取或拼接得到的新数组，嵌套值也会复制 |
| `indexOf(x)`、`lastIndexOf(x)`、`includes(x)` | 否 | 首次或末次命中下标，未命中为 -1。includes 返回 1 或 0 |
| `map(fn)`、`filter(fn)` | 否 | 映射或筛选后的新数组。回调参数依次是元素、下标、原数组 |
| `forEach(fn)` | 由回调决定 | 逐项执行回调，返回 null |
| `reduce(fn, initial)` | 由回调决定 | 累积结果。回调参数依次是累积值、元素、下标、原数组。省略初始值时从首项开始，空数组必须提供初始值 |
| `join(sep)` | 否 | 拼成字符串，默认用逗号分隔，null 作为空串 |

`slice` 和 `fill` 的区间包含起点、不含终点，允许负下标。`sort()` 按文本比较，例如 `[2,10,1].sort()` 得到 `[1,10,2]`。数字升序可写 `items.sort((a,b) => a-b)`。`join` 输出最多 65535 个 UTF-16 码元。

```text
@script
let items = '煤炭,铁锭'.split(',');
items.push('木材');
let summary = items.slice(-2).join('、');
@endscript
[emb exp="summary"]
```

上例输出「铁锭、木材」，原数组仍有三项。

另支持 `find`、`findIndex`、`findLast`、`findLastIndex`、`some`、`every`、`reduceRight`、`flat`、`flatMap`、`copyWithin` 和 `Array.isArray/from/of`。稀疏数组的 `length` 包含空位，直接设置长度或写下标时最多扩展到 65535 项。

### 字符串方法

支持 `String.fromCharCode`、`String.fromCodePoint`、`normalize` 和 `localeCompare`。`search`、`match`、`matchAll` 接受 Java 正则模式字符串，`matchAll` 返回匹配组数组的数组。

字符串方法可以链式调用，原字符串保持不变。索引从 0 开始，与 `.length` 和下标一样按 UTF-16 码元计数。

| 用途 | 方法 |
| --- | --- |
| 读取字符 | `at(i)` 支持负索引，越界返回 null。`charAt(i)` 越界返回空串。`charCodeAt(i)` 读取码元，`codePointAt(i)` 读取码点 |
| 截取 | `slice(start, end)` 支持负索引，`substring(start, end)` 自动交换倒序边界，结束位置均不包含在内。`substr(start, length)` 按长度截取。第二个参数均可省略 |
| 查找 | `indexOf`、`lastIndexOf` 找不到时返回 -1。`includes`、`startsWith`、`endsWith` 返回 1 或 0 |
| 清理与转换 | `trim()`、`trimStart()`、`trimEnd()`、`toUpperCase()`、`toLowerCase()` |
| 拆分与替换 | `split(sep, limit)` 返回数组，数量上限可省略。`replace(old, new)` 只替换首处，`replaceAll(old, new)` 替换全部。均按字面文本匹配 |
| 拼接与排版 | `concat(...)`、`repeat(n)`、`padStart(length, fill)`、`padEnd(length, fill)`，默认用空格补齐 |

```text
@script
let names = ' 煤炭, 铁锭 '.split(',');
for (let name of names) {
    if (name.trim() == '煤炭') found = 1;
}
let code = '  fh-7 '.trim().toUpperCase().replace('-', '_');
let serial = String(7).padStart(3, '0');
@endscript
[emb exp="code"] / [emb exp="serial"]
```

上例输出 `FH_7 / 007`。为避免单条指令分配过多内存，重复、补齐、拼接和替换方法限制扩展结果最多为 65535 个 UTF-16 码元。

### 在条件、正文和命令参数中运行 kscript

`@if`、`@elsif` 和 `emb` 的 `exp` 支持单表达式和完整脚本。单表达式自动返回值，多语句脚本用 `return` 给出结果。没有返回值时按 `null` 处理，条件不成立，插值显示 `null`。

```text
@if exp="let n = 0; for (v of [1,2,3]) n += v; return n >= 6;"
合计 [emb exp="return n;"]
@elsif exp="n > 0"
尚未达标
@endif
@showTitle t="合计 $n;" st="还差 ${let left = 10 - n; return left;}; 件"
```

普通命令和 `@call` 参数可写 `$表达式;` 或 `@表达式;`，多语句用 `${脚本};` 或 `@{脚本};`。每个占位符末尾需要英文分号。参数按书写顺序计算，返回的文本不会作为脚本再次执行。遇到 `yield` 或预算耗尽时保留当前进度，恢复后沿用已完成的条件和参数值。命令在全部参数计算完后才执行，只有最终返回值用于条件和插值。

`emb` 的表达式可以使用下标和对象字段，例如 `[emb exp="bag.total"]`。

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
当前任务 [emb exp="found"]，累计 [emb exp=global.totalFound]
```

这段示例用于个人任务，`found` 属于本任务，`global.totalFound` 属于玩家。个人任务读 `global.flags.x` 时，个人或团队任一为真即可。写入和 `@flag` 只改个人。只查个人用 `personal.flags.x`。

团队任务默认把局部变量、`global` 和 `@flag` 写到团队。若上面的计数在团队脚本中只应执行一次，放到临界区内。可用 `personal.totalFound` 读写当前执行人的累计值，用 `flagCount('rescue_ready')` 统计所有现有队员中已准备的人数，离线成员也计入。

团队脚本中用 `@personal s=roster l=night_shift` 插入个人剧情。个人选择独立生效，以 `@end` 返回原团队脚本。详见[完整示例](cookbook.md#让每位队员单独回答)。

## 全屏对话期间的玩家保护

`@fullScreenDialog show=1` 打开时暂停移动、阻止世界交互并临时免伤。玩家会下坐骑并停止使用物品。对话翻页和选择仍可操作。按原有方式快速连按五次 Esc、执行 `@fullScreenDialog show=0`、切换至 HUD 或退出服务器都会解除保护。普通 HUD 对话不锁定玩家。

保护不写入玩家存档，玩家原有无敌设置保持不变。服务器连续 200 tick 未收到界面保活消息时解除临时保护。
