# 远程桌面鼠标回中

- 时间 2026-12-28 10:50:27 +08:00
- 作者 OpenAI Codex

复用 `FHKeyMappings`、`FHKeyHandler` 和 `MouseHandlerMixin_MouseCapture`。游戏中默认按 F8 切换 RDP 模式，聊天栏本地提示，重启客户端后默认关闭。按用户选择保留手动开关，不检测会话或鼠标异常。

GLFW 锁定模式下只能设置虚拟坐标，因此开启时改用隐藏指针，按原版窗口整数中心计算位移并回中。位移交给原版每帧转向或现有虚拟指针捕获逻辑。更新了 `docs/chorda-cui.md` 的鼠标捕获说明。

离线 `compileJava processResources` 和 `git diff --check` 通过。临时开发客户端因缺少研究目录未进入世界，按用户要求停止后续测试。未验证实际远程桌面手感。
