# 灵感列表副标题简化

- 作者：OpenAI Codex
- 时间：2026-12-07 09:15:49 UTC
- 状态：界面调整完成；逐种知识对应灵感的内容范围待用户确认。

## 修改

KnowledgeLayer的想法页灵感列表行统一使用inspiration.title，中文只显示“灵感”。详情中的可用状态、徽章和不可用样式保持原功能。同步docs/knowledge/inspiration.md。

## 验证

bash gradlew --offline compileJava --console=plain：BUILD SUCCESSFUL in 29s，有项目既有弃用与Mixin警告。git diff --check通过。本轮没有重跑GameTest或截图；这是列表文案选择变更。

## 待确认

用户要求根据之前知识设计逐种构造对应灵感。已核对本地TheWinterRescue的origin/codex/research-261108引用，有18种Idea及32种Result，另有运行时观察和79项旧研究。已询问用户知识范围，未擅自批量新增正式内容或改动伴随仓库分支。
