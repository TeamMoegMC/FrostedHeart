# 仓库库存页渲染开销

- 时间 `2026-12-04 00:31:25 +08:00`
- 作者 `小怪（OpenAI Codex）`

## 改动

- `VirtualItemGridElement.render` 批量绘制格子底色与边线，每个可见格的图标和装饰共用一次 `getDisplayStack()`。数量标签随库存数量变化更新，图标绘完后统一提交数量描边。鼠标高亮最后绘制。
- `WarehouseMenu.updateResourceList` 使用收到的物品键建立索引。`WarehouseViewPresenter.present` 只在概览页计算库存前十名。更新了 [城镇模型](../docs/town/town-model.md) 的库存页说明。

## 验证

- 使用 [原始数据](../build/warehouse-gui-profile-20261204/results.csv) 和 [修改后数据](../build/warehouse-gui-tuning-20261204/results.csv) 对照。两次使用相同的 Forge 客户端探针、1280×720 窗口、GUI 缩放 2、RTX 4070 Laptop GPU 和带简单 NBT 的石头条目，每组预热 36 帧后采集 72 帧 GUI 渲染事件。720 与 3000 条目时各能显示 252 格。四次同条件测量的中位数范围从 13.0–19.7 ms 降至 7.3–9.4 ms。复测命令 `gradlew.bat --offline runClient -I build/warehouse-gui-tuning-20261204/client.init.gradle --console=plain`，退出 0。
- 专门采样空仓第一次打开时的渲染线程，初始化期间观察到类定义、JEI 和 FTB GUI 初始化，首帧也采到了布告板图标绘制。本机空仓首次打开仍有尖峰。性能测量范围为本机开发客户端。
- `runClient -I build/warehouse-gui-tuning-20261204/qa.init.gradle` 的真实 GUI 回归覆盖 100 tick 重建、库存增减、缩放、格子定位、排序、搜索和页签切换。验证数量由 2k 更新为 8k，并检查含附魔工具与 1M 数量的[实际画面](../build/warehouse-gui-tuning-20261204/ledger-verified.png)。客户端退出 0。
- `runGameTestServer -PgameTestNamespaces=frostedheart_town_ui,frostedheart_warehouse_network` 在独立测试目录完成，15 项必需测试全部通过。新增断言校验库存页的总量与概览页一致且省去排名。
