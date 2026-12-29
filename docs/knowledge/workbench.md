# 知识札记：界面与交互

- Status: `Current`（主视觉由 2026-12-02 Agent Bridge 实机截图验收；2026-12-06「随想」分区、活跃角标与「细想深化」入口已核对源码、编译与服务端快照测试，实机客户端视觉待补充验收）
- Last verified: `2026-12-28`（证据空位的说明、研究所协作的取用物品、换行规则、缺纸笔的提示、演算等级随数据更新、算完回到札记、「拆开看看」、旧目录只对创造模式开放。绘图台两种代做方式核对于 2026-12-26，现场实验记录本核对于 2026-12-24。）
- Scope: 玩家阅读与整理、CUI 绘图台知识页、物品抄录、联络、脉络与观察预览、新版研究档案与实验台
- Code anchors: [
  `KnowledgeLayer`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/KnowledgeLayer.java)、[
  `KnowledgeLayout`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/KnowledgeLayout.java)、[
  `KnowledgeJournalData`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/KnowledgeJournalData.java)、[
  `JournalEnergyMeter`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/ui/JournalEnergyMeter.java)、[
  `KnowledgeGraphViewport`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/ui/KnowledgeGraphViewport.java)、[
  `KnowledgeNodeSheet`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/ui/KnowledgeNodeSheet.java)、[
  `KnowledgePresentation`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/KnowledgePresentation.java)、[
  `KnowledgeUiTheme`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/ui/KnowledgeUiTheme.java)、[
  `JournalIcons`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/ui/JournalIcons.java)、[
  `JournalDraw`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/ui/JournalDraw.java)、[
  `ResearchDossierPage`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/ui/ResearchDossierPage.java)、[
  `KnowledgeIcons`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/ui/KnowledgeIcons.java)、[
  `KnowledgeIconView`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeIconView.java)、[
  `ResultIcons`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/ResultIcons.java)、[
  `SlotPreview`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/link/SlotPreview.java)、[
  `ObservationProgressScreen`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/observation/ObservationProgressScreen.java)、[
  `ObservationRecordScreen`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/observation/ObservationRecordScreen.java)、[
  `InventoryObservationOverlay`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/observation/InventoryObservationOverlay.java)、[
  `DrawDeskScreen`](../../src/main/java/com/teammoeg/frostedresearch/gui/drawdesk/DrawDeskScreen.java)、[
  `ExperimentTableBlockEntity`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentTableBlockEntity.java)、[
  `ExperimentTableScreen`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/experiment/ExperimentTableScreen.java)、[
  `Scripts/gen_journal_ui_textures.py`](../../Scripts/gen_journal_ui_textures.py)

## 一册可以翻阅的札记

打开绘图台默认进入知识札记的「来件」页；队伍有进行中的研究时，自动进入「研究」栏并选中其中一项。首次服务端快照到达时会补充选择；玩家已经手动切页后，后续同步不会抢走页面。牌桌只在演算和联络时出现，从札记里的按钮进去。

知识札记是绘图台的一级界面：在主页面按 Esc 或鼠标后退键直接关闭容器回到世界，不再先露出旧绘图台；桌面上选择了联络材料也不增加一次退出步骤。详情、抄录和确认等子页面仍先返回上一级。联络连连看在原绘图台桌面进行，结束后回到原札记。风道在绘图台桌面进行，Esc或「返回研究」恢复原项目的研究详情；隐藏札记继续接收研究进度更新。演算的牌桌和创造模式的研究目录属于子页面，后退回到札记。

知识页是 `DrawDeskScreen` 内独立的 Chorda `UILayer`，沿用同一个 `DrawDeskContainer`
。切换知识页不会关闭容器，也不会打开另一套原版按钮界面。小游戏、牌桌和创造模式的研究目录仍是独立页面。

画面采用「寒冬学者精装手账 / 活页工程档案夹」视觉体系：深胡桃皮面封面与明线缝合、鎏金黄铜包角、棉麻暖纸双页与中央线装书脊（
`spine.png`）、顶部凸出的彩色丝带活页书签（`tab_top.png`）、黄铜标本框（`slot.png`）、双框档案印章（`stamp_rect.png`
）、铜绿釉/暖纸/暗红确认三态实体按钮，以及档案页底部镶嵌式橡木推演条（`desk_strip.png`，带 `I`–`V` 凹刻罗马数字槽位）。全部 17
张像素位图由确定性脚本 [`Scripts/gen_journal_ui_textures.py`](../../Scripts/gen_journal_ui_textures.py) 生成至
`assets/frostedresearch/textures/gui/journal/`，由 `JournalIcons`、`KnowledgeUiTheme` 与 `JournalDraw` 统一绘制。

顶部凸出书签为「来件」「档案」「脉络」「随想」「研究」，宽屏（`>= KnowledgeLayout.WIDE = 440`）全部显示定制像素徽章，有待办数量时附带计数角标；书签条占顶部
`KnowledgeLayout.TAB_BAND = 20` 像素并紧贴皮革封面顶边。左侧翻找条目，右侧带稿纸横线的阅读页，翻页与按钮均配备翻书/点击音效。常规页面按窗口大小计算布局，上限
660×420 GUI 像素；抄录页沿用现有物品槽坐标，宽度不超过 440、高度 210，由同套皮面黄铜封面包裹左侧木质槽位与右侧两张图钉工作卡片。

## 先阅读，再整理

点击条目只打开阅读内容；不会同时把它选为联络材料。观察按对象与显示分组归拢，分组提示经过翻译，展开的子记录缩进并带有竖向引导线，仍分别选择每份实际记录。显示分组不改变记录身份、容量或联络数量。

来件/档案分别提供观察、想法、成果书签。每条前面的图标统一由 [`KnowledgeIcons`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/ui/KnowledgeIcons.java) 绘制：观察画所记的东西；想法画定义里的一两个物品，第一个在左上，第二个叠在右下，只有一个时右下画想法徽记；成果画定义里的物品并在右下角加类型角标。想法与成果的图标由服务端随快照下发（[`KnowledgeIconView`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeIconView.java)）。各类别的颜色在整本札记里一致：观察绿色，想法黄色，成果红色，研究蓝色。搜索使用本地译名、正文和观察摘要，不把技术 ID 当作玩家检索词。「筛」展开状态与子类筛选；筛选名都使用玩家语言。

来件阅读页的主操作为「记入档案」；不能学习时，正文会说明需要更多基础、已有类似记录或应暂时保留。点击「整理来件」后才显示勾选、多选学习、移走和选择当前列表。勾选与阅读是不同动作，移走前展示已选数量和确认。没有档案忘记按钮。

`KnowledgeWorkbenchBatch` 捕获点击时的选择范围，每次发送 128 个知识键，按请求 UUID
顺序继续，并汇总全部结果。中途筛选或同步不会改变已经提交的范围。服务器仍逐条判断；界面只呈现结果。

## 桌面上的联络

档案阅读页可以把当前有效知识「放到桌面」。下方始终有联络入口，并展示已选札记；跨知识类型翻阅时保留这些选择，点击桌面卡片可收起它。显式零输入规则可在未选札记时查找；一份札记能匹配一输入规则，原有 2–5 槽规则仍需完整组合。

正式的土制炉、冶铁炉和耐火砖构想使用物品观察组合，不再配置空桌面联络；具体组合见[开始研究](player-guide.md)。行为获取仍沿用各想法自身的获取前置，和联络规则输入分开配置。联络所需的札记由 `inputs` 声明。辅助知识学会入档即可，不必放到桌面，放入也不阻碍该想法的合成。例如粗铜＋沙子、粗铜＋沙子＋黏土球均可匹配土制炉构想；必要输入仍须齐全，无关札记仍会失配。

`PREVIEW_LINK` 返回当前组合命中且输出想法尚未取得的候选；已在档案或来件中的想法都隐藏，研究所的 `candidateLinks` 同样过滤。候选回复携带输出想法 ID，客户端收到新知识快照时也会移除当前候选页中已取得的想法，避免队友获得后仍展示旧候选。玩家选择候选后切到绘图台原有的连连看通用页面，直接使用同一个`MainGamePanel`及格子背景、牌面统计、顺序提示、帮助和重排按钮。左上角显示「推导中的想法」、想法标题与本局难度；悬停可查看缺失辅助项数与规则。候选页及难度悬停提示由 `KnowledgePresentation.linkDifficulty` 生成：缺辅助时用 `gui.frostedresearch.journal.link.difficulty`，中文「还缺%s样参考 · 难度%s」；齐全时用 `link.difficulty.ready`，中文「参考都齐了 · 难度%s」。每缺一项联络辅助增加一级难度（一个顺序数字）；辅助齐全为0数字，仍须配对图案并点击中央论文。当前棋盘支持0–7数字，超过7项缺失时使用7数字盘面。没有等待计时，不消耗纸笔；通关后立即沿正常知识学习入口产出想法，不能理解时保留来件。已掌握的辅助只读档案，不需摆到桌面；必要输入与联络必要知识仍须满足。

本局难度在开局时固定，补知识后可按「重新排列」重算并开新局。按Esc或点击「知识札记」取消并返回原札记，保留桌面选择；若帮助页已打开，首次Esc先关闭帮助。关闭容器、离线、换队、必要知识失效或队友已取得该想法时结束本局，不记成获胜。棋盘是每玩家的临时状态，不写存档。联络期间显示原桌面布局与玩家背包，物件架和纸笔槽停用，盖着一块木板，槽里的东西保留。桌上的演算与此局分别结算，原棋盘不被替换或清空；已有联络历史保留。

「脉络」使用独立的 `KnowledgeGraphViewport`，复用 Chorda 的 `PanZoomViewport` 相机而不依赖旧研究 archive。画布铺设普鲁士蓝工程制图网格底板（
`blueprint.png`），左下角常驻分类图例（观察绿色、想法黄色、研究蓝色、成果红色，图钉同色）、右下角显示缩放百分比。卡片节点用与档案相同的图标，研究项目用自己的图标；低倍率的紧凑铭牌也画缩小的物品。首次打开时若全图缩放低于可读阈值，自动聚焦于顶层主干的 68%
卡片比例；点击「全图」可完整浏览整张网络。任意缩放比例下均以屏幕空间清晰绘制图标与名称，低倍率下自动切换为不重叠的紧凑铭牌/图钉胶囊，悬停节点时高亮其直接因果上下游节点与金铜连线并压暗其余节点。待研究项目用青蓝虚线连接，实际研究和推导用古金实线连接；共同输入汇入黄铜菱形联络卡扣。

滚轮以鼠标位置缩放，空白或节点上拖动可平移，「全图」重新适配。点击而非拖动节点时，`KnowledgeNodeSheet`
在画布上以皮面黄铜浮纸打开第二张纸，展示该札记、项目或联络（联络以 `JournalRelation`
渲染为水平输入卡片流→徽章卡扣→输出卡片）；关闭后不会跳回档案，也不重置相机。历史开关允许查看旧关系；历史引用没有当前操作权限。项目浮纸的「查看研究」转到研究页。
已放弃的启动只在历史视图出现，不把待研究的虚线改成实线。

## 实验记录本

用一张纸、一块皮革和一支炭笔无序合成 `frostedresearch:experiment_notebook`。对空气右击打开，选中已进入现场试验阶段的研究，再持本右击设备。记录本只登记位置，拉杆、木桶和阀门要在收起记录本后照常操作。 [合成配方](../../src/main/resources/data/frostedresearch/recipes/experiment_notebook.json)

| 现场试验 | 登记的位置 |
|---|---|
| [基本逻辑电路元件](electron-tube.md) | 红石灯与本题需要的拉杆 |
| [流体运输](fluid-transport.md#手动现场泵送) | 依次登记出水容器、动力泵和接水容器 |
| [蒸汽能量塔](generator-t2.md#手动输热实验) | 先登记营火上方的近端换热管，再登记远端换热管上方的气温计 |

「记下的方块」显示已登记的角色和坐标。「换一个」重新登记，「划掉」解除登记，要再点一次「真的划掉」才算数。持本时，附近登记方块显示名称和轮廓。收起后，电路或输热试验会标出需要操作或检查的位置。登记和进度属于队伍本轮研究，拿另一本重新选择同一轮可以继续。

「眼下要做的」与绘图台共用 `FieldTrialPage.step`，显示当前目标、操作和进度。泵送显示已送达水量和停泵提示，输热显示基准测温或升温次数，电路显示本题时限和已验证状态。绘图台的电路步骤还能展开预期状态、测量明细、三层提示和参考图，也可重新记录本题。通过三题后显示试制要求，已完成的电路阶段仍可查测量记录。

## 研究页

创造模式在札记页眉多一个「研究目录」，查看全部数据包研究，包括未发现项目，旁边几页是旧科技树。生存模式没有这个按钮。可按标题或项目ID搜索，「查看详情」在札记的研究页里打开这项研究的预览，展示全部开始条件及各阶段基础任务，底部「‹ 返回目录」回到目录。目录底部的「直接开始」跳过发现和开始知识条件。「直接完成」可用于未开始或进行中的项目，跳过阶段任务和成果理解条件，将成果写入队伍档案。普通札记研究列表仍遵循原有发现规则。

「研究」左侧列出当前发现的项目及仍在进行的启动，每项前面是研究项目的图标，顺序为进行中、可开启、尚缺前置知识或当前不可用、已完成；同组保留原有顺序。已完成项目的备用记录不算进行中，遗忘成果后可恢复的记录按当前状态排序。仅历史项目由历史视图显示；副标题说明可以开始、进行中几项已完成、已完成或缺少什么。

选中一项研究，右页直接就是这项研究，不再经过「查看详情」进入另一层。右页顶部是研究图标、标题、当前步骤和状态印章，下面是一张可滚动的纸（[`ResearchDossierPage`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/ui/ResearchDossierPage.java)），像在翻一本研究札记，从上往下依次是：

1. **可能的研究成果**：每项成果一张图标卡片，物品右下角是类型角标（发现是眼睛，设计是工作台，建造是锤子，工法是手，原型是实验台上的烧瓶），已掌握的打勾，悬停显示名称、类型与一句说明。图标来自成果定义的 `icon`（见[知识定义](definitions.md#数据包目录与定义)）。
2. **概述**：研究要解决的问题和动机，以「我们」为主语，不写操作步骤。
3. **前置**：每个开始条件一个图标，满足的打勾，没满足的淡化，参考条件下面有一道灰线，未发现的知识画问号；满足之后也照常显示，不折叠。悬停显示名称、是否具备与提示。没满足、而来件里有能学的记录时，下面有「查看来件」。
4. **研究步骤**：按顺序写「步骤 1 · 标题」。完成的步骤打勾，保留当时的内容：目标、方法、每个任务的完成状态与进度，证据任务列出当时交上的记录，最后是阶段结论。正在做的步骤标题下有一道铅笔下划线，右侧是已完成几项，下面是目标、方法、本阶段可以临时制作的物品和任务。正在做的步骤之后的步骤只写「步骤 3 · ……」，不显示内容。未开始的研究显示第一步的标题，后面同样只写序号。

若当前步骤需要另一项成果，研究列表显示「等待研究成果」。这一步保留目标，列出可以完成的研究或取得的成果，暂时隐藏任务、进度和临时配方。前面完成的步骤仍可查看。取得成果后，列表和右上角显示「可进入下一阶段」，原研究能够继续。切换步骤时页面自动滚到新步骤，同一步骤内刷新会保留阅读位置。服务端 `KnowledgeView` 根据阶段的复审条件或试烧所需成果生成 `stage.waiting_for`。

每个任务是一行勾选项：方框、类型徽记、标题和右侧的进度，下面是方法和详情，正在做的任务下面是它的按钮，不用再切换选中的任务：

- 证据：每个记录位一行。能填上的显示会用上的记录（图标、名称、群系），悬停可看记录内容。填不上的是虚线框，旁边说明原因，比如「杜鹃花丛也来自繁茂洞穴，换个群系」「胡萝卜和第 1 条不是同一种」「雪没有比第 1 条更暖」「雪和第 1 条是同一场天气，等下一场再记」「还没有合适的记录」。
  预览由服务端的 [`SlotPreview`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/link/SlotPreview.java) 计算：能凑齐一组时就用那一组，否则按定义顺序尽量多填，先记的先占位，新记一条不会把已填的换下来。再为每个空位找出最近记下的一条不能用的记录和它违反的跨记录条件（同一群系、同一种、距离、冷暖、同一场天气）。条件写在两条记录之间，空位在右边时比较方向随之反过来（`LinkRule.CrossCondition.operatorFor`），所以说明总是针对这条用不上的记录。不显示「可用 N 份」：每个位置单独数出的份数会把同一条记录重复计入，与能否凑齐无关。按钮是「整理证据」，由服务端从档案和来件中挑选一组满足全部条件的记录并保存副本。
- 演算进度按局显示，每局要和放大镜相连的罗马数字牌数取自 `level`。选择「开始演算」后转到牌桌，纸笔齐备时直接开局，缺纸笔时可放好材料再点开局。最后一局算完，画面自己回到札记，页脚写「算好了。」。5 级要羽毛笔与墨和纸，桌上只有炭笔或石板时，绘图台会说写不下（`MainGamePanel.tell`）。铺一局用 5 点墨和一张纸，每配一对再用 1 点。笔写到头时绘图台会说换一支，牌局留在桌上，换好笔接着配。整合包改了这项任务的等级以后，已经放在桌上的演算在打开绘图台时换成新等级（`DrawingDeskTileEntity.reconcileCalculation`）。自己操作时札记提供「继续演算」与「停止演算」。绘图台左上角显示「演算中的研究」，开局后可点「代做一局」。测试时，权限等级 2 以上的玩家还可以直接点自己操作的棋盘中心的最终论文格子，立即完成这一局，见[连连看](../research/gameplay-and-integrations.md#theory-card-game)。
- 小游戏的「一键完成」与演算的「代做一局」展开[两种方式](../research/player-energy.md#绘图台一键完成)。选「消耗精力」需留在当前菜单，选「城镇代做」可离开。委托后，札记显示绘图台坐标、在岗人数或暂停原因和进度。团队可以在任意绘图台的该项任务下取消委托。原台保留已开局的牌，在研究员接手期间可「查看牌局」。`KnowledgeJournalData.deskPosts` 从 `desk_posts` 读取进度，`KnowledgeLayer.deskWorkNote` 按在岗人数推算进度条。任务完成由服务端确认。
- 实验：一条分格进度条（每次一格，正在做的那次按实验台进度填）和「x/y 次」，下面一句实验台的状态（运行中几成、暂停原因、研究员布置中，或还没有实验台选用）。材料、场地等细节在[实验台](#实验台)上看，研究页不重复列出。作弊模式下（权限等级 2 以上），已开工的实验多一个「跳过等待（作弊）」按钮，这项任务所有计时中的实验立即走完时间，照常消耗材料、产出物品并计入研究；泵、试烧小炉等装置实验按自己的测量推进，不跳过（[`ExperimentRunClock#skip`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentRunClock.java)）。
- 研究所协作：写了 `labor` 的任务下面贴一张便签：标题「研究所协作」（可选协作是「研究所可以代劳」），按天分格的进度条和「x/y 天」（只显示整天，正在进行的那天在格子里部分填充），每天要几名研究员、什么教育程度以上，每天从仓库取用的物品图标和数量，以及昨天的情况（投入了几人·天、没人上工、缺少物资或没有空闲研究员）。按标签取用时图标每秒换一种，悬停写这一类的名字，如「蛋白类食物 ×2」。没人上工时请玩家去研究所看缘由。可选协作已代劳的次数另起一行。
- 小游戏、试样：一句说明和对应按钮；观察任务观察后自动完成，没有按钮。小游戏的说明优先用研究自己写的做法（阶段的 `method` 或任务的 `method`），两处都没写时才显示这种小游戏的通用说明（`KnowledgeLayer.taskDetails`）。

需要突出的东西画成贴在纸上的便签，页上不再有凸起的卡片和页签。打开另一项研究或另一份进度时，纸从顶部开始；若正在做的步骤落在可见范围以下，会直接滚到那一步。点按钮或服务端刷新不会改变滚动位置。

右页底部是开始、推进/完成和放弃按钮。未开始时是「开始研究」：项目有需求且 `researchStartStatus` 为 `LEARNABLE` 时可用，请求仅发送项目 ID，服务端按当下档案重新检查并记录多个来源见证；已完成的研究不显示开始按钮。全部需求满足后「完成研究」（或分阶段研究的「进入下一阶段」）可用，服务端再次判断后产出成果。「放弃」先确认，作废已提交的进度，记录保留在脉络历史中，之后可以重新开始。同一项目有几份进行中的记录时，纸的上方有 ‹ › 切换。

## 实验台

实验台（`frostedresearch:experiment_table`
）是实验研究的核心方块：列出队伍还需要在实验台完成的实验，写了场地的实验在台子周围检查一个方框（实验空间），材料和产物都放在方框里的实验桌上，玩家用「构建实验空间」在世界里看到方框、每张实验桌的用途和逐项检查。界面、实验桌、场地规则、运行与消耗、世界内反馈和研究所的实验操作岗位见[实验台、实验桌与实验空间](experiment-table.md)。

动力锯、动力石磨和动力搅拌器都在绘图台开题。装配实验完成后，可从实验桌取得首台成品，再回绘图台定稿取得设计和工作台配方。

档案与来件页未翻开任何条目时，阅读区在空页说明下显示观察容量「档案中的观察：已用/上限」或「来件中的观察：已用/上限」；上限高于配置基础值时，括号说明其中多少由研究所的书架提供。

打开「随想」后，未手写提示的普通联络会随沉思逐步显示已有记录、缺少的类别和具体组合。补齐或忘记记录后，重新查看即可看到更新的文字。记录数已满但组合不符合要求时，会提示尝试更换记录。详见[自动随想](definitions.md#自动随想)。

「随想」按提示源聚合同源多级线索（`KnowledgeJournalData.HintGroup`），分为待印证与已印证两区，书签角标仅统计待印证线索数；界面只展示已揭示文本与联络记录进度（不暴露内部层级数字，也不泄露未发现规则的条件）。选中待印证线索时底部显示「沉思」按钮（`Action.PONDER`，按钮文案不显示消耗数额，悬停 Tooltip 显示精力消耗/免精力/不足或每日上限；今日次数耗尽或精力不足时自动切禁用材质；选中已印证条目时不显示该按钮）。「细想」把睡前主题、即时「沉思」和同行讨论放入阅读页的次级操作：可以留到睡前思索、当场围绕当前条目沉思，或选择身边的同伴发起带主题/不限主题的讨论邀请。双方确认与每日额度均由服务端处理。顶栏「抄录台」左侧（只读浏览模式下在「关闭」左侧）常驻个人精力槽（`JournalEnergyMeter`），以进度条、`25,000` 基准刻度线与实时数值展示当前精力，悬停显示当前精力值与恢复途径。

## 同一界面内抄录

点击右上角「抄录台」或阅读页的「誊写一份笔记」进入抄录台。左上角直接利用原纸张材质，展示当前翻开的札记图标和名称；未选择时明确说明。这里直接显示现有绘图台的物品槽与
36 格背包，使用原有容器槽位和点击协议，不另建库存，也不移动槽位。

- 上方物件架使用 `DrawingDeskTileEntity.EXAMINE_SLOT`：放入笔记或实物后点击「检视桌上的物品」，内容进入来件，原物品不消耗。
- 架上放的是旧世界的零件（配方类型 `frostedresearch:inspire`，见[拆旧零件](../research/gameplay-and-integrations.md#taking-machinery-apart)）时，多一个「拆开看看」。每按一次用掉一件，得到经验，还能想起点什么的话再得到一条「随想」。
- 空白笔记使用 `PAPER_SLOT`；成功誊写的笔记放回空的 `EXAMINE_SLOT`。
- `INK_SLOT` 在抄录页隐藏。

检视时按钮等待服务端回复，结果显示在检视区域并短暂显示于页脚。相同物品类型和实际采集数据已在来件中时，服务端返回已有记录身份，客户端显示「已经记下」；不会新增另一份物品观察。输入数量不影响该判断。研究笔记只研读内容，不产生笔记载体本身的观察；空白笔记不提供检视操作。

誊写页显示当前要复制的知识。标题、备注可留空，长度仍为 128/2048
字符。服务器确认源记录、权限、空白笔记和输出空间后一次提交；界面上的选择不代替该判断。物品观察仍不允许笔记传播，禁用的誊写按钮悬停时说明必须亲自检视实物。

Escape 或返回先关闭次级页面、结束整理或收起桌面选择，再回到札记。不会因为翻页而关闭服务端容器。

## 玩家看到的内容

`KnowledgePresentation` 负责译名和状态，`ObservationPresentation` 负责观察摘要与详情。它们不修改记录内容：

- 方块、物品、生物名称使用注册内容已有的翻译；生物群系与维度采用本地译名。
- 观察主页合并显示地点、日期、时段和少量环境描述，不逐行显示年月日数值。
- 需要精确值时展开详情，查看记录位置、实测温度与可辨认的记录者。未采集的数据不会被填成零。
- 普通阅读、列表、提示和笔记物品名不输出 UUID、原始游戏刻、NBT、规则槽位名、Java 枚举或注册 ID。
- 定义的标题、正文和提示可以是翻译键，也可以是作者直接书写的文本。存在翻译时按当前语言显示；无法解析的技术引用使用简短的未知内容措辞。

观察聚焦（`ObservationProgressScreen`）在实时世界上绘制带黄铜 L 形取景框的暗角遮罩与皮面黄铜底部观察卡片；观察完成预览（
`ObservationRecordScreen`）同样采用寒冬学者手账单页样式：28×28
黄铜标本框配实物图标、顶右双框分类/错误印章、带稿纸横线的摘要与按需展开详情，以及底部铜绿「留下记录」与暖纸「舍弃」按钮。观察要求持续按住配置的观察键，或在持放大镜时持续按使用键；松开或按
Esc 取消，一次长按只生成一次记录。世界进度与文字抬高到物品栏及状态球上方。容器观察（`InventoryObservationOverlay`
）在原窗口上叠加同套图钉进度卡与记录页，接受或舍弃记录后仍保留容器及光标物品；不通过切换 Screen
关闭原菜单。入口、时长和中断规则见[观察与研究笔记](observations-and-notes.md)。

示例包使用 `knowledge.knowledge_example.*` 翻译键，中英文内容分别位于模组语言文件。本轮同时把扩展定义同步到了
`run/saves/knowledge-test/datapacks/example-datapack`；其他手工复制的旧示例包需要更新后重载。已保存提示在加载或重载时按当前阶段整理和去重，避免原文改为翻译键后再出现一份副本。

## 刷新与性能

`KnowledgeClientState` 每次安装快照递增本地序号。`KnowledgeJournalData`
在快照或语言变化时解码一次，建立知识身份索引和本地可搜索文本。服务器不再拼接并发送无人使用的逐字段观察 `summary` 调试文本。

`JournalList` 是单个 CUI 控件，只绘制可见行，标签按宽度和语言缓存。筛选、展开分组或快照变化才重建列表；选择另一页内容不重新解码档案。
`JournalText` 缓存换行，滚动时只绘制可见文本。札记、研究页、绘图台、实验台和 JEI 的锁定配方说明都用 `JournalDraw.wrap` 换行：句号、逗号和后引号不会单独落到下一行的开头，而是挂在上一行末尾；前引号和前括号也不会留在行末，会跟着后面的字换到下一行。全图由 `KnowledgeGraphModel`
在快照或历史筛选变化时按依赖层级排列；遇到闭环时在稳定节点断开排布依赖、保留实际回边，时间复杂度为 O(V+E)
，不做力导向迭代。缩放和平移只改变相机，屏幕外节点和边不提交绘制。联络浮纸仍用 `JournalRelation` 展开单次共同输入。

控件数量不随档案条数增长。按钮采用现有九宫格框，避免每个按钮逐块铺 4 像素纹理。界面状态变化时重组少量控件，绘制循环不重建整棵界面或执行
Codec。

知识状态仍由压缩 128 KiB 分片快照原子安装；操作回复只传结果与候选。数据模型与事务规则见[状态和 API](state-and-api.md)。

## 像素贴图资产与生成脚本

知识札记、新版研究档案、实验台与观察界面的全部 17 张专属像素贴图均存放在
`src/main/resources/assets/frostedresearch/textures/gui/journal/`，由纯标准库 Python 脚本 [
`Scripts/gen_journal_ui_textures.py`](../../Scripts/gen_journal_ui_textures.py) 确定性生成（无需 Pillow
依赖），贴图尺寸与九宫格切边合约由脚本头部表格和 [
`JournalIcons`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/ui/JournalIcons.java) 共同维护：

- 结构底板：`cover.png`（64×64 深胡桃皮面与黄铜包角）、`page.png`（48×48 棉麻暖纸）、`page_card.png` / `page_recess.png`（32×32
  卡片与凹槽）、`spine.png`（24×32 线装书脊阴影）、`blueprint.png`（64×64 普鲁士蓝制图底板）、`desk_strip.png`（48×32 橡木推演条）。
- 交互控件：`tab_top.png`（96×24 四态顶部书签与可染色丝带）、`btn_primary.png` / `btn_paper.png` / `btn_danger.png`（72×20
  三态按钮）、`stamp_rect.png`（32×16 双框档案印章）、`bar.png`（16×16 进度槽与光泽填充条）、`slot.png`（24×24 黄铜角标本框）、
  `pins.png`（32×8 四色图钉）。
- 定制徽章与微图标：`emblems.png`（128×32 共 16 枚 16×16
  专属像素图标：观察放大镜、想法灯泡、成果卷轴、研究册、随想弯月、联络链环、抄录鹅毛笔、绘图三角尺、发现/设计/施工/工艺/原型五类成果、锁、烧瓶、研究所）与
  `mini_icons.png`（96×12 共 8 枚 12×12 工具微图标）。

修改视觉细节时直接编辑 `Scripts/gen_journal_ui_textures.py` 并重新运行即可覆盖生成，无需手工逐像素修图。

M3-A实物任务：成功样可直接留在背包/快捷栏，在研究详情选择sample任务并提交；工具页检视物槽仍可用，不需检视或学习。服务端优先桌面合格样，再扫描36格主背包/快捷栏，只扣一件本队本次任务的样品；重复提交不继续扣物。
服务器按当前开放 run、任务、队伍、实验与物品核对；重复操作不再扣除，之后正常点击完成研究。设备制作与样品绑定见[小炉与实物提交](trial-kilns-and-samples.md)。

## 旧研究接替入口（M3-B）

以下只在创造模式的研究目录里看得到。旧研究列表中的接替项带 ↗ 标记；详情替换为接替说明及「去看新的」按钮，不再展示可继续的旧投点/线索操作。
点击后仅能打开已由服务端披露的新项目；未发现时给出检视材料、入档和沿想法查找的引导，不能靠旧入口显示隐藏要求。
新项目的旧完成回执显示“旧研究承接完成”，无需重复开始；已有 open run 的服务端记录保留但不再要求完成。
新知识快照安装后会刷新旧研究父项、列表与详情缓存。服务端语义见 [状态与 API](state-and-api.md#旧研究承接与完成等价查询m3-b)。

## 小游戏的角落便签

绘图台切到小游戏时，桌面左上角的纸上写研究标题和一段玩法说明（`DrawDeskLayer.CornerNote`）。这张纸只放得下 4 行，每行 108 像素，约 10 个汉字或 20 个英文字母。新写或改写 `statusKey()` 用到的文字时，中英文都要数一数行数，写不下的部分会画到纸外。

## 有序阶段与风道（M4）

研究页显示当前阶段目标/方法、所选任务的可选标志和历史结论；未来变体条件与任务不发送给客户端。
就绪后手动进入下一阶段，最后阶段改为完成研究；旧平铺项目继续原操作，不增加额外推进。
临时原型配方开放后提示持续到本次研究结束；完成而成果留在来件时需正常学习正式成果。

风道切换至绘图台小游戏盘面，使用28×28固定网格（112×112画布）和左键拖动挖砂砖；3格宽笔刷沿线补点。入口旁留有一小段空腔，从那里继续凿开砂砖。冷空气在空腔中游走，经过炭床后转暖并升向炉顶。服务端先判定冷空气是否从非入口边界漏出；漏风则失败、暂停并标记红色漏口，即使另有路径经过炭床也失败。只有无冷风漏口后，入口经炭床到顶部出口才通关。炭床未通风前阴燃闪烁；重置无消耗且不设评分或时限。
客户端挖掘及重置操作由服务端处理，旧旋转消息不再生效。持久化格式3记录已挖砂砖、通关和失败状态；读取格式2时保留已挖格，旧已完成任务不回退。关闭重开延续盘面。本轮新增的漏气优先判定及失败反馈尚未由既有验证覆盖。
原型放在真实风箱出风侧，供气后转成普通鼓风口；同队任意当前成员原地观察即可验证，不需先造冶铁炉。

## M5 控温炉

独立的 `controlled_furnace` 界面提供温度、倒计时与六个样品格。停炉时服务器按 `controlled_firing` 配方在原格结算。见 [控温实验炉](controlled-furnace.md)。

## M6 多份进行中记录

显式merge保留多份同项目研究时，研究页仅在多份可推进记录下显示左右选择，附记录序号、当前阶段和任务进度；本地按项目保留选择，操作携带已有run UUID。默认顺序与服务端/设备均为创建时间+UUID。真实完成且全部成果有效已学时，页面优先完成，备用进度以说明保留、停止任务和临时授权；遗忘后恢复。确认放弃仅影响当前选择。实验台多目标说明也包含记录/阶段。规则与存档边界见[状态/API](state-and-api.md)。


实验台 `ExperimentTableActionPacket` 的 START/STOP 核对点击时的 run/requirement与当前台面绑定；队友已切换目标时仅同步，不停止/启动另一份记录。备用目标已从候选列表暂停时，停止按钮仍发送台面实际绑定。控温实验炉的开始包携带本次输入的温度和时间。

联络棋盘由`DrawDeskScreen.receiveLinkReply`交给原`MainGamePanel`，`ClientResearchGame.bind`切换显示/操作上下文，复用同一套`CardButton`、`CardStatPanel`、`OrderWidget`和`HelpPanel`；不再有独立的札记棋盘组件。通过 `FHDrawingDeskOperationPacket` 的4/5/6操作发送重排、单格、配对；操作 0–2 服务演算。服务端仅在当前会话的真实棋盘完成后调用`KnowledgeService.link`，不会把联络胜局写入研究演算。取消后的迟到联络操作不会作用于旧棋盘。

## 灵感原料

档案的“想法”分类同时展示永久Idea与灵感，用类型副标题区分；灵感支持搜索、筛选、详情和放到桌面，不支持抄成知识笔记。底部“灵感”保留为本队材料列表快捷入口，与知识一起选择后联络。每种最多一份，投入后成功或失败都会消耗，未出结果取消归还。数字门槛未配置时不判断，详情见[inspiration](inspiration.md)。
