# 通讯平板操作菜单

- Author: Codex
- Time: 2026-12-01 UTC
- Status: completed; compile verified

按用户要求将空间站信息面板右下角替换为操作菜单，信号状态移至上方。新增 StationAction 描述菜单标题、可用条件和回调，页面可注入操作列表，每页两项，切换站点重置操作页。当前未接入实际操作，显示暂无可用操作，不提供无效的发送按钮。

docs/space/radio-communications.md 和中英文本地化同步更新。仅修改通讯页面相关文件。

验证：bash gradlew --offline compileJava 通过；git diff --check 通过；本次未重启游戏验证新版菜单。
