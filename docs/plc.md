# PLC 可编程逻辑控制器

PLC 是面向玩家的自动化功能方块，目前处于测试阶段。玩家可以用 KScript 读取 Create 无线红石信号，按自定义逻辑控制设备。

状态为源码核对，2026-12-30。范围为 `frostedheart:plc` 的 `Plc.tick`、`Plc.call`、`PlcFlash`、`PlcBlock.getDrops`、`ScriptNumbers`、`ScriptBuiltins`、`ScriptMemory`、`Plc.writeCustomNBT`、`Plc.readCustomNBT`、`PlcFaces`、`PlcMenu`、`PlcScreen` 和 `FHConfig.Server`。

每台 PLC 的 Plc.Buffer 可从六面接收最多 200 FE，按 energy 字段存盘。每个服务端 tick 依次检查六面紧邻的已加载 PLC，向电量较低者转移差值的一半（向下取整）。暂停或无程序时也分电。外部设备不能抽取 FE，每次执行前 8 条指令免费，之后按实际执行量每条消耗 1/16 FE。Plc.Buffer.charge 将已扣整 FE 的剩余额度存入 energyCredit（0–15）。电量不足时缩减当刻指令预算，余下指令下一刻续跑。无电时每刻仍能执行 8 条，调试单步免费。

右键打开 PLC，可从 JEI 物品列表直接拖到当前 IO 页的任一频道格，也可以在 IO 页从背包或快捷栏拿起物品，左键点击频道格复制物品标记，右键清空。配置频道不消耗物品，拿起的物品可以放回背包。IO 页右下角显示状态和报错，悬停可查看完整信息。切换页签会保留草稿，在脚本页点击「编译并应用」后生效。每两个格子按顺序组成一个 Create 频道，两格留空禁用。配置 0 和 1 后编译并应用 `PIN[1] = 15 - PIN[0];` ，再点击运行即可反转信号。复制配置包含代码和频道，不改变目标预算。

PIN[0] 到 PIN[31] 每 tick 采样。写入截为整数并限制到 0–15，覆盖采样值，直到 yield 或结束才提交。每台 PLC 共用世界配置 `plcOutputIntervalTicks`（默认 4 游戏刻，最小 1）。首次变化立即发送，之后由 `Plc.flushOutputs()` 在间隔到期时批量发送各频道最后提交的值，暂停期间也会发送。恢复原值则取消发送。输出保持到改写，可干扰输入。预算耗尽保留待发送值。yield 后续跑，结束后下一 tick 从头执行。世界配置 plcMaxInstructions 默认 128，范围 8–65536，向下取 8 的倍数。

帮助页由 PlcHelp 提供十页教程，从 JS 写法讲到 PIN、yield、回调和指令预算。「复制 Agent 提示词」附带语言说明、示例和 API 清单，粘贴后可补充频道与时序要求。「打开 API 参考」会在当前游戏目录生成 plc-api.html。复制成功提示持续 2.5 秒，切换页签时提前清除，随后恢复原状态。

脚本页左侧按源码行显示行号，自动折行的续行不重复编号。右侧预留滚动条空间。下方预算滑块每档 8 条指令，聚焦后可用左右方向键调节。

PlcScreen 使用 Chorda CUIMenuScreenWrapper 和 PrimaryLayer 管理三个页签。按钮使用 TextButton，频道格与预算滑块是 UIElement。多行代码输入保留 MultiLineEditBox 及行号栏。

频道第一格为浅红色、第二格为浅蓝色，颜色仅表示顺序。编辑器支持鼠标点击定位和跨行拖选，行号栏宽 21 个界面像素。

IO 页悬停 PIN 编号或频道格可查看服务器同步的输入与已发送输出。标签上方青条代表输入，下方金条代表输出，每格 1 级。底色按两者最大值从灰色渐变到红色。读数对应已应用频道，未提交的脚本写入不计入输出。

脚本页控制已应用的程序。暂停保留当前执行位置、缓存和输出，运行继续执行。步进自动暂停，每次请求在一个服务器 tick 内执行一条虚拟机指令，遇到 yield 或结束才提交。重置清空运行状态和输出，保留配置和 `flash` 并暂停。每次编译并应用成功后默认暂停，点击运行或步进开始执行。

编辑器以金色高亮最近执行的语句行号，运行异常用红色。下方显示停止原因与行号。草稿与已应用代码不同会隐藏行标，重置或重新应用后清除。按语句起始行定位，自动折行不增加源码行号。

世界的 serverconfig/frostedheart-server.toml 中 plcMaxCodeLength 默认 64000，范围 1–262144，按 UTF-16 代码单元计。降低上限后旧源码保留，超过上限时无法重新应用或重载执行。PlcSource 对长源码用 UTF-8 字节存档，上传按 30000 字节分包。

脚本页点击步进后，服务端完成指令并同步停止位置，编辑器会聚焦对应源码行的行首并尽量居中显示。连续停在同一行也会重新定位。草稿与已应用源码不一致时不移动光标。

PLC 使用 Chorda 的 CBlock、CEntityBlock、CBlockEntity、CTickableBlockEntity 和 CBlockEntityMenu。**变量、调用栈和未提交的写入只保存在服务端，不向客户端同步。** `Plc.writeCustomNBT` 在 `descPacket` 为真时直接返回，区块初始同步和方块更新包均不携带 PLC 数据。`PlcMenu` 只同步源码、频道、预算、错误、调试状态及已采样的输入和已发送的输出。回归测试见 `PlcPersistenceGameTests.executionStateStaysOnServer`。

## 持久变量 `flash`

每台 PLC 的全局变量 `flash` 初始为 `null`。直接写 `flash = (flash ?? 0) + 1;` 就能累计执行次数。写入立即生效，无需等到 `yield`。重置、重新应用代码、清空程序和重新加载世界都保留它。「复制配置」不包含它。

容量为 1 KiB（1024 字节）。顶层字符串按 UTF-8 字节数计，数组和对象按未压缩的 NBT 值大小计，包含键名和数组元素的封装。可保存数字、字符串、数组和对象，函数依赖原程序，无法持久化。超限写入整次忽略，脚本继续执行，读取仍得到上一次成功写入的值。PLC 的运行内存限制仍适用于计算写入值时创建的数据。

`Plc.writeCustomNBT` 在方块实体的 `flash` 字段单独保存该值。`PlcBlock.getDrops` 将它写入掉落物的 `BlockEntityTag.flash`，放置时由 `Plc.readCustomNBT` 恢复。执行 `flash = null;` 会移除该字段，之后拆下的 PLC 不带额外标签，可与新 PLC 堆叠。数字 `0` 和空字符串仍然占用 flash。

## 区块卸载和存档

正常结束或顶层 `return` 后，PLC 保留全局数据，下一轮从头执行。每轮都会执行初始化语句，例如 `let count = (count ?? 0) + 1;` 会累加，`let count = 0;` 会覆盖旧值。局部变量只在各自的作用域内有效。

区块卸载期间 PLC 不运行，加载时也不补跑。重新加载区块或打开世界后，原本在运行的 PLC 自动继续，暂停的 PLC 在原处等待。重置或成功应用配置会清空普通变量、进度和输出，保留 `flash`。掉落物和「复制配置」都不携带运行状态。

- `Plc.writeCustomNBT` 在服务端存盘时调用 `ScriptProgram.saveState`。字段 `state` 在同一份 KScript 快照里保存全局数据和可选的调用栈、闭包、循环游标及表达式进度。`paused`、`stop` 和 `line` 保存运行模式、停止原因和源码位置。免费指令也会标记区块需要保存。
- `outputs` 每频道一字节，低四位为已发送强度，高四位为已提交的目标强度。`lastUpdate` 记录上次发送的游戏刻，重载时仍遵循发送间隔。`pending` 标记尚未提交的 PIN 写入，其值在快照中。未写入的 PIN 继续采样当前网络。`ports` 保存六面文本、最后收到的消息和写入草稿。
- `Plc.readCustomNBT` 重新编译源码后调用 `ScriptProgram.restoreState`。旧存档没有快照时从头执行。快照无法读取时记录日志，保留已提交的输出并丢弃未提交的写入，从头待命或运行。运行报错停机的 PLC 仍需重置或重新应用。

用 Java 17 运行 `gradlew.bat --offline runGameTestServer -PgameTestNamespaces=frostedheart_plc -PgameTestDirectory=build/plc-persistence-gametest` 可检查区块卸载、输出、单步、重置、旧存档和掉落。跨进程检查使用 `frostedheart_plc_restart` 和单独的 `build/plc-persistence-restart` 测试目录。首次加 `-PteamTownPersistencePhase=seed`，第二次改用 `-PteamTownPersistencePhase=read -x cleanResearchGameTestWorld` 保留同一测试世界。

## 网络和变量限制

PlcSource.message 将 ScriptException 的翻译键、源码位置和参数以制表符分隔写入错误字段，客户端通过 PlcSource.diagnostic 按当前语言显示，旧存档纯文本仍可显示，语法错误保留位置，意外异常统一显示「内部错误」。

频道与指令预算合计最多 128 KiB（按 NBT 序列化计算），编码后的错误信息最多 512 个 UTF-16 代码单元。客户端和服务端都检查频道，超限时保留原配置。旧配置超过同步上限时，菜单提示无法同步。上传分包按顺序重组，配置和剪贴板解压数据最多 2 MiB，另有 NBT 解码额度。

世界配置 `serverconfig/frostedheart-server.toml` 中的 `plcVariableMemoryKiB` 按每台 PLC 计，默认 128 KiB，范围 16–128 KiB。估算包括 PIN、变量、容器、闭包、调用帧、循环和暂停现场。容器按值计费，共享作用域按身份去重。变量嵌套最多 128 层。源码、编译结果和 JVM 临时分配不计入这项预算。

超限时当前 PLC 停止运行并释放变量和暂停现场，丢弃未提交的 PIN 写入。源码、频道和已发送的信号保持不变。修改脚本后重新编译，或调整配置后重置 PLC。

超出运行内存上限时，PLC 立即暂停，显示“运行内存超出上限”，清除运行现场并丢弃未提交的 PIN 和文本写入。已提交的输出仍按原规则发送。重载后保留暂停状态和错误信息，运行或单步无法解除错误。重置或重新编译应用可清除错误，若程序仍然超限，运行时会再次暂停。

### 函数的变量预算

已有顶层作用域中，每个独立声明的普通函数增加 `256 + 2 × 名称的 UTF-16 长度` 字节。按 `ScriptMemory.value` 和 `scope`，函数收取 96 字节，空 CompoundTag 收取 80 字节，名称绑定收取 80 字节加名称长度费。`function f(){}` 增加 258 字节。参数列表和函数体属于编译结果，不随定义计入变量预算。

闭包保留的作用域按身份去重，每个额外作用域 96 字节，另计绑定和值。调用时每个活动帧基础 320 字节，另计局部作用域、参数、游标和表达式现场。这些数字用于 PLC 限额，不能用来推算 JVM 实际堆占用或存档长度。

## 游戏时钟和数值处理

`time()` 仅在 PLC 上提供。每次调用通过 `WorldClimate.getSec(level)` 读取 `WorldClockSource.getTimeSecs()` 的累计秒数。每游戏小时 50 秒，每游戏日 1200 秒。睡觉跳时会推进时钟。用 `Math.floor(Math.mod(time(),1200)/50)` 取当天小时。时钟能力不可用时沿用宿主返回的 0。

| 用途 | 写法与边界 |
|---|---|
| 端口读取 | `Number.parseFloat('23.5°C')` 得 23.5，支持指数。`Number.parseInt(s,radix)` 支持 2～36 进制，默认十进制，自动识别 0x。两者跳过前导空白，读到数字前缀结束，空串或无数字返回 NaN。 |
| 判断 | `Number.isNaN(x)`、`Number.isFinite(x)`、`Number.isInteger(x)` 不转换字符串，返回 1 或 0。 |
| 显示 | `x.toFixed(n)`、`x.toExponential(n)` 的小数位为 0～20，默认分别为 0、6。`x.toPrecision(n)` 有效位为 1～20，默认 6。采用 Locale.ROOT 的 f、e、g 格式。`x.toString(radix)` 默认十进制，其他进制取整数部分。 |
| 模板 | `String.format('%s %.1f%%','Power',75)` 得 Power 75.0%。支持 %%、%s、%d、%x、%X、%f、%e、%g，浮点可指定精度，结果最多 4096 个 UTF-16 代码单元。 |
| 映射 | `Math.clamp(x,min,max)` 限幅。`Math.lerp(a,b,t)` 插值，`Math.inverseLerp(a,b,x)` 归一化，`Math.map(x,a,b,c,d)` 将 a～b 映射到 c～d，三者允许外推。`Math.smoothstep(a,b,x)` 将归一化值 t 限制到 0～1 后返回 t²(3−2t)。归一化和映射的输入区间长度为零时返回 NaN。 |
| 比较和周期 | `Math.isClose(a,b,eps)` 判断绝对差是否不超过 eps，默认 1e-9。`Math.mod(x,m)` 取正模，m 非正返回 NaN。 |
| 滤波 | `Math.mean(a)` 和 `Math.median(a)` 接受最多 4096 个数字，空数组返回 NaN。中值使用副本排序，偶数个样本取中间两数平均。内建调用同步完成，窗口越大单次计算越慢。 |

下面的脚本从西侧读取温度。有效样本用一阶低通滤波后映射到 PIN[1]，无数据时保持原输出。历史值 y 随脚本快照保存。

```js
let y = 0;
while (true) {
    let x = Number.parseFloat(read('west'));
    if (Number.isFinite(x)) {
        y = Math.lerp(y, x, 0.2);
        PIN[1] = Math.round(Math.clamp(Math.map(y, 0, 100, 0, 15), 0, 15));
        write('up', String.format('T %.1f°C', y));
    }
    yield;
}
```

## 外观和语言

PLC 使用遗迹机器系列的 16×16 贴图。南北面为波形面板，东西面为端子，底面复用 general_machine_top。物品继承方块模型。

界面、十页教程、Agent 提示词和离线参考的译文位于 assets/frostedheart/lang/{zh_cn,en_us}/plc.json。API 示例共用 PlcHelp.java 中的代码，每节说明按从 0 开始的示例下标对应。增删示例时须同步调整两份译文。

## 六面文本和 Create 显示连接器

方向按世界坐标，使用 north、south、west、east、up、down。每面最多 6 行，每行 128 个 Unicode 码点，超出截断。端口只在服务端运行。区块重载后恢复已保存的消息和草稿，邻块输入按需重新采样。

- 西侧 PLC 执行 `write('east', PIN[0]);`。yield 或整轮完成时提交，预算耗尽保留草稿。同面最后一次写入生效，不写保持，写空串清空。
- 紧贴东侧的 PLC 执行 `write('up', read('west'));`。相邻 PLC 的输出下一刻可见。其他邻块按 Create 注册的首个数据源读取默认文本，每面每刻首次读取时采样。相邻数据源优先，即使输出为空串也不回退。无相邻数据源时读取同面连接器，均无数据时返回空串，不主动加载区块。需要配置或事件触发的数据源请用实际连接器。
- 在东侧 PLC 顶面安装显示连接器并指定显示板。输出文本改变后，PLC 在下一刻通知对应面的显示连接器。重复写入相同文本不触发通知。连接器仍遵守红石锁定，并保留 Create 默认的 100 刻兜底刷新。
- 以 PLC 为连接器目标时，在目标行选接收面。用 `read('up')` 读上面收到的远程文本，下一刻可见。每面保留最后一条消息，断开后仍保留。重置或重新应用清空端口。

工作台配方 `frostedheart:crafting/plc` 由 FH 提供。上排两侧放无线红石信号终端，中排两侧放铜线圈、中央放精密构件，下排中央放安山机壳，产出 1 台 PLC。

PLC 属于 `#frostedheart:machines/metal`，用镐子挖掘掉落自身。掉落物仅保留非空的 `flash`，不带程序、频道和电量。拆除前可用「复制配置」保存。

代码编辑器中，Tab 插入两个空格，选中多行后按 Tab 可整体缩进，Shift+Tab 减少一级缩进。Enter 继承当前行缩进，在左花括号后增加一级，在一对花括号之间换行会将右花括号移到单独一行。

在脚本页点击重置右侧的缩进线条图标，或按 Ctrl+Alt+L，可格式化整份草稿。ScriptFormatter.format 按花括号层级使用两空格缩进，整理运算符和逗号间距，连续空行最多保留一行。保留字符串和注释内容，不自动拆分单行语句。格式化超出字符上限或改变分词结果时保留原文。点击编译并应用后才会更新运行程序。
