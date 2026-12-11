# 多设备实验的布置、操作和离线结算

- Time: `2026-12-09 01:05:35 +08:00`
- Authors: 小怪（OpenAI，架构提案）
- Status: `completed`（首版实现与功能验收）。末节列出尚待测量的容量指标。
- Scope: Frosted Research 主实验台的设备实验、研究员离线作业、现场交接和证据提交。
- Related: [当前实验台](../docs/knowledge/experiment-table.md) · [主台一次授权的约定](2026-12-06_17-49-11_experiment-table-offline-runs-and-research-tasks.md) · [科技树原型安排](2026-12-05_23-08-25_prototype-and-core-knowledge-map.md) · [人类设计](../design/knowledge_research.md)

## 选择与代价

玩家放主实验台，选实验并授权一批。研究员按班次从镇仓领取实物、布置、连续完成这一批的所有工序并归档。缺少成品、材料、人员或必要场地条件时，在主台显示具体缺项。玩家可以从当前工序进度接手。同一项目之后的新任务仍遵循研究阶段和下一批的授权规则。主台由玩家放置。授权后研究员从镇仓取现成器材，缺件时等待补货，在岗条件恢复后自动续做。布置按已旋转的指定位置，只用空位或可替换格，遇玩家建筑提示具体坐标。现场研究员沿用研究所岗位、排班和实验空间站位。渲染出来的居民负责表现，队伍批次负责进度。

| 方案 | 适用内容 | 付出的代价 |
|---|---|---|
| 现有单步任务 | 普通实验桌装配、计时、已经独立成题的单次实验 | 把一道连续实验拆成多个研究任务，会增加选题、授权和恢复中间实物的工作 |
| **每批一串有类型的工序，共用一份器材清单** | 一次授权完成多台设备的顺序操作。一次同步读几个数可作为一道工序 | 要定义工序引用、实际资源和当前进度。两道工序交接时要明确中间产物由哪一格持有 |
| 可并行派工的任务图 | 同批有两名操作者、各自用一套器材同时推进，并且独立暂停、恢复受游戏规则奖励 | 要解决多人排班、共享容器争用、分支合并、部分取消以及交接冲突 |

首选中间方案。例如一次压差读数可在同一服务端刻读入口和出口，只提交一对条件匹配的读数。这种取样可以由一名操作者完成。若两台设备必须同时维持工况，操作类型要明确表示共同持续时段及托管算法。需要独立排班和并行交付的正式题目出现时，再评估第三种。衡量这次取舍的指标是新增题目的 Java 变更面、未使用题目的常驻成本、活跃批次耗时和玩家操作次数。

## 可以直接复用的代码

- `ProjectRequirement.validate` 当前强制泵送角色集合为 `pump/source/receiver/crank`，烧制为 `furnace`。同名和额外角色均会在定义加载时报错。`ExperimentSitePlan` 已能按主台朝向旋转布局、避让占用、摆指定状态和按数量补方块。保留施工逻辑，将角色的唯一性改为**实验内位置名称唯一**，每道操作单独校验自己引用的器材和相邻关系。[任务定义](../src/main/java/com/teammoeg/frostedresearch/knowledge/definition/ProjectRequirement.java) · [现场布置](../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentSitePlan.java)
- `ExperimentRun` 已有队伍所属记录、主台、`session`、任务、进度和结算状态。沿用 `ExperimentPreparations`、`ExperimentSiteSupply` 和 `ExperimentRunClock` 的一次授权、实际领退料、岗位工时、落地和暂停。普通实验桌继续使用 `ExperimentBenches`。外观继续由现有原型系统加载。新增题目可以引用已有方块、同一型号的多个实例，或带独立外观的新原型。[批次记录](../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentRun.java) · [作业时钟](../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentRunClock.java) · [原型外观](../docs/knowledge/prototype-appearances.md)
- `ResearchRig` 目前把设备列表与单台泵的累计量、单炉试样放在一起。`pump()` 从整批找 `source/receiver`，设备回调只传允许搬运的量。先让操作显式引用器材，再开放重复型号。已有泵送、燃烧和研究验收算法分别留在它们的职责内。[台架](../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ResearchRig.java) · [泵的 Create 回调](../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/PrototypePumpBlockEntity.java)

## 内容和存储怎样表达

1. **布置表**列出命名位置、相对坐标、方块和朝向。每格只布置和预留一次，可以被多个工序引用。同一型号可放在多个命名位置。仅要求房间里有某种方块的题继续用 `space.blocks`。材料、工具、普通产物沿用现有清单。
2. **有序工序**写明操作类型、参与的命名位置、参数及验收量。首批从现有泵送和烧制两种已实现行为提取。采用现有 Mojang `Codec` 和少量有类型的 Java record，复用同一套定义加载。把位置名解析成索引、校验类型、朝向和端口邻接放在定义加载或授权布置时。执行中的真实占用、朝向、资源量以可核对的状态为准。新增测压这类物理含义时，增加一个可复用操作和对应测量规则。第二个使用同一压差测量的题只改数据。
3. **运行数据**以 `session` 保存当前工序标识、操作方、进度余数、批次持有的实物和后续工序或归档需要的读数。共用的液箱在批次内只有一个余额。中间工序提交结果后原地推进游标，留下下一步确实需要的结果。步骤实测值按具名步骤保存。任务以有类型的终点验收，第一版取最后一道工序的水量或实际试样。最后一步齐全后才调用 `KnowledgeService`。本例报告读取 `deliver` 的实收量。烧制观察继续按实际产物验收。归档复用 `session` 检查已经提交的结果，避免重启或重发再次授予。普通单步装配沿原轻量路径运行。
4. **定义重载与重启**。在内存共享已解析的定义。在途复杂批次存档保存恢复所需的操作参数、顺序、位置绑定和实物余额，复用已保存的布局字段。恢复时核对当前任务与这份操作约定。文字和外观调整可以继续。若作者改了计量单位、设备绑定、工序顺序或末步验收，结束旧授权，按原批次清点、交付或退回实际持有物，在主台说明原因。正常重启继续同批。在定义快照 `revision` 改变或正常读档时做一次这种比较。研发中的旧测试批次按现有取消、清点路径处理。首版范围为现行正式题目和新格式批次的正常保存与恢复，正式题目迁移到统一执行路径。

模型 ID、操作类型和位置名各有用途。例如两台泵可用同一方块 ID 和外观，也可各有独立外观。这道工序只引用布局里的 `pump_a` 或 `pump_b`。注册一个新实验只增加数据。新装置确实具有新的世界行为时，才按需接入已有的 Create 动力或 Forge 流体实现。静态仪表由真实取样动作读取，知识归档从当批验收进入，避免给每个知识点新增机器 Mixin。

## 双泵用例

以下是拟议的 `requirement.apparatus` 完整示例。布局字段复用现有正式泵送数据，新增 `supply` 与 `steps`。`role` 是布局内位置名。两台泵朝东，两支曲柄在相应泵的北侧。第一步把水送到共用缓冲箱 `buffer`，第二步从同一只箱取水。

```json
{
  "placements": [
    {"role":"source","offset":[-2,0,-1],"item":"frostedresearch:experiment_tank","state":{"Name":"frostedresearch:experiment_tank"}},
    {"role":"pump_a","offset":[-1,0,-1],"item":"frostedresearch:prototype_pump","state":{"Name":"frostedresearch:fluid_prototype","Properties":{"pump":"true","facing":"east"}}},
    {"role":"crank_a","offset":[-1,0,-2],"item":"create:hand_crank","state":{"Name":"create:hand_crank","Properties":{"facing":"north"}}},
    {"role":"buffer","offset":[0,0,-1],"item":"frostedresearch:experiment_tank","state":{"Name":"frostedresearch:experiment_tank"}},
    {"role":"pump_b","offset":[1,0,-1],"item":"frostedresearch:prototype_pump","state":{"Name":"frostedresearch:fluid_prototype","Properties":{"pump":"true","facing":"east"}}},
    {"role":"crank_b","offset":[1,0,-2],"item":"create:hand_crank","state":{"Name":"create:hand_crank","Properties":{"facing":"north"}}},
    {"role":"receiver","offset":[2,0,-1],"item":"frostedresearch:experiment_tank","state":{"Name":"frostedresearch:experiment_tank"}}
  ],
  "supply": {"water_bucket_to":"source", "count":1},
  "steps": [
    {"id":"fill_buffer", "type":"pump", "pump":"pump_a", "crank":"crank_a", "from":"source", "to":"buffer", "target_mb":1000, "researcher_ticks_per_bucket":1200},
    {"id":"deliver", "type":"pump", "pump":"pump_b", "crank":"crank_b", "from":"buffer", "to":"receiver", "target_mb":1000, "researcher_ticks_per_bucket":1200}
  ]
}
```

| 操作后的时点 | 源箱 mB | 缓冲箱 mB | 接收箱 mB | 判定 |
|---|---:|---:|---:|---|
| 从镇仓领一桶水开工 | 1000 | 0 | 0 | 开始第一步 |
| 玩家接手并用 A 实送 400 | 600 | 400 | 0 | 第一工序进度 400。此时转 B 不给本批搬水或记量 |
| 交还后研究员送完余下 600 | 0 | 1000 | 0 | 第一步完成，下一步复用同一份水 |
| 研究员用 B 完成第二步 | 0 | 0 | 1000 | 全批只归档一次，末端交付 1000 mB |

本例只允许从库存为 `source` 注一次水并归还一个空桶。`buffer` 只能收到 A 实送的水。现有单泵 `supplyWater` 的空源箱自动补桶应受这个入料位置约束，第二步不能因为缓冲箱空了自行从仓库取水。

在此参数、供料充足且连续在岗的例子中，交还后第一步尚需 720 有效刻，第二步需 1200 有效刻。每段搬运取源端实有、接收端余量、该步剩余目标和本次做功能力的最小值。单次时钟检查跨越工序边界时，结清本步消耗，余下有效刻才可用于下一步。缺一项条件则停止消耗余额。纯手动衡量实际送达量，沿用 Create 动力与设备速度。已验收的第一段搬运与末端交付分别记账，避免把这桶水当成 2000 mB 的成果。

## 整批设备的核验规则

**每个已有设备批次按主台坐标错峰，每 20 个服务端游戏刻检查整套必需设备，只有当前工序可以做功和产生证据。** 清单是本轮 `apparatus.placements` 的去重布局，包括未来工序的原型、曲柄和共用液箱。普通房间环境及实验桌继续走 `ExperimentSite`、`ExperimentBenches` 各自的检查节奏。物品目录、全房间体积、所有注册题目都无需参与这次查表。

| 当轮看到的位置 | 用什么依据 | 影响 |
|---|---|---|
| 区块加载 | `getChunkNow(cx,cz)` 取得现有区块，按布局逐格读方块、配置声明的结构属性和需要占用的设备批次。泵型与朝向参与比对，动态转速、温度、亮灭、库存由操作读取 | 确认已装的位置。型号错、朝向错、设备缺失或被另一批占用，都写入对应布局位置的故障记录。先前有问题的位置本次修复并完成重新绑定后才清除 |
| 区块卸载，设备已实际验收，或该位置及朝向在授权时已核定且成品已实际领用、已计入待放清单 | 读队伍持有的实物、位置和最近确认结果 | 允许标准台架离线推进。领用待放格自然加载后按施工预算落地。未装实物的端点不能接收玩家现场操作 |
| 区块卸载，最后确认已拆除、方向错误，或从未核定且没有成品 | 保留每个尚未解决的异常位置。其余正常位置沿用布局和已付/已验收记录 | 整批等待，主台显示第一个问题和剩余缺件数。别的区块先恢复不能抹掉这个故障。已登记的缺料待补货，实际拆掉的设备在原位按施工规则核对或用镇仓新成品补回 |

**一次到期处理的顺序**

1. `KnowledgeRuntime.tick → ExperimentRunClock.tick → step` 继续在服务端主线程执行。已进入结算的批次只处理交付。任务失效先走取消和清点。其余有设备的运行批次（含玩家操作、停班、等待和待机）在分流前执行一次整表核验。原 `ResearchRig.advance` 内部的重复核验移到此处。按布局中稳定的区块键分组，读取已加载格，汇总所有故障，再取一个显示原因。执行前台架的 `ready` 来自这次结果。批次、库存和视图只在值变化时标记。
2. 若有故障，暂停本批可归档的操作，显示如「B 泵缺失，位置 (x,y,z)」。保留物料和已完成水量。修复后重新核验、设置时间基准，从恢复时刻继续，暂停间隔的工时为零。玩家模式的真实泵送仍在每次 Create 回调检查本步的泵与两端，整布局的变化至迟在下一次周期检查反映。交接和末步提交也核验整套设备，避免两次周期检查之间拆除未来设备仍能交卷。结算前发现缺件时保留已真实发生的搬运，等待修复后验收。
3. 确认完整时，按当前操作方推进。研究员读取实际岗位及班次，按游戏刻积分。玩家通过设备的实际输入输出推进。下班时原炉已点燃的燃料在炉区块加载时自然续烧，按剩余燃料和当前试样记热时，采样等待在岗。结构问题暂停研究验收，已发生的物理受热留在试样上。输入不足时保留余数，不能给后续工序提前分配工时。
4. 工序结束只转移这一批的游标，终点验收成功后转入现有 `outcome` 与交付。施工与待交付仍使用现有 `LAND_PER_TICK = 8` 的限额。实现上每个实际写入**尝试**占预算，失败也算，继续重试时从上一次的位置走。整表结构检查是只读操作，独立于 8 次写入预算。已归档且尚有端点待落地时，各端可按自身区块先后结清。

**两次检查之间拆除再卸载。** 必需设备的最后状态要带入离线批次。拟在服务端复用 Forge `ChunkEvent.Unload` 的 `event.getChunk()`，对活跃设备批次中属于该区块的命名位置做最后一次只读核验，把发现的异常保存在批次上。只查事件随附的 `LevelChunk`，即使主台在别的区块也生效。世界读取与记账在服务端主线程结清。使用宿主事件传入的原区块和其中已有的设备实体。不为此向每种机器注入 Mixin。Forge 1.20.1-47.3.0 的本地 `ChunkMap.java.patch` 显示该事件在区块标记为未加载后、紧接的保存调用前发布。`getChunkNow` 在这个回调里不作为重新取得该区块的依据。实现先复用 `ActiveTables.entries()` 的稳定快照与批次已有的区块键，空表立即返回。测量正常游玩时的卸载回调次数和匹配耗时后再决定是否需要索引。全区块离线且仍有已确认的故障时保留暂停。正常无故障且所有布局均已核实或已付款留待落地时允许跳过世界读取。若正在操作的炉或液箱位于离场区块，先核验并从事件携带的实体结清样品、余燃或液量，再交还。开发验收用真实跨区卸载验证 Forge 事件中能读取原试样、热时和燃料。将做功实体已确认的操作结果同步到批次，并在正常卸载时按 `session` 交还一次。采用 BE 卸载回调时须先验证其写入落在保存之前，避免旧炉 NBT 与批次同时持有试样。[现有时钟](../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentRunClock.java) · [台架及分区交付](../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ResearchRig.java) · [仓库内同一 Forge 事件的用法](../src/main/java/com/teammoeg/frostedheart/content/town/block/blockscanner/TownSectionSnapshots.java)

## 现场与卸载时的操作权

- 主实验台按 `session` 显示一个上下文动作「接手本轮」或「交还研究员」，旁边显示当前工序、所用设备和进度。复用 `ExperimentTableActionPacket`，请求携带期望批次和目标模式，重复点击同一请求不会把模式切回去。泵、炉、曲柄的现场交互用于它们本身的操作。已存在的设备交接入口在迁移到主台时一并收敛，避免普通右键改动全批状态。
- 研究员托管时，队伍批次保存实验占用的资源余额。研究员在岗时按游戏内有效刻推进。玩家在主台接手前先结清合法工时并核验整套设备。当前工序的实体端点必须可操作。其他工序已验收、自然卸载的器材可用批次记录确认。有已知缺件时主台显示原因。玩家操作直接驱动实体设备，共用同一验收规则。每次设备回调核对本批、当前工序和实际操作方块坐标。同一泵可在相邻工序复用，延迟回调携带它发起时的工序标识，过期事件直接丢弃。交还时封存实际余量、试样、已耗燃料和累计热时，再恢复队伍时钟。未来工序的器材卸载不应阻止当前工序交接。[现有主台协议](../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentTableActionPacket.java) · [现有实物交接](../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ResearchRig.java)
- 建议的离场规则是玩家接手后离开当前操作区、退出或设备即将卸载，已授权的批次自动交还。这是本稿拟定的离场规则。离场按玩家退出、换维度、离开本轮实验区域（使用已保存的 `box`，含站在装置旁操作的一格边界），或当前实操端点正常卸载判定。接手记录一名操作玩家的 UUID。用现有活跃批次的错峰检查判断该玩家是否仍在场，退出或当前端点正常卸载走同一交还入口。交接前先停止接受旧操作。液箱余额在每次成功传送时成对记账，炉的物品和余燃由仍持有它的实体在卸载边界交出。各端按批次分别结清，不要求其他区块同时加载，重复通知只生效一次。普通存档重开从最后一次已保存的持有方恢复。若器材已被玩家拆走，将该位置及缺项留在主台，保留实际进度，补齐后续做。已加载且点燃的炉子在下班后继续消耗已投入的燃料，取样仍需要操作者。服务器停止期间不补发工时。
- 每个可全自动的操作都要能明确写出「受控输入是什么、从何处扣、输出到哪里、研究员按什么速率做、玩家怎样产生相同证据」。标准台架的受控水箱、燃料和试样可以在卸载时按这些规则结算，每个设备所在区块独立落地。依赖外部管网、任意模组机器或实时世界读数的操作，先提供对应的标准实验装置与可验证的托管规则，再承诺全自动。现场接入外部设备时，读取其实际输出。测压差须先定义压强来源、采样单位及可离线复现的边界，单纯等待时长不能生成读数。
- 主台被拆除走已有取消与清点路径。已交付的水和产物留在原处，尚由批次持有的库存返还一次，未加载位置保留待处理记录至结清。主动取消后重新授权生成新批次，可复用仍在原位的合格设备，包括原泵。丢失的泵需要补一台。新批次从实际库存、实际箱量开始，之前已经搬过的水不作为新报告。支援条件中断和主动取消分别显示。重装设备按其位置、朝向和状态验收，原设备的旧回调不能更改下一批。

**工时和状态写入。** 在本次有效区间开始和结束都可作业时，使用两次基准间的实际游戏刻，最多 `CHECK_INTERVAL`。接手发生在第 7 刻时只结清这 7 刻，清零的是新操作者的时间基准，已做的分数工作保留。若上一检查为暂停、刚补齐或刚复工，从观察到恢复的时刻起算。泵以 `long` 保存 `mB × 每桶有效刻` 的累加量，每个有效工时刻给当前泵送工序增加 `1000` 个分子单位，执行设备返回的整 mB 与箱量对账。跨步只传未用过的**整**工时刻，各步不足一刻的舍入界限为一刻，不把第一步的分母带入另一步。结构故障、缺料和下班时把未使用的本轮额度丢弃。下次重新作业不补发。除变更和必要进度外沿用现有菜单、札记的同步粒度。

**手动与托管的起点。** 玩家自行备齐设备时从主台选同一需求，核验现场已摆的器材与真实输入后开工。手动路径由玩家提供水或试样燃料，批次从实量建账。工序耗时服从设备本身的传动、加热和供料。纯手动批次的玩家离开后保存并暂停。持有该批授权时自动交还给研究员。准备新版本时需把现场管网的自由试泵与多工序授权分开选题。使用真实水源或外部容器的独立实测继续按原有现场条件验收。操作人字段用于主台交接和离场判断。Create 转速由轴提供，现场计量依赖绑定设备的真实输出，不能从速度推断是哪名玩家转轴。

## 工程落点与实施顺序

| 入口及已有文件 | 实施内容与边界 |
|---|---|
| `ProjectRequirement.Apparatus`、`KnowledgeDefinitions.reload` | 复用 `Placement` 和 Mojang `Codec`。布局名、坐标和工序 ID 各自唯一。每道操作校验引用存在、设备类型、端口朝向、相邻关系、目标值和单位。相邻工序可共用容器。编入不随批次复制的只读布局与工序索引。先支持现有转水、试烧操作。已存在的正式单泵/单炉定义归一为一条步骤。正式题目与独立手动入口都改用统一定义、两仓验证通过后，即可移除过渡读法。保留 `space.blocks` 与普通实验桌规则。 |
| `ExperimentTableBlockEntity.authorize`、`ExperimentPreparations.request/beginRig`、`ExperimentSitePlan` | 从现有主台 `selection` 开始，一次授权使用同一 `session` 从备料到归档。坐标旋转用现有朝向。授权时核对场地、已有器材、可替换格与相邻批次的占地。每个位置只领一份成品，即使被两步引用也只安装一次。镇仓、研究员、住房及岗位复用原实现。需要半成品时明确为输入或工序产物，缺货时列出所缺物品，由现有布置时钟在补货后续做。 |
| `ExperimentRun`、`TeamExperimentData`、`ResearchRig` | 每批共用一张布局。增量字段为工序游标、当前步进度/余数、按位置保存的实物余额、操作方和未消除故障的位置与原因。关联仍使用队伍、维度、`tableId`、`session`。多台架静态物件只记布局。用现有 `CompoundTag`/`Codec` 保存动态值。整表核验、操作推进和有限额的交付分成可读方法，让单泵、双泵和试烧沿用同一个 `advance` 入口。 |
| `ExperimentTableScreen`、`ExperimentTableActionPacket.apply`、`ExperimentRunClock.handOver` | 在主台复用已有菜单包，追加显式目标动作 `TAKE_OVER` / `RETURN_TO_STAFF`。校验菜单、队伍、`run`、`requirement`、`selection/session`、当前操作方，重复目标模式只回显现状。第二名队友并发接手时显示当前操作人。交还即使有缺件也可生效，研究员接手该暂停批次。`ExperimentTableBlockEntity.handBack(player)` 用于退还待领物资，保留原职责。设备独立试玩入口仍按是否绑定本批分流。 |
| `PrototypePumpBlockEntity.tick`、`ExperimentTankBlock.Entity.pumpInto`、`ControlledFurnaceBlockEntity.operate/handBack` | 只有正在执行的命名设备能贡献当前步。受控液箱实送后以 `pumpInto` 的返回量同时更新源和目标余额、步进度。库水补给只给定义指定的入口。受控炉交接携带原试样、热时及余燃，做功端同一时间只有一份可消耗实物。纯接水/静态器材按交互处理。已加载的动力泵沿用 Create 自身开销。沿用烧制、机械、流体的原型划分及已有外观/静态物品图标，增加题目无需增加设备 ticker 或预加载整机。 |
| `ResearchRig.submit/land`、`KnowledgeService`、`KnowledgeView` | 显示「当前步 / 总步数」、具名缺件和单位，复用现有运行记录视图。终步转水派生 `measurement` 目标并复用 `recordPumpDelivery`，终步试烧用真实产物匹配现有观察条件再 `recordObservationTask`。在新格式载入时产出这两个调用方需要的终点定义，避免双写目标。未绑定的独立现场泵只能提交可独立完成的单步任务，多步只能由该批完成全部工序后提交。报告用本批标识与已有记录核对，另一实验台已完成时只结清本批的实物。 |

实物转移与记账放在一次服务端处理内。先核对本批、步骤和端点，再做实物转移，随后记录实际发生的数量、标脏并刷新变化的视图。`ExperimentTankBlock.Entity.land` 的 `applied` 标记留给最终交割。现场接手可重复发生，使用 `apply` 同步绝对余额。`ExperimentTableBlock.onRemove → broken()` 才代表拆主台，`onUnloaded()` 保留批次。玩家只放主台的自动路线与玩家自己摆齐器材、手动开工的路线分别验证。多步手动开工应复用同一运行对象，现有 `start()` 对设备任务返回到泵/炉的提示须随入口一起改，由服务端按实际布置结果接受手动开工。[主台入口](../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentTableBlockEntity.java) · [菜单动作](../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentTableActionPacket.java) · [液箱](../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentTankBlock.java) · [验收](../src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeService.java)

依次接入定义读取与单步归一、双泵与共用缓冲箱、整表核验与分区交付、主台交接与最终验收。沿用现有包结构，为新增的操作方法写明单位、实物所有权和调用时机。在同一开发分支完成生产路径及对应夹具，再统一运行回归。生产数据涉及配套整合包时先读该仓 `AGENTS.md`，查两仓同名注册与题目，分仓报告。正式现状文档和日记随实施更新。

## 验收与成本

| 用例 | 通过条件 |
|---|---|
| 主台授权、玩家手动、混合三条路线 | 同一套生产入口分别完成一批。一键路线可以在授权后立即离开，全队离线且服务器正常运行仍完工。400/600 交接保留余数，重复交接、错误的泵、单泵现场快捷路径及旧步骤回调不会越过步骤。阶段只归档一次。 |
| 全量检查和恢复 | 正在用 A 时拆掉未来用的 B，或旋转其朝向，在下一轮（至多 20 个运行刻）出现带设备名和位置的提示，人工与托管均暂停本批验收。B 缺失后保存并单独卸载，已知缺件持续有效。B 在两轮之间拆掉立即卸载，卸载回调记录缺失。修复其他端点不能覆盖 B 的异常。B 正确修复后按已有余额继续，暂停期新增工时为零。 |
| 区块和实物 | 所有区块卸载、两个箱分开回场、已付但尚未落地、房屋/岗位短缺、下班炉余燃、拆主台、取消后原泵可用或已丢失。覆盖玩家断线和先卸载其中一端，核对一只空桶、一份试样、水量守恒。正常停服和重启分别测试运行中、已归档待交付两处，反复进入同一区块不重复交付。 |
| 空闲与活跃负载 | 空闲题目由数据加载和元数据占用计量。用固定世界、相同视野对照 10 和 1000 份定义，记录重载耗时、堆、详细外观请求、额外区块票（目标为零）。对 1/16/64 批在场、全卸载、跨区、缺件等待分组测整服 MSPT 中位数/P95、分配、读格数、每次卸载匹配开销、写入尝试与网络量。历史 64 批夹具是离线计时负载，不可替代大台架现场读格测量。 |
| 维护和规模 | 同一布局把 2 道工序改为 20 道，每次仍核验同一组具名位置。同一步骤数把已加载设备从 7 个增加到 14 个，每轮只读结构检查的访问量应随实际布局增长。分别计量核验与做功。现有活动表每个服务端刻遍历 `A` 个活跃条目。单批到期的核验目标是 `O(C + D加载)`，`C` 为布局覆盖的区块数、`D加载` 为已加载必需设备数。未决故障以增量保存的计数或集合判空，离线不逐项查世界。新增一个复用现有操作的正式题只应改数据。 |

功能套件 `frostedresearch_prepare` 复用 `pump_manual_handoff`、`pump_split_chunks`、`furnace_handoff`、`loaded_furnace_after_shift` 和 `landing_attempt_budget`。新增双泵、拆除即卸载以及主台**消息入口**测试。原交接用例直接调用服务端方法。`frostedresearch_offline_restart` 按现有 seed/read 两进程运行。负载复用 `frostedresearch_run_load` 的采样与重复机制并加入已加载多设备夹具。最后用隔离客户端测试档，从主台实际点击授权、接手、交还，核对界面、音效和物资。按项目 JDK 17 与独立 `build/` 测试目录运行。[测试命令和重启参数](../src/gametest/README.md) · [功能夹具](../src/gametest/java/com/teammoeg/frostedheart/content/town/ExperimentSitePreparationGameTests.java) · [负载夹具](../src/gametest/java/com/teammoeg/frostedheart/content/town/ExperimentRunLoadGameTests.java) · [旧基线](../diary/2026-12-07_21-40-44_staffed-experiments.md)

## 本次纸面验证

示例可按两个有向的水量转移独立检查。每次移动后三个箱的总水量应等于一桶，第一步完成时末端总交付仍为零。这个检查只验证配置引用和示例数字。Minecraft 客户端的双泵、落地、托管和重启属于实施阶段的验收。

## Outcome

2026-12-09 首版实现了主实验台交接、具名设备与顺序工序、20 刻整批核验、同批流体余额和实物交付。双泵以及泵送接试烧已在实际服务端完成。施工阶段支持在已有器材卸载后继续领料，并从已验收的水量开工。正式服现有单泵与单炉定义可直接使用。操作与数据字段见[实验台文档](../docs/knowledge/experiment-table.md#多设备实验和操作权)。

34 项功能回归通过。正常重启的 seed/read 两阶段各通过 3 项。独立客户端完成主台交接点击。等待输入的已加载台架按 64、16、1、0 批测过；持续做功、不同布局大小及未使用定义增至千份的对照仍待验证。详细数据见[开发记录](../diary/2026-12-09_08-27-12_multidevice-experiment-handoff.md)。
