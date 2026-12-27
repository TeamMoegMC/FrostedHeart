# PLC 数值工具、时钟与函数预算

- 时间 2026-12-27 07:51:30 UTC
- 作者 OpenAI Codex
- 状态 已完成

## 完成与决策

在 ScriptNumbers 集中处理数字前缀和受限格式化，ScriptBuiltins 增加映射、平均值和中值。滤波历史由脚本变量保存。Plc.call 通过 WorldClimate.getSec 读取 WorldClockSource 累计秒。更新 PlcHelp、中英文错误和 [PLC 文档](../docs/plc.md)。仓库缺少 diary/README.md，沿用近期日记格式。

ScriptLanguageTest 用相差一字节的预算检查空脚本、单函数和双函数，边界依次为 496、754、1016 字节。普通顶层函数在已有作用域增加 256 加名称 UTF-16 长度两倍的逻辑字节。PlcLimitsTest 改为匹配 ScriptException.key，避免旧中文文案阻止内存测试。

## 验证

Java 17 离线 Gradle 编译通过。独立世界 frostedheart_plc 的 7 项 GameTest 全通过，含时钟读数对照。服务器启动后调整了均值计算与错误提示，最终 Java 源码用 javac 重编并通过六组 KScript、四组 PLC 独立断言。两份 PLC JSON 各 239 键且一致，相关改动 git diff --check 通过。未启动客户端，未测 JVM 堆实际占用。
