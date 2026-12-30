# 工坊八项配置与无分页栏布局

- 作者：Codex
- 时间：2026-12-01T16:53:12.274549+00:00
- 状态：完成。

## 改动

- WorkshopScreen：176×232 GUI 像素，两列四行同时显示8项，行距从22缩为18。保留34像素输入框和14像素确认按钮。
- 删除翻页按钮、页码和整行预留空间；配置区后直接接物品栏标题及背包。
- 超过8项时在配置区滚动鼠标滚轮，每次移动两项；切换样板重置偏移，滚动取消旧框焦点，保持提交对应正确条目。
- WorkshopMenu：背包槽位同步到y150，快捷栏y208；未改变服务端生产规则。
- docs/town/workshops.md 同步尺寸、行数和滚轮行为。

## 验证

- ./gradlew --offline -I run/workshop-ui-isolated.init.gradle compileJava：BUILD SUCCESSFUL，1m29s，29条既有警告。日志 run/workshop-eight-compile.log。
- 独立输出目录启动真实客户端，打开现有 PatternScreenshots_20261201 的 (11,63,3) 工坊；界面正常显示12/128阈值，分页栏及其空位均消失，未见控件越界或崩溃。
- 实机截图 run/agent/screenshots/01796143961321583100-workshop-eight-no-pagination.png。
- 截图样板只有两项；未用八项以上样板实机验证滚轮，不能将此截图称为八项满载/溢出滚动验证。
- git diff --check 通过；本轮布局修改未重跑服务端生产回归。
