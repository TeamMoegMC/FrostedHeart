# Scenario 整幅画面淡变

- 作者为 OpenAI Codex
- 时间为 2026-12-22 03:40:46 +08:00
- 状态为已完成，通过离屏采样、真实 OpenGL 和服务端测试

## 调查与决策

上一轮单格修复后，多层一起增删或同名替换仍会重复混合。黑底上白图和黑罩同时淡入时，中点漏出约 25% 的白色。黑底上两幅白图用 `crossfade` 过渡，中点亮度约为 75%。单纯添加却写 `fadeout` 或仅移除却写 `fadein` 时，透明背景上可能首帧突现或末帧突消。

经用户确认，三种淡变统一按前后两幅完成画面的颜色插值。新增 `FadeBuffer` 专门管理一张按需分配、可复用的无深度 `TextureTarget`，处理背景复制、旧画面捕获和受裁剪的整幅混合。列表、转场时间与资源生命周期仍由 `LayerManager` 管理。相同内容、首尾帧和单个矩形遮罩的增删省去额外渲染目标。滑动与方向揭幕沿用原实现。

更新 [Cookbook](../docs/scenario/cookbook.md)、[使用指南](../docs/scenario/user-guide.md) 和 [开发指南](../docs/scenario/developer-guide.md)。

## 整合包

中英文 `config/fhscenario/prelogue.ks` 每版各修正两处移除文字和两处添加图片的淡变名称，去掉重复的白色背景定义。在淡变和分格进场的对白后用 `@wtr` 等待本镜结束再提交下一镜。每版 21 个淡变均核对方向和完成等待，脚本未使用 `crossfade`。

## 验证

- `LayerFadeTest.main` 验证逐格揭幕、覆盖、遮罩与底图同时变化、同名替换、半透明图、层序变化、空画面、首尾帧，共 756 个采样。临时 `ScenarioProbe` 验证 15 种转场终态。
- 临时 `build/FadeGlHarness.java` 使用隐藏 GLFW 窗口、Minecraft 原版着色器与实际 `FadeBuffer`。OpenGL 3.2 下验证 64、65、129 像素窗口及 1、3 倍 GUI 缩放，包含缩放往返、裁剪、背景、关闭时恢复帧缓冲和整合包 `5.jpg`、`7.jpg`、`8.jpg` 的遮罩采样。没有运行完整游戏客户端，未验证光影包。
- 离线 `compileTestJava` 和独立 Forge GameTest 24 项通过，含中英文首次、重看、跳过、奖励和 FTBQ 联动，见 `build/twr-fade-test.log`。两个仓库分别按 CRLF 检查差异通过。
