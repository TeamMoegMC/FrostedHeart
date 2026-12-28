# 全屏剧情 ESC 关闭提示

作者为 OpenAI Codex，2026-12-28 01:49:40 UTC。已完成开发。

ImageScreenDialog 在跳过左侧原位更新关闭次数，ObjectiveScreen.drawFullScreenShortcuts 在行宽不足时等比缩放。保留原有关闭和重置逻辑。同步更新 docs/scenario/user-guide.md 和 developer-guide.md。三种语言 JSON 解析、git diff --check 和离线 compileJava 通过，客户端布局待实测。
