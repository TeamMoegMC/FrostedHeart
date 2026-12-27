# 玩家空间站、共享仓库与槽位/平面图权限回归

- Author: Codex
- Time: 2026-12-02 16:57:09 UTC
- Status: completed; server regression passed

## 前序工作与本次决定

截图客户端按用户要求用单独的 quit 命令正常退出，之后独立读取日志，确认存档完成及 BUILD SUCCESSFUL。随后完成队伍自建空间站及中文命名/改名、购买后共享的建站预制件/舱室预制件/待部署人口、逐圈项目及外置太阳能项目。NPC哥伦比亚特仅供通讯和补给，不再自动生成可建造模拟。原17项与新增8项已在 build/station-ownership-gametest.log 中全部通过（25/25，2m50s）。

本次追加两点：默认几何由64/88/112半径、每槽弧长16改为24，槽数25/34/43→16/23/29，总计102→68，减少三分之一。通过 StationShape.playerStation 统一新建和回归夹具默认值；不改变旧存档中保存的形状。系统站点操作菜单显示禁用的“平面图：没有权限”，服务端NPC请求返回 no_permission；玩家自建站仍可读取平面图。

## 本次追加修改文件

- src/main/java/com/teammoeg/frostedheart/content/space/station/StationShape.java：默认新建几何。
- src/main/java/com/teammoeg/frostedheart/content/space/station/SpaceStation.java：新建使用默认几何。
- src/main/java/com/teammoeg/frostedheart/content/space/communications/StationCommunicationsPage.java：NPC平面图禁用提示及菜单分页。
- src/main/java/com/teammoeg/frostedheart/content/space/station/StationPlanService.java：NPC平面图及编辑请求 no_permission。
- src/main/java/com/teammoeg/frostedheart/content/space/communications/StationPlanPage.java：无权限请求显示明确状态。
- src/main/resources/assets/frostedheart/lang/zh_cn/station_plan.json。
- src/main/resources/assets/frostedheart/lang/en_us/station_plan.json。
- src/gametest/suites/space/com/teammoeg/frostedheart/content/space/station/StationSimulationGameTests.java：以减密后的完整布局回归全部舱室。
- src/gametest/suites/space/com/teammoeg/frostedheart/content/space/communications/StationOwnershipGameTests.java：新旧布局及旧存档跨接缝保留，真实玩家NPC访问回归。
- docs/space/station-management.md：槽位公式、初始内圈及NPC权限。
- docs/space/radio-communications.md：NPC入口状态。
- 本开发记录。

## 验证

执行 ./gradlew runGameTestServer --offline -PgameTestNamespaces=frostedheart_station_simulation,frostedheart_station_supplies,frostedheart_station_ownership -PgameTestDirectory=build/station-ownership-gametest。

All 26 required tests passed，BUILD SUCCESSFUL，耗时3m33s，进程退出码0。空间站基础8/8（含30种舱室90个等级规格）、补给与空投9/9、创建/仓库/项目/布局9/9。新测试确认16/23/29、初始仅16槽且剩5空槽、旧25/34/43存档不变、跨接缝舱室仍是同一实例。主代码及GameTest编译通过；git diff --check通过；中英文JSON解析通过。日志 build/station-density-permission-gametest.log。

本次未重新运行客户端；此前截图反映的是减密和玩家自建入口调整之前的版本，不应作为新界面验收图片。
