# 空间站缩放与浮动动画

- Author: Codex
- Time: 2026-12-01 UTC
- Status: completed; compile verified

按用户要求将空间站从 310×155 缩至 264×132 GUI 像素，保留原中心位置。使用 Util.getMillis 单调时间驱动 6 秒周期、±3 GUI 像素的正弦浮动；用矩阵小数平移避免整数跳动，动画仅作用于空间站贴图，页面刷新不重置计时。背景、信息面板和按钮固定。

更新 docs/space/radio-communications.md。此前全屏背景版本已实机截图验证；本次动画版本仅 compileJava 与 git diff --check 验证通过，未重新进行游戏内动态检查。
