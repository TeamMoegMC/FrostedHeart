# Scenario 开发指南

> 状态：Partial（源码核对，未完成运行验证）
> 核对日期：2026-11-14
> 范围：剧情解析、执行、客户端画面、扩展与验证；不包含城镇模拟器。
> 代码锚点：FHScenario、ScenarioParser、ScenarioExecutor、ScenarioConductor、ScenarioThread、ClientScene。

## 阅读入口与执行链

源码根目录为 `src/main/java/com/teammoeg/frostedheart/`。本指南中的 scenario 路径均相对于 `content/scenario/`。

1. `FHScenario` 注册命令与 ScenarioProvider，按玩家获取 ScenarioConductor。
2. `FHScenario.loadScenario` 先请求提供器，再读取 config/fhscenario 下语言目录中的 UTF-8 .ks，最后回退通用文件。提供器优先于文件；empty 是特殊空场景。名称支持问号与 & 分隔的提供器参数，不是任意 URL 解码接口。
3. `parser/ScenarioParser` 把文本转为节点，并预处理标签、条件和宏边界。
4. `runner/ScenarioConductor`、ScenarioContext、ScenarioThread 管理玩家剧情与执行；`event/ScenarioCommonEvents` 在玩家 tick 推进。
5. `ScenarioExecutor` 分发服务端命令；客户端委托经 `network/S2CScenarioCommandPacket` 到 `client/FHScenarioClient`，由 ClientControl 修改 ClientScene。
6. 客户端继续／选项响应走 `C2SScenarioResponsePacket`。等待状态与恢复条件必须配套，不能仅改客户端画面就假定服务端已恢复。

## 解析契约

`@...` 与 `[...]` 分别解析独立和内联命令；# 注释、双引号和反斜杠转义由解析器自身处理。普通行末没有自动插入 r。`*` 起始文本创建 LabelNode，名称包含星号。显式 label 读取 name。

内建 nodeFactory 包括 eval、if、elsif、else、endif、emb、label、sharp、include、call。它们在普通 CommandNode 之前分派，大小写应照 factory 键书写。普通 CommandNode 会将命令名转小写；未知命令捕获 CommandNotFoundException 后作为原始文本追加，不能以“没有异常”证明注册成功。

AssignNode 的值来源优先级为 v2/var2、s/str、exp；目标位置为 v/var。IfNode 和 LoopNode 使用 ScriptValues.truth 判断，非零负数也成立。EmbNode 支持 exp 或 var 与 String.format 格式，数值格式必须匹配数值类型。不要把该表达式环境当作 JavaScript。

## 注册新命令

服务端命令类由 `FHScenario.register` 注册，方法第一个参数为 ScenarioCommandContext；后续参数用 `@Param` 指定脚本键，重复注解可提供别名。方法必须公开，反射实例化需要公开无参构造。也可用 `registerCommand` 显式绑定 ScenarioMethod。

客户端功能需要核对三处：`commands/client/IClientControlCommand` 委托签名、ClientControl 实现上的实际 @Param、FHScenarioClient 注册。不要根据 Java 接口参数变量名推断脚本键：例如 speed 实际使用 v/space，标题使用 in/show/out。

ScenarioExecutor 注册命令时转小写；参数键不统一转小写。缺失基本数值参数默认 0，布尔默认 false，装箱值和字符串可能为 null。数字参数使用字面量转换，不自动求表达式。布尔按数值大于 0 转换，脚本中使用 0/1。

矩形参数通过前缀展开：@Param("") Rect 为 x/y/w/h，@Param("s") Rect 为 sx/sy/sw/sh；Point 为对应 x/y。整数支持 0x 前缀。新增类型通过 addTypeAdapter 接入，不要在各命令中复制解析逻辑。

## 命令边界

- ControlCommands：jump、queue、return、macro/endmacro，清屏与运行等待状态。
- TextualCommands：文本换行、link/endlink/nolink、delay、nowait/endnowait。
- ActCommand：章节／幕控制；VariableCommand、CookieCommand：变量与客户端标记相关行为。
- MCCommands：游戏行为；FTBQCommands：任务联动，受可选模组条件影响。
- TipCommand 与 ClientControl：提示、文字、图层和声音。

扩展前直接阅读所属类的参数注解和调用方。新增“等待”必须说明由哪个包或事件恢复，验证断线、关闭屏幕和重进世界的实际结果。

## 客户端图层与资源

ClientControl.startLayer 将编辑中的 LayerManager 入栈，showLayer 出栈并提交，存在父层时添加为子层，否则设置为主层。必须配对；不要无 startLayer 调用 showLayer。没有 dialog 时多个画面命令直接返回。

| 命令 | 实际参数键 |
|---|---|
| TextLayer | n/name、text、x/y/w/h、z、opacity、shadow、resize |
| ImageLayer | n/name、s、x/y/w/h、sx/sy/sw/sh、z、opacity |
| FillRect | n/name、x/y/w/h、z、clr |
| DrawLine | n/name、sx/sy、dx/dy、w、z、clr |
| textElement | n/name、text、x/y/w/h、z、opacity、shadow、resize |
| showLayer | n/name、trans、t、x/y/w/h、nowait |
| freeLayer | n/name |

showLayer 默认 w/h=1，t<=0 时使用 10。转场名由 `client/gui/layered/Transition` 解析。该方法接收 nowait，但当前实现中未用该参数决定等待，不应文档化为“写 nowait 就能控制执行等待”。像素绘制矩形与相对布局分别核对 RenderParams、ClientScene 和具体内容类。

图片和声音资源解析见 FHScenarioClient.getPathOf 及 ClientControl。字体、缓存和 Java2D/GL 路线详见[字体渲染说明](../scenario-font-rendering.md)，不在玩家指南展开。

## 管理命令与已知限制

`infrastructure/command/ScenarioCommand` 在 frostedheart 等前缀下注册 scenario，要求权限等级 2，并获取执行玩家。支持 jump、queue、run、pause；jump/queue 接受脚本名及可选标签。run 接受一个字符串脚本，附加 return 并推入调用栈，适合短指令调试，不是磁盘脚本替代品。

continue 的注册当前使用字面量 chapter/act，却读取同名字符串参数；不要将它列为可用恢复流程，修复需另行任务。FHScenario 中保留了注释形式的旧存储代码，不能据此承诺旧目录仍生效；持久化排查应沿当前 conductor、玩家数据与序列化调用链核对。

## 验证方式

文档变更以源码交叉检查和 Markdown 相对链接检查为主，不需要为了文档编译游戏。行为变更使用真实客户端及适合的 Forge GameTest；本仓库没有现行 JUnit 套件。

最小人工回归：通用／语言脚本加载；inline 与 @ 参数；l/p/er；两个 link 分支；跨文件 call/return；计时恢复；HUD 与独立屏幕；图片转场及窗口缩放；声音开始／停止；退出重进。观察服务端和客户端日志，记录实际游戏版本、资源包及失败步骤。本文只完成源码核对，这些人工项目尚未执行。

## 调度与客户端等待（2026-12-15）

- 服务端 FHConfig.SERVER.MISC.scenarioNodesPerTick 默认为 1000，范围 1 至 1000000。ScenarioConductor 每玩家每 Tick 共享预算，包含静默恢复。BaseScenarioRunner 在取下一节点前检查预算，耗尽后保留执行位置。连续耗尽 5 Tick 时告警，之后每 200 Tick 提醒。单个节点内部耗时不受限制。
- ScenarioConductor.register 同时建立按名称和运行 ID 的索引，getById 越界返回 null。前台空闲时从 ready 集合按加入顺序取一个章节。
- Act.responseId() 在每次进入等待时分配编号，离开或重新进入时失效。场景、渲染、转场及 Cookie 请求复用原 VarInt 字段回传编号，服务端按玩家、编号和等待类型匹配。普通客户端命令仍用 getRunId()。编号仅在当前 ScenarioConductor 生命周期内有效。
- 运行专测可使用 bash gradlew --offline runGameTestServer -x downloadAssets -PgameTestNamespaces=frostedheart_scenario。

## 外部触发服务（2026-12-15）

`content/scenario/trigger/PlayerTriggers` 用 Forge 数据包监听器加载 `data/<namespace>/player_triggers/<path>.json`。注册时绑定条件和玩家起点。服务在玩家服务端 Tick 结束阶段、剧情调度前检查等待项，先移除命中项再回调。退出时释放会话。重载后的定义供新登记使用。会话计时与起点不单独存档，WAITTRIGGER 读档时仍按标签恢复剧情，持久 flag 由 ScenarioFlags.restore 恢复未完成的监听。

客户端就绪后 FHScenario.startFor 启用 ScenarioConductor。ObjectiveRegistry 负责重载阶段表，ObjectiveManager 负责可见性、条件进度、脚本转移和玩家存档。MCCommands.flag 通过 ScenarioFlags 发布状态。参见[阶段编写示例](stages.md)。

### Objectives 展示接口（2026-12-15）

服务端调用 `PlayerTriggers.activeDisplays(ServerPlayer)` 取得活动触发器的只读快照。每个 Display 包含 id、name 和 Optional<String> progress。查询只格式化文本，不触发条件求值。命中项在执行回调前移出。数据包和脚本目录通过 PlayerTriggers.load 构建同一注册表，具体路径和覆盖顺序见使用指南。阶段表的显示信息由 ObjectiveManager.snapshot 同步到 ObjectiveScreen。

## 变量和标记（2026-12-15）

ScenarioFlags.set 发布玩家 flag 边沿，PlayerTriggers 按 JSON flag 索引监听。flags 和 $flagState 保存开关、所属章节及已消费的定义 ID。重连只恢复未完成条件，计时和移动起点重新计算。重载后的新监听器需下一次置真才能激活。

ScriptExpression 编译表达式并缓存最近 512 项，表达式不持有玩家状态。ScriptValues 以原生 NBT 数字、字符串和复合标签保存值，混合数组使用每项带 $fh:value 的 ListTag，null 使用 $fh:null 标记。脚本对象应避开这两个保留键。ScenarioParser 在解析时配对循环，LoopNode 通过程序位置跳转，执行预算仍由 ScenarioConductor 管理。

### 脚本块编译（2026-12-15）

ScenarioParser 在剧情分词前识别独占一行的 script/endscript。无目标变量的 eval 字符串与原始脚本块均交给 ScriptProgram.append，在剧情标签定位前展开到同一节点序列。跳转和更新独立计入预算。脚本字符串在解析时编译，不递归执行变量中的任意文本。EmbNode 仅对表达式求值一次，再按格式选择输出类型。

PlayerTriggers.Group 在 Session.arm 时通过 Condition.bind 递归分配每个订阅的累计状态。每次检查都访问尚未完成的子组，避免外层条件暂时不成立时漏掉内部交互。JSON 示例见使用指南的必做条件与任选条件。

### 任务作用域（2026-12-15）

ScenarioConductor.objective(id) 以保留章节 $objectives 和任务 ID 查找 Act。Act.variables(ctx) 选择变量表，局部数据保存在该 Act 的 locals 复合标签。命令和节点通过 ScenarioCommandContext.variables()/assign() 读写，避免使用共享上下文的 getVarData() 绕过当前执行线程。表达式缓存不持有变量表。global 解析到玩家原有变量表。
