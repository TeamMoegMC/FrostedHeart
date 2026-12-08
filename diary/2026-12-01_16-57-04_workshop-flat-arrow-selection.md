# 工坊样板扁下箭头选择

- 作者：Codex
- 时间：2026-12-01T16:57:04.475876+00:00
- 状态：源码修改及编译完成，未进行本版实机截图。

## 改动

- WorkshopScreen 移除槽位上方数字按钮，替换为每格下方16×6 GUI像素的扁按钮，直接绘制向下三角避免小按钮文字溢出；琥珀色箭头指示当前选中样板，点击仍走 menu.select。
- WorkshopMenu 样板槽y36上移至y20，箭头y38，配置区上移10像素；界面176×232缩至176×222。保留两列四行八项、滚轮溢出查看和无分页栏布局。背包/快捷栏同步至y140/y198。
- 标题y9，与样板行留出空间。docs/town/workshops.md 同步选择方式和尺寸。

## 验证

- 编译前正常关闭旧客户端，避免重写运行中的类文件。
- ./gradlew --offline -I run/workshop-ui-isolated.init.gradle compileJava：BUILD SUCCESSFUL，42s，29条既有警告；日志 run/workshop-arrow-compile.log。
- git diff --check 通过。未声称旧版截图代表本版实机效果；本次未重跑生产回归。
