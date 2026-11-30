# 尺规绘图 HTML 审阅模板

- Time: 2026-11-30 17:39:05 +08:00
- Author: Codex（OpenAI，开发与验证）
- Status: completed
- Scope: 尺规绘图的浏览器审阅工具

## Completed

- 新增[单文件模板](../docs/knowledge/drafting-template.html)，内置当前的四叶泵。通过「图纸数据」替换游戏格式的 JSON，下载包含新图形的独立 HTML。
- 在[作者指南](../docs/knowledge/authoring-guide.md#尺规绘图)加入入口。

## Decisions

- 在浏览器实现 `DraftingGeometry`、`DraftingSheet` 和 `DraftingDeskPanel` 的几何、吸附和交互逻辑。代绘使用浏览器经过时间，试画笔迹保存在当前页面，导出内嵌图纸定义。

## Validation

- Chrome 离线打开模板。复现 `DraftingGameTests` 中四叶泵的 0.5 mm 缺口、分段补齐与局部着色，并通过浏览器交互验证圆规、撤销重做、两点取距、数值调节和代绘。替换矩形图纸后手绘通过，导出的 HTML 重新离线打开时加载了矩形图纸。

## Remaining

- 无。
