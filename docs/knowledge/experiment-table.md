# 实验台、实验桌与实验空间

- Status: `Current`（源码、GameTest 与 AgentBridge 实机核对，范围见本页末尾）
- Last verified: `2026-12-30`（实验的排列顺序。八项实验在整合包客户端里等足时间做完，其中五项由研究员操作，核对于 2026-12-28。研究所与绘图台共用岗位核对于 2026-12-26，记录本与泵送、输热委托的分工核对于 2026-12-21。）
- Scope: 实验台 `frostedresearch:experiment_table` 的界面、实验桌 `frostedresearch:experiment_bench`
  、实验空间（场地方框）检查、运行与消耗规则、开工后的计时与运行记录、实验空间互斥、构建模式与世界内反馈、研究所的实验操作岗位、研究员布置实验空间、旧存档迁移及定量实验。
- Code anchors: [
  `ExperimentTableBlockEntity`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentTableBlockEntity.java)、[
  `ExperimentBenchBlock`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentBenchBlock.java)、[
  `ExperimentBenchBlockEntity`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentBenchBlockEntity.java)、[
  `ExperimentBenches`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentBenches.java)、[
  `ExperimentSite`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentSite.java)、[
  `ExperimentReport`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentReport.java)、[
  `TagMembers`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/TagMembers.java)、[
  `ExperimentStaffing`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentStaffing.java)、[
  `ExperimentTableIndex`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentTableIndex.java)、[
  `ExperimentRun`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentRun.java)、[
  `ExperimentRunClock`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentRunClock.java)、[
  `ExperimentSitePlan`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentSitePlan.java)、[
  `ExperimentPreparation`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentPreparation.java)、[
  `ExperimentPreparations`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentPreparations.java)、[
  `ExperimentSiteSupply`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentSiteSupply.java)、[
  `TeamExperimentData`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/TeamExperimentData.java)、[
  `ExperimentTableScreen`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/experiment/ExperimentTableScreen.java)、[
  `ExperimentTableViewPresenter`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/experiment/ExperimentTableViewPresenter.java)、[
  `ExperimentSitePreview`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/experiment/ExperimentSitePreview.java)、[
  `ExperimentSiteHud`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/experiment/ExperimentSiteHud.java)、[
  `ExperimentTableRenderer`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/experiment/ExperimentTableRenderer.java)、[
  `ExperimentBenchRenderer`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/experiment/ExperimentBenchRenderer.java)、[
  `ResearchPostPlanner`](../../src/main/java/com/teammoeg/frostedheart/content/town/buildings/institute/ResearchPostPlanner.java)、[
  `ExperimentSiteSupplier`](../../src/main/java/com/teammoeg/frostedheart/content/town/buildings/institute/ExperimentSiteSupplier.java)
  。数据格式见[研究需求](definitions.md)。

普通实验在世界里进行。实验台列出队伍进行中研究里还需要在实验台完成的实验；写了场地的实验在实验台周围有一个方框（实验空间），玩家按方框准备场地。实验要用的物品和产出的物品都在方框里的实验桌上，实验台本身不放物品。

## 界面

实验台用玻璃瓶、工作台和木板合成，放下时正面（抽屉和铜铭牌）朝向放置的玩家。外形是一张橡木实验桌：石板台面，一侧是带铜拉手的抽屉柜，另一侧是放着书的搁板，台面上有铁架台夹着的圆底烧瓶、酒精灯、试管架和一本摊开的笔记本。实验台第一次使用时归属使用者的队伍，之后只对该队打开；其他队伍的玩家看到「这张实验台属于某某的队伍」；原队伍已不存在或没有名字时写「这张实验台属于另一支队伍」。离开
8 格界面自动关闭。界面没有物品格。

实验台采用与知识札记统一的「寒冬学者精装手账」实验室记录簿外观（[
`KnowledgeUiTheme.drawLedgerSpread`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/ui/KnowledgeUiTheme.java)
）：宽屏呈现带中央装订书脊的左右摊开双页，窄屏退化为单页活页本。

- **顶栏**：左侧为 16×16 实验室烧瓶徽章与实验台名称，右侧为台面当前状态标签胶囊（未选用 / 准备中 / 运行中 n% /
  暂停），下方以黄铜分割线隔开正文。
- **实验列表**：界面足够宽时在左页，否则折叠成 ‹ ›，中间显示「第 i / n 项」。界面宽 320–560，GUI 缩放 5（512×288）也是宽布局。
  - 每行一项实验（选中行以纸页卡片与左侧高亮色条标出）：左边的状态点（绿：本台运行或可开始；琥珀：本台暂停；红/橙：本台准备中而场地有问题；青：另一台正在运行；灰：没有台子选用），标题、项目与次数、运行时的纹理迷你进度条。
  - 行尾 13×13 纸质方框按钮绘有实验空间立方微图标，点击即切换「构建实验空间」（保留 `ListView.ROW = 30`、`BUTTON = 13` 命中几何）。
  - 打开界面时，运行中、暂停中或研究员正在布置的本台任务排在最前。其后优先列出本台能直接开始的实验。同组内本台已选项优先，其余沿用研究列表顺序。宽屏列表与窄屏翻页顺序相同。
  - `ExperimentTableBlockEntity.readyAtOpen` 按场地、占用、实验桌材料与产物空间、研究员要求或设备布置检查。待命研究和需要实验记录本的现场操作不列入可直接开始的一组。`ExperimentTableMenu.writeOpening` 只随开界面传递就绪任务的研究 UUID 和需求 ID。浏览时详情继续实时更新，重新打开才按新的布置排序。排序不会改选或启动实验。
- **详情**：
  - 标题与右对齐双框档案状态印章（未选用、另一台运行中、准备中、可以开始、运行中、暂停）；凹槽式场地横幅写明「场地 5×5，高
    5」与总状态胶囊。
    - 按「基本 / 特殊 / 人员 / 实验桌」分组的检查清单。✓ 绿色；基本项和实验桌 ✗ 红色，特殊与人员项 ✗
      琥珀色；没检查过的要求用 • 列出；不算数的实验桌用琥珀色「!」提示。悬停一行看怎么做。数量写成「已有/需要」，超出的不计：方框里有十八块能量塔方块、只要一块时，写「1/1」。
    - 一项实验都没有时，左页说明实验从哪里来，右页留空。
    - 实验桌一组的标题写要摆几张：「实验桌 · 需要 3 张」「需要 3 张（含 1 张放产物的空桌）」「需要 2–3 张」，运行中「实验进行中 ·
      已锁定 3 张」；悬停标题看规则。
  - 写到物品的行在 18×18 黄铜角标本框内展示 16 像素图标（行高 18，纯文字行 11）。标签与工具类型的名字和图标每秒轮换，悬停列出全部可用物品的名字，同名的只列一次（最多
    12
      个，超出注明还有几种）；有 JEI 时左键图标查配方、右键查用途。
  - 内容过长时滚轮翻动，右侧带黄铜滑块滚动条。
- **底栏**：
  - 运行中是带边框纹理的青绿进度条和「n% · 剩余 m:ss」，暂停时进度条变为琥珀色条纹并写明原因。
  - 按钮依次为暖纸「构建实验空间 / 结束预览」（带立方图标）、铜绿主按钮「选用这项实验」或「开始实验」、「停止」。
  - 正在运行时改选、以及停止，都要在 3 秒内第二次点击确认，二次确认期间按钮切换为暗红警告样式（`JournalButton.danger()`）。
    - 状态章变化时有 `BOOK_PUT` 盖章声，切换实验有翻页声。

检查结果由服务端推送：界面打开时订阅正在看的实验，每 10 tick 重扫一次场地和实验桌；实验桌上的东西一变，下一 tick
就推送。没有选用的实验也能直接查看条件和预览场地，不会改变实验台的选用。有人在看实验台选用的那项实验时（界面或预览），实验台自己的检查也按这个节奏完整扫描，所以方块上方的状态、界面和提示面板始终一致。

标签显示具体物品（[`TagMembers`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/TagMembers.java)
）：物品标签用物品本身，方块标签用方块对应的物品（流体用桶），生物标签用刷怪蛋，群系标签只列名字，按标签里的顺序，标签重新加载时清缓存。服务端写出的文字（动作栏、札记）在标签有译名时用译名，没有时只有一个成员就写它的名字、有多个写「铜板等
3 种」，只有空标签才显示 `#id`。

## 实验桌

实验桌用 3 个木台阶放在上面、2 根木棍放在下面两侧合成（`SSS` / `T T`），得到 1
张，斧子挖得快。外形是一张小实验桌：瓷砖台面镶在橡木围边里、四角包铁，围板正中两颗铆钉，四条腿带铁脚，下面一层搁板。四面一样，不分朝向。

实验台和实验桌的贴图（16×16，每个模型单位一像素，与城镇方块共用橡木、深色钢和黄铜配色）与方块模型都由
[`Scripts/block_art/build.py`](../../Scripts/block_art/build.py)（`experiment_table.py`、`experiment_bench.py`）逐像素生成，贴图在
`frostedresearch:block/experiment/`。改外观时改脚本：`python3 Scripts/block_art/build.py experiment_table experiment_bench` 会在
`build/art-preview/block_art/` 里画出贴图并渲染几个角度的预览，加 `--install` 再写进模组。侧面贴图画成立面图，各部件按
Minecraft 的默认 UV 取自己那部分像素；台面上的器具用单独的器具图集和显式 UV。实验桌的碰撞箱
（`ExperimentBenchBlock.SHAPE`）与模型的盒子一致。预览不算光照和环境光遮蔽，改完仍要进游戏看。

- **放取**：
    - 手持物品右键：桌子空着时放上整组；已有同种物品时补到一组满。潜行右键只放一个。
    - 空手右键：取回整组。
    - 桌上已有别的物品时提示「桌上已有某物，先空手取下」，不交换；一组已满时提示。
    - 手持实验桌或实验台时照常放方块，方便挨着摆。
    - 创造模式放上时不扣手里的物品。
    - 拆掉时掉落桌上的物品。
    - 没有自动化：漏斗和 Create 机械不能往桌上放取物品。
- **显示**：普通物品平放在台面上，方块类物品缩小立着；4 个以上叠两层，16 个以上三层。
- **算数的桌子**：在方框内（不含地面层），上方一格是空气，没有被别的实验台锁住。方框外 2 格内的桌子也会找到，只用来提示「不在实验空间内」。桌子加进了
  `#minecraft:snow_layer_cannot_survive_on`（免得积雪挡住上方）和 `create:non_movable`
  （锁里记的是坐标）。方块要求不计实验桌，但实验桌照常算作占据格子，会降低空旷度。
- **锁定**
  ：实验开始时锁定用到的桌子。放材料的桌子取不走，提示「实验进行中，桌上的材料不能取走。……」并说明先停止实验才能拿回来；留给产物的空桌放不进东西。锁记着实验台坐标、本次实验的编号和用途；实验台已被拆或换了一次实验时锁自动失效，实验台所在区块没加载时暂时保留。交互时、实验台每次检查时、桌子自己每
  100 tick 都会核对。
- **音效**：放上、取下、被锁拒绝、产物出现各有音效（`experiment_bench_put/take/locked/product`），带字幕。

实验若约定检查已掌握的原理，结算时按队伍当时的知识分支。首试失利时，实验台显示原因，指定想法进入队伍知识流程，可回绘图台另开研究。`return_on_complete: true` 的试件在两种结局下都留在实验桌上。[机械冷成型](mechanical-press.md)

### 要摆几张桌子

只看定义，假设每样材料正好放够：

1. 每样材料 ⌈数量 ÷ 一组上限⌉ 张，工具一样一张。
2. 产物的组数是每种产物 ⌈数量 ÷ 一组上限⌉ 的和。
3. 额外空桌 = max(0, 产物组数 − 会用完的材料桌数)。
4. 总桌数 = 材料桌数 + 额外空桌。

标签里各物品一组上限不同时显示范围。例子：

| 实验                 | 桌数                      |
|--------------------|-------------------------|
| 流体运输（3 样材料）        | 3                       |
| 手炉（铜板、黏土，产出手炉）     | 2，手炉放在用完后空出的桌上          |
| 保温杯、传动机械           | 各 2                     |
| 探矿（探矿镐留在桌上）        | 1                       |
| 剪刀留下、纸用掉、产出书       | 2                       |
| 一份黏土产出 64 块红砖、花盆和碗 | 3：红砖放在黏土空出的桌上，花盆和碗各一张空桌 |

### 哪张桌子做什么

分配是确定的（[
`ExperimentBenches`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentBenches.java)）：

- 每张桌只供一样材料。材料按 物品 → 标签 → 工具 的顺序挑桌子，免得标签抢走某个物品唯一的桌子。
- 一样材料能用几张桌子正好凑够时，用最少的桌子正好凑够（同样多时挑更满、更近的），这些桌子完成后都会空出来。凑不出就先挑能整桌用完的最满的一张，再挑多出最少的一张，直到够数。放多了的桌子用完后还剩东西，不会空出来。
- 产物按定义顺序一组一组地放：先放进用完后空出的桌子，再放没用上的空桌，按离实验台的远近。产物不和桌上已有的物品叠放。
- 准备好的标准：每样材料都凑齐，每组产物在完成时都有空桌可放。材料放多了、桌子空不出来时，界面提示还要再摆一张空桌。

## 实验空间

写了 `space.site` 的实验在实验台周围检查一个正方形方框：边长为奇数，实验台在正中，底面是实验台脚下那一层，内部从实验台所在层向上
`height` 层。有材料或产物却没写场地的旧定义，读取时补上默认 5×5×5 场地并记一条警告。

| 分级        | 检查      | 判定                                                          |
|-----------|---------|-------------------------------------------------------------|
| 基本（不满足为红） | 实验空间被占用 | 方框与另一张已开始（运行或暂停中）的实验台的方框重叠，不分队伍，同一维度内                       |
| 基本        | 地面平整    | 底层每格顶面坚实（`isFaceSturdy UP`）                                 |
| 基本        | 空旷度     | 方框内可通行格（无碰撞箱且无液体，实验台本格不计）占比不低于 `min_openness`（默认 50%）       |
| 特殊（不满足为橙） | 封闭      | 从方框内可通行格泛洪，不通天、不超过 4096 格。通天的格子按列计为漏风点，不再越过它继续扩散；最多标出 16 处  |
| 特殊        | 房间上限    | 封闭房间的地面面积、高度、可通行体积                                          |
| 特殊        | 露天      | 方框顶以上没有 `MOTION_BLOCKING` 方块（树叶和玻璃也算遮挡）                     |
| 特殊        | 温度、光照   | 方框底层最多 9 个可站立位置的平均；光照用 `getMaxLocalRawBrightness`，含天光，随昼夜变化 |
| 特殊        | 生物群系、海拔 | 读实验台所在位置                                                    |
| 特殊        | 方块      | 方框内和底层，按方块或标签计数，不计实验桌；显示的数目不超过需要的数目                                       |
| 特殊        | 生物      | 方框内的非玩家活体，按实体类型或标签计数                                        |
| 人员（不满足为橙） | 研究员     | 见[研究所的实验操作岗位](#研究所的实验操作岗位)                                  |
| 实验桌（不染色）  | 材料与产物   | 见[实验桌](#实验桌)；不满足不改变方框颜色，但会让运行中的实验暂停                         |

**实验空间互斥**：一个实验空间里的实验已经开始，别的实验台就不能开始空间与它重叠的实验，直到那项实验完成、停止或取消。两张都在准备中的实验台可以重叠，谁先开始谁占用；另一张在下一次检查时看到「实验空间被占用：与
x, y, z 的实验重叠」。按全局实验台索引查找；已开始的实验来自队伍的运行记录，对方区块没加载也查得到。已开始的实验不再查自己的空间。

温度按玩家在客户端设置的单位显示（摄氏或华氏；专用服务器发出的动作栏消息用摄氏），区间写成「-60 到 60
°C」，免得负号和连接号连在一起；生物群系和群系标签显示译名。

总色：任一基本项不满足为红，否则任一特殊或人员项不满足为橙，否则为绿。没写场地的实验只读实验台处的温度、光照、群系和海拔，不画方框。方框有一部分不在已加载区块时，只显示「场地还没有完全加载」。

## 状态与运行

| 状态          | 含义                                                            |
|-------------|---------------------------------------------------------------|
| `IDLE`      | 没有选用实验                                                        |
| `PREPARING` | 已选用，正在准备；每 20 tick 刷新实验桌与天气，每 100 tick 完整扫描场地（有人在看时每 10 tick） |
| `RUNNING`   | 运行中。服务端按游戏时间推进，每 20 tick 记 20 tick 进度，与区块是否加载无关，见[开工后的计时](#开工后的计时) |
| `PAUSED`    | 研究待机、实验台在场时发现世界被改动，或需要的研究员不在岗；进度保留，条件恢复后自动继续；`reason` 记录原因 |

- **开始**：实验台所在区块必须加载。先完整检查一次，所有行都满足才开始，包括实验空间不与进行中的实验重叠。记下本次实验持有哪些实验桌（用途、提供多少、完成时放哪组产物），锁定这些桌子，桌上冒一下烟，并写入队伍的运行记录。物品这时不扣。
- **运行中的每次检查**（实验台所在区块加载时）
  ：核对持有的桌子是否还在、上方仍空、材料仍够、留给产物的仍空着。少了时，能用方框里别的桌子重新分好，就整体换过去并换锁；不能就保留原来的锁，实验暂停，原因写「实验桌缺材料」或「缺放产物的空桌」。各台按坐标哈希错开检查的刻。读档后或锁丢了时，实验台在检查时重新锁上它持有的桌子。
  开工后只有世界被改动的行会让实验暂停（`ExperimentReport.Line.pausesStarted`）：地面、空旷度、封闭与漏风、房间上限、露天遮挡、方块、生物与实验桌。光照和温度只在开始时检查；方框或实验桌所在区块没加载时视为保持原样，不暂停。
- **完成**
  ：到时长时，运行计时器先结算知识并通知全队（带实验台坐标）。实验台和持有的实验桌都已加载就当场落地：用掉该用掉的材料（桌上冒烟），工具连耐久和名字原样留在桌上；每组产物放到留给它的桌上（冒绿光并响一声）。万一放不下，就从方框里别的空桌里找，再没有就掉在实验台边，并提示附近队友。然后解锁。离开期间完成的，等实验台下次加载时补做落地，期间实验桌保持锁定，台子上方显示「✓ 离开期间已完成」。另一张实验台先完成时，这张只解锁，什么也不用掉。
- **停止、改选、研究结束或放弃、阶段推进、拆掉实验台**：只解锁，进度清零，桌上的东西都留着。拆台时若这次实验已计入、正等实验台落地，先用掉材料、放出产物再解锁。
- 方块实体在状态变化时立即同步，运行中每 5 秒同步一次，客户端在两次同步之间按 `progressAt(gameTime)` 推算进度。
- 研究待机（另一份记录已有有效成果）时暂停，原因 `standby`，持有的桌子保持锁定。

**旧存档迁移**
：旧实验台的材料格、领取格和运行中已扣下的材料，读取时收进「待取回」清单；还没挣到的产物作废；进行中的实验改回准备中、进度清零。下次本队玩家使用这张实验台时，清单里的物品放回背包（满了掉在脚边），并说明实验台不再存放物品；拆台时直接掉落。不在读取时就掉出来，因为那时可能没人在场。本地旧版的装配台若只保存了已扣料的待交付物（`pending`），迁移时将这批物品一并交还一次。网络协议为
`experiment-bench-1`。

### 开工后的计时

开工的实验存进队伍的运行记录：队伍组件 `frostedresearch:experiments`（[`TeamExperimentData`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/TeamExperimentData.java)），每张实验台最多一条 [`ExperimentRun`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentRun.java)。[`ExperimentRunClock`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentRunClock.java) 在每个服务端 tick 末尾、知识快照发出前运行，每条记录每 20 tick 处理一次（与实验台同一个错开刻），区块加载与否都一样：

1. 已有待落地的结果：等实验台落地。
2. 研究待机：暂停，原因 `standby`，进度和实验桌都保留。待机期间需求不算开放，所以先于下一条判断。
3. 需求已失效（阶段推进、研究完成或放弃、定义重载后不存在）：不计入，通知全队「实验已取消」，等实验台解锁。
4. 实验台在场检查报告了世界被改动（记录的 `hold`）：暂停，原因就是那一行。
5. 需要研究员而 `ExperimentStaffing` 报告不在岗（下班、人手不足、岗位暂停、没有研究所）：暂停，原因为对应的 `researchers.*`。
6. 否则记 20 tick。到时长时调用 `KnowledgeService.settleExperiment`：计入的结果为 `SETTLE`，不计入（另一张台子先完成了最后一次等）为 `RELEASE`。

- 计时以游戏时间为准：服务器停机期间不计；睡觉跳过的夜晚游戏时间不走，也不计。研究员是否上工每次按当时的昼夜判断。
- 实验台加载时只做两件事：把检查出的「世界被改动」写进记录，以及在加载后的第一个 tick 取回进度和状态、落地待落地的结果。记录推进或暂停后同步回实验台，界面、方块上方的状态和附近队友的提示都从这里来。
- 服务器启动时，所有队伍的运行记录装回实验台索引，所以札记、研究所岗位和空间互斥在实验台加载前就能看到它们。
- 实验台有运行而没有记录（运行记录之前的存档，或记录被清除）：按实验台自己的字段补建记录，进度沿用。若台子仍显示准备中，先核对队伍里的同台授权与批次。已离场开工或入档的批次从记录恢复。
- 作弊模式（权限等级 2 以上）下，实验台界面在已开工的实验上方多一个「跳过等待（作弊）」按钮，研究页的实验任务下也有同样的按钮。按下后这项研究任务所有计时中的实验立即走完时间，再按上面的规则结算：照常消耗材料、产出物品并计入研究，研究待机时仍不结算。泵、试烧小炉等装置实验按自己的测量推进，不跳过（[`ExperimentRunClock#skip`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentRunClock.java)，实验台动作 `SKIP`，札记动作 `SKIP_EXPERIMENT`）。服务端再次检查权限。
- 管理命令 `/knowledge experiments list` 列出执行者队伍的运行记录，`/knowledge experiments clear [<pos>]` 忘掉全部或某一位置的记录（权限 2），用于世界被外部工具改动、实验台再也不会加载的情况；仍存在的实验台下次加载时按自己的状态重建记录。
- 实验台方块实体与队伍数据分开保存。若服务器在两者之间崩溃，可能重复或漏掉一次落地结算；正常存档与停机不受影响。

## 构建模式与世界内反馈

点「构建实验空间」关闭界面，进入预览（每个玩家同时只预览一处）：

- **方框**：用 Create 的描边画出，颜色随总色（绿 `0x5FD16A`、橙 `0xF0A030`、红 `0xE0483C`
  ），绿色时缓慢呼吸；地面不合格的格子是红色棋盘面，被遮挡的列在方框顶标橙，漏风点是红色小方块，已找到的所需方块描绿。与进行中的实验重叠时，对方的方框画成紫色。
- **实验桌**：每张找到的桌子描一个框，已锁定的线条加粗：

  | 用途或问题 | 颜色 |
    |---|---|
  | 供材料 | 绿 |
  | 留给产物 | 蓝 |
  | 备用空桌 | 灰 |
  | 用不上 | 橙 |
  | 不在方框内、上方被挡、桌子不见了 | 红，棋盘面；上方被挡时把挡住的那格也框出来 |
  | 被另一张实验台占用 | 紫 |

- **桌上标签**：12 格内准星对着的那张桌子上方写一行，例如「铜板 ×3 · 完成后用掉」「探矿镐 · 完成后留在桌上」「留给产物：书
  ×1」「备用空桌」「在实验空间外，不算」「上方被挡住，不算」「另一张实验台正在用」；锁定时加「实验中」。标签名称每秒轮换。只写准星对着的那张，因为桌子挨着摆时，每张都写会叠成一片；其余的看描框颜色。
- **提示面板**：左上角列出实验名、总色、分组检查行和实验桌一组，实验桌一组下面用色块说明这次预览里出现的几种描框颜色，底部分两行提示「右键实验台：回到界面」「空手潜行右键实验台：结束预览」；打开界面、按
  F1 或 F3 时隐藏。
- **声音**：预览中某行变为满足时高音提示，变为不满足时低音；还没开始的实验所有条件（含实验桌）都满足时放 `experiment_ready`
  ，运行中恢复时只放实验台自己的 `experiment_resume`。各声音都有字幕。
- **结束**：再次切换、空手潜行右键实验台、离开 48 格、换维度、10 分钟无操作，或这项实验不再需要。界面订阅和预览订阅互不影响，预览中打开实验台界面不会结束预览。

不打开界面时：

- 实验台上方 12 格内显示一行状态：运行中「▶ 62% · 剩余 0:42」、暂停「Ⅱ 暂停 · 原因」、未就绪时写明第一项不满足的条件，例如「!
  场地未就绪 · 地面不平」「! 条件未满足 · 光照」「! 等待研究员 · 下班」，以及「○ 准备中 · 实验桌缺材料」「○ 准备中 · 缺放产物的空桌」、「✓
  可以开始」；完成「✓ 实验完成」，还要再做时「✓ 本次完成，可以开始下一次」（只在条件都满足时显示）。6 格以外文字随距离放大，12
  格内都看得清；按 F1 隐藏。
- 开始、暂停、恢复、完成各有音效（`experiment_start/pause/resume/complete`，在 [
  `sounds.json`](../../src/main/resources/assets/frostedresearch/sounds.json) 指向原版音源），运行中偶尔从台面冒蒸汽，暂停时冒烟，完成时冒绿色粒子。
- 暂停和恢复时 32 格内的队友收到动作栏消息并写明原因；完成时在线队友收到弹窗和一条带实验台坐标的聊天消息；非玩家原因的取消也会通知全队。

## 研究所的实验操作岗位

研究员始终是研究所的人，城镇的人员分配不变。研究所只有两种岗位：

- **实验操作**：实验写了 `space.researchers` 时，实验台在选用它后挂出岗位需求（[
  `ExperimentTableIndex`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentTableIndex.java)
  与 `PostChanged` 事件），研究所立即补齐。
- **理论推导**：其余研究员，产出演算的人·天协作并参与联想。实验需求不再接受人·天协作。

绘图台的[城镇代做](../research/player-energy.md#城镇代做)也使用研究所的操作岗位。`ExperimentTableIndex.posts` 在分派时汇总实验台与绘图台的需求，同一名研究员只能占一个岗位。绘图台不需要实验场地，允许部分合格人员先工作。实验台仍按原实验要求补齐人数才能开工。

[
`ResearchPostPlanner`](../../src/main/java/com/teammoeg/frostedheart/content/town/buildings/institute/ResearchPostPlanner.java)
的规则：

- **补人顺序**：已在岗且仍合格的人留任（合格指教育等级不低于要求且 `canWork`）。缺口先用离实验台最近的研究所，再用满足条件的最低教育等级，同级按
  UUID 排序。
- **暂停**：研究所暂停的岗位不派人。暂停对本队所有研究所生效，在研究所的「岗位」页切换。
- **重排时机**：收到岗位事件时立即重排；每天清晨结算前，在人员分配之后、建筑工作之前再重排一次。
- **人力**：处在实验操作岗位的研究员当天不产出理论推导人力，研究所日报按岗位分列人数（`experimentWorkers`）。
- **卸载后**：已开工的实验在实验台区块卸载后照样挂着岗位，因为岗位需求来自运行记录；研究员仍算在岗、按班次计时，只是不在场地里走动。
- **布置实验空间**：研究员布置期间，实验台挂出布置的岗位并标为研究员在场，规则见[研究员布置实验空间](#研究员布置实验空间)。
- **存档**：岗位存在各研究所的建筑数据（`posts`），建筑数据协议升为 `building-data-4`。

研究员一项按岗位和服务端时间判定：研究所人手不足、研究所暂停了岗位、没有研究所时不满足；岗位补齐但在上工时间（8:00–18:30，游戏刻
2000–12500）之外为「下班中」，实验暂停，上工后继续。实验运行且在上工时间时，岗位上的研究员随机出现在方框内的站立格上，只在相邻站立格间走动（居民状态
`SITE`，协议 `citizen-road-2`）；下班、实验结束或撤岗时回到住宅门口，恢复日常作息。研究员是否真的站在方框里只影响画面，不影响判定。

研究所界面的「岗位」页列出每个实验操作岗位：实验、项目、实验台坐标、需要的人数与教育等级、在岗名单和状态章（在岗、下班、待开工、人手不足、已暂停），以及暂停/恢复。其下是原来的理论推导订单。研究员都在实验岗位上时，研究所照样算在运转：页首写「今天
N 个人手做理论推导 · M 人在实验岗位」，总览的研究人手卡片注明「另有 M 人在实验岗位」，「还剩约几个人手闲着」不超过当天的理论推导人力。

## 多设备实验和操作权

[电子管的电路试验](electron-tube.md#委托研究员)允许玩家在任意地点自行操作。主实验台仅负责委托和交接。研究员在 9×9×5 场地的一侧按参考图布线，操作普通拉杆，按实际灯光取得结果。玩家接手后可以在远处继续，需在主实验台明确交还操作权。开关变化按游戏刻判定，委托批次按已通过的状态显示进度。

手动泵送和蒸汽输热可直接登记自建装置。主实验台上的这两项任务用于委托和交接，委托批次运行期间记录本会显示对应的操作权和进度。 [实验记录本](workbench.md#实验记录本) · [流体运输](fluid-transport.md#委托研究员) · [蒸汽能量塔](generator-t2.md#委托研究员)

主实验台选题后，「授权本轮实验」让研究员领取库存并工作至这一批结束。用主台手动开工的项目在场地备齐后按「开始实验」。委托设备开始运行后，主台显示「接手本轮」或「交还研究员」。可从进度文字查看工序序号、工序名和当前设备名。接手泵送后需驱动与动力泵啮合的齿轮，接手炉子后可查看试样与余燃。已授权批次在操作者离场后交还。纯手动台架批次保存并等待现场玩家。

`ProjectRequirement.Apparatus` 中 `placements[].role` 是本实验内的位置名。`steps` 依次引用这些位置。`pump` 指定 `pump/crank/from/to/target_mb/researcher_ticks_per_bucket`，`fire` 指定 `furnace` 和 `firing` 配方、温度、有效刻。也可用 `measurement.type: pump_delivery` 声明单泵试验。多步泵送可用 `supply.water_bucket_to` 和 `supply.count` 指定镇仓补水位置与桶数，相邻工序可以复用同一只缓冲容器。研究员按实际可供水量、接收空间和工作刻结算，玩家接手时按两端同步变化计量。最后一步的交付量或实际试样决定入档。

`steam` 在 `burner`、`boiler`、`engine` 和 `wheel` 四个位置运行[青铜蒸汽机](steam-power.md)。水和燃料由实际设备消耗，飞轮获得动力后记录完成。玩家接手时暂停从镇仓添料。

备料、摆放和运行巡检都用 `ResearchRig.matchesDevice` 识别设备。燃烧室点燃、飞轮接合、阀门切换和气温计输出变化时可以继续使用原设备。铸铁燃烧室可以转向，须解除红石锁定。管道和营火的含水状态须与图纸一致。

`RigStep.SteamHeat` 规定蒸汽输热的十个位置名。玩家和居民共用 `SteamHeatTrial`，运行时检查管道连通、火焰和阀门，实验台显示基准和当前读数。 [蒸汽能量塔的装置](generator-t2.md)

`blast_trial` 是单炉工序，只引用一个 `furnace` 位置。实验台按队伍知识选择砂质或耐火样机，沿用领料、交接和区块卸载后的结算。炉体结算成碎炉或试烧完成样机，只有耐火样机的成功试烧计入研究任务。 [高炉试烧](blast-furnace.md#在实验台托管试烧) · [工序定义](../../src/main/java/com/teammoeg/frostedresearch/knowledge/definition/RigStep.java) · [双泵布局示例](../../plans/2026-12-09_01-05-35_research-multidevice-experiment-architecture.md#双泵用例)

`ExperimentRunClock` 使用原有的 20 刻错峰时钟。`ResearchRig.inspect` 按区块分组核验本批设备。已加载的格子以实际状态及占用关系为准，未加载的格子沿用批次里的余额和故障记录。未来工序的设备损坏也会暂停当批，主台显示位置与名称。空位修复每次取一件声明的成品并尝试放回原朝向。区块离开时通过 `ChunkEvent.Unload` 核实最后状态。布置过程中自然卸载时也记录已装设备的朝向和液箱实量。已预放的满水箱可以接续离线施工，剩余设备从镇仓领用。补上的空液箱通过同一批交付余额，玩家领走后再次加载仍沿用领取后的水量。验收和待交付的记录分别由 `ResearchRig.submit` 和 `land` 处理。

## 研究员布置实验空间

在主实验台选定已开放的实验，点击「授权本轮实验」即可离开。每次授权只覆盖当前任务的一批。研究员由本队研究所派出，从镇仓领取实物，按班次准备场地、操作和交付。场地已备齐时自动进入作业。岗位未满、下班、库存缺料时保留授权，条件恢复后再推进。手动开工仍使用主台的「开始实验」。设备实验也可在设备上手动进行。

主台把一次选题的 `selection` 随菜单同步，`PREPARE` 校验该值。施工记录保存 `authorization`，运行记录沿用同一个 `session`。归档、取消、重新选题或换台后，旧的授权点击不能新开一批。占用范围与其他队伍已经施工或运行的实验台互斥。

**施工单**（[`ExperimentSitePlan`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentSitePlan.java)）按发起时的场地算出，只读世界。依次是：

1. 地板上的洞；
2. 实验要封闭房间、场地却漏风或不封闭时，方框外一圈墙（高度同方框）、上面一层屋顶，以及朝发起玩家那一侧墙正中的一扇门，门前一格留空；
3. `apparatus.placements` 指定的器材位置和朝向优先预留。还缺的实验桌，放在离实验台近的空地上，避开实验台四邻和门前；
4. 方框要求的方块，放在离实验台远的角落；
5. 实验物品，每组放上一张空实验桌。

只往空气或会被顶替的格子（草、雪层）里放，不拆玩家的方块；已经符合的格子不放。研究员做不到的条件记为「需要玩家处理」：光照、温度、群系、海拔、要求的生物、露天被遮挡、场地太挤、空间被别的实验占用，以及地板格里放着别的东西。

**物料**都从镇仓领：

- 建材：完整碰撞箱、没有方块实体、不会掉落，也不会自己消失（树叶、冰、雪块），不是 TNT、实验桌或实验台，也不是这项实验要求放进方框的方块。先挑库存最多的一种，之后一直用它，用完了再挑下一种，所以一面墙是同一种方块；不另外排除贵重方块。
- 门：只用能用手打开的，铁门这类不用。仓库里没有时门口空着，写进 Tip。
- 实验桌、方框要求的方块和实验物品：按材料规则挑，与玩家自己摆时相同。

**计时**（[`ExperimentPreparations`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentPreparations.java)）：

- 布置记录 [`ExperimentPreparation`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentPreparation.java) 存在队伍组件 `frostedresearch:experiments` 的 `preparations` 里，每张实验台最多一条。每 20 tick 处理一次，与实验台同一个错开刻，区块加载与否都一样。
- 只在岗位上有研究员在岗时计时：上工时间、有人、没有暂停。每个单元干 40 tick，不按人数加速。
- 布置期间实验台挂出的岗位：实验本身要研究员时沿用它的岗位，人员不必换；不要研究员时挂 1 人的岗位。无论岗位上有几人，只有 1 人进场，站位避开还要放方块的格子。
- 研究待机时暂停，原因 `standby`。需求失效时停止。

**放下**：

- 场地连同外壳所在的区块都加载时，单元当场放下，伴有放置音效和粒子。放之前先看格子：已经符合（比如玩家自己放好了）就不扣料，被别的方块占着就跳过并记下。
- 场地没加载、有人站在格子里，或者物品要放的实验桌还没放好时，先从仓库领料，记为「已领未放」。场地加载后，每个布置中的实验台每 tick 最多尝试 8 个待放单元。被占用的格子也占一次尝试，下刻从上次停下的位置继续，扫到末尾再回到开头。用不上的材料退回仓库。
- 托管施工缺少器材时记录当前所缺物品，仓库补货后继续。普通装配可在离线期间使用实际领到的新桌和材料，通过 `ExperimentBenches.plan` 检查产物位与消耗规则。涉及现场已有的物品且尚未锁定时，等场地自然加载再验。

**开工和交付**

`ExperimentPreparations` 将本轮已领物资和岗位交给 `ExperimentRunClock`。`ResearchRig` 只为实际运行的受控台架和离线施工保存定向位置、实物和操作进度。普通装配交给实验桌结算，泵送按水量提交报告，烧制用实际试样匹配所选观察任务。入档后需要放置的器材、回写的液量和炉内样品保留在同一批次，场地自然加载后交付。施工方块原位被占用时等待，保持玩家建筑。

研究员按实验台坐标错开检查，每 20 游戏刻取一次岗位状态。班次和缺料会使研究员暂停。岗位在两次检查之间发生变化时，显示与作业按检查粒度响应。下班后，已点燃的托管炉可在区块加载时继续烧完已有燃料，离线时保留进度。研究员在岗时取样入档。

取消时，已安装的器材留在原位，未安装的库存退回镇仓。仓库满时沿用实验台的退料路径。旧档中只委托过布置的记录仍按原意发送准备结果。通过队伍记录恢复布置和运行状态，方块屏幕只显示当前批次。

**反馈**：

- 实验台上方：「○ 研究员布置中 · 12/40」，暂停时「Ⅱ 布置暂停 · 下班」，已领的等区块加载时「等区块加载后放下」。
- 实验台界面：进度条和进度，或者暂停原因；「研究员没能完成的」一组列出到目前为止的缺口；状态章写「布置中」。
- 发起时，发起的玩家在动作栏看到要布置几处、约需多少上工时间。
- 札记的实验需求详情写「实验台 x, y, z · 研究员布置中 12/40」或暂停原因；研究所的「岗位」页列出布置岗位，坐标后注明「布置实验空间 12/40」。
- 索引条目带 `preparing`，`Entry.onSite()` 为真，研究所据此让研究员进场；实验台区块卸载后条目照样留着。
- `/knowledge experiments list` 也列出布置记录：`PREPARING_SITE`、进度、已领未放的件数与缺口。`/knowledge experiments clear [<pos>]` 同样停止布置并退料。

队伍、知识和区块分开存盘。正常停服重启恢复同一批次，异常中断时的跨存档一致性仍须单独验证。主台带授权号的动作使用网络协议 `staffed-run-2`。

## 札记联动

札记里的实验需求详情显示：哪张实验台在做（运行中的百分比、暂停原因或准备中），还有次数要做却没有台子选用时提示去实验台选用；场地要求摘要（来自
`ExperimentSite.needs`），以及「实验桌：需要 N 张」和每样材料完成后用掉还是留在桌上、每次的产物（来自 `ExperimentBenches.needs`
）。知识快照里的 `experiment_tables` 在实验台或运行记录的状态变化时更新，已开工而区块没加载的实验也在里面。

## 验证与边界

- GameTest：
    - `frostedresearch` 的 `ExperimentSiteGameTests`（地面、空旷度、封闭与房间上限、露天被遮列、方块与生物、天气类条件、旧格式与校验）。
    - `frostedresearch` 的 `ExperimentBenchGameTests`
      （标签成员的两种写法；放取、补满、潜行放一个、拒绝换物、锁在实验台区块未加载时保留、实验台不在时失效、拆桌掉落；只看定义的桌数与范围；分配偏好；哪些桌子算数；产物写成一组、默认场地和各条校验）。
    - `frostedheart_institute` 的 `ResearchPostGameTests`（补人顺序、人手不足、暂停、理论推导人力、作息）。
    - `frostedresearch_prepare` 的 `ExperimentSitePlanGameTests`（施工单的单元与顺序、留给玩家的条件、物料规则、布置记录与留言的存档格式）和 `ExperimentSitePreparationGameTests`（研究所能否派人与领料；场地加载时布置完成、只用合适的库存、留言「准备就绪」后能开工；场地卸载期间领料、加载后放下；缺料跳过并列进留言；取消与卸载时停止的退料）。命令见 [GameTest 说明](../../src/gametest/README.md#研究员布置实验空间回归)。
    - `frostedresearch_offline` 的 `ExperimentOfflineRunGameTests`（区块真正卸载后到点、结算与回来落地；卸载期间研究员班次照样生效；在场时只有世界被改动才暂停，光照变化不暂停；两台争最后一次只算一次；离开期间研究在别处完成只解锁；卸载的实验仍占着空间；拆台；没有记录的实验台补建记录；带已移除委托字段 `experimentWorkshop` 的城镇存档仍能读取），以及两个进程的 `frostedresearch_offline_restart`（运行记录和布置记录跨重启恢复、加载前就进索引、继续计时、加载后落地运行结果和布置已领的物料）。命令见 [GameTest 说明](../../src/gametest/README.md#实验台离线计时回归)。
    - `-Pm5Tests` 的 `MergedRunDeviceGameTests`（待机保留持有的桌子与进度、存档读档后持有关系仍在且两台竞争只有算数的一台用掉材料、停止与阶段推进什么也不用掉、两人的旧点击不打乱对方的运行）和
      `ExperimentBenchRunGameTests`（多种产物按顺序落到空出的和空着的桌上、拆掉留给产物的桌子暂停而补一张后接着运行、拆台解锁、旧存档物品只交还一次、同队和两队的实验空间互斥）。
- GameTest 世界的测试区在地下，开天的露天和漏风判定在 AgentBridge 实机中核对。
- 实机：[`Scripts/experiment_table_validation.py`](../../Scripts/experiment_table_validation.py) 配合测试数据包 [
  `testpacks/experiment-table/`](../../testpacks/experiment-table/README.md)，在 `run/saves`
  新建平坦世界跑各类场地、实验桌、构建模式、方块上方显示、宽窄两种布局和札记（`offline` 场景开工后离开 6000 格，核对区块卸载期间计时、完成通知和回来后的落地与「✓ 离开期间已完成」），再复制带研究所的城镇存档跑实验操作岗位（`crewed`）和研究员布置（`prepared`：补齐缺南墙的房间、布置期间离开到区块卸载、回来后放下已领的物料、收到 Tip 后开工）。截图与
  `result.json` 写到 `build/experiment-table-validation/`。复制的研究所存档太冷，脚本用调试热源 `/heat_adjust` 暖房，只用于测试世界。
- Frosted Heart 的寒冷会冻死露天的动物，测试用的鸡设为无敌；正式玩法里要求生物的实验需要给动物保暖。
- 实机记录见当轮 diary。
