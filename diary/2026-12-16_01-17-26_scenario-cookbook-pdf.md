# Scenario Cookbook 中文 PDF

- 作者为 OpenAI Codex
- 时间为 2026-12-16 01:17:26 +08:00
- 状态为导出完成，已检查版面与文本

## 决策与文档影响

从 [Scenario Cookbook](../docs/scenario/cookbook.md) 导出 33 页 A4 手册 `output/pdf/Scenario-Cookbook.pdf`，保留十一章内容。增加白桦站封面、分支和时间线示意、裁剪与坐标示意、内部目录和分级书签。Markdown 继续作为更新源，不涉及游戏实现或行为变更。

## 验证与后续

使用 Poppler 渲染检查全书缩略图和重点页，核对内部链接、章节标题和书签。通过 pypdf 提取后与源文对比，示例中 396 行非空代码均匹配。外部源码和示例采用相对路径，脱离仓库后不随 PDF 提供。源文更新后需重新导出。
