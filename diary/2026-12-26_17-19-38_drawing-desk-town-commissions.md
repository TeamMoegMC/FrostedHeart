# 绘图台一键完成与城镇研究员委托

- Time: `2026-12-26 17:19:38 +08:00`
- Author: `OpenAI Codex，主线程负责结算、存档对账、札记与集成验证，协作线程负责研究所调度、界面与数据包`
- Status: `completed`
- Scope: FrostedHeart 绘图台、知识系统和城镇研究所。配套包保留原项目定义。

## Completed

- 打开「一键完成」或「代做一局」后，在 [个人等待与城镇代做](../docs/research/player-energy.md#绘图台一键完成) 之间选择。个人精力不足时仍能委托，城镇使用研究所岗位，关闭菜单不会撤单。
- [工时与资格](../docs/knowledge/definitions.md#绘图台的城镇代做) 由 `DeskWork` 对接知识定义重载。内置 [defaults.json](../src/main/resources/data/frostedresearch/frostedresearch/knowledge/desk_work/defaults.json) 有 15 档。研究员数是满员上限，累计工时按实际合格出勤人数推进。
- `DeskAssignments` 复用 `TeamExperimentData`、`ExperimentRunClock` 和 `ResearchPostPlanner`。委托有独立的进度和结算，不占实验场地。每张绘图台、每次研究的同一任务各限一单。演算保留原纸笔开局，成功记一局，取消退回原牌面，另列的必需劳动保持独立。
- 更新了个人精力、研究操作、入门、札记、实验岗位、作者指南、定义、制图模板说明与 GameTest 索引。

## Decisions

- 5 数字演算与制图同档，默认两名具备初等教育的研究员工作 10 分钟。一人需要累计上工 20 分钟，夜晚不计时。已接单的配置存入队伍记录，重载后的新配置用于下一次委托。
- 只在绘图台每次计时复核在岗资格。首轮把同样的判断用于实验台，改变了原实验岗位的日排班语义。复核后恢复了实验台行为，并在测试城镇维持虚拟住址，避免模拟清掉住址后将合格员工排除。

## Validation

- Java 17 离线编译通过。[69 项 Forge GameTest](../build/desk-town-test4.log) 全部通过，覆盖满编、半编、抢占同一研究员、教育门槛、撤单、下班、原台拆除、卸载区块与中途存档组件重读、其他玩家抢先完成、配置重载、原有演算及实验台。核对过 FH 内置 13 项和 TheWinterRescue 当前工作区 31 项小游戏及演算配置。
- 独立开发客户端用测试项目开题并切入盘面，通过实际 Screen 鼠标事件和网络包操作。[45 次实际界面点击](../build/desk-town-shots/result.json) 覆盖风道、汽缸、5 数字演算、制图、转镜子及两种拼图的委托与取消、个人方式完成。实测无研究所时委托保留，重开绘图台仍在，精力为零仍可委托。现场验证使用临时项目与开局材料，研究员上岗结算由服务端测试覆盖。见[演算界面](../build/desk-town-shots/cards-02-choices.png)与[零精力制图](../build/desk-town-shots/draft-02-choices.png)。初次扩展到制图的助手把先前牌局胜利当成本轮新增，改为校验委托前后的胜局数并完整复跑。
- 使用本机测试队列串行执行。Gradle 常驻导致可用内存不足时，先通过 Gradle 导出启动参数、退出构建进程，再用 `mcq run` 分别启动独立 JVM。未下调 4 GiB 门槛，未动用户实例或其它对话的进程。

## Remaining

- 已验证存档组件重读，未进行完整服务器进程重启或整合包生存开荒。初始工时供后续平衡。
