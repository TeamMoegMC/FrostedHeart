# 尺规绘图目标弱吸附半径

- 时间｜2026-12-05 22:05:41 +08:00
- 作者｜Codex（OpenAI）
- 状态｜已完成
- 范围｜游戏内尺规绘图与通用 HTML 审阅模板

## 实现

- `DraftingDeskPanel` 与[通用 HTML 模板](../docs/knowledge/drafting-template.html)的 `TARGET_SNAP_PX` 从 1.705 改为 1。未标记的目标端点、目标与轴线的交点以及目标轮廓投影共用该半径。基准点、当前提示点、已有笔迹和轴线投影继续使用各自的半径与优先级。
- [研究作者指南](../docs/knowledge/authoring-guide.md#尺规绘图)已同步更新。

## 验证

- Java 17 下运行 `gradlew.bat compileJava --offline` 成功。
- 直接调用编译后的 `DraftingDeskPanel.locate`，并在无头 Chrome 加载通用模板后调用 `locate`。两处各通过 13 项检查，覆盖目标端点、目标与轴线交点和轮廓投影在 0.999、1、1.001 GUI 像素处的结果，以及基准点、当前提示点、笔迹投影的优先级。
- 本轮 Java 验证范围为客户端类的吸附计算。
