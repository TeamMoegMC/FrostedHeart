# 冬季救援序章与雪中求生任务迁移

- 作者为 OpenAI Codex
- 时间为 2026-12-16 01:09:01 +08:00
- 状态为两个仓库的源文件已完成，已通过服务端测试，待客户端联机实测

## 整合包

在 The-Winter-Rescue 的 `1.20` 工作区，`config/fhscenario/objectives/twr/00_prologue.json` 将原有中英文 `prelogue.ks` 接入觉醒、检查、物资、离舱四阶段。移动或交互触发，保留回看选择、雷达和天气预报。整理物资时统一调用一次 `prelogue_rewards.ks`，返回后立即保存 `packed`，再选择是否看教程。个人任务无 FTBQ 绑定。

首位读完的玩家发布 `twr_landed`，团队入口 `01_landing` 完成 `4E2B2FEBD5031A2C`。章节指引 `56E5FD2809882B5F` 让已离舱的在场成员投票。阅读后完成勾选并为读者启用 `twr_guided`，跳过时保留任务书手动勾选。其余 14 条团队任务沿用 T0、T1 前置，启用讲解的读者参加一次性事件。未参加该次讲解的队员仍可查看任务和共享进度。工作台 `03A553EBD453466A` 收尾。原独立干草 `29BC87594650152D` 已并入干燥架 `1D7F2824DAF3BB7B` 的第二项。

删除不再执行的初始化脚本和旧章节标题、结尾脚本。团队剧情共用 `chapter1_act2.ks` 和资源包的任务翻译键，新增剧情文案位于 `kubejs/assets/twr_scenario/lang/`。未修改 FTBQ 任务数据、模组 JAR 或玩家存档。

## 模组与文档

`ObjectiveManager` 按 `participant_flag` 筛选阅读者，避免插播打断个人序章。`ObjectiveRegistry` 和 `PlayerTriggers` 允许内联条件继承 `ftb_quest`。实测整合包的 flexible 模式让所有 `quest_start` 同时成立，因此增加 `quest_ready`，直接调用 FTBQ 的 `TeamData.areDependenciesComplete`。任务日志复用 Chorda 翻译解析与 `FTBQCompat.openQuest`。更新 [阶段指南](../docs/scenario/stages.md)、开发指南、使用指南和手册中的绑定条件。

## 验证与后续

- 模组使用 JDK 17、Gradle 离线构建和独立的 `build/twr-test-server`。剧情命名空间 20 项常规测试加 1 项临时整合包测试全部通过，见 `build/twr-test5.log`。常规测试新增 `ObjectiveGameTests.boundTeamBriefing`。
- 临时测试从整合包读取剧情，用 T0、T1 和 flexible 配置在 Forge 服务端验证 17 份定义、16 个实际任务 ID、中英文完整与跳过分支、重新检查、发奖后读档、单人队伍投票和后续解锁。模拟客户端应答和点击，用 FTBQ 进度接口推进物品任务，模拟完成回调。未验证真实采集、多人投票和客户端 HUD、画面及跳转。
- 整合包另核对前置关系、双语翻译键、标签与图片。两个仓库分别通过 `git -c core.whitespace=cr-at-eol diff --check`。旧存档只有团队任务书记录时，无法推断每位玩家的个人领取情况，未按团队记录跳过个人序章。
