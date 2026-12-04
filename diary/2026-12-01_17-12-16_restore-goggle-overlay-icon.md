# 恢复护目镜覆盖层物品图标

- 作者：Codex
- 时间：2026-12-01T17:12:16.988462+00:00
- 原因：默认温度样式的图标绘制仍被注释，Create 原生层被禁用后图标消失；采集器中的 getIcon 调用也没有保留返回值。
- 修复：CreateOverlayInformation 保存默认/方块/多方块图标，新增 OverlayReadout 将文本与图标一起传入 CUI 子元素和样式。OverlayStyle 的新默认重载兼容原文字接口及 lambda。默认样式在 Create 原锚点 posX+10,posY-16,z450 绘制非空图标，共用滑入变换。未重新启用 Create 原生覆盖层。
- 文件：CreateOverlayInformation.java、TemperatureGoogleRenderer.java、TemperatureOverlay.java、TemperatureTooltipStyle.java。
- 验证：第一次编译日志显示成功但命令会话返回 143，未据此认定正常退出；再次离线 compileJava 确认退出 0。真实控制桥 runClient 成功并正常退出，BUILD SUCCESSFUL（5m38s）。
- 探针：默认护目镜、方块自定义、Shift 自定义、多方块优先级、旧文字样式适配五项均通过；自定义信息提供器使用临时上下文，非游戏内多方块搭建。
- 实景：专用 overlay-visual-regression 世界佩戴护目镜查看热管，GUI 实际缩放 3；截图确认标题左侧护目镜图标恢复、文本无重复。
- 范围：本轮未重跑 ModernUI 或完整像素矩阵，不将历史无图标截图结果作为新增图标的回归结论。
- 证据：run/agent/goggle-icon-validation.txt；build/goggle-icon-validation/compile-confirm.log、client.log、session-retry.json；run/agent/screenshots/01796145040112075600-goggles-icon-restored.png。
- 过程：第一次控制桥等待 240 秒超时，但世界继续正常加载；沿用同一客户端完成所有命令并退出。
- 文档：更新 docs/climate/goggles-overlay.md 的图标数据契约和验证范围。临时验证源码保留在忽略的 build/goggle-icon-validation 中。

## 推送前整合上游

- 基于最新 origin/master d57299cea 重放修复；保留上游 render/goggle 包迁移、TemperatureGoggleRenderer/GoggleOverlay 新类名以及取消裁剪、使用 ClientUtils 窗口尺寸绘制的处理。
- 解决 GoggleOverlay 和 TemperatureTooltipStyle 两处冲突，仅补入读数携带图标及默认样式绘制逻辑；文档代码锚点同步新名称。
- 变基后首次编译会话退出 143，未算通过；重试 compileJava --offline --console=plain 正常退出 0，BUILD SUCCESSFUL（2m33s，29 条编译警告）。git diff --check 通过。
- 本记录前述截图和五项探针执行于变基之前；上游整合后重新确认了编译，未再次启动客户端。
