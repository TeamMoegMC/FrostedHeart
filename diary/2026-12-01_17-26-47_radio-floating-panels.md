# 通讯界面全屏背景与悬浮面板

- Author: Codex
- Time: 2026-12-01 UTC
- Status: completed; compile verified

按用户要求将星空与地球圆弧背景铺满平板屏幕内区，延伸至内框边缘。空间站仍使用原绘制坐标 (120,37) 和尺寸 310×155；左右面板改为半透明悬浮卡片，背景在其后连续绘制。移除空间站侧视标题和底部背景标签。保留空间站选择与操作菜单。

改动 StationCommunicationsPage.java、新增 orbit-panorama.png，更新 docs/space/radio-communications.md。旧背景贴图保留。

验证：bash gradlew --offline compileJava 通过（43s）；git diff --check 通过。本次未重新启动客户端截图，实机效果尚未验证。
