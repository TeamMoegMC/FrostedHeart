# 仓库数量移除整圈描边 — T-20261124073308-38B4

- 作者：OpenAI Codex
- 日期：2026-12-08 UTC
- 原因：VirtualItemGridElement.render 调用 Font.drawInBatch8xOutline，显式以 0xFF2C2C2A 绘制八方向描边，并非阴影缩放问题。
- 修复：改为 Font.drawInBatch，阴影参数 true，DisplayMode.NORMAL；保留字号自适应、右下对齐、Z+200、FULL_BRIGHT 与统一 flush。
- 文档：docs/town/town-model.md 同步更新普通阴影及现有字号规则。
- 编译：bash gradlew --offline compileJava --console=plain，退出码 0，BUILD SUCCESSFUL in 47s，29 条警告。日志位于 build/warehouse-count-T-20261124073308-38B4/compile-shadow.log。
- 静态检查：git diff --check 通过。
- 客户端：复用工单独立世界、相同开发夹具和五种库存，正式 WarehouseScreen 和数量渲染代码；1280×720，GUI 缩放 2。夹具仅注入库存并将菜单结构状态设为有效，不验证运营状态。
- 截图成功且已人工查看：整圈描边消失，普通阴影保留；左至右为 123k、1k、999、64、1，缩放、右下对齐和图标前方层级保持。
- 原始新截图：run/agent/screenshots/01796729689403114200-T-20261124073308-38B4-warehouse-shadow.png。
- 对比产物位于 build/warehouse-count-T-20261124073308-38B4/：warehouse-counts.png（修改前）、warehouse-shadow.png（修改后）、warehouse-shadow-comparison.png（上旧下新，同一区域裁剪并最近邻放大 4 倍，无渲染内容修饰）。
- Pillow 不可用，改用已有 FFmpeg 生成对比图；验证客户端已正常退出。
