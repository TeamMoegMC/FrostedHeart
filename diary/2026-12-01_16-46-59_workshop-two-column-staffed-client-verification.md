# 工坊两列配置及在岗实机验证

- 作者：Codex
- 时间：2026-12-01T16:46:59.614695+00:00
- 状态：完成。

## 改动与范围

延续上一轮 WorkshopScreen / WorkshopMenu 的两列布局：176×220 GUI 像素，四项一页，34 像素数值框、14 像素确认按钮，背包上移40像素。没有新增生产、居民或道路行为修改。文档 docs/town/workshops.md 更新实机验证状态。

## 实机验证

- 世界 PatternScreenshots_20261201，原有工坊核心 (11,63,3)，2 个工作台岗位。
- 切换样板1/2，分别显示 ≥12 / ≤128 和 ≥∞ / ≤∞；两列无重叠、截断或界面绘制崩溃。
- 使用既有 roads outpost 工具在 (20,64,0) 创建有床住宅，补建绕开原建筑的石路；roads temperature 20 将截图住宅保持在适居测试温度。
- 通过 /town residents add 2 adult 正常加入两名居民，再 /town tick 正常结算岗位；未直接伪造居民工作位置或工坊工人数。
- 岗位页面显示人手2、保障到岗2/2、空闲0；工坊行在岗2/2、保障2、绿色条。建筑卡在岗2/岗位2、运转。居民页显示在岗并注明在合成工坊1号干活。
- 进入有工人在岗的工坊再次查看两张样板，配置数值保持且未见界面问题。

## 构建和故障处理

- 上一轮普通 compileJava 两列布局编译通过，1m25s。
- 实机补道路时遭遇 NoClassDefFoundError: TownRoadNetwork$Edge，关服还报 PersistenceCoordinator$SaveBatch 缺失；共享编译输出中类文件消失，属于运行产物缺失，未将其误报成界面故障。
- 用 run/workshop-ui-isolated.init.gradle 设置独立 run/workshop-ui-validation-build 输出，compileJava 成功，2m6s，29条既有警告；确认上述内部类完整。
- 首次启动重复下载三个语言资源失败；复用已有资源，以 -x downloadAssets 启动独立客户端后成功完成所有页面检查。没有修改相关生产模块源码。
- 日志：run/workshop-ui-isolated-compile.log、run/workshop-ui-isolated-client-cached.log、run/workshop-ui-worker-allocation.json、run/workshop-ui-workers-pages.json、run/workshop-ui-workers-final.json。
- git diff --check 通过；本次没有重跑42项服务端测试，不能将历史结果表述为本次重跑。

## 截图

- 另一张样板：run/agent/screenshots/01796142822561133100-workshop-two-column-other-pattern.png
- 在岗岗位页：run/agent/screenshots/01796143530195329900-workshop-two-column-workers-staffing.png
- 运转状态卡：run/agent/screenshots/01796143565518384700-workshop-workers-status-clean.png
- 工人详情：run/agent/screenshots/01796143567623639900-workshop-workers-residents.png
- 在岗配置有限值：run/agent/screenshots/01796143569531127200-workshop-workers-config-limits.png
- 在岗配置无限值：run/agent/screenshots/01796143571940456700-workshop-workers-config-infinity.png
