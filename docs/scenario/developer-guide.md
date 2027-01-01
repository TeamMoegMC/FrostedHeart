# Scenario 开发指南

> 状态为 Partial。剧情演出已做客户端和服务端验证，其他章节以各自记录为准。
> 核对日期为 2026-12-31。本次核对任务交互、NPC 演出和生物图层，实测范围见[演出手册](npc-performance.md)。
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

解析器将 eval 展开为脚本节点。内建 nodeFactory 包括 if、elsif、else、endif、emb、label、sharp、include、call。它们在普通 CommandNode 之前分派，大小写应照 factory 键书写。普通 CommandNode 会将命令名转小写；未知命令捕获 CommandNotFoundException 后作为原始文本追加，不能以“没有异常”证明注册成功。

`ScenarioParser.createCommand` 要求 `eval` 和 `emb` 只传一个非空的 `exp`。`eval` 在表达式内赋值，例如 `@eval exp="total = 6"`。`EmbNode` 用 `ScriptProgram.compileValue` 编译表达式，再用 `ScriptValues.text` 输出结果。格式化写在表达式内，例如 `[emb exp="String(total).padStart(3, '0')"]` 输出 `006`。`IfNode` 和 `LoopNode` 使用 `ScriptValues.truth` 判断，非零负数也成立。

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

## 任务演出

[脚本示例与参数](npc-performance.md)使用现有 `ScenarioParser` 和 `FHScenario.registerCommand`。加载脚本时，`NpcSyntax` 检查场次、静态引用、块边界、轨道和出口。运行时 `NpcStage` 归当前 `Act` 所有。演出不创建服务端实体，脚本中的短名称只在本场有效。

`PlayerTriggers.Interaction` 的可选 `block` 过滤 `RightClickBlock`。获选条目的 `progress` 保存 `NpcOrigin.KEY`（`npcOrigin`），由 `ObjectiveManager.npcOrigin` 按 `pending` 读取。未点击设备的任务可保存脚格供室内搜索，不能用它满足 `from=trigger`。首个 `@npcPlay` 时 `NpcSite.resolve` 通过 `LoadedTownWorld` 在已加载区块求解物件、站位和路线。存档保留触发来源与剧情恢复位置，临时演员和排程在重入时重建。

`NpcActionRegistry` 在服务端重载[动作包](npc-actions.md)，`NpcStage` 建场时保存不可变动作表。`NpcBlock.plan` 按实际路长和每轮时长排期，`NpcChoreography.bind` 检查部位冲突、物件触点和双人握点。`NpcFlight` 复核在途路线与接触。改道时普通指令裁成余段，动作包轨道保留块内时间，按 `elapsed` 下发当前持物快照。

`NpcFrame` 带场次 UUID、稳定的 `blockId` 和递增网络序号。一个块内按动作 ID 和每轮时长共享动作数据。`FHNetwork.protocolVersion` 含 `npc-actions-1`，联机双方需要相同协议。`NpcPlayback` 按原步骤、轮次和事件序号去重声音。播完后以 `NpcFrame.Response` 回执。同步播放或尚未完成的 `@npcWait` 进入 `WAITNETWORK`。异步回执只结清对应块，不解除对白等待。跳过、失败和外部切换都按当前场次清理。

## 客户端图层与资源

ClientControl.startLayer 将编辑中的 LayerManager 入栈，showLayer 出栈并提交，存在父层时添加为子层，否则设置为主层。必须配对；不要无 startLayer 调用 showLayer。没有 dialog 时多个画面命令直接返回。

| 命令 | 实际参数键 |
|---|---|
| TextLayer | n/name、text、x/y/w/h、z、opacity、shadow、resize |
| ImageLayer | n/name、s、x/y/w/h、sx/sy/sw/sh、z、opacity |
| EntityLayer | n/name、type、x/y/w/h、yaw、pitch、scale、z、opacity |
| FillRect | n/name、x/y/w/h、z、clr |
| DrawLine | n/name、sx/sy、dx/dy、w、z、clr |
| textElement | n/name、text、x/y/w/h、z、opacity、shadow、resize |
| showLayer | n/name、trans、t、x/y/w/h、nowait |
| freeLayer | n/name |

`ClientControl.EntityLayer` 添加 `GLEntityContent`。它为当前客户端世界创建独立的 `LivingEntity`，用注册渲染器绘制，模型只推进动画时钟。`RenderParams.drawEntity` 使用独立深度缓冲合成，保留图层的裁剪和透明度。

showLayer 默认 w/h=1，t<=0 时使用 10 tick。转场名由 `client/gui/layered/Transition` 解析。该方法接收 nowait，但当前实现中未用该参数决定等待。

`HUDDialog` 与 `ImageScreenDialog` 共用 `LayerManager`。showLayer 通过 `RenderParams.child` 将父视口比例换算为 GUI 坐标。每个视口内，`GLLayerContent.render` 将左上角为原点的 2048 × 1152 画布映射到视口，X 向右、Y 向下。横纵缩放分别为视口宽 / 2048、视口高 / 1152。`RenderParams.clip` 独立换算绝对 GUI 裁剪边界。滑动使用当前视口尺寸，over 系列只改变裁剪边界。全屏对白框和链接命中仍用 `ClientScene.fromRelativeXW/fromRelativeYH`。

`LayerManager.commitChanges` 在客户端线程按 z 升序稳定排序，同 z 保留具名元素的插入顺序。提交后立即触发 `onRenderComplete`，此时绘制列表已就绪，首帧可能尚未绘制。无转场时直接触发 `onTransitionComplete`，有转场时由 tick 推进。转场结束后释放旧列表独有的纹理。关闭 HUD 或全屏时调用 `LayerManager.close`。

`LayerManager.drawTransition` 对 `fadein`、`fadeout`、`crossfade` 使用[同一混合公式](cookbook.md#十五种转场)。首尾帧和相同列表只画一次。只增删一个 `GLShapeContent` 且其他元素身份与顺序不变时，`drawSingleMask` 在原位置缩放该四边形的透明度，避免复制整屏。其他淡变用 `FadeBuffer.capture` 复制当前绘制目标的背景并绘制完整旧画面，在父目标绘制完整新画面，最后 `FadeBuffer.overlay` 以旧画面权重在原裁剪范围内混合。采样纹理中的颜色已含背景，合成前将其 alpha 设为 1，避免再次乘上元素透明度。

每个 `LayerManager` 按需分配一张无深度附件的 `TextureTarget`，窗口尺寸变化时调整，`close` 时释放。内层淡变从当前绑定的父目标复制背景。滑动和方向揭幕沿用 `Transition.compute` 的位移与裁剪。离屏回归入口为 `LayerFadeTest.main`。

`FHScenarioClient.getPathOf` 为图片优先查找 `textures/gui/<语言>/`，再查找 `textures/gui/`。`GLImageContent` 首次绘制时通过 `SimpleTexture` 解码上传，源矩形以原图像素计，越界部分裁掉。资源重载后下次绘制重新加载。`GLShapeContent` 用填充四边形绘制矩形和方头线段。文字布局、缓存和已移除的客户端配置见[字体渲染说明](../scenario-font-rendering.md)。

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

### 脚本结束与任务转移

`ObjectiveRegistry.parse` 按 `mode` 补全省略的 `next`（`branch` 为 `$complete`，`event` 为 `$resume`）。`Instance.start` 在触发时保存目标。`ActCommand.end` 执行 `@end` 时，`ObjectiveManager.finish` 核对追踪任务和执行线程，清除返回栈并停止脚本，交由 `Instance.finish` 使用保存的去向。无脚本、脚本自然结束也走同一结算逻辑。显式 `@end next=...` 仅覆盖本次转移，目标和 JSON 共用阶段名及 `ObjectiveRegistry.DESTINATIONS`。普通剧情的 `@end` 复用 `ControlCommands.s`。

旧脚本的 `@objectiveReturn` 等价于 `@end`，`@objectiveGoto stage=reply` 等价于 `@end next=reply`。`@objectiveResume`、`@objectiveReset`、`@objectiveComplete`、`@objectiveFail` 分别保留原有的显式覆盖。迁移前先检查任务配置，已有相同去向时只写 `@end`。

### 奖励收件箱

`ObjectiveRegistry.parse` 在重载时解析 `Definition.rewards` 和 `Edge.rewards`。字段、领取顺序及队伍范围见[任务和触发器奖励](stages.md#任务和触发器奖励)。`Instance.start` 只给本次选中的触发条目入箱，恢复脚本不走此入口。`Instance.commit` 写入完成结果后、回写 FTBQ 前存入任务奖励。`forceComplete` 在首次写入完成结果时入箱。失败和补完脚本清理都不写任务奖励。

`ObjectiveRewards.deposit` 把奖励副本存到任务状态的 `inbox.<UUID>` 或 `inbox.$team` 列表。个人任务随 `objectives.<id>` 保存，团队任务随 `team_objectives` 的对应任务保存。团队个人份额按 `AbstractTeam.getMemberIds()` 在入箱时展开。物品用单件 `ItemStack` NBT 和单独的整数 `count`，避免原版字节数量截断。切换阶段与调试重置都保留收件箱。

`ObjectiveManager.snapshot` 仅下发本人的 `inbox` 和 `sharedInbox`，指令只带显示名称。`ObjectiveScreen.rebuildLists` 将有任一列表的行置顶，不改 `$stories` 或追踪状态。`ObjectivePackets.Action(id, "claim")` 在服务端主线程取出尚未领取的两份列表，再由 `ObjectiveRewards.claim` 发放。背包插入沿用 `PlayerMainInvWrapper`，已部分领取的共享余量转入领取者名下。`ObjectiveManager.action` 拒绝归档待领任务，手动切换和追踪恢复只接受 `Instance.trackable()`。已完成的补完脚本仍按原有逻辑播放。

验证入口是 `ObjectiveGameTests.objectiveRewardInbox` 和 `objectiveTeamRewards`，使用 Forge GameTest 命名空间 `frostedheart_scenario`。

### 任务专注与中途加入

`ObjectiveRegistry.parse` 将顶层 `force_focus` 读入 `Definition.forceFocus`，默认值为 `false`。`ObjectiveScreen` 的 Chorda `CheckBox` 用 `ObjectivePackets.Action` 发送 `focus` 和 `unfocus`。`ObjectiveManager.action` 只接受已解锁且未结束的非强制个人任务，偏好保存为 `objectives.<id>.focus`。快照中的 `focus` 包含配置强制值，`forceFocus` 指示只读。前台以 `tracked` 为准，未追踪条目的偏好不阻止插播。

切换、重新绑定及勾选时，`applyFocus` 通过 `TeamObjectives.leaveExcept` 从其他队列段移除读者及票。新段通过 `canRead` 筛选。`continuePersonal` 保留被延后的个人 fallback。`trackingLocked` 允许主动切入或切出专注，切走时清理旧段和临时追踪备份。

`advanceTeam` 每 tick 对已解锁的强制团队任务调用 `joinForcedTeam`，包括等待条件与播放中的阶段。自动切换前保留原 `$return`。新读者从段首加入，清除 `round.since`，保留选票。`round.decisions` 按结算顺序保存目标，玩家本地 `decisions` 记录已跟随的个数。`replayDecision` 让后来者依次跟随旧分支，到达尚未决出的选项才计票。脚本各语言版本应保持相同选择顺序。

### 团队任务的服务端执行

`ObjectiveRegistry.condition` 将定义上的 `ftb_quest` 传入 `PlayerTriggers.parse`，只为内联 FTB 条件提供默认任务 ID。`ObjectiveManager.snapshot` 在 FTBQ 可用时同步 `ftbQuest` 长整数。`ObjectiveScreen.install` 通过 `StringTextComponentParser` 解析日志中的翻译键，日志按钮复用 `FTBQCompat.openQuest`。

`ObjectiveManager.canRead` 在 `advanceTeam` 和 `forceComplete` 建立读者表时检查玩家的 `participant_flag`。空读者表直接提交默认转移，强制完成时省略无人接收的 fallback。成员筛选不影响团队条件采样。

`ObjectiveRegistry.Definition.team` 默认关闭。开启后，`ObjectiveManager.advance` 把 `Instance.state` 绑定到 `FHSpecialDataTypes.TEAM_OBJECTIVES`，`Instance.local` 保留玩家的追踪、归档、作用域和当前段标识。团队组件 `team_objectives` 使用 Chorda 的 `SpecialData` 检查点捕获机制，`TeamObjectives.CODEC` 复制 NBT。团队任务的存档包含阶段、累计条件、分成员的 `origins` 和 `$queue`。条件绑定缓存在队伍组件里，定义重载或阶段切换时清理。

`ScenarioCommonEvents.tickTeams` 在服务端 tick 末尾调用 `ObjectiveManager.tickTeams`，按在线玩家当前的 Chorda 团队组件分组。`advanceTeam` 每阶段只推进一次时钟，使用各个队员的坐标、交互和个人旗标调用 `Instance.evaluate`，按同一触发表的优先级选出一条。无脚本直接转移。有脚本的条目保存 `round.id`、`round.members`，进入队列。成员表以玩家 UUID 为键，布尔值记录是否读完，离线或退队时从所有待播段移除。

普通团队任务的 `playTeam` 仅在轮到此段时保存玩家的 `objectives.$return` 并切换追踪。空字符串表示之前没有追踪。每人的 `Act` 保留个人变量、返回栈和恢复点。各成员的 `Instance.finish` 报告本人的结束状态，全部结束后只调用一次 `Instance.commit`。下一段沿用原追踪备份，队列清空且专注解除后 `continuePersonal` 处理个人 fallback 并由 `restoreTracking` 恢复原目标。

聊天框和全屏对话统一经 `FHScenarioClient.clickLink` 发送 `C2SLinkClickedPacket`。服务端只查询前台 Act 的链接。`ObjectiveManager.choosing` 在团队选项等待时拦截普通继续包。`TeamObjectives.vote` 按到达顺序保存玩家与 `ExecuteTarget`，`poll` 按 `@wc id=...` 或文件和节点位置核对同一选择点。全票立即结束，部分票在全员到达且无新票 200 tick 后结束。按最终总数和首次得票顺序取胜者，`Act.followVote` 保存分支恢复点并跳转。普通翻页独立。`ScenarioParser` 为 `CriticalNode` 配对并计算跳过位置，`round.claims` 记录各临界区首次进入者。

### FTB Quests 与 fallback

`ftb_quest` 和 `fallback` 默认均为空。可选依赖通过 `CompatModule.isFTBQLoaded()` 隔离。`QuestConditions.register` 监听 `ObjectCompletedEvent.QUEST`，`reconcileQuests` 在绑定任务表时补查。正常完成先写入 Scenario 结果，再用 `QuestConditions.complete` 和 `Quest.forceProgress` 更新 FTBQ，防止同一任务回调时再次入队。

`ScenarioCommand` 的 `complete`、`ActCommand.forceObjective` 与 FTBQ 回调共用 `ObjectiveManager.forceComplete`。该方法取消旧的前台等待和排队内容，保留任务局部变量。结果立即成为 `completed`，有 fallback 时将 `pending` 设为 `$fallback` 并保存脚本入口。团队 fallback 使用同一成员表、投票与临界区机制。结束 fallback 只清理待播状态，不能覆盖已保存的结果。见[配置和示例](stages.md#ftb-quests-联动和强制完成)。

### 个人任务追踪、切换与重登

`ObjectiveManager.advance` 按完整任务 ID 检查定义。旧存档包含多个 `tracked` 时保留首个可用项。每轮只记录第一条刚满足 `visible_when` 的任务，轮末仍无追踪才调用 `select`。加载已有阶段不会触发自动选择。

`PlayerTriggers.Sample.actionsEnabled` 在显示条件、团队任务和普通外部订阅中为真，在个人任务阶段中仅对追踪项为真。`Move` 与 `interact` 在叶节点检查它，组合中的时间和标记仍可独立累计。`interactionOwner` 记录交互发生时的追踪任务。切走记录 `pausedAt`，重新追踪时 `Instance.resumePosition` 将阶段及单独重置过的触发器起点平移未追踪期间的位移。

任务存档的 `objectives.$stories` 按触发顺序存放已有待播或播放中脚本的任务 ID。每个任务使用 `pending`、`script`、`next` 和 `once` 保存本次转移，结算或整项重置移除队列项。未追踪时保留 `RunStatus.PAUSED`，不占用前台。普通 `@queue` 和已触发的 flag 回调另用 `Act.saveQueue/loadQueue` 保存各自的 `queue`，相对标签入队时补全文件名。全局队列放在玩家剧情存档根，其他队列随各自的 Act 保存。

切换时 `ScenarioConductor.pauseObjective` 取消旧等待、清理对话并释放前台。登录时 `enableActs` 将未结算的任务脚本交回 `Instance.resumeStory`。`ScenarioParser.createCommand` 将 `@save` 解析为标签，`Act.setCurrentLabel` 记录恢复点及该处的返回栈。存档复用 `currentLabel` 与 `callStack`，不再从旧的 `resumeNode` 直接重发等待指令。没有有效恢复点则使用 `script`，旧存档缺少该字段时按当前阶段的 `pending` 找到触发条目。见[脚本示例](stages.md#切换剧情与恢复点)。

### Objectives 展示接口（2026-12-22）

服务端调用 `PlayerTriggers.activeDisplays(ServerPlayer)` 取得活动触发器的只读快照。每个 Display 包含 id、name 和 Optional<String> progress。查询只格式化文本，不触发条件求值。命中项在执行回调前移出。数据包和脚本目录通过 PlayerTriggers.load 构建同一注册表，具体路径和覆盖顺序见使用指南。阶段表的显示信息由 ObjectiveManager.snapshot 同步到 ObjectiveScreen。

任务日志使用 [Chorda UI](../chorda-cui.md)。`ObjectiveScreen.open` 通过 `CUIScreenWrapper.open` 打开 `PrimaryLayer`。`TaskList`（`#tasks`）与 `Details`（`#details`）各绑定一条 `LayerScrollBar`。任务行使用 `Button`，条件树使用 `ItemSlot`、`TextField` 和 `TextButton`。页眉和底部操作位于滚动区域外。`onBeforeRender` 对比服务端快照，只有选中项进度变化时单独刷新右栏。左上角跟踪 HUD 继续通过 `ObjectiveScreen.hud` 在 `RenderGuiEvent.Post` 绘制。

`ObjectiveScreen.HudLayout.wrap` 按名称、非空 `hint`、与提示不同的阶段说明、首个未完成的可见触发器、非空 `progress` 分行。卡片占 GUI 宽度的 40%，最大 224 个 GUI 单位。按快照、宽度和语言缓存 `Font.split` 结果。卡片高度随行数变化。`ObjectiveScreen.drawHud` 在卡片下方从左到右绘制跳过对话和任务日志快捷键。只有一个提示时靠左显示，整行超过屏幕可用宽度时等比缩小。

`ObjectiveScreen.hudArea` 返回上一帧任务卡、快捷键行和幕标题的合并矩形，没有内容时为 null。`FHJadePlugin` 在 Jade 的绘制前回调中读取它，由 `TooltipPlacement.avoid` 移开重叠的信息框。新增占用左上角的 HUD 时，用 `ObjectiveScreen.cover` 并入同一矩形。

剧情文字写入原版聊天栏。`FrostedHud.chatLift` 计算聊天栏需要上移的 GUI 单位，`FHClientEvents.liftChat` 用于绘制，`ChatComponentMixin` 用于鼠标命中，两者必须一致，`[link]` 选项才能点中。

`FHKeyMappings.objectives` 与 `key_skipDialog` 通过 `KeyMapping.getTranslatedKeyMessage` 显示当前绑定。`ClientScene.hasHudDialogue` 覆盖 HUD 对话框和聊天栏中正在播放的剧情，跳过提示不依赖追踪状态。`ImageScreenDialog.render` 通过 ObjectiveScreen.drawFullScreenShortcuts 在右上角并排绘制 ESC 关闭和跳过提示。escapes 从 MAX_ESCAPE（5）递减，tickDialog 在 20 刻超时后恢复默认提示。普通游戏内由 `FHKeyHandler` 消费键盘和鼠标按键，全屏由 `ImageScreenDialog.keyPressed` 和 `mouseClicked` 匹配绑定与修饰键，点击选项优先。跳过沿用 `ClientScene.sendContinuePacket(true)`，由服务端决定是否继续。

`ObjectiveManager.snapshot` 在调试模式下向任务和当前阶段的触发器下发 `reset` 按钮标识。客户端通过 `ObjectivePackets.Action` 回传，`ObjectiveManager.debugAction` 按当前视图和阶段处理。整项重置替换该玩家的任务状态并清空对应 `Act` 的局部变量，下一次 `advance` 重新检查显示条件。

`Instance.enter` 清除旧阶段进度和计时。各触发器进度保存在 `objectives.<任务 ID>.progress.<触发器 ID>`。阶段内重新登记触发器时，`Instance.restart` 解除该条的条件绑定，用当前阶段计时作为新记录的 `start`。调试按钮 `Instance.resetTrigger` 还记录点击时的 `x/y/z` 坐标（格），没有独立坐标时沿用阶段起点。

`Instance.triggerElapsed` 返回 `(hitAt 或当前阶段 elapsed) - start`，单位为服务端 tick。缺省 `start` 为 0，`hitAt` 是命中时的阶段计时。条件判断和日志共用该间隔。`PlayerTriggers.Delay` 使用 `elapsed >= ticks` 判断等待完成。阶段切换和触发器结算使旧快照失效，常规进度仍每 10 tick 检查一次。操作范围见[管理员调试](stages.md#管理员调试)。

## 变量和标记（2026-12-16）

`ScenarioFlags.set` 按传入的 Act ID 选择写入表。玩家和团队各自持有 `flags` 和 `$flagState`。团队开关共用，监听进度按执行人的 UUID 分开。每人首次执行同一轮置真时可登记自己的等待。`PlayerTriggers.Subscription` 按团队对象区分同名标记，团队清除只取消本队对应订阅。`bindTeam` 仅恢复本人未消费的回调。重连重新计算等待和位移。

`PlayerTriggers.Sample` 携带个人标记、团队组件和任务类型。默认个人任务取个人或团队任一为真，团队任务只查团队。显式 `scope` 和 `min` 见[条件说明](stages.md#团队与个人标记)。`participant_flag` 始终筛选每位读者的个人标记。

`TeamObjectives.flagCount` 按 `AbstractTeam.getMemberIds()` 遍历成员。FTB 适配器使用 `Team.getMembers()`，单人队伍使用所有者。在线时读取玩家 Scenario 能力，离线时按需从 `playerdata/<uuid>.dat` 的 `ForgeCaps.frostedheart:scenario.vars.flags` 读取。离线标记只在内存中缓存，玩家绑定队伍或退出时清除。人数按标记缓存一个服务端 tick，个人写入时立即失效。

ScriptExpression 编译表达式并缓存最近 512 项，表达式不持有玩家状态。ScriptValues 以原生 NBT 数字、字符串和复合标签保存值，混合数组使用每项带 $fh:value 的 ListTag，null 使用 $fh:null 标记。脚本对象应避开这两个保留键。ScenarioParser 在解析时配对循环，LoopNode 通过程序位置跳转，执行预算仍由 ScenarioConductor 管理。

### 脚本块编译（2026-12-15）

ScenarioParser 在剧情分词前识别独占一行的 script/endscript。`eval` 的 `exp` 脚本与原始脚本块均交给 Chorda 的 `com.teammoeg.chorda.kscript.ScriptProgram.compile`，每段编译为一个独立程序。Scenario 将当次剩余预算传给程序，按实际执行的指令数扣费。脚本字符串在解析时编译，不递归执行变量中的任意文本。EmbNode 对 `exp` 求值一次，将结果插入正文。`eval` 和 `emb` 都要求非空的 `exp`，传入其他参数会触发解析错误。

PlayerTriggers.Group 在 Session.arm 时通过 Condition.bind 递归分配每个订阅的累计状态。每次检查都访问尚未完成的子组，避免外层条件暂时不成立时漏掉内部交互。JSON 示例见使用指南的必做条件与任选条件。

### 任务作用域和个人插段（2026-12-16）

`Act.variables` 和 `ObjectiveManager.variables` 根据当前任务绑定选择 `ObjectiveVariables`。个人局部仍在玩家 `$objectives` Act 的 `locals`，个人全局在玩家 `vars`。团队局部在 `team_objectives` 的任务状态 `locals`，团队全局在同一组件的 `$vars`。每个执行人有独立视图，底层团队 NBT 共用。旧存档中同一团队任务的个人值留在 `personalTask`，不自动合并。调试重置清理任务局部值，保留全局值。

`ActCommand.personal` 调用 `ObjectiveManager.personal`。父 Act 以 `continuation` 和调用栈保存下一节点，暂停并交出前台。`ScenarioConductor.personal(id)` 使用 `$personal` 章节独立保存选项、请求、队列与恢复点，读写父任务的个人变量。只有父 Act 参与投票和团队临界区。`Instance.resumeStory` 等子 Act 空闲后恢复父 Act。强制完成、退出本段或作用域切换会清理子 Act。已发布脚本改动节点顺序会影响按位置保存的返回点。

### 独立调用 kscript

```java
var data = new CompoundTag();
ScriptEnvironment env = () -> data;
var program = ScriptProgram.compile("for (n of [1,2]) yield n; return 3;");
var result = program.run(env, 10);
while (!result.finished()) {
    result.value().ifPresent(this::onYield);
    result = program.run(env, 10, result.continuation());
}
result.value().ifPresent(this::onReturn);
```

上例的回调由宿主提供。实际调度时可以在下一 tick 再恢复。`effort` 必须非负，限制单次指令数，表达式内部的运算不单独计费。`executed()` 是本次执行量，`pc()` 指向下一条指令。遇到 `EXHAUSTED` 或 `YIELDED` 时，用原程序、同一变量环境和 `continuation()` 恢复。恢复点保留调用栈、局部变量、已完成的表达式和嵌套遍历位置，每个内存恢复点只能执行一次。调用 `continuation.save()` 可生成二进制快照，不会消耗恢复点。宿主需同时保存变量环境，读档时先恢复同一时刻的变量，再调用 `program.restore(bytes, env)`。若函数来自其他脚本块，保存和恢复时需传入对应的程序集合以校验版本。`RETURNED` 和 `FINISHED` 表示执行结束。未提供值时 `value()` 为空，显式的脚本 null 则使用 NBT 空值标记。

### kscript 对象方法

宿主覆盖 `ScriptEnvironment.callMethod(Tag receiver, String name, List<Tag> args)`，按接收对象、方法名和参数显式分派。默认实现提供字符串和脚本数组方法，拒绝其他未注册的方法。自定义宿主遇到未处理的方法时可委托给默认实现。方法分派不使用 Java 反射。接收对象是脚本中的原值，宿主可以修改它并返回该对象以支持链式调用。例如，宿主提供 `add` 后，可写 `counter.add(2)` 或 `return counter.add(3).n`。动态方法名可写 `counter[method](2)`。方法在当前指令内同步执行。

### 函数生命周期

`ScriptEnvironment.functions()` 可提供当前环境独享的运行时绑定表，以便多个程序共享顶层函数。默认环境只在本次执行和后续恢复期间保留绑定。Scenario 在 `DirectScenarioVariables` 加载新数据时清空绑定表。调用栈由引擎维护，递归和数组回调都使用调用方的 effort。函数返回后调用方继续完成未结束的指令，已求值的操作数会复用。
