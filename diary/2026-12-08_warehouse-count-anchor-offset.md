# 仓库数量锚点对齐 — T-20261124073308-38B4

- 作者：OpenAI Codex
- 日期：2026-12-08 UTC
- VirtualItemGridElement 数量锚点改为从图标 sx/sy 计算，包含槽位内的 +1/+1 偏移，数量整体右移、下移各 1 GUI 像素，消除相对图标偏高。
- 公共绘制器、字号、阴影、单位、Z 层级及其他界面保持原实现。
- 文档影响：仅仓库像素定位修正，无系统规则变化，无需更新系统文档。
- 验证：检查图标与数量使用一致 sx/sy 公式；git diff --check。未运行客户端。

## 编译与客户端验证

- 工单：T-20261124073308-38B4。
- 首次 compileJava 遇到共享 build/classes/java/main 清理期间有新文件写入而失败；重试 bash gradlew --offline compileJava --console=plain 通过，退出码 0，BUILD SUCCESSFUL in 2m 20s，29 条警告，日志 build/warehouse-count-T-20261124073308-38B4/compile-anchor-retry.log。
- 首次客户端因运行时缺少 FHMain 等类失败；验证改用临时独立构建目录 build/warehouse-count-T-20261124073308-38B4/build/warehouse-anchor-isolated，避免共享编译输出冲突。独立 compileJava 从缓存成功恢复。资源任务下载 be_by.json 失败后复用现有资源缓存，以 -x downloadAssets 启动成功。正式构建配置未改。
- 成功启动命令：bash gradlew --offline runClient -x downloadAssets -I build/warehouse-count-T-20261124073308-38B4/client-anchor-isolated.init.gradle --console=plain。日志 client-anchor-isolated-retry.log 位于同一工单构建目录。
- 复用工单独立世界、正式 WarehouseScreen、VirtualItemRenderer 及同一开发夹具。夹具注入库存并将菜单结构状态设为有效，不验证仓库运营状态。
- 客户端 1280×720、GUI 缩放 2，截图从左至右为 123k、1k、999、64、1。截图指令成功并已人工查看，数量跟随图标 +1/+1 偏移（屏幕右移、下移各 2 像素），保持单位、自适应字号、阴影与层级。
- 原始截图：run/agent/screenshots/01796737489728584000-T-20261124073308-38B4-warehouse-anchor.png。
- 副本：build/warehouse-count-T-20261124073308-38B4/warehouse-anchor.png。局部对比：同目录 warehouse-anchor-comparison.png，上旧下新，仅同一区域裁剪并最近邻放大 4 倍。
- git diff --check 通过。只提交仓库源码和本记录，不包含验证脚本、截图、构建产物或其他开发改动。
