# PLC 与 KScript 报错本地化

- 时间 2026-12-26 16:18:58 UTC
- 作者 OpenAI Codex
- 状态 已完成

PLC 错误字段保留键、位置和参数，客户端负责翻译，兼容旧纯文本。已更新 docs/plc.md。新增 68 个双语键，核对了 64 处 ScriptException 的参数数量。离线 compileJava 和 git diff --check 通过。尚未在游戏内切换语言验证。
