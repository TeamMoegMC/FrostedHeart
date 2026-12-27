# 仓库数量字号适配 — T-20261124073308-38B4

- 作者：OpenAI Codex
- 日期：2026-12-08 UTC
- VirtualItemGridElement 数量宽度超过 16 像素时按请求箱规则缩至 80%，更长标签继续缩小至 16 像素宽；保持右下对齐、Z 层级和批量提交。
- 文档影响：仅数量文字表现调整，无系统规则变化。
- 验证：静态检查与 git diff --check 通过；bash gradlew --offline compileJava --console=plain 编译通过（退出码 0）。客户端验证通过，截图见下。

## 客户端验证 — T-20261124073308-38B4

- 命令：`bash gradlew --offline runClient -I build/warehouse-count-T-20261124073308-38B4/client.init.gradle --console=plain`。
- 独立测试世界：`warehouse-count-T-20261124073308-38B4`；1280×720，GUI 缩放 2。
- 使用正式 `WarehouseScreen`、`VirtualItemGridElement`、`TownFormat.compact`；开发夹具仅将菜单结构状态设为有效并注入库存，不代表仓库运营状态验证（界面顶部仍显示停用）。
- 输入：石头 1、圆石 64、铁锭 999、金锭 1000、钻石 123000。按数量降序，截图左至右为 `123k、1k、999、64、1`。长标签缩小且未越出槽位，1000 正确缩写为 1k，123000 正确缩写为 123k。
- 原始客户端截图：`run/agent/screenshots/01796729256011434200-T-20261124073308-38B4-warehouse-counts.png`。副本：`build/warehouse-count-T-20261124073308-38B4/warehouse-counts.png`（构建目录，不入 Git）。
- 客户端截图指令返回成功；已人工查看原图。
