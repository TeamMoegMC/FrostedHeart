# 实验台离线运行与统一实验任务

- Time: `2026-12-06 17:49:11 -06:00`
- Authors: `项目所有者（yuesha-yc）：方向与取舍；Claude（Anthropic Opus 5.5）：调查与方案`
- Status: `completed`。步骤 1、2 已实现；步骤 3 由项目所有者取消（2026-12-06），见结果。2026-12-07 后续设计含多种三维实验的共用运行方式及标准泵送实例，已接入本地工作区，验收进度见下文。
- Scope: `frostedresearch` 实验台、实验桌与实验运行；城镇研究所的实验操作岗位；移除 `ExperimentWorkshop` 研究员委托；研究所与札记的实验任务清单。
- Related: [实验台现状](../docs/knowledge/experiment-table.md) · [实验台翻新与研究岗位](2026-11-30_23-44-06_experiment-table-renovation-research-posts.md) · [实验桌](2026-12-01_14-39-07_experiment-bench.md) · [统一研究实验委托](2026-12-06_23-29-00_unified-research-experiment-jobs.md)（本计划确认后由它标为 `superseded`） · [流体运输](../docs/knowledge/fluid-transport.md) · [研究所](../docs/town/town-model.md#24-研究所) · 提交 `c424c3444`

## 本轮实现进度

主台授权、定向器材施工、研究员岗位、队伍计时、装配、标准泵送和控温观察已接入。落点与操作说明见[实验台](../docs/knowledge/experiment-table.md#研究员布置实验空间)、[泵送](../docs/knowledge/fluid-transport.md#由研究员完成泵送)和[试烧](../docs/knowledge/controlled-furnace.md#实验台授权的试烧)。以下工程设计保留作验收依据。跨区块两端先后交付、异常停服的物资守恒与大规模性能数据分别验收。

## 多种三维实验共用的架构

2026-12-07，小怪核对远端与本地。主仓 `research-261108` 为 `20d3b52c3`，配套包 `codex/research-261108` 为 `1b5c463a7`。该版已有实验台选题、场地布置、研究员岗位、队伍时钟和知识验收。以下是接入它们的工程计划。

**玩家只需放下主实验台，选定已开放的本轮实验，在主台界面点一次「授权研究员完成本轮」。此时即可离开。** 研究员按班次领料、定向搭设、操作、取样并将本轮结果记入队伍档案。实验桌、泵和配套器材均可由研究员从库存安装。缺货显示具体物品和数量，货到后接着做。授权止于所选任务的这一批，下一批仍由玩家决定。按钮文案为拟定稿。

### 一次授权怎样完成实验

| 环节 | 共用逻辑和数据归属 |
|---|---|
| 选定实验 | 玩家在主台选定 `run/requirement` 并授权。`ResearchStages` 决定哪些阶段和变体开放，研究员只执行已选的本轮任务。研究员按任务取用城镇库存。缺料时记录具体缺项，补料后继续同一批。 |
| 生成三维布置 | 在已有 `space.site` 内，以实验台和朝向为基准描述少量有用途的格子。每格给出局部 `(x,y,z)`、器材、朝向和用途，例如试样位、接收端或传动轴。坐标和面一起旋转，保留高度差。同一整机原型可占一格，轴、箱或其他工位可占相邻格。复用合适的原物，计划生成时及实际放置前分别验占地和朝向。实验设备只往授权布局的空气格放置。 |
| 领料、搭设并启动 | `ExperimentSitePlan` 把布置展开成现有 `Unit` 列表。扩展已有定点放置单元来携带所需朝向，`ExperimentPreparations` 继续处理班次、库存、退料和落地。保存本次授权，准备达到该操作的开工条件后自动转入同一张台的 `ExperimentRun`。转移以同一次布置身份去重，避免完成通知或重载再次开工。 |
| 操作、交接与验收 | `ExperimentRunClock` 给有岗研究员结算有效工时。运行记录保存本轮任务、批次、当前步骤、操作方、暂停原因及待交割结果。每个设备操作仅保存本轮所需的专有数据。手动动作和研究员作业共用任务与设备判据，同刻只有一方能写进度。接手时延续实物、工时余数及样品身份。现有 `KnowledgeService` 和阶段系统接收对应的报告、观察或样品，决定阶段推进与共享发现。 |
| 呈现 | 区块加载时，原型方块、实验桌及站位表现当前步骤，玩家能看见器材摆在哪里、样品放在哪、哪一端在工作。转动、烧制等效果继续用设备自身的表现。卸载后只保存这批占用的器材、材料和事实，重新加载时按批次核对身份并落实结果。 |

**工时与离线资格属于具体操作。** 研究员托管消耗上工时间。手动泵送凭真实输水计量。手动烧制则仍需燃料与物理受热时间。离线能推演到哪一步，由该步所需证据决定。玩家首次授权时趁场地加载确认位置、可用布局和真实库存来源。对可由自有台架复现的步骤，设计目标是允许在实物领用、位置占用及剩余输入可确定时继续离线布置、作业及结算，世界方块在自然加载时落地。若领料尚未成功就卸载，先等库存；若需要实测风力或外部机器实际响应，则保留步骤，现场自然加载且得到有效读数后自行继续。强制加载票据的目标增量为零。离线安装前预留与交割、外部拆改和跨存档恢复仍需工程验证。

同一场地可以先安装器材、再操作、取样或更换损坏部件，最后复测。步骤引用有名字的布置位置和当前研究任务。开始时检查本阶段需要的实物和连接，操作中累计工时与设备证据，验收时把结果交给现有 `ResearchStages` 选择下一阶段。后一步复用仍合格的原位器材，只补它新需要的格子。观察与研究解锁继续沿用已有任务类型。每步实际消耗、返还或生成的物品按当次批次记一次，两名操作者看到同一份记录。已有阶段与配方足够表达的实验直接沿用它们。

### 从主台点击到入档的代码路径与验收约定

| 接点 | 本轮要改的行为 |
|---|---|
| `ExperimentTableViewPresenter` / `ExperimentTableScreen` → `ExperimentTableActionPacket.apply` | 用现有 `PREPARE` 动作表达「授权研究员完成本轮」。选中有效需求即可授权，包括场地未建、缺料和测量任务。复用菜单、距离、队伍及所选任务校验。`START` 保留为手动入口。菜单附带服务端本次选题的批次标识，首次授权后记入队伍数据，再回显状态。重复发包或另一位队友点击只返回同批进度。结束后重做同任务须使用新的批次标识，迟到的旧包不能开第二轮。 |
| `ExperimentPreparations.request` → `ExperimentSitePlan.plan` | 授权当场固定主台身份、朝向、场地方框、相对器材位和可复用的现有器材。已满足布局、物料和开工输入的批次直接进入作业。当前 `units().isEmpty()` 返回 `prepare.nothing`，实现时须区分「全部就绪」与「仍有 `Plan.manual` 缺项」。空间有障碍时记录对应格，待其恢复再验。已有泵按选定布局坐标和端口匹配，多台候选沿用已绑定者，或按固定布局顺序选合格且空闲的一套。 |
| `ExperimentPreparations.work/step` → 队伍库存 | `take` 可能只领到部分数量。按单元保存实领数，下一次只取差额，必需单元满足后才完成。补货或现有错峰检查可唤醒同批。仓库和岗位暂不可用时保留授权与原因。研究员只使用库存中的实物。玩家授权时场地有未加载的部分，先保存意图，待自然加载完成首次勘查后自动续作。 |
| `ExperimentPreparations.conclude` → `TeamExperimentData` → `ExperimentRunClock` | 把本次选题、授权采用的同一个 `session` 传给运行。旧布置存档缺少本轮授权时仍按原意完成布置。就绪时在同一服务端线程、同一次队伍组件更新内，把待落地物、占用和操作初值移入 `ExperimentRun`，撤掉布置记录并切换两个 `ACTIVE` 索引，再发状态通知。沿用两个已有阶段，只让其中一个持有这批物资和计时权。重入先按 `tableId/session` 查已有运行。自动转入使用队伍、台坐标、定义和已验数据。现有 `start(player)` 会生成新 UUID、停止布置并在测量任务上提前返回，须让可共用的开工部分接受原 `session`，手动入口继续负责玩家反馈。 |
| `ExperimentRunClock.step` → 设备判据 → `KnowledgeService` | 普通装配照常用 `duration`。设备实验按已有操作类型调用水量或热时计算，托管时取定义的岗位需求，未配置人数的托管操作沿用 `ExperimentPreparations.HANDS`（1 人），按有效上工刻推进。普通手动开工保留原有岗位规则。泵用 `recordPumpDelivery` 提交同批报告。控温炉从 `start/tick/stop` 提取现场和托管共用的燃料、受热和产物计算，沿用 `recordTrialBatch` 对同一炉连续两批样品的比较，单次烧出产物与掌握控温知识分别验收。服务端用队伍上下文归档，发一次通知。场地自然加载后按 `session` 放置器材、写入容器、释放锁。 |

**从空场地授权后立即卸载。** 使用授权时已勘查的目标格、固定朝向、原位器材和占用范围。研究员有料有班时按单元完成逻辑施工。只要受控台架的必需单元均已备齐、连接成立、输入和容量已锁，就能转入运行。世界中的方块可以在入档后才出现。`pending` 在现有实现中意味着等待 `land`，不能原样用作开工门槛。需读第三方设备响应、自然风等现场证据的步骤持久化等待原因，自然加载后自动采样续作。加载现场若被外人改动，仅复查相冲突的格子。玩家移走障碍后续作，绝不覆盖其他建筑。对已经归档的受控批次，冲突只影响实物落地，不再发知识。

**材料只认一处。** ① 待用材料扣库前属于仓库，实领后属于施工单的 `Pending(unit, ItemStack)`。② 已消耗材料属于该操作的消耗记录，不能随取消退回。③ 待放置的器材和产物在交接时随 `session` 移给运行，成功落地后由世界方块、液箱或实验桌持有。④ 应归还的余料先走 `ExperimentSiteSupply.give`，仓库放不下的余数只入 `TeamExperimentData.addReturn` 一次。卸载、换班和换手都不会重新领料。已放在世界的器材留在原位，下次开工重新检查；丢失的泵按缺件重新从库存领取。

**取消、换手和拆台。** 玩家接手须等其要操作的器材实际落地并完成本段交割，之前研究员继续持有该批。具备接手条件时先结清该刻的工时和实物，再切换操作方；交还沿用同一 `session`。明确取消、改选或拆掉主台，停止新增工时，结清实物，对未完成批次释放岗位和占用。待交割只占其涉及的格，最后一笔交割结束再移除记录。重载时以队伍中的布置、运行或待交割记录刷新方块显示；同坐标重放的台须核对 `tableId`。

### 哪些实验只写数据，哪些要接设备

| 实验例子 | 布置与可复用操作 | 这一批以什么为准 |
|---|---|---|
| 石磨、搅拌机装配 | 桌位、材料、工具、时长、成品用现有普通装配定义 | 真正占用的材料、可归还工具和一次成品结算。新增同类项目只需内容配置。 |
| 泵送给水 | 源箱在泵背面、接收箱在正面、曲柄接侧轴。布局旋转后仍须接通相同端口 | 复用现场实收量和 `recordPumpDelivery`。标准双箱场景可按已预留水量、容量及有效工时等效结算。明细见下一节。 |
| 耐火砖和焦炉试样 | 同一控温炉，换试样、燃料和烧制配方。连续两批用既有阶段、任务或批次比较规则衔接 | 复用控温炉的配方匹配、实际有效热时、燃料用尽提前停炉、停炉产物与样品判据。由现场和受控运行调用同一结算逻辑，工时不能直接换合格样品。两条研究应只换数据。 |
| 风力原型试转 | 风轮下方连接传动轴，故障后修理，再次试转。复用已有阶段变体决定是否需要首轮故障 | `VawtTrials` 检查转速和输出轴的实际动力来源。待自然风或外部网络实测的步骤可自动暂停和恢复；自有受控等效试验须另证其满足同一判据。 |

布局按**任务定义**共用。测量规则按**操作种类**共用。项目名、方块类别 ID、型号和客户端模型各有自己的用途。内容层引用现有配方、材料和阶段，按需指定布局与有类型的操作参数。仅当有新物理判据时才新增相应的操作实现。公共运行层只需把本次有效工时交给选定操作，并接回进度、等待原因或实际结果。用现有任务类型、Codec 和普通 Java 方法实现这一处分派即可。专有数据跟随该操作，例如水量属于泵送，受热时长与试样属于烧制。普通装配沿用现有存档字段。共享定义只解析一次，活跃批次才分配运行状态。

**通用性验收。** 第一批同时跑泵送和控温试烧，验证两类实验共用同一个布置、运行、交接与恢复入口。旋转台架、上下错层、材料不足、玩家换手、工作中卸载与跨进程恢复都要检查。再新增一个使用不同试样、温区和时长的烧制项目，仅改内容配置便能跑通。检视变更时，公共时钟、网络动作、实验台菜单与队伍存档封装无需为这个新项目添加分支。加载现场与离线受控台架使用相同输入应得到相同的物资和证据。计量或试样无效时研究按既有阶段规则保留失败或重试结果。

现有复用入口见[布置单元](../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentSitePlan.java)、[实验时钟](../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentRunClock.java)、[控温停炉结算](../src/main/java/com/teammoeg/frostedresearch/knowledge/furnace/ControlledFurnaceBlockEntity.java)、[风力实测](../src/main/java/com/teammoeg/frostedheart/content/utility/vawt/VawtTrials.java)。

### 编码顺序与现有接口的限制（2026-12-07，待实现）

两个分支已用 `git ls-remote` 重新核对。本节所读 Java、测试入口及整合包三个项目文件均与上列提交一致。按下列顺序实现，各步复用同一条从主台发起的 GameTest 场景。

**1. 把主台选题和队伍批次接起来。** `ExperimentTableScreen.reloadOptions()` 只列 `requirement.experiment()`。`prepareAction()` 在场地齐全、无 `site` 或暂缺研究员时禁用按钮。将「可授权」的判定集中在服务端，按当前开放任务及其可用操作生成菜单快照，客户端据此显示按钮。场地和库存检查产生的是本批的等待原因。给手动开工、接手、交还和取消传回同一快照里的 `tableId`、预期 `session` 和操作方版本。`SELECT` 换题时生成一次候选 `session` 并同步，获准时把它移入队伍布置记录。结批、明确取消或重新选题时替换候选号。读档后仍用已有批号。两人同时点击时服务端先处理的一次生效，另一次刷新同批状态。该设计只扩展现有包及界面按钮，按动作读取所需字段。

**2. 先留器材位置，再算通用施工。** `ExperimentSitePlan.plan()` 当前先分实验桌，再把数量型 `space.blocks` 填进角落。给有固定器材的任务加一个可选 `apparatus` 定义，放进 `ProjectRequirement.Extras` 已有的 Codec 分组。它包含一份有序的 `placements`（角色、相对格、方向、所领物品及要得到的方块状态）和该任务的设备操作参数。解析配方和方块状态时用已有注册表与属性，结果随定义重载更新。只为本次授权解析绝对坐标。把器材格在 `freeCells` 之前加入 `reserved`，把正确的原位器材计为已备；地板、墙和门仍走原有施工单元。`Unit` 已有 `pos/facing/index`，器材单元用 `index` 指向本次固定的布局项。`BLOCK` 的通用匹配只看方块默认状态，定向器材放置时必须比对实际目标状态。等待区块时使用已有 `siteLoaded()` 的有界检查。加载中执行放置前再核格子、实体碰撞和占用，成功才消费实物。

以主台为 `(0,0,0)`，下列是可直接写入测试的 5×5 台架，坐标顺序为 `(x,y,z)`。基准出水方向向东，基准门在主台南侧，门内 `(0,0,2)` 留作通道。以授权时选定的门向旋转整组位置和面。封闭房间里沿用原门时检查门内通道、曲柄支撑面和操作站位。

| 角色 | 相对坐标 | 拿什么、验什么 |
|---|---|---|
| 泵 | `(0,0,-1)` | 领 `frostedresearch:prototype_pump`。放 `FLUID_PROTOTYPE`，设 `PrototypeTuyereBlock.PUMP=true`、`FACING=EAST`。同一方块的默认被动模式不能算一台泵。 |
| 源箱、接收箱 | `(-1,0,-1)`、`(1,0,-1)` | 两只 `EXPERIMENT_TANK` 分别在泵背面与正面。绑定可用的原箱水量和容积。缺水时从库存领实物水桶。源箱已有半桶时，若本批还需一桶且接收容量足够，先锁定一只实领满桶，用原有 500 mB 作业；源箱清空后倒入整桶，归还空桶，继续泵送剩余 500 mB。最终源箱留有 500 mB。补水不计送达量。 |
| 手摇曲柄 | `(0,0,-2)` | 领 `create:hand_crank`，曲柄 `FACING=NORTH`。轴侧用 `PrototypeTuyereBlock.shaft(state)` 推导。旋转四向后都复查 `hasShaftTowards` 及传动，与 `PumpGameTests.sideCrankPowersTheRealPump` 的接法一致。 |

数据作者只需填一个操作所缺的参数。泵送的目标和速率由 `measurement` 持有，`apparatus.placements` 只描述布局。例如下面是**拟定的单个布局项**，`offset` 是相对主台的方块坐标，`state` 是基准朝向的方块及原生状态属性。曲柄和两只箱用同一结构。冷启动、数据重载只解析定义，玩家授权时才生成 `Unit`。同一布局下新增烧制项目只换配方与样品条件。

```json
{"role":"pump","offset":[0,0,-1],"item":"frostedresearch:prototype_pump","state":{"Name":"frostedresearch:fluid_prototype","Properties":{"pump":"true","facing":"east"}}}
```

烧制操作的参数引用现有控温配方、样品位和燃料位，指定设定温度（°C）及停炉时间（有效受热刻）。现场 UI 的秒数在现有入口转换，离线操作内部以刻计。领料时用配方的输入匹配实领试样，验收时使用实际停炉产物。新项目可沿用同一操作，换配方、温度、时长与观察条件。

`ExperimentTableIndex.occupying()` 当前只检查 `entry.started()`。把已授权且预留成功的布置也纳入占用，预览与单纯选题继续可重叠。授权时检查同维度跨队批次，复用已有索引。普通台架用方框互斥，跨出方框的施工单元按实际写入位置检查，例如相邻场地共用外墙。回写中的旧批只占它尚有实物要交付的格子。等待资源的批次在获得场地前不扣材料。两台同时授权抢同一格要在测试中只产生一份占用。

**3. 明确施工转运行的写入顺序。** 在 `TeamExperimentData` 增加一个包可见方法供现有两个阶段交接。只有 `preparations[key]` 仍是预期批次、`runs[key]` 为空时，才移动实领库存、槽位与设备初态，更新两张表并调用一次 `changed()`。同批已在 `runs` 时返回已有结果，其他批次占用时保留当前实物并显示冲突。随后撤施工活动项、登记运行活动项、发布一次岗位状态。`ExperimentRunClock.begin/end` 目前同时修改队伍表和活动索引，实施时把登记索引的短操作拆出来复用。`KnowledgeRuntime` 每刻先推进运行、再推进布置，转入运行的第一段从交接时刻起计。仓库部分给料只推进已满足数量，`work()` 当前无条件 `cursor++` 和 `conclude()` 的直接删除只能用在已经满足结束条件的路径。

**4. 把旧主台重新接回离线批次。** `ExperimentTableBlockEntity.resume()` 当前在 `!started()` 时执行 `ExperimentRunClock.end(team,key())`，而 `owns()` 要求本地 `started()`。玩家点击后立即卸载，主台 NBT 可以停留在布置，队伍数据却已是运行或已入档。恢复时先读取队伍批次，核对 `tableId`、任务和授权身份。同一台同批即采用队伍阶段，回填方块的 `session`、桌位和显示。若方块只存了选题、批号尚未写入区块，以持久的 `tableId`、台坐标和队伍中的唯一活动批次恢复。新放的台沿用自己的新 `tableId`。`ExperimentBenchBlockEntity.liveLock()` 有可能比主台先运行，校验桌锁时优先认同批队伍记录里的桌位，等主台同步后再允许取放。先处理 `outcome` 及待交付物，再检查任务是否还开放。只在队伍数据已就绪且确实无对应授权批次时清旧显示。`adopt()` 只从可重建的旧普通计时存档恢复。换台按旧批清理，等待加载与明确拆除分开。首刻 `needsResume` 和原有每 20 刻复核共用一个恢复判定，以覆盖区块取消卸载时没有第二次 `onLoad()` 的情形。

**5. 让每类证据走正确的验收方法。**

| 情形 | 实施要点与断言 |
|---|---|
| 泵送 | 当前测量要求 `count=1`、`duration=0`、桌面输入和产物为空。定向器材和水桶属于台架供料。`ExperimentRunClock.step()` 在普通加进度和 `progress >= duration` 前分派测量，否则第一步就会尝试按零时长结算。最后一次实际水量和托管结算进入同一提交方法。`recordPumpDelivery` 按任务查已有报告，其 `ALREADY_OWNED` 要再比 `pumpReports().get(task).batch()`。同批继续交割，别批只结清实物。`PrototypePumpBlockEntity.submit()` 当前调用后立即 `clearTrial`，应先确认服务端已接收报告或已有对应结果。 |
| 控温炉 | `Firing.matches` 的下界是严格 `elapsed > duration`，上界是 `durationMax == 0` 或 `elapsed <= durationMax`。用正式包 `fired_coke_sample.json` 和 `overfired_coke_sample.json` 做边界夹具。在适温下用煤烧 1800、1801、3600、3601 刻，应依次得到原煤、合格样品、合格样品、过烧样品。复用开炉时按配方 ID 排序后的候选，按燃料耗尽、定时停炉或本段结束切分计算。玩家接手时按现场炉的规则消耗余火。研究员在岗时按工时推进托管炉。下班后，炉子所在区块加载时已有燃料继续燃烧，卸载时保留进度。到设定时长或燃料耗尽时停止加热，待研究员上班验收。超烧如实生成超烧样品。控温知识的连续两批比较另需同输入和温度、时长不同且输出不同，不能用一次合格烧成代替。 |
| 正式包的烧制观察 | `refractory_brick/observe_fired_brick`、`coke_oven/observe_fired_charcoal` 与 `observe_fired_coke` 是 `OBSERVATION`。给这些明确的工艺观察配置 `apparatus`，允许该类任务声明 `space`，保留现有观察条件与手动取样。把主台、布置、时钟使用的目标查询收敛到一个方法，取开放的 `EXPERIMENT` 或带台架、未满足的 `OBSERVATION`；现有 `validate` 将 `space` 的检查放在 `case EXPERIMENT`，给带台架的观察也调用同一个 `validate(space, errors)`。沿用观察任务的次数与进度语义，在札记快照和 `reloadOptions()` 用台架能力决定可选项。提取 `ItemRetrieval.sample` 的实物取样部分，按实际产物与已知字段生成证据，用 `Observation.Source` 的可选操作者字段记录托管来源。复用 `observeResearchTarget` 的条件匹配与 `team_current_run` 绑定核对，研究员按选定 `run/task` 提交，最后调用 `recordObservationTask`。需要现场环境的字段保留未知，待自然加载采样。以合格、超烧、别队样品分别测试。正式包的其他观察仍按各自定义开放。 |

**6. 控制每刻执行和存盘的增量。** 两个现有入口每刻遍历各自的活动表。`ExperimentTableIndex.ActiveTables` 仅在成员增删或所有者变更后的首次遍历重建只读快照，空表直接返回。带 `pending` 的布置会查询其相关区块。设备的离线步进只访问当前批次确定数量的槽、液箱和计时字段；仅授权、恢复落地和现场证据变化需要访问场地。以暂停原因、库存、进度和待交割量的实际变化驱动 `changed()/publish()/mirror()`。时钟基准使用内存中的上次检查时间，恢复时从本刻建立新基准。运行中只在实际改变时标脏；20 刻刷新的是显示频率。待交割记录从计算有效工时的分支排除，由现有检查有界尝试落地。批次较多时 `LAND_PER_TICK=8` 是单批上限，压测须记录同刻所有批次的总落地数。

执行成本可按活动布置数 P、运行数 R、待落地台架数 L 解释。两张活动表稳定时每刻遍历 O(P+R)，成员变更后另付一次对应表的快照重建成本，另有 L 份待落地布置的区块存在性检查，成本为这些列表长度之和。仅有活动泵做常数次容积与工时计算。控温炉只在点燃、切换燃料、停炉和取样边界处理槽位，停炉匹配成本取决于开炉时该炉命中的候选配方数。增加项目定义产生解析和常驻定义成本，只有实际开工的批次才分配施工和设备运行状态。

长窗口性能验收按以下口径进行。快速实测入口与范围见 [GameTest 说明](../src/gametest/README.md#卸载实验室的服务端负载对照)。在同一提交基线上用相同布局、JDK、种子和岗位时段。分别测 `0/1/64` 个活跃批次，再固定 `1` 批只增加未使用的定义数。每组预热 1 分钟、记录 5 分钟、重复 3 次。在服务端进程用 JDK 17 `jcmd <pid> JFR.start settings=profile duration=300s filename=<文件>` 取分配和热点；用测试夹具分别计数活动项访问、有效步进、实际放置、强加载和新增同步。等待补货或停班的同一批连续检查应产生零次重复库存写入。离线受控作业的强制区块票据和离线设备 tick 增量都应为零。记录存档字节，比较服务器 tick 的 p50/p95 与三次基线的波动，再决定是否值得改调度。调度变化和玩法改造分开测。

## 标准泵送接入离线实验的工程约定

此节落实主实验台的一次授权。玩家可从仅有主台的空场地授权，也可授权使用已有合格台架。现场泵按接收端实收量验收。研究员可在已验收的标准台架上独立完成剩余水量，消耗有效上工时间。普通装配、场地布置和泵送各自有明确的完成条件。[现场玩法](../docs/knowledge/fluid-transport.md) · [场地布置计划](2026-12-06_20-27-09_experiment-site-preparation.md)

### 开工与交接

1. 玩家仍可直接在现场空手使用试验泵，用 Create 动力送水。泵每个有效刻最多送 `10 mB`，以接收端 `fill(EXECUTE)` 实际接受量计数，达到 `target_mb` 即可验收。玩家操作没有研究员工时门槛。
2. 在已选 `pump_delivery` 的实验台上开工时，按当前需求识别台架，可以从零开始，也可以接过该队同一研究、同一任务的现场批次。标准台架限实验范围内一套方向匹配的试验泵、侧轴曲柄和前后两只实验液箱。使用已有设施时核实相关格、设备身份、供液（含实领待注入的水桶）和接收余量。使用新搭台架时按已占用的布局与实领库存核实同样条件。多套可用台架按前述布局规则自动确定。材料或设备缺项由实验台显示。现有布置入口负责通用场地。`ExperimentSitePlan` 按数量摆放需求方块，方向、邻接和注水须在托管开工时实查。现成台架验收后可进入托管。只放主台时先走下述定向安装和供水工序。
3. 研究员接管后，玩家离场、队伍离线、区块卸载都沿用同一批次。玩家回到现场接手时，先结清已发生的研究员工时，把两箱恢复成当前实量，再交回实体泵。再次交还沿用原进度与不足 `1 mB` 的工时余数。普通水源和第三方流体容器仍支持玩家实测；研究员托管需要可锁定的标准液箱。

**只放主台的一键路线列入验收。** 在现有布置记录保存“布置后开工”意图。由布置计划为泵、曲柄和两箱生成有朝向的目标格，沿用领料、退料与加载落地入口，并提交实物水容器、归还空容器。全部就位时在服务端复用同一次台架验收，成功即开工，失败给出缺项。取消结束这份授权，手动接手则移交同一批。已验收实体台架与授权后立即卸载分别测试。后者按前述共用流程，在玩家授权时确认可用位置并保存布置，研究员随后按实际领用的器材和水继续施工。可预留的受控台架待工程实现后验证离线开工；第三方液箱的状态仍须等现场加载核实。

### 状态放在哪里

| 现有代码 | 本次扩展 |
|---|---|
| `ProjectRequirement.Measurement`、正式包 `fluid_transport.json` | 在 `measurement` 增加可选正整数 `researcher_ticks_per_bucket`，单位为每 `1,000 mB` 的有效游戏刻。缺省只提供现场操作。`duration` 仍属于普通计时实验。正式包的测量任务当前没有 `space`。启用托管时要同时配置 `space.site`（本项目沿用 `size=5, height=5`）、`space.researchers`（1 人）和每桶工时，满足 `ProjectRequirement.validate` 对岗位和场地的约束。台架预览、岗位分配和 `ExperimentRunClock.step` 应按操作模式取岗位需求，选择任务或切回手动时释放托管岗位。直接摇泵沿用设备入口。 |
| `ExperimentTableBlockEntity`、`TeamExperimentData`、`ExperimentRun` | 复用现有实验台、队伍、研究任务与 `session`。操作方和批次由运行层持有。泵送操作附带泵位置与朝向、交接时已送量与两箱基准量、研究员本段送量和工时余数。箱位随朝向推导。保留现场已有的 `batch`，首次绑定时建立与 `session` 的对应。普通实验读取旧存档时该可选状态为空。当前 `ExperimentRun.CODEC` 已用满 16 个构造参数。将 `progress/duration/sync_time` 和可选操作字段组成一个 `RecordCodecBuilder.mapCodec(...)`，用该组的 `forGetter` 并入外层，字段仍写在同一层。旧档缺少操作字段即按普通计时读取，用旧标签做解码、重编码往返测试。 |
| `ExperimentRunClock.step`、`ExperimentStaffing.status`、`ResearchPostPlanner` | 沿用已有活动实验台索引、20 刻错峰检查、待机、岗位与暂停判定。时钟按运行所选的操作推进。泵送操作在研究员模式按有效工时移水，玩家模式由真实泵更新。泵送进度以已送 mB 展示，单独给出研究员预计剩余工时。现有 `progress >= duration` 普通结算只用于普通实验。 |
| `PrototypePumpBlockEntity`、`ExperimentTankBlock.Entity`、`PendingResearchProofs` | 复用现场输水、泵与接收端的绑定和液箱的 `refreshAccess()`。托管时锁定设备和源、目标箱，阻止桶、管道和实体泵重复增减同一份水。液箱的现有 `getCapability` 及已取得的流体处理对象都须遵守占用状态。绑定只在交接、拆改或落地时核对，卸载期间没有设备扫描和区块票据。 |
| `KnowledgeService.recordPumpDelivery`、`ExperimentRunClock.conclude` | 两条操作路线都按同一 `run/requirement/batch` 提交一次泵送报告。纯现场保留 `field=true`，含研究员有效送水的批次保留这个事实并用 `field=false`。知识可先结算，实体箱等待重新加载后落地。完成、取消、拆台或管理员清理都先处理这份待交割水量，再释放对应位置。 |

### 工时和水量

设 `T` 为该批次锁定的每桶工时，`dt` 为本段实际有效的上工游戏刻数，`r` 为上次剩下的分子，初始为零。用 `long` 计算 `n = r + dt × 1000`，本段最多送 `floor(n / T) mB`，余数 `n % T` 留到下次。实际移水量还取决于源箱存量、接收箱剩余容量以及离目标还差多少。每送 `q mB`，源箱减少 `q`、接收箱增加 `q`、本批已送量增加 `q`。输入液量分别记作期初源箱水量、实领桶内水和本段已注入量，算源箱时用「期初 + 已注入 − 已送」。取消时未开封的水桶走退料，已注入的水随源箱交割。受阻时停止累计可用工时。缺水、满箱和无动力的手动现场都不能靠等待获得送达量。

`T = 1200` 是首轮平衡建议，按 20 TPS 计，完整一桶需 60 秒有效工时。玩家先实送 `400 mB`，研究员余量 `600 mB` 需 720 有效刻，即 36 秒。反过来，玩家在研究员送到 `400 mB` 时接手，现场实送余下 `600 mB` 即完成。显示进度可每 20 刻刷新。开工、换手及上下班边界按实际有效区间截断，尤其不能在刚交接后的第一次检查直接送满 20 刻的量。停班、停服和跳过的夜晚均不产生补发工时。

托管交接须在同一次服务端操作中确认批次并锁定两箱。以交接时的两份实际箱量、本段已从库存水桶注入量和本段累计送达量计算当前箱量，实体泵在托管期间停止该批次的传输。交接前若泵内已有缓存水，先让现场泵在有动力和容量时按原接收端实收量排空，再自动接管。设备仍有余水或接收端受阻时显示原因并保留现场进度。重新加载或取消时，按 `session` 和箱体身份把两箱写成应有的绝对量，重复加载同一结果不再加减。跨区块分别按批次确认两只原箱的落地。两端都确认后再开放外部读写，避免一侧刚被玩家取水，又被另一次加载写回旧量。新放在同一坐标的箱不能领取旧批次的水。载入中的拆改须即时暂停并保留已送量，允许从原批次恢复或取消。队伍存档与区块存档分别写盘，进程中断时的一致性须用下面的重启用例验证。

### 操作与存档的边界

| 时机 | 本轮状态和玩家能看到的结果 |
|---|---|
| 发起或重复点击 | 服务端串行核对队伍、`run/requirement`、实验台 `tableId/session`、场地占用和泵的 `batch`。先验证全部占用，再一起锁定。两个台争同一泵或两台泵共用一只箱，只允许一个批次开工。交接动作携带已有批次和预期模式／段序号。重复请求返回当前进度，历经一次来回交接后迟到的旧点击也只刷新状态。`PendingResearchProofs.put` 会替换旧绑定，调用前须检查冲突。 |
| 玩家交给研究员 | 锁两箱时记录各自与本段对应的标记。冻结实体泵计量并采信已有实际送达量，单桶任务预留余量所需的源水、补水容器和接收空间。正式包本批正好一桶。更大目标可重复同一装桶工序：接收箱满时占用一只实领空桶、装满退库，再继续；缺桶即暂停。源水、成品桶和接收箱共同守恒，只有泵的送达量推进目标。首版用当前一桶目标验收，多桶配置另用两桶夹具覆盖。接管前的直接灌水只改变箱内可用容量。手动路线的泵缓存暂时排不净时继续现场操作。验收资料齐全后可从零托管，已托管的批次能自行完成。 |
| 交还玩家再托管 | 交接动作在同一服务端刻先结至交接点，落地两箱后再改变写入方。现场由泵更新同一批次，有效送水完全沿用设备的取水与接收。换手往返至少保存本段序号、累计已送量、余数及“研究员曾完成有效送水”的标志。用户领取水后再次交还取新的箱量基准。已结束的旧段即使延迟到达也不能覆盖新段。 |
| 下班、待机或岗位变化 | 以游戏刻的半开区间 `[上次结算刻, 本次结算刻)` 算工时。上任、退岗、暂停、换手和昼夜跳时都是计时边界，按变化前的资格结清，再登记新边界。针对受影响的台在派岗 `ResearchPostPlanner.plan/setPaused` 前后按旧分配和新分配分别结清、接续，通过已有研究模块与城镇的岗位接点传入，只有分配实际变化时切段。手动交接和研究进入待机时也结清到该刻。`BehaviorSystem.isWorkTime(long)` 提供现成的时段判定，连续采样使用 `gameTime` 衡量真实经过刻数，`dayTime` 只判班次。睡眠跳时、时间冻结或命令改时需独立夹具，跳过的昼夜时长计为零工时。正常上下班按现有 `BehaviorSystem.isWorkTime` 的 `[2000,12500)` 截断。`ExperimentStaffing.status` 只给当前状态，不能据它反推上一个 20 刻窗口。实现时须覆盖派岗重算、暂停和研究待机变化。启动恢复以已存工时为准，重新采样游戏刻与岗位。 |
| 定义重载或项目结束 | 同一批次锁定 `target_mb` 与每桶工时。当前定义仍为同目标的 `pump_delivery` 才能提交报告。仅速率变化时新批次采用新值。目标、测量类型或任务失效时，旧批次停算、结清实际用水、结束并提示重新登记。普通研究待机保留批次，恢复后继续。 |
| 完成、取消或拆改 | 额度达到目标，先查 `ResearchHistory.pumpReports`。同批报告可继续交割，尚无报告则调用 `recordPumpDelivery` 一次并检查结果。另一批已结算或本轮失效时只交割实际水量。`field` 取决于本批是否实际采用过研究员送水，接手过但未送水不改变报告来源。主动取消未完成的测量保留已实际转移的水，结束该批，下一批重新计量。拆泵、改朝向或拆曲柄立即停止新增工时，保留现场解除绑定和结清的入口。 |

**结清必须能脱离原桌。** `ExperimentRunClock.clear` 和 `ExperimentTableBlockEntity.resetRun/adopt/applyOutcome` 目前都按普通实验处理。泵送进入待交割后保留队伍运行，台子拆除、管理员清理或某端先加载都走同一个交割入口。泵送的交割由运行记录和液箱加载驱动，普通台面的 `settle` 没有两箱水量。两端都结清后才释放最后的绑定并移除该记录。若报告已写入而本次仍待交割，优先按 `run/requirement/batch` 恢复交割，再走普通“需求已失效”的分支。普通台的 `adopt` 只能从桌面恢复计时字段，不能从客户端显示的毫桶数重建一批水。同位置的新主台显示旧批正在交割，待交割结束后可开新批。现场手动模式通过已有绑定定位批次，已托管过的批次由统一入口写报告，避免设备 `submit` 和时钟各发一次。

**液箱身份和幂等。** 已绑定的源、接收箱各自保存 `session`、本段序号和端口角色。对已加载且标记匹配的箱写本段应有的绝对水量，水量和“本段已应用”随同一箱体 NBT 保存。两个端口都确认后才解锁。`refreshAccess()` 只能失效能力引用，之前交给管道的 `IFluidHandler` 仍可能被调用，所以占用检查也要覆盖原对象的 `fill`、两种 `drain` 及模拟调用。原箱被玩家拆除时，先按批次结清该端并交给既有拆箱掉落规则，另一端照常交割。已确认被替换或毁坏的原箱按失去该箱内水处理并通知队伍。单纯卸载的端口继续等待自然加载，不能当作毁坏，也不能向替代箱补水。`PendingResearchProofs.removeRun` 清理研究证据时，液箱待交割仍以本批占用标记和队伍记录为准。

**展示。** 泵送的两个进度数使用 `delivered_mb / target_mb`。`progressAt` 和界面的秒数插值仅对普通计时有效。玩家摇泵显示已实收的水量，研究员模式另按剩余量与工时余数估算上工时间，停班时显示暂停原因。可复用现有菜单动作、团队通知和状态同步，以现有错峰刷新频率发布测量值。

**存档边界。** 正常停服与读档须恢复同一批次。队伍数据、知识档案和两个区块分别保存，单靠设置绝对水量和内存中的“两端已应用”不能保证突然断电时四处都已写盘。持久化验收须覆盖“队伍先存”“液箱先存”“报告已存、箱未存”以及“交割后玩家已取水”的顺序。若要求进程强杀后仍严格守恒，须在实现中给出持久化确认顺序和恢复证据。在此之前该项为开放门槛，沿用现有架构对异常停机的已知限制。[实验台存档边界](../docs/knowledge/experiment-table.md#开工后的计时)

### 实施与验收

1. 保留现有 `PumpGameTests` 的实际曲柄、真实液体和重复报告断言。先接入已布置的标准台架，走实验台现有动作与 `ExperimentRunClock`，完成一次研究员从零送满的流程。验收时计数实际新增活动记录、时钟入口、设备扫描和区块票据。每个运行只增加一份可选状态，托管步进只读该记录和既有岗位结果，不随项目定义数或已放置原型数扫描。
2. 用两条相反方向的交接验证玩家无额外等待。覆盖 `400 → 1000 mB` 的 720 有效刻、非整秒交接、频繁来回切换、空供液箱、满接收箱、玩家同时点击、自动管道和直接灌水。每次检查供液、接收、泵缓存、累计送达与报告数。测试配置使用非整除的每桶工时验证余数。
3. 用真实区块卸载、全队离线、停班后复工验证同一批次完成。分别在交接途中、已完成待落地和仅一只箱落地时用第二个服务端进程恢复，检查源箱与接收箱守恒、取消或更换箱不重复交付、同轮只入档一次。启动玩家现场路线、普通装配、研究员布置仍走各自现有回归。

4. 用实际菜单、命令和方块生命周期覆盖正常路径之外的三个用例。其一，取消或拆台恰好发生在两箱跨区块、仅一端已回写时。其二，手动最后一次送水、研究员接管与另一台抢占发生在同一刻。其三，定义重载或研究待机发生在两次时钟检查中间。逐项核对结果来源、绑定释放、暂停时长、扣水和取水，重复执行加载与旧操作后再次核对。

### 合入前可复查的通过条件

| 验什么 | 要实际看见的结果 |
|---|---|
| 主台连点、两个玩家同时授权、完成后迟到的结果包 | 同一 `session`，只扣一套器材，只发一份知识报告。下一次明确授权才产生新批。 |
| 只放主台即离开，补货时主台仍未加载 | 已勘查的受控场地自动装泵。补齐差额后继续，两个液箱共计 1,000 mB，源箱 0、接收箱 1,000。档案在离场期间结算。 |
| 接手、换班及非整秒操作 | 玩家实际送 400 mB 后交还，在建议参数下第 719 有效刻仍未达标，第 720 刻达到 1,000 mB。证据出现于首次满足后的结算检查。 |
| 场地先后加载与普通重启 | 覆盖桌先于主台、源先于接收、仅一端已落地、已取水后再次重载。两端水量之和、玩家已取水及已知损失守恒，材料有且仅有一个持有者。 |
| 只改烧制内容 | 第一项和第二项烧制在同一生产入口安装、运行、取样。用第二个数据包项目改变输入及温区，并断言公共时钟、协议和菜单的 Java 差异为零。 |

## 工程验证入口（JDK 17）

当前行为回归与双进程正常停服恢复使用不同目录。双进程两次启动共用同一世界，第二次保留第一次的存档。控温集成用 `-Pm5Tests` 配合 `frostedresearch_m5` 命名空间。以下 PowerShell 命令在主仓根目录执行。

```powershell
.\gradlew.bat runGameTestServer -Pm4CharcoalPitTests -Pm5Tests '-PgameTestNamespaces=frostedresearch_offline,frostedresearch_prepare,frostedresearch_pump,frostedresearch_m4_cp' '-PgameTestDirectory=build/experiment-baseline'
.\gradlew.bat runGameTestServer '-PgameTestNamespaces=frostedresearch_offline_restart' '-PteamTownPersistencePhase=seed' '-PgameTestDirectory=build/experiment-offline-restart'
.\gradlew.bat runGameTestServer -x cleanResearchGameTestWorld '-PgameTestNamespaces=frostedresearch_offline_restart' '-PteamTownPersistencePhase=read' '-PgameTestDirectory=build/experiment-offline-restart'
```

2026-12-07 四组基线共 32 项，31 项通过。随后用独立世界单跑 `frostedresearch_prepare`，9 项中 8 项通过。两次均以退出码 1 结束，同一条断言失败。`ExperimentSitePreparationGameTests.stoppingAnUnloadedPreparationGivesItsStockBack` 已通过退料和世界方块数量检查，失败在主台重新加载 30 刻后 `preparing()` 仍为真。接入自动开工前先核对取消后队伍记录、活动索引、方块 NBT 和首轮同步，原用例须恢复通过，同时验证旧取消消息不会重启已结束的批次。

本轮另在独立世界实际执行 `frostedresearch_offline_restart` 的 `seed` 和 `read`。两个进程各 2/2 通过、退出码均为 0。夹具验证现有普通运行与已领未放的布置在正常重启后恢复。实现时增加「主台仍存布置 → 队伍已运行」「主台仍存布置 → 队伍已入档」两个存点，回场、再次卸载重载并核对 `session`、实物与报告数。

新增闭环用例要从主台 `PREPARE` 入口发起，只放主台、仓库存料、研究员上班，授权后立即卸载。断言同一 `session` 自行搭设、计时、归档一次，自然加载后出现朝向正确的实物。另测已有场地零施工、部分领料后补货、换班、手动往返、拆台、已归档待落地。泵送与控温分别跑一遍，再只换试样配方重跑烧制。现有重启夹具只覆盖旧的计时和待落地布置，须扩充授权后未领料、布置转运行、已入档待落地三个存点再跑 `seed/read`。异常停机和性能数据分别按上文验证。

## 2026-12-06 原方案记录

以下至「结果」保留当时的目标、取舍和交付记录。实施后续三维实验请使用上文 2026-12-07 的一次授权流程。

### 原目标

实验只在真实的实验台上进行，研究所只提供研究员。世界交互和反馈集中在实验台、实验桌和场地上，延续[翻新计划](2026-11-30_23-44-06_experiment-table-renovation-research-posts.md)的原则：「实验必须以世界交互形式进行，除实验台外不应该有其他 UI」。在此之上满足项目所有者提出的三点：

1. 玩家开工后，实验按时间推进，不需要区块加载。开工前的摆放和检查仍要求区块加载。
2. 札记里开题后的全部实验任务列成一张清单，写明每项在哪张实验台、由谁在做。布置实验台、实验空间和所需物品是玩家的事，研究员只在玩家开工的实验上操作，不做自动化（见 D7）。
3. 除早期实验外，实验需要居民（研究员）才能进行。这由数据包逐条配置 `researchers` 实现，代码不设默认（见 D5）。

### 玩家看到的样子

1. 在札记开题后，研究所的清单里出现「组装动力锯 · 未安排」。
2. 玩家在实验室放好实验台和实验桌、摆上材料，在实验台选用这项任务并构建实验空间，方框变绿后开工。
3. 研究员上工时走进场地，台子上方显示「▶ 研究员 1/1 · 40%」；下班时显示「Ⅱ 下班 · 8:00 继续」。
4. 玩家离开去别处，札记和研究所里的进度照常走。
5. 完成时全队收到带坐标的完成消息。玩家回到实验室，桌上的材料已用掉、产物已放好，台子显示「✓ 离开期间已完成」。

## 现状核对

核对于 `research-261108` 的 `e77c3ae27`。

**两条执行路线。**

- 玩家路线：`ExperimentTableBlockEntity.tick` 每 `CHECK_INTERVAL`（20 刻）检查一次，`RUNNING` 时 `progress += 20`。`complete()` 结算知识、用掉实验桌上的材料、把产物放回桌上。
- 委托路线（`c424c3444`）：`ExperimentWorkshop`、`ExperimentWorkOrder`、`ExperimentConstructionReceipts`，由 `TownRuntimeManager` 驱动。
  - `planBench` 只修补地板和漏风：自动用圆石盖房、装橡木门、放实验桌。其余条件不满足就不接单。
  - `nextExperiment` 自动挑第一条未完成的非测量实验，玩家不能选。
  - `tickBench` 从仓库扣料，产物经 `refund` 退回仓库，实验桌上不放实物。
  - 两条路线靠 `ExperimentWorkshop.ownsRun` 等拦截互斥。

**区块依赖。** 方块实体不 tick 时进度不走。`onUnloaded` 调用 `forget()`，把实验台从内存中的 `ExperimentTableIndex` 移除，触发 `PostChanged` 撤掉研究员岗位，空间互斥也查不到它。[实验空间](../docs/knowledge/experiment-table.md#实验空间)一节已注明「对方所在区块没加载时查不到，此时不拦」。

**重叠 bug。** `ExperimentTableBlockEntity.occupancy()` 在 `ExperimentTableIndex` 里查不到对方时，再问 `ExperimentWorkshop.occupies`。命中时，它用本台的 `worldPosition` 填「与 x, y, z 的实验重叠」，占用框传空列表，预览画不出对方方框。玩家看到的就是和一张不存在的实验台重叠。

**分层。** 研究模块现在有 10 处直接引用 `com.teammoeg.frostedheart.content.town.ExperimentWorkshop`，`aab593381` 时为 0。原先研究模块只通过 `ExperimentStaffing.register` 的提供者接口读取城镇信息。

**研究员在岗不依赖区块。** `ResearchPostPlanner.status` 只读城镇数据和 `BehaviorSystem.isWorkTime(level)`。`ResearchPostPlanner.place` 对未加载的场地直接跳过。卸载后撤岗，只是因为岗位需求来自内存索引。

**实验桌与场地的卸载处理。** `ExperimentBenchBlockEntity` 的锁在实验台区块未加载时保留。`ExperimentBenches.find` 跳过未加载区块；`ExperimentSite.scan` 在方框有部分未加载时只给出 `site.unloaded`（基本项）。两者在运行中都会让实验暂停。

**天时检查。** `ExperimentSite.refreshWeather` 每次检查都刷新 `site.temperature`、`site.light`、`site.biome`、`site.altitude` 以及方块、生物计数。运行中任何一行不满足都会暂停（`ExperimentReport.Line.pauses()`）。

**正式包内容。** TWR 的 `kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/` 中，11 个项目共 14 条 `EXPERIMENT`：

- 13 条是 5×5×5 场地的计时实验；
- 1 条是测量：`fluid_transport` 的 `deliver_pumped_water`，类型 `pump_delivery`，目标 1,000 mB，在试验泵处开始。

没有一条写 `researchers`、`light`、`temperature` 或 `entities`。`mechanical_bellows` 和 `prospecting` 用到静态的 `blocks`。

**手动泵送不依赖委托。** `PrototypePumpBlockEntity.interact` 空手使用即登记测量，只额外排除了委托占用的工位（`ExperimentWorkshop.controlled`、`ownsRun`）。`PumpGameTests` 覆盖这条路线。

**队伍数据。** 组件经 `SpecialDataType` 注册（`FRSpecialDataTypes`）。实现了 `PersistentComponent` 的组件在变化时通知 `TeamDataHolder.invalidateComponent`，检查点只重新编码变化过的组件。服务端加载每个队伍时发出 `TeamLoadedEvent`，`KnowledgeRuntime.loaded` 已订阅。

## 决定

| 编号 | 内容 | 状态 |
|---|---|---|
| D1 | 唯一的执行者是绑定真实实验台的运行记录，只在玩家于实验台开工时产生。研究所只提供人手。 | 已讨论 |
| D2 | 开工后由服务端按时间推进进度，与区块是否加载无关。开工前仍须加载并通过完整检查。 | 项目所有者提出 |
| D3 | 开工后只有世界被改动（方块、生物、实验桌）才暂停。`site.light`、`site.temperature` 只在开工时检查。方框或实验桌所在区块未加载时，视为保持原样。 | 项目所有者确认（2026-12-06） |
| D4 | 离开期间到点：立即结算知识并通知全队。用掉材料、放产物等实验台下次加载时补做，补做前实验桌保持锁定。 | 项目所有者确认（2026-12-06） |
| D5 | 研究员需求不设默认：未写 `researchers` 即不需要研究员，与现在一致。研究模块可以脱离城镇单独运行，需要研究员的实验由数据包显式配置。 | 项目所有者决定（2026-12-06） |
| D6 | 移除整套研究员委托，包括自动盖房、仓库直扣直退、研究所委托卡片和接手 / 交还。 | 项目所有者确认（2026-12-06） |
| D7 | 不做研究员自动化：研究所不领取任务、不备料、不搭场地。布置实验台、实验空间和所需物品都是玩家的事，研究员只在玩家开工的实验上操作。 | 历史决定，先由[研究员布置实验空间](2026-12-06_20-27-09_experiment-site-preparation.md)扩展。2026-12-07 用户确认以主台一次授权覆盖整批，布置后自动开工。 |
| D8 | 初版只接受现场测量。 | 历史决定。2026-12-07 后续目标为玩家凭实收量、研究员凭受控台架和有效工时完成同一批。 |

## 设计

### 1. 职责划分

| 层 | 职责 | 落点 |
|---|---|---|
| 实验任务 | 已开题研究当前阶段里还没做够次数的 `EXPERIMENT` 需求。由知识状态推导，不另存。 | 札记快照 `KnowledgeJournalData.Run.requirements` 与 `Table` |
| 运行记录 | 一张实验台上已开工的一次实验：进度、暂停原因、结算结果。服务端计时的唯一依据。 | 新组件 `TeamExperimentData`；查询仍走 `ExperimentTableIndex` |
| 人手 | 研究员岗位的分配与在岗状态。 | `ResearchPostPlanner`、`ExperimentStaffing`，接口不变 |

实验台方块实体继续负责：选用与预览、开工检查、在场时的世界检查、落地结算、界面与世界内反馈。

### 2. 运行记录 `TeamExperimentData`

需要新建，因为现有两处都不合适：`ExperimentTableIndex` 是不落盘的静态表；知识状态 `KnowledgeState` 的修订号供多处缓存比对（例如 `PrototypePumpBlockEntity` 的 `knowledgeRevision`），不适合放每秒都在变的进度。新组件只负责持久化已开工的运行，实现 `PersistentComponent`，在 `FRSpecialDataTypes` 注册为 `frostedresearch:experiments`。

| 字段 | 说明 |
|---|---|
| `table` | 维度与坐标，作为记录的键 |
| `tableId` | 实验台身份。沿用 `ExperimentTableBlockEntity.workshopId()` 并改名为 `tableId()`；NBT 键 `pump_table_id` 改为 `table_id`，读取时兼容旧键 |
| `run`、`requirement`、`session` | 与实验台现有字段一致。`session` 同时是实验桌锁的编号 |
| `box` | 场地方框，用于空间互斥和研究员站位 |
| `progress` | 已计入的有效刻。`duration` 每次按当前定义读取 |
| `hold` | 实验台在场检查给出的暂停原因（世界被改动）；为空表示没有 |
| `status`、`reason` | 运行或暂停，以及暂停原因（世界、研究员、待机），供札记、研究所和实验台显示 |
| `outcome` | 为空；或 `SETTLE`（已计入，待用掉材料、放产物）；或 `RELEASE`（不计入，待解锁）。附带给实验台显示的消息 |
| `syncTime` | 记录进度时的游戏刻，供客户端推算，与 `ExperimentTableIndex.Entry.syncTime` 同义 |

记录只由实验台删除，时机是：落地结算完成、玩家停止或改选、拆台。计时器只写进度、原因和结果。

需要同时占用几张实验台的对照实验，本计划不做。以后给记录加字段是向后兼容的，现在不预留。

### 3. 计时 `ExperimentRunClock`

`KnowledgeRuntime.tick` 在服务端每刻末尾调用它，没有已开工的记录时立即返回。每条记录每 20 刻处理一次，按坐标哈希错开，与 `ExperimentTableBlockEntity.phase()` 相同。处理顺序如下：

1. 已有 `outcome`：跳过，等实验台落地。
2. 当前需求：`KnowledgeService.forTeam(...).experimentRequirement(run, requirement)` 为空（阶段已变、研究完成或放弃、定义重载后已不存在）时，设 `outcome = RELEASE`，消息为 `unavailable`，并用 `message.frostedresearch.experiment.cancelled` 通知全队。
3. 研究待机（`standby`）：暂停，原因为 `standby`。
4. `hold` 非空：暂停，原因取 `hold`。
5. 需要研究员，且 `ExperimentStaffing.status(team, level, table, need).working()` 为假：暂停，原因取状态（下班、人手不足、岗位暂停、没有研究所）。
6. 其余情况 `progress += 20`。达到时长时调用 `settleExperiment(run, requirement)`：
   - 计入：`SETTLE`，消息为 `completed`；失败试验的消息为 `review:` 加目标键。
   - 不计入：`RELEASE`。
   - 按现有规则通知全队（`message.frostedresearch.experiment.completed`，带坐标）。实验台已加载时立即让它落地。

其他规则：

- 只在状态、原因或结果变化时同步札记（`TeamResearchService.sync`），进度由客户端按 `syncTime` 推算，与现在一致。
- 计时以 `gameTime` 为准。服务器停机期间不计时；睡觉跳过的夜晚 `gameTime` 不推进，同样不计。研究员是否上工，每次按当时的 `dayTime` 判断，所以在场与不在场结果相同。

### 4. 实验台在场时

- 选用、预览、开工检查都不变。开工时照旧锁定实验桌，并写入记录。
- 运行中每 20 刻照常 `refresh()`，但不再自己累加进度，只把检查结果折算为记录的 `hold`：
  - 会暂停的行：`site.floor`、`site.openness`、封闭与漏风、房间上限、露天遮挡、`site.block`、`site.entity`，以及实验桌各行。
  - 不暂停的行：`site.light`、`site.temperature`（只在开工时查）；`site.unloaded`（未加载即保持原样）；研究员行（由计时器统一判断）；`site.biome`、`site.altitude`（本来就不会变）。
  - 实现方式：让 `Line.pauses()` 区分开工前后，或在 `ExperimentTableBlockEntity` 里过滤。
- 已锁定但所在区块未加载的实验桌，视为仍在且未变：`ExperimentBenches.hold` 保留这些用途，不换桌、不暂停。
- 进度和状态从记录读取，再按现有 `syncData` 的节奏同步给客户端。
- 加载后的第一次 tick 先落地 `outcome`，再做常规检查。方框跨区块时，如果有部分在实验台卸载期间被加载并改动（火烧、爆炸等），这次检查会发现并暂停，已计入的时间不回退。

### 5. 落地结算

把现在的 `complete()` 拆成两半：

- **计时器结算知识**：调用 `settleExperiment`，写入 `outcome`，通知全队。
- **实验台 `applyOutcome`**：
  - `SETTLE`：执行现有的 `settle()`（用掉材料、放产物；放不下就掉在台边并提示附近队友），`completed++`，播放音效和粒子。
  - `RELEASE`：只解锁。
  - 之后都执行 `resetRun()` 回到 `PREPARING`；需求已满足时 `clearTarget`；最后删除记录。

几种情况的表现：

- **在场完成**：计时器结算后立即调用 `applyOutcome`，体验与现在相同。
- **离开期间完成**：回来时桌上已是结果，台子上方显示一次「✓ 离开期间已完成」。
- **拆台**：先 `applyOutcome`（如果有待落地的结果），再按现有规则解锁并删除记录。

为什么材料一定还在：实验台卸载期间，实验桌锁一直保留。实验桌离实验台最多 7 格，玩家能碰到实验桌时，实验台所在区块早已进入模拟距离，会先完成落地。

### 6. 查询入口 `ExperimentTableIndex`

- 保留现有 API（`tables`、`table`、`posts`、`occupying`、`teams`、`PostChanged`），把已开工记录并进来：准备中的实验台仍随加载登记在内存里；已开工的来自 `TeamExperimentData`，卸载后不撤。
- 收到 `TeamLoadedEvent` 时装入该队的记录。服务器启动后，所有队伍的记录都在索引里。
- 空间互斥因此能查到未加载区块里的实验，补上上面提到的漏洞。去掉 `ExperimentWorkshop.occupies` 分支后，重叠提示只来自真实的实验台，坐标和紫框都是对方的。
- `posts(team)` 包含已开工且需要研究员的记录，所以 `ResearchPostPlanner`、`TownSettlement` 的清晨重排和研究所界面都不用改。区块卸载时研究员照常算在岗，只是不进场地走动。
- 札记的 `KnowledgeView.experimentTables` 也由此带上不在附近的实验台。

### 7. 边界情况

| 情形 | 处理 |
|---|---|
| 两张实验台同时做最后一次 | 先完成的计入；另一张 `RELEASE`，只解锁（现有规则） |
| 阶段推进、研究完成或放弃、定义重载 | 计时器发现需求失效后设为 `RELEASE` 并通知；回到现场时解锁 |
| 原位换了实验台 | 新台的 `tableId` 不符，旧记录作废；旧锁随 `holds()` 失效 |
| 旧存档里正在运行的实验台 | 加载时没有记录，就按实验台字段补建，进度沿用 |
| 找不到队伍数据 | 沿用现有的「保留，下次检查再看」 |
| 服务器重启 | 记录随队伍数据恢复，索引在 `TeamLoadedEvent` 时重建 |
| 世界被外部工具改动，实验台再也不会加载 | 记录会一直占着岗位。在 `KnowledgeCommands` 加一条管理命令，列出和清除队伍的运行记录 |

### 8. 实验任务清单（只读）

- **数据**：客户端已有 `KnowledgeJournalData.Run.requirements`（含 `count`、`done`、`satisfied`）和 `Table` 列表，可直接推导。缺字段时再补进 `KnowledgeView`。
- **每条显示**：项目、需求、还差几次、在哪张实验台、状态。状态分为：未安排 / 准备中（写明缺什么）/ 运行中（百分比、在岗研究员）/ 暂停（原因，例如下班、人手不足）。
- **研究所**：放委托卡片的那一页（现在同时列实验岗位和理论推导订单）里，委托卡片换成这张清单，实验岗位并入清单的条目；暂停 / 恢复岗位的功能保留。
- **札记**：加一个汇总视图，样式由项目所有者决定。
- 清单只读，实际操作都在实验台上进行。

### 9. 移除研究员委托

- **删除**：
  - `ExperimentWorkshop`、`ExperimentWorkOrder`、`ExperimentConstructionReceipts`；
  - `ExperimentCommissionPacket`，以及它在 `FHNetwork` 里的注册；
  - `ExperimentWorkshopGameTests`、`ExperimentWorkshopRestartGameTests`。
- **还原到委托之前**：
  - `TeamTownData`：去掉字段与 codec。旧存档里的 `experimentWorkshop` 键读取时忽略。
  - `TownRuntimeManager`。
  - `ResearchPostPlanner`：去掉工单岗位的两处。
  - `ResearchInstituteMenu` 与 `ResearchInstituteScreen`：去掉委托卡片。
  - `ExperimentTableMenu` 与 `ExperimentTableScreen`：去掉接手、交还。
  - `ExperimentTableBlock`：去掉登记。
  - `ExperimentTableBlockEntity`：去掉 `ownsRun` 拦截、`occupies` 分支和 `removed` 调用。
  - `ExperimentTankBlock`、`PrototypePumpBlockEntity`、`PrototypeTuyereBlock`、`LevelChunkMixin_ResearchProof`。
  - `TeamTownResourceHolder.visitItemStock`：只有 `ExperimentWorkshop` 在用，一并删除。
- **语言**：`gui.frostedresearch.commission.*` 这组键（中英文各 35 条），以及 `gui.frostedresearch.experiment.message.commission_running`。
- **保留**：
  - 试验泵、实验液箱、手动现场泵送，以及 `pump_start_at_device` 提示；
  - `c424c3444` 中与委托无关的部分：原型方块合并、控温炉、共享知识等。
- **存档**：委托只在开发分支出现过，不做迁移。要保留的测试存档，在删除前先结清。已经盖好的圆石房和实验桌留在世界里。

## 步骤

### 步骤 1：运行记录与离线计时

改动：设计第 2–7 节。

验收用新的 GameTest 命名空间 `frostedresearch_offline`。卸载区块沿用 `ExperimentWorkshopGameTests` 的做法：先用 `setChunkForced` 加载，再放开，并等到 `hasChunkAt` 为假。

1. 不需要研究员的实验：开工后让区块真正卸载。到点时知识已计入、记录为 `SETTLE`；重新加载后材料用掉、产物在桌上、记录删除。
2. 需要研究员的实验：上工时计时、下班暂停、人手不足暂停；区块卸载期间同样遵守。
3. 在场拆墙时暂停、补好后恢复；光照和温度变化不暂停；方框有部分未加载时不暂停。
4. 两张台子同时做最后一次：一张计入，另一张只解锁。
5. 离开期间研究在别处完成：回来只解锁，材料不动。
6. 空间互斥：另一张台子在未加载区块里运行时，本台的检查和预览给出对方的坐标和方框。
7. 原位换台：旧记录作废，旧锁失效。
8. 旧存档：运行中的实验台没有记录时补建，进度保留。
9. 重启：用第二个进程（`-x cleanResearchGameTestWorld`）核对运行中、待落地两种记录。

回归：

- `frostedresearch`：`ExperimentSiteGameTests`、`ExperimentBenchGameTests`；
- `frostedheart_institute`：`ResearchPostGameTests`；
- `frostedresearch_pump`：`PumpGameTests`；
- `frostedresearch_m6_devices`：`ExperimentBenchRunGameTests`，需 `-Pm5Tests`。

### 步骤 2：移除委托

改动：设计第 9 节。

验收：

- 源码中不再有 `ExperimentWorkshop`、`ExperimentWorkOrder`、`ExperimentConstructionReceipts`、`ExperimentCommissionPacket`。
- `grep -rn "com.teammoeg.frostedheart.content.town" src/main/java/com/teammoeg/frostedresearch` 没有结果。
- 带 `experimentWorkshop` 键的旧城镇数据能正常读取。
- 步骤 1 的回归全部通过。

### 步骤 3：实验任务清单

改动：设计第 8 节。

验收：用客户端实机（AgentBridge）截取研究所和札记的画面，覆盖未安排、准备中、离开后运行中、暂停、完成几种状态。

### 不在本计划内

- 正式包里哪些实验要加 `researchers`：之后直接调整数据包（D5）。
- 初版未包含泵送测量的离线结算。后续实现范围见上文标准泵送。
- 需要同时占用几张实验台的对照实验（设计第 2 节）。

## 文档影响

- `docs/knowledge/experiment-table.md`：
  - 「状态与运行」改写为开工后按时间推进、在场检查的范围、离开期间完成；
  - 删除「研究员委托工位」；
  - 「研究所的实验操作岗位」补充卸载后仍在岗。
- `docs/knowledge/fluid-transport.md`：删除「标准委托」。
- `docs/town/town-model.md` 第 24 节：删除委托一段，补充岗位来自持久记录。
- `docs/knowledge/README.md`：更新流体运输条目的描述。
- `src/gametest/README.md`：用新的回归入口替换「研究员委托与泵送回归」。
- 每一步完成后，在 `diary/` 写一条记录。

## 未决问题

1. 与 dasb 对齐：停掉他计划里的后续步骤（把正式包实验批量接入委托、研究员现场操作），并确认 `c424c3444` 中要保留的部分。
2. 札记里任务清单的样式。

## 结果

- 步骤 1（2026-12-06）：已实现。命名按本计划：`TeamExperimentData`、`ExperimentRun`、`ExperimentRunClock`。与计划的差异：
  - 研究待机要先于「需求是否失效」判断，因为待机期间需求不算开放；
  - 落地前还要等持有的实验桌所在区块加载；
  - `ExperimentRun.CODEC` 必须先初始化 `ProjectRequirement`；
  - 重启测试的研究定义放在测试数据包里。
  
  验证见[开发日记](../diary/2026-12-06_18-44-36_experiment-offline-runs.md)。现行行为见[实验台](../docs/knowledge/experiment-table.md#开工后的计时)。
- 步骤 2（2026-12-06）：已实现，按设计第 9 节删除并还原。另外删了只有委托用到的 `ExperimentTankBlock.storedWater`、`restoreWater`，并把整合包流体运输说明中的委托一句去掉。验证见[开发日记](../diary/2026-12-06_19-25-15_experiment-commission-removal.md)。dasb 的计划仍待他本人或经他同意后标为 `superseded`。
- 步骤 3：不做。项目所有者与 dasb 讨论后（2026-12-06），改为让玩家可选地请研究员布置实验空间，见[研究员布置实验空间](2026-12-06_20-27-09_experiment-site-preparation.md)。
