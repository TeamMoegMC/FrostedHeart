# 共享前置知识与研究员实验流程

- Time: `2026-12-05 18:35:15 +08:00`
- Authors: 项目所有者提出玩法要求，小怪（OpenAI Codex）整理并核对源码与项目定义。
- Status: `in-progress`。共享转子图验收、有效送风、控温试烧方法已实装。研究员接手与其余知识节点待实施。
- Scope: 队伍共享知识、研究所人员调度、玩家与研究员在同一研究中交接。原型方块和渲染细节见已有设备设计稿。
- Related: [知识系统设计](../design/knowledge_research.md) · [研究项目设计清单](../docs/knowledge/project-design.md) · [原型实验装置性能设计](2026-12-05_00-35-36_prototype-device-pareto.md)

本稿记录共享知识与原研究员流程。工单、界面与分期重写见[统一研究实验委托架构与实施计划](2026-12-06_23-29-00_unified-research-experiment-jobs.md)。

## 现在研究所和研究员怎样工作

| 玩家在游戏中看到的事 | 当前规则 |
|---|---|
| 建研究所并安排居民 | 研究员归城镇的研究所。房间要满足结构、空间、温度、照明条件。绘图台和空间决定岗位上限，书架增加本队档案和来件的观察容量。居民属性、熟练度和装饰影响理论人力。[研究所房间和人员](../docs/town/town-model.md#24-研究所) |
| 做理论推导 | 清晨将理论岗位的人力按教育等级 0–5 汇总。带 `labor` 的演算可以使用合格人力，按实际投入从仓库扣除配置的每日耗材，缺料会减少当天投入。余下达到联想教育门槛的人力有机会从已有档案联络出新想法，或得到暗示。[研究所人力](../docs/knowledge/state-and-api.md#研究所人力) · [城镇日结算](../src/main/java/com/teammoeg/frostedheart/content/town/TownResearchSettlement.java) |
| 给实验派人 | 实验台选定含 `space.researchers` 的实验后发布岗位。`ResearchPostPlanner` 优先保留合格的原班人员，再从最近研究所选用达到门槛的最低教育等级人员。这些居民当天计入实验岗位，人力只计一次。[岗位调度](../src/main/java/com/teammoeg/frostedheart/content/town/buildings/institute/ResearchPostPlanner.java) |
| 上工、下班与暂停 | 需要研究员的实验在游戏时间 08:00 至 18:30 上工，人手不够或下班时暂停，条件恢复后续跑。玩家可在研究所的「岗位」页查看名单、原因，或暂停和恢复岗位。居民在实验空间里走动是画面表现，开工检查读取岗位与服务端时间。[研究所的实验操作岗位](../docs/knowledge/experiment-table.md#研究所的实验操作岗位) |
| 摆料、开工与定稿 | 现行常规装配由玩家在绘图台开题，在实验室选用项目、摆放材料并开工。实验台锁住桌位，成功时核对队伍本轮任务、扣料并交付产品。玩家可以取走产品，在绘图台定稿。绘图台还有玩家消耗自身精力完成部分小游戏的入口。研究所当前的每日演算耗材接口与实验桌实体物品分开处理。[实验台实现](../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentTableBlockEntity.java) · [绘图台操作](../docs/knowledge/workbench.md) |

2026-12-05 核对正式包 `TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/` 与开发实例 `run/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/`。两处各有 16 个项目，包括 11 条 `type: experiment` 需求，配置 `space.researchers` 的都是 0 条。因此当前内容中的动力石磨不会派实验操作员。研究所的理论推导和联想依照各自的条件运行。

## 共享前置知识怎样取得

以“掌握后能省掉哪项已学过的工作”决定是否提取共同知识。传动机械的齿轮设计是已有的开题前置，机械风箱和流体运输可以从它分别展开。两个项目只是都用机壳时，各自照常消耗机壳。原理只掌握一次，材料按实际装配数量消耗。[传动机械](../docs/knowledge/transmission-machinery.md) · [项目设计清单](../docs/knowledge/project-design.md)

首例选鼓风机与机械泵。现行两条路线共用 `frostedresearch:drafting/four_blade_pump`。任一项通过四叶转子图验收时授予 `the_winter_rescue:rotor_design`。本队已有的转子设计可让两项直接进入各自的下一阶段。风机与泵的装配、实物和配方设计仍由各自项目验收。[鼓风机与转子](../docs/knowledge/simple-machines.md#鼓风机与转子) · [阶段推进](../src/main/java/com/teammoeg/frostedresearch/knowledge/ResearchStages.java)

研究所按队伍正在追踪的应用项目查缺项。两项同时缺转子图时，共用同一份绘图工作。玩家或研究员都可以交图，先通过的一份使两项重新检查知识前置。手册从目标机器显示所需知识、谁在进行、通过后可继续哪些项目。即使鼓风机缺机壳，机械泵也能使用队伍已经掌握的转子设计。

## 科技树里的共享知识候选

按正式包 16 个知识项目对照。硬前置用于已掌握的部件设计，过程知识可让队伍从已有图纸或实验记录接着做。每台设备仍由自己的装配或性能试验交付。玩家和研究员拟使用相同的证据与队伍档案。

| 知识点 | 现有依据与取得方式 | 可复用的步骤与边界 |
|---|---|---|
| 齿轮传动（现有「齿轮设计」） | 「传动机械」的手摇传动试装及定稿产出传动轴、曲柄和齿轮设计。 | 机械风箱、材料混合与流体运输可直接引用齿轮成果开题。动力石磨和动力锯也在部分想法入口使用它，各自保留磨盘和锯切机构的装配。[传动机械](../docs/knowledge/transmission-machinery.md) · [简单机械](../docs/knowledge/simple-machines.md) |
| 四叶转子设计（已有共享发现） | 鼓风机和机械泵使用同一张四叶转子图，图纸通过验收时授予。 | 两项共用一次绘图。风机装配和泵零件排列、泵实验各自验收。风力涡轮有自己的三叶图与带轴试转。[流体运输](../docs/knowledge/fluid-transport.md) · [风力利用](../docs/knowledge/wind-utilize.md) |
| 机械设计基础（已有可选条件） | 风力利用检查队伍档案里的 `mechanical_design_basics`。 | 有此知识可直接制造二号原型，省下一号机损坏、拆解和返工；二号机仍需实地带动传动杆。它给后续同类原型提供了“掌握理论能少做哪一步”的例子。[风力利用](../docs/knowledge/wind-utilize.md) |
| 风道与有效送风（已接入） | 冶铁炉已有风道规划和风口试吹，机械风箱已有普通风箱经风口实际向炉内送风的行为。任一路线中的首次有效送风都可成为共同证据。 | 已验证的队伍可直接研究怎样驱动风箱，保留机械风箱自己的驱动部分。风口试吹与风机叶轮绘图分别检验风道和转子。[冶铁炉](../docs/knowledge/iron-bloomery.md) · [机械风箱](../docs/knowledge/mechanical-bellows.md) |
| 控温试烧（已接入） | 焦炉与普通耐火砖都已有控温炉试样。证据为同炉两批同样品、同温度、实际时长不同且产物不同的烧制。 | 后续试验可直接沿用试烧方法和记录条件。焦炉仍比较木炭和焦煤是否烧透，耐火砖仍检验自己的合格温区。土制小炉的三组黏土与沙试样回答配比问题。[焦炉](../docs/knowledge/coke-oven.md) · [普通耐火砖](../docs/knowledge/refractory-brick.md) |
| 泵送与管路供水（蒸汽方向候选） | 流体运输现已产出泵、管道与储罐设计。拟用指定出口实际收到本轮送入的水，作为可复用的供水证据。 | 研究蒸汽动力时可直接搭已有给水回路，再验证加热后设备能否持续带动负载。现行泵实验检查场地、设备和材料，实际送水验收属于新设计。[流体运输](../docs/knowledge/fluid-transport.md) · [流体原型](2026-12-05_00-35-36_prototype-device-pareto.md#流体原型的接入) |

导热与隔热可等到出现相同测量后再提取。一级能量塔目前校核核心热路，手炉消耗燃料供热，保温杯装配木壳与铜内胆。若两个项目都要在相同环境比较不同外壳的降温过程，就有一份真正能共用的实验记录。青铜板观察、土制炉的配比样品和探矿方法则已有明确用途，可直接引用原记录或成果。

## 研究员怎样独立完成动力石磨（拟议）

1. **发现与开题。** 研究员在队伍能使用的手动石磨实际投入并研磨一批材料，遵循同一项想法触发条件和概率。现场观察要有可到达的目标或实物，采样后按正常规则收入本队档案。取得想法后可在绘图台开题或接手已开的项目。动力石磨当前直接要求装配。[动力石磨流程](../docs/knowledge/simple-machines.md) · [手动研磨触发点](../src/main/java/com/teammoeg/frostedheart/mixin/stoneage/MillstoneBlockMixin.java)
2. **派工和备料。** 为当前项目自动匹配可用实验台与当班研究员。先按实验桌上实际已有的物品计算缺口，再从队伍仓库领出缺少的齿轮（`the_winter_rescue:cogwheels`）、铸铁机壳（`create:andesite_casing`）与石材（`forge:stone`），各需 1 件。按同一套桌位规则放好，并留出产物位置。仓库无货时显示具体缺件，玩家可以补在桌上。把“谁来代操作”与项目要求的最低在岗人数分别判断，使可由一个人独立完成的装配保留单人操作方式。
3. **开工和交付。** 玩家交互与岗位调用同一套场地、材料和本轮任务检查。开工时沿用实验台 `session` 和桌位锁。动力石磨按现行定义运行 200 游戏刻，验收后在产物桌生成 1 台 `create:millstone`。研究员可收货入库、在绘图台定稿。若玩家已先取走设备，使用已有实验记录定稿。每个批次只交付一次。
4. **接手和中断。** 玩家中途接手时沿用已摆放的材料和本轮进度。下班或场地卸载时保存当前步骤，恢复后检查原桌位、库存和本轮状态。取消时归还该委托领出且尚未消耗的物品，玩家自备的材料留桌。仓库满时成品或待退料留在可领取的位置，界面标出位置。仓库出库和桌上取用分别记录，避免领料时与成功结算时重复扣仓库库存。

观察、绘图、注水、送风和试烧同样可由研究员执行。研究员使用真实的设备、输入和目标，与玩家遵循相同的验收条件，记录操作者、队伍和研究批次。需要现场结果的项目读取本次试验的实际结果。设备可达与目标区块参与模拟是现场作业条件，居民走动动画沿用城镇表现层。[观察采样](../src/main/java/com/teammoeg/frostedresearch/knowledge/observation/ObservationSampling.java) · [原型记录与队伍进度](2026-12-05_00-35-36_prototype-device-pareto.md#原型记录与队伍进度)

## 接入点与验收

- **岗位与工时。** 在现有研究所派岗和暂停机制上接入待领料、待开工、待交付的工作。任务、库存在等待物资时的变化、工位或班次变化触发重新匹配。一个居民同一时间只占一个岗位，闲置原型无需逐刻寻找研究员。[研究所岗位](../src/main/java/com/teammoeg/frostedheart/content/town/buildings/institute/ResearchPostPlanner.java)
- **材料与实验。** 理论耗材使用 `TownResearchSupplies`，实物领退需用现有城镇物品存取接口，按实际转移的物品栈更新实验桌。在 `ExperimentTableBlockEntity.select/start` 接入岗位发起者并保留玩家入口，沿用 `ExperimentBenches` 分配和 `complete` 结算。[实验桌操作](../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentBenchBlockEntity.java) · [仓库实物转移](../src/main/java/com/teammoeg/frostedheart/content/town/buildings/warehouse/WarehouseInterfaceTransfer.java)
- **第一组联动验收。** 同队同时开鼓风机和流体运输。一人提交合格转子图，两项各自进入下一步。未交图、不同队、重复提交分别验证。图纸通过但整机缺料时，共享知识仍然可用。
- **第二组联动验收。** 从队伍仓库的三件料开始，由研究员独立交付并定稿一台石磨。再测玩家预放一件、途中接手、缺货补货、停岗续跑、卸载重载、产物桌或仓库已满。每次核对仓库和桌面的实际数量、队伍进度与唯一产物。

共享转子已通过定向服务端验收，现行规则见[鼓风机与转子](../docs/knowledge/simple-machines.md#鼓风机与转子)。研究员岗位接手和扩展知识路线待实施。
