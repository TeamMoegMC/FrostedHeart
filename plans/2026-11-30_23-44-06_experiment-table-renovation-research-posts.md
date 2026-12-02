# 实验台翻新与研究所「研究岗位」

- Time: `2026-11-30 23:44:06 -0600`
- Authors: `项目所有者：设计稿与取舍；Claude（Anthropic Opus 5.5）：调查、方案与实现`
- Status: `completed`（2026-12-01；未提交。结果与未做部分见文末「结果」）
- Scope: `frostedresearch/knowledge/experiment`、`ProjectRequirement`、实验台界面与世界内反馈、城镇研究所岗位、居民模拟；TWR
  三项实验迁移`
-
Related: [知识系统](../docs/knowledge/README.md)、[实验台说明](../docs/knowledge/workbench.md)、[研究所](../docs/town/town-model.md)、[研究所计划](2026-11-09_02-15-31_town-research-institute.md)

## 设计稿（项目所有者，2026-11-30 对话中提供）

>
目前，科研系统基本只包含理论研究。物品线索成为一种实验研究的简易替代方案。而在现实中，科研需要理论和实验结合。设计哲学：实验必须以世界交互形式进行，除实验台外不应该有其他UI。实验台：实验研究模块的基本方块，和绘图台类似。实验台UI：直接绑定当前进行的研究所需的线索，每个实验线索旁有按钮「构建实验空间」，点击后显示所有实验需求列表，世界中会渲染类似结构方块边界，显示所需要的实验空间。必须存在的需求（未满足时边界红色）：面积区间（最低25，实验台下平整的地表）、高度区间（最低5）、空旷程度（城镇检测器，空气占比）。可选需求（未满足时边界橙色）：封闭性、露天性、场地温度区间、生物群系、海拔、光照区间、生物、方块、方块结构、城镇结构（待定）、多人实验（研究所入职有足够居民）。满足所有实验需求时边界变成绿色，研究开始进行，实验空间内会随机刷新居民（多人研究），他们只在实验空间内移动。

对话中另外确定：研究员始终是研究所的人，城镇人员分配不变；研究所只有「理论推导」「实验操作」两种岗位，实验台只挂出岗位需求，由研究所自动安排；取消实验类需求上的人·天协作；实验岗位研究员跟作息走；所有实机测试由实现者通过
AgentBridge 完成。

## Context

项目所有者的旧设计稿要求：实验以世界交互进行，除实验台外没有其他界面；实验台界面绑定当前研究的实验，每项实验旁有「构建实验空间」，点击后列出全部需求，并在世界里像结构方块一样画出所需空间；基本需求不满足时边界红色，特殊需求不满足时橙色，全部满足变绿；多人实验由研究所的研究员完成，开始后他们出现在实验空间里，只在空间内走动。

现状（三份调查已核对）：

- 空间只能要求「从实验台旁泛洪的封闭房间」的空气格数和方块计数，温度只读实验台那一格；没有面积、空旷度、露天、群系、海拔、光照、生物、研究员等需求。
- 只有界面里的 ✓/✗，没有世界内边界、分级颜色或方块上的状态显示；不选用就看不到一项实验的条件；客户端拿不到材料、场地和产物定义。
- 研究所人力是全镇汇总的抽象人·天，同时供演算和实验需求使用（正式包里没有实验用到）。居民只是模拟数据，沿道路在建筑门口间移动。
- 规则缺陷：停止、改选、阶段变化、研究结束、别处先完成、可选人力隔夜完成、拆台，都会吞掉已扣的材料和待归还的工具（包括探矿镐）；站点检查都在同一刻；待机中的研究仍在吃人力和仓库物品。

本轮范围（用户 2026-11-30 指示）：完整翻新实验台并接入研究所，重点做好界面和客户端反馈。**不做**新的实验玩法，**不改**控温实验炉。

## 已确定的取舍

- **场地是固定方框**（用户选定）：正方形，以实验台为中心，底面是实验台脚下那一层。边长取 5–15 的奇数，高 5–12，所以面积不小于
  25、高度不小于 5。暂不做长方形，因为实验台没有朝向。
- **基本需求只在写了场地时检查**（用户选定）。没写场地的实验（手炉、保温杯、传动机械）照旧只需实验台和材料。
- **研究岗位**（用户选定）：
    - 研究员始终是研究所的人，城镇的人员分配（谁在哪栋建筑工作）不变。研究所内部只有两种岗位：「理论推导」和「实验操作」。
    - 「理论推导」就是现有的人·天协作，只服务演算类需求，以及空闲人力的联想。
    - 「实验操作」是新增岗位：实验台只挂出需求，研究所自动、立即从自己的研究员里补齐，其余研究员做理论推导。
    - 实验类需求上的人·天协作，包括只靠人力的 `count = 0` 实验，全部取消。
- **作息**（用户选定）：实验操作岗位上的研究员按作息工作。上工时间（约 8:00–18:30）在实验空间里，下班回家；夜里这类实验暂停，第二天上工后继续。
- 结构模板、城镇建筑需求、旧研究的实验线索：这轮不做。
- 我自定的默认（可在审批时改）：
    - 全绿后仍要按「开始实验」，因为开始会扣材料。
    - 停止和改选都要二次确认：消耗品不退，标了归还的工具退回。
    - 不是玩家造成的取消全额退回：材料和待归还物进领取槽，放不下的掉在台边。

## 设计

### 1. 场地定义与检查（`ProjectRequirement.Space` v2）

```json
"space": {
  "site": {"size": 5, "height": 5},
  "min_openness": 0.5,
  "exposure": "enclosed",
  "room": {"max_area": 64, "max_height": 6, "max_volume": 512},
  "temperature": {"max": 0},
  "biomes": ["#minecraft:is_taiga"],
  "altitude": {"min": 90},
  "light": {"min": 8},
  "blocks": [{"block": "create:hand_crank", "count": 1}],
  "entities": [{"entity": "minecraft:cow", "count": 1}]
},
"researchers": {"count": 2, "education": 1}
```

| 分级    | 检查                 | 判定                                                                                             |
|-------|--------------------|------------------------------------------------------------------------------------------------|
| 基本（红） | 地面平整               | 方框底层每格顶面坚实（`isFaceSturdy UP`），不合格的格子标出                                                         |
| 基本（红） | 空旷度                | 方框内可通行格占比 ≥ `min_openness`（默认 0.5）。无碰撞箱且不是液体的格子算可通行，实验台本格不计                                    |
| 特殊（橙） | 封闭 / 露天            | `enclosed`：从方框内可通行格泛洪，不通天，也不超过体积上限；最多标出 16 处漏风点。`open_air`：方框顶以上没有 `MOTION_BLOCKING` 遮挡，被遮的列标出 |
| 特殊（橙） | 房间大小               | 仅限封闭类：房间的面积、高度、体积在上限内                                                                          |
| 特殊（橙） | 温度、光照              | 有场地时取方框内最多 9 个站立格的平均值，没场地时取实验台处。光照用 `getMaxLocalRawBrightness`，所以会随昼夜变化                        |
| 特殊（橙） | 生物群系、海拔            | 读实验台所在位置                                                                                       |
| 特殊（橙） | 方块、生物              | 方块计入方框内和底层；生物计方框内同类或同标签的活体                                                                     |
| 特殊（橙） | 研究员（`researchers`） | 见第 3 节；必须有 `site`，因为研究员要站在方框里                                                                  |

- 方块、生物、封闭/露天、房间这几项必须有 `site`。温度、群系、海拔、光照没有场地也能写。
- 总色：任一基本项不满足为红，否则任一特殊项不满足为橙，否则绿。
- 旧格式继续能解码：
    - `enclosed` 映射为 `exposure`，`min_volume/max_volume` 映射为 `room` 体积，`min/max_temperature` 映射为
      `temperature`。
    - 写了旧空间字段却没写 `site` 时，补默认 5×5×5 并记一条加载警告。
- 实验需求写了 `labor` 时报定义错误，提示改用 `researchers`；`count` 至少为 1。存档里实验需求的旧人·天进度在读取时忽略。
- 校验：需求 id ≤ 64 字符（对齐包长度）；材料件数要放得进 3 格。

### 2. 实验台状态与规则修正

- **状态**：IDLE（无目标）/ PREPARING / RUNNING / PAUSED，暂停时带原因码，例如场地、温度、研究员不足、研究员下班、研究待机。原因码供界面、方块上方显示和通知使用。
- **预览不改选用**：界面可以查看任何候选实验的完整条件，也可以对它「构建实验空间」。只有实验台还没有目标时，预览才顺带选用它。
- **检查节奏**：
    - 有人在看时（打开界面或在预览中），服务端每 10 tick 重扫场地，结果推送给这些观看者。
    - 运行中每 20 tick 检查温度、光照和研究员，每 100 tick 重扫场地。
    - 各台按坐标哈希错开检查的时刻。
    - 方块实体同步改为状态变化时立即发，运行中每 5 秒发一次；客户端在两次同步之间自行推算进度。
- **退还规则**：按上面的默认执行，拆台时把待归还物也掉出来。
- **其他修正**：
    - 认领实验台时调用 `setChanged`，安全处理没有队伍的情况。
    - 不是本队的玩家看到新提示，写明这台属于哪个队。
    - 界面距离超过 8 格时关闭。
    - 队友改选时界面跟着切换。
    - 标签显示为翻译后的名称。
    - `workLabor` 跳过待机和已被旧档取代的研究。
- **队伍内实验台索引**（运行时，不存盘）：
    - 记录每台的位置、维度、绑定、状态、进度、原因、场地范围，以及岗位需求（人数、教育等级）。
    - 状态或岗位需求变化时，发出知识侧事件 `ExperimentPostEvent`。
    - 只在状态变化时进入知识快照，供札记和实验台列表显示「在另一张实验台运行中」。

### 3. 研究所的两种岗位

- **知识侧只提需求、只读状态**：
    - 实验台选用了带 `researchers` 的实验后，在实验台索引里挂出岗位需求，并发出 `ExperimentPostEvent`；目标清除或改选时撤下。
    - 实验台通过扩展点 `ExperimentStaffing` 读取岗位状态：需要几人、已安排几人、是否在上工时间、人员名单、是否被研究所暂停。扩展点写法仿
      `KnowledgeCapacity.register`，没有注册时研究员一项显示「需要研究所」。
    - 实验台不调用任何分配接口，知识模块也仍不引用城镇类型。
- **城镇侧安排岗位**：在 `buildings/institute/` 新增 `ResearchPostPlanner`，并在 `FHMain` 通用初始化里注册上述扩展点。
    - **触发**：收到岗位事件时立即重排，早晨结算时在 `buildingsWork` 之前也重排一次（人员分配、研究所能否工作都可能变了）。
    - **规则**：已在岗且仍合格的人保留，缺口从做理论推导的研究员里补。合格条件是教育等级 ≥ E 且通过 `canWork`
      。挑人先选离实验台最近的研究所，再选满足条件的最低教育等级，同级按 UUID 排序。补不满时标为人手不足。
    - **持久化**：每位研究员的岗位（理论推导，或实验操作加实验台坐标）和被暂停的实验岗位存入各研究所的建筑数据，提升
      `building-data` 协议版本。
    - **人力**：早晨结算时，处在实验操作岗位的研究员不产出理论推导人力，研究所日报按岗位分列人数。
    - **只服务演算**：`KnowledgeService.workLabor` 及相关的 `laborShares`、`laborRemaining`、`playerRemaining`、
      `requirementMet` 只处理演算需求。
- **作息与居民模拟**：
    - 岗位上的研究员只在「实验正在运行」且「在上工时间」时出现在方框里。
    - `CitizenState` 新增 SITE（5，「实验」）。`TownSimData` 记录这些研究员的现场站立格，站立格由城镇侧用 `RoomPathfinder`
      的相邻规则在方框内算出。
    - **上工或实验开始时**：把模拟中的研究员瞬移到方框内随机站立格（对应设计稿的「随机刷新」）。
    - **在场时**：`MovementSystem` 按现场走动方式移动：在站立格间随机选目标，按格走，停 2–6 秒，偶尔面向实验台。
    - **下班、实验结束或撤岗时**：瞬移回所属研究所的道路入口，恢复正常作息，晚上回家。
    - 研究员一项只看岗位状态和服务端时间，与居民模拟的实际位置无关，所以没人在附近时也不会误判。
    - 客户端补状态表（速度、颜色、名称），并提升居民同步的协议版本。

### 4. 实验台界面（CUI，`KnowledgeUiTheme` 纸面风格，新增琥珀色和绿色两种色调）

- **展示器**：仿 `InstituteViewPresenter`，新建纯函数 `ExperimentTableViewPresenter.present(Inputs) → ExperimentTableView`
  ，可以直接在 GameTest 里调用。
- **宽布局**（不小于约 480×290，界面按 GUI 尺寸自适应）：
    - **左栏实验列表**：按项目分组，每行有状态点、标题、次数 i/n、迷你进度条，以及「本台」或「另一台」标记；行尾是「构建实验空间」按钮，对应设计稿里每项实验旁的按钮。
    - **右栏详情**，从上到下：
        1. 标题区：实验名、项目与阶段、次数、每次时长、状态章（变化时盖章并放 `BOOK_PUT` 音效）。
        2. 场地区：方框尺寸、总色标、按「基本 / 特殊 / 人员」分组的条件行。每行写实测值和要求，并配悬停说明怎么修，例如「红色格子的地面不平」。人员行的几种写法：
            - 「研究员 2/2（教育≥1）· 在岗」
            - 「研究员 1/2 · 研究所人手不足」
            - 「研究员 2/2 · 下班中，约 8:00 上工」
            - 「研究所暂停了这个岗位」
            - 「需要研究所」
        3. 材料区：3 格，空格显示所需物品的灰色图标，标出数量和是否归还。
        4. 产物区：4 格，并写明完成后会得到什么。
        5. 底栏：进度条和剩余时间；暂停时进度条变琥珀色条纹，旁边写原因。按钮依次为「选用这项实验」「开始实验」「停止」，后两个需要确认的按钮第二次点击才执行。
- **窄布局**：用 ‹ › 切换实验，只显示详情。
- **刷新**：进度条和时间按帧读取实时值，只有结构变化时才重建，不再每秒重排文字和重置滚动。

### 5. 构建模式与世界内反馈

- **构建模式**：点「构建实验空间」后关闭界面。
    - **HUD**：用 CUI 叠加层放在左上，经 `OverlayPositioner` 定位，内容是标题、总色和分组条件行，底部提示「右键实验台返回 ·
      潜行右键结束预览」。
    - **退出**：再次切换、潜行右键实验台、离开 48 格、换维度，或 10 分钟无操作。
    - **限制**：每个玩家同时只能预览一处。
- **世界内绘制**：用 Create Outliner，项目里已有 `GoggleInfoOutlineHandler` 的用法。
    - 方框边线 1/16 粗，颜色跟随总色，绿色时缓慢呼吸。
    - 地面不合格的格子用红色方格簇加棋盘面。
    - 被遮挡的列在方框顶画橙色标记，漏风点画红色小方块，已找到的所需方块用绿色描边。
- **音效**：新注册 SoundEvent，在 `sounds.json` 里指向原版音源并配字幕。
    - 预览中某行变 ✓ 时放高音提示，变 ✗ 时放低音，全绿时放 ready 提示音。
    - 开始、暂停、恢复、完成各有一个音效，在服务端播放，附近的人都能听到。
- **方块上方显示**：用 BER 在实验台上方 12 格内显示一行广告牌式文字。
    - 运行中为绿色「▶ 62% · 0:42」，暂停为琥珀色「Ⅱ 暂停 · 下班」或「Ⅱ 暂停 · 温度」，未就绪为红或橙色「! 场地未就绪」，完成为「✓
      可领取」。
    - 按 F1 隐藏界面时不显示。
- **粒子**：运行中偶尔从台面冒蒸汽，暂停时冒一缕烟，完成时一圈绿色粒子。
- **通知**：
    - 暂停和恢复时，给 32 格内的队友发动作栏消息，写明原因。
    - 完成时，给在线队友弹 `PopupOverlay`，并发一条带实验台坐标的聊天消息。

### 6. 札记与研究所界面联动

- **札记的实验需求详情**：
    - 显示材料、场地摘要、研究员要求，以及实时的实验台状态，例如「实验台 x,y,z · 运行中 62%」。需要在 `KnowledgeView`
      快照里加入静态定义摘要和实验台索引。
    - 去掉实验需求上的人·天显示。
- **研究所界面**：
    - 「协作研究」页改为「岗位」页，分两块：
        - 「理论推导」：保留现有的演算订单。
        - 「实验操作」：列出每个实验岗位，包括项目与实验、实验台坐标、需要几人和教育等级、已安排的人员名单，以及状态（在岗、下班、人手不足、已暂停），并带暂停/恢复按钮。
    - 人物卡标出岗位，总览显示两种岗位各几人。
    - 人力预测只计理论推导岗位。

### 7. 正式包迁移（TWR）

- 机械风箱、流体运输、探矿三项改为 `site 5×5×5` 加 `exposure: enclosed`，原方块要求保持不变。探矿的 16 块石头加 1
  块矿石，现在可以铺在方框底层。
- 同步改写这三项的阶段说明、中英文语言文件和对应的任务书文字。其余实验不加场地，也不加研究员要求。

## 关键文件

- **FH 知识侧**：
    - `knowledge/definition/ProjectRequirement.java`。
    - `knowledge/experiment/` 下的 `ExperimentTableBlockEntity`、`ExperimentTableBlock`、`ExperimentTableMenu`、
      `ExperimentTableActionPacket`、`ExperimentReport`。
    - `ExperimentConditions` 拆为 `ExperimentSite` 和 `ExperimentSiteScanner`，材料分配留在原处。
    - 新增：`ExperimentSitePacket`、`ExperimentSiteWatchPacket`、`ExperimentSiteWatches`、`ExperimentStaffing`、
      `ExperimentTableIndex`、`ExperimentPostEvent`。
    - 改动：`KnowledgeService`（去掉实验人·天，`workLabor` 只服务演算）、`KnowledgeView`、`state/ResearchHistory`
      （读档时忽略旧的实验人·天）、`FRNetwork`、`FRContents`（音效）、`FRClient`、`ResearchClientEventsMod`。
- **FH 客户端**：
    - 重写 `knowledge/client/experiment/ExperimentTableScreen.java`。
    - 新增 `ExperimentTableViewPresenter`、`ExperimentSitePreview`、`ExperimentSiteRenderer`、`ExperimentSiteHud`、
      `ExperimentTableRenderer`（BER）。
    - 改动 `KnowledgeLayer`（札记），以及 `assets/frostedresearch/lang/{en_us,zh_cn}.json` 和 `sounds.json`。
- **FH 城镇侧**：
    - `buildings/institute/` 下新增 `ResearchPostPlanner`，并改动 `ResearchInstituteBuilding`（岗位数据、日报）、
      `ResearchInstituteDailyModel`、`view/InstituteViewPresenter`、研究所界面的页签。
    - 改动 `TownSettlement`、`TownResearchSettlement`、`FHMain`、`FHNetwork`。
    - 改动 `citizen/sim/` 下的 `CitizenState`、`BehaviorSystem`、`MovementSystem`、`TownSimData`、`CitizenContainer`，以及
      frostedheart 的城镇语言文件。
- **测试**：
    - `ResearchInstituteGameTests` 改写原来 `count = 0` 实验的用例，改为验证这类定义会报错。
    - 示例数据包与测试夹具里的实验 `labor` 一并移除。
- **实机测试**：新增 `testpacks/experiment-table/`（测试数据包）和 `Scripts/experiment_table_validation.py`（AgentBridge
  测试脚本）。
- **文档**：`docs/knowledge/{workbench,definitions,state-and-api,player-guide}.md`、`docs/town/town-model.md`
  §24（研究岗位），新写一篇 diary。审批后把本方案另存到 `plans/`。
- **TWR**：三个项目 JSON、`kubejs/assets/frostedresearch/lang`、相关任务书文字。

## 复用

- `BlockScanner.sampleTemperature` 和 `sampleBlockLight` 的取样方式，以及 `AbstractBlockScanner.isAirOrLadder` 和
  `ConfinedSpaceScanner`。注意 `isOpenAir` 没有调用者，而且真假反了，这次不用它。
- `RoomPathfinder` 的相邻格规则，用于站立格和现场走动。
- 现有的 `TownAssignments` 和 `canWork` 合格判定，以及 `ResearchLaborPool.take` 先用低等级的取用顺序。
- Create `CreateClient.OUTLINER` 的 `showAABB`、`showCluster` 和 `colored`。
- `KnowledgeCapacity` 的扩展点注册方式。
- `InstituteViewPresenter` 的展示器加视图记录写法，以及 `NoticeBoardBuildingScreen.trackStatus` 的盖章反馈。
- `JournalButton`、`JournalText`、`KnowledgeUiTheme`。
- `PopupOverlay.pop`、`OverlayPositioner`、`KeyHintRegistrate`（看向实验台时显示提示）。

## 实施顺序

每一步都能编译，也都有测试；提交时机由你决定。

1. Space v2 和 `researchers`：编解码、校验、旧格式兼容，并移除实验人·天；加上场地扫描器和 GameTest。同时建好测试数据包。
2. 实验台状态机、退还规则、观看者推送、检查错开、实验台索引与岗位事件，以及各项修正。
3. 研究岗位：`ExperimentStaffing` 扩展点、`ResearchPostPlanner`、早晨结算接入、日报，以及居民的 SITE 状态、作息和现场走动。
4. 实验台界面、构建模式的 HUD 和世界内绘制、BER、音效、粒子、通知。每做完一块就用 AgentBridge 进游戏截图核对。
5. 札记与研究所「岗位」页。
6. TWR 三项迁移、中英文文本和文档。
7. 用测试脚本跑完全部实机情形，修复发现的问题，再写 diary。

## 验证

- **编译**：`./gradlew compileJava`；需要实机时用 `./gradlew build`。
- **GameTest**：
    - `frostedresearch` 命名空间新增 `ExperimentSiteGameTests`，覆盖：
        - 地面、空旷度、封闭与漏风点、露天被遮列、房间上限；
        - 温度、光照、群系、海拔、方块、生物；
        - 分级总色、旧格式映射，以及实验 `labor` 报错。
    - 扩展 `ExperimentSpaceGameTests`。
    - `MergedRunDeviceGameTests`（`-Pm5Tests`）新增各种取消情形的退还用例，以及停止只退工具的用例。
    - `frostedheart_institute` 新增 `ResearchPostGameTests`，覆盖：
        - 挂出岗位后立即补人，挑人顺序和合格条件，人手不足；
        - 研究所暂停岗位，撤岗后人员回到理论推导；
        - 实验操作岗位的人不产出理论推导人力；
        - 早晨重排，存档往返；
        - 夜里因下班暂停、上工后继续；
        - 研究员只在站立格内走动。
    - 两个展示器的纯函数测试。
    - 运行方式按 `src/gametest/README.md`，例如
      `./gradlew runGameTestServer -PgameTestNamespaces=frostedresearch,frostedheart_institute`。
- **正式包**：TWR 迁移后跑研究目录预检，以 80 份旧定义和全部新项目都通过为准。
- **实机测试全部由我通过 AgentBridge 完成，不需要你测试。**
    - **测试数据包**：在 FH 新建 `testpacks/experiment-table/`，带 `pack.mcmeta` 和
      README。里面放一组不需要前置、可直接开题的测试项目，每项实验覆盖一类情形：
        - 无场地；
        - 只有基本需求；
        - 封闭，加房间上限和方块；
        - 露天，加光照、海拔、群系和温度；
        - 生物；
        - 研究员；
        - 材料、固定产物和归还工具。
    - **正式包数据**：测试时从 TWR 的 `kubejs/data/the_winter_rescue/` 复制研究、标签等数据，组装成世界数据包
      `twr-research`，用来实测迁移后的机械风箱、流体运输和探矿三项。
    - **环境**：
        - 先确认 `run/` 下没有你自己的客户端在运行，再启动 `./gradlew runClient -I Scripts/dev_client_bridge.init.gradle`
          ，用 `Scripts/agent_client.py` 驱动。
        - 测试世界都放在 `run/saves`，用新名字。不带城镇的情形用 `newworld` 新建平坦世界；研究所情形把 `institute-fresh`
          复制成新名字的存档再用，不动原存档。
        - 数据包复制进世界的 `datapacks/` 后执行 `/reload`。
    - **脚本**：把各情形写成可重复的 `Scripts/experiment_table_validation.py`。脚本用 `/fill` 和 `/setblock` 搭场地、
      `/time set` 切昼夜、`/town tick` 推进早晨结算，开题走创造模式项目目录。
    - **截图并由我逐张查看**：
        - 实验台界面在宽、窄两种 GUI 尺寸下的样子；
        - 红、橙、绿三种方框与问题格，以及 HUD；
        - 方块上方显示；
        - 研究员白天出现在方框内且只在框内走动，夜里离开、实验暂停；
        - 研究所「岗位」页；
        - 暂停和完成的通知。
    - **核对与结果**：用 `cui-query` 核对按钮的可用状态和文本。结果写到 `build/experiment-table-validation/`（截图加
      `result.json`）；发现问题当场修复，再重跑对应情形。
- **文档**：更新上面列出的文档，并写一篇 diary，记录实机测试覆盖的情形和没有覆盖到的部分。

## 结果（2026-12-01）

已按本方案实现，并由实现者通过 AgentBridge
完成实机测试。测试过程、发现并修复的问题，以及没有覆盖到的情形，见 [实机测试 diary](../diary/2026-12-01_02-38-56_experiment-table-live-validation.md)。

**与方案的差异**（功能相同，只是名称和位置不同）：

- 岗位事件是 `ExperimentTableIndex.PostChanged`，不是单独的 `ExperimentPostEvent`。
- 界面和预览的订阅由 `ExperimentTableActionPacket` 的 WATCH、UNWATCH、PREVIEW、END_PREVIEW 动作，加上实验台自己的两份订阅表完成，没有单独的
  `ExperimentSiteWatchPacket` 和 `ExperimentSiteWatches`。
- 场地扫描合并在 `ExperimentSite` 里，世界内绘制合并在 `ExperimentSitePreview` 里。
- 有人在看实验台选用的实验时，实验台按 10 tick 完整扫描自己的场地，比方案写的运行中 100 tick 更频繁。这样方块上方的状态与界面、提示面板保持一致。

**没有做的**：

- 看向实验台时的按键提示（`KeyHintRegistrate`）。
- 研究员在现场「偶尔面向实验台」。
- `ExperimentTableViewPresenter` 的纯函数 GameTest：展示器的各种状态只在实机中核对过。

**测试结果**：

- GameTest：`frostedresearch`、`frostedheart_institute`、`frostedheart_town_ui` 共 30 项，通过 28 项；失败的两项在干净的 HEAD
  上同样失败，是既有问题。`-Pm5Tests` 的 m6 两组 11 项全部通过。
- 实机：最后一轮完整运行共 60 项检查，唯一未通过的一项是脚本时序问题，修正后单独重跑 13 项全部通过。
- 补测（同日 12:17）：英文界面、预览的四种结束方式（含 10 分钟超时）、拆台掉落、声音字幕、研究员走动范围、整合包后期阶段的两项实验、别队实验台都已实机测过，并修了补测中发现的问题，详见
  diary。
- 补测二（同日 12:46）：离线模式专用服务器加两个客户端，测了多人与专用服务器，14 项全部通过，并修了别队实验台不显示队名的问题，详见
  diary。

