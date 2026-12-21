# Scenario 图层恢复 OpenGL 与 2048 × 1152 画布

- 作者为 OpenAI Codex
- 时间为 2026-12-15 23:32:02 +08:00
- 状态为已实现，通过离线编译和部分离屏验证，未启动客户端

## 决策与实现

HUDDialog 和 ImageScreenDialog 复用 LayerManager 与 GL 图层。RenderParams 将左上角为原点的 2048 × 1152 逻辑画布映射到当前视口，showLayer 保留比例参数，源图裁剪保持原图像素。普通对白框和链接点击沿用原坐标。GLTextContent 统一处理 TextLayer 和 textElement，resize 表示逻辑行高。GLImageContent 使用 SimpleTexture，在解码时记录原图大小。现有 GL 套件缺少任意线宽的形状绘制，因此新增 GLShapeContent 复用同一种四边形绘制矩形和带方头的线段。

按 z 稳定排序，转场时保留新旧列表，在旧列表退出后释放独有纹理。wr 在绘制列表提交时就绪，图片在首次绘制时解码上传。移除 Java2D 预渲染、独立字体加载器及其缓存、动态整屏纹理、线程池和三项相关客户端配置。更新 docs/scenario-font-rendering.md、docs/scenario/developer-guide.md 和 docs/scenario/user-guide.md。

## 验证与后续

- JDK 17 离线 compileGameTestJava -x processResources 成功，见 build/scenario-gl-compile.log。git diff --check、相关 Markdown 相对路径和 src 旧渲染引用检查通过。
- 使用 build/ScenarioProbe.java 临时验证编译产物。Minecraft NativeImage 解码整合包 twr_scenario/textures/gui 目录的 12 张 JPG。替代 GuiGraphics 的实际绘制与裁剪调用，用真实 PoseStack 核对半屏矩形、父视口缩放、透明度、反向粗线和矩阵恢复，检查 overleft 中点与 15 种转场的结束状态。仅读取整合包示例和图片，未修改整合包。
- 未执行游戏或 GameTest。还需实机检查实际字形、阴影、半透明内容叠加、图片首次显示的帧耗时、F3+T 和不同 GUI 比例下的裁剪。
