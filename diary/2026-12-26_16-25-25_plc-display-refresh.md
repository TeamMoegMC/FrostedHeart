# PLC 显示连接器刷新

- 时间 Sat, 26 Dec 2026 16:25:25 +0000
- 作者 OpenAI Codex
- 状态 已完成

PlcFaces 比较每面最终提交的文本，Plc.tick 在下一轮扫描前通知对应的 Create 连接器，重置也会通知清空。保留红石锁定和默认 100 刻刷新。已更新 docs/plc.md。

离线 compileJava 通过，调整通知回调后用 Java 17 单独编译三个相关类并运行 PlcFacesTest（-ea）通过。未进游戏验证动画。
