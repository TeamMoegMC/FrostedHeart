# 仓库库存页保留滚动位置

- 时间 `2026-11-29 19:47:32 +08:00`
- 作者 `OpenAI Codex`

## 改动

- `WarehouseScreen.beforeRebuild` 从旧 `VirtualItemGridElement` 读取物品格偏移并交给新网格。网格在布局和库存变化时以现有行列数换算和限制位置。保存与恢复只计算当前偏移和边界。
- 搜索框初始化会移动光标，并通过 `TextBox.moveCursorTo` 触发文本回调。库存页现在在文字实际变化时归零，切换排序也继续归零。
- 更新 [城镇模型](../docs/town/town-model.md) 的库存页条目。研究所和工作建筑已有 `ScrollColumn` 与界面字段的交接。镇长印章居民、建筑和大事记分别保存偏移，实时管理页与建筑调试页跳过定时重建。

## 验证

- Java 17 下 `gradlew.bat --offline compileJava compileGameTestJava` 通过。搜索回调修正由后续 `runClient` 重新编译并运行。
- 实际 Forge 客户端使用 `WarehouseScreen`、CUI 滚轮和夹具菜单数据。触发第 100 tick 后确认网格已替换且保留五行偏移，随后验证库存增加、GUI 缩放、可见格索引、库存缩短及再次增长、排序和改搜索词归零、切换页签后恢复。初版探针捕获了搜索框初始化清零，修正后全组通过。日志 `build/town-warehouse-scroll-probe/client-fixed.log` 与 `build/town-warehouse-scroll-probe/result.txt`。其他界面核对使用源码。
