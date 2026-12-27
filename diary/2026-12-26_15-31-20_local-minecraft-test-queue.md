# 本机 Codex Minecraft 测试队列

- 时间 2026-12-26_15-31-20
- 作者 OpenAI Codex
- 状态 已在本机安装，轻量模拟通过
- 范围 当前 Windows 用户的 Codex 全局指令、mcqueue/mcq.py 和 Gradle 用户目录的 init.d/codex-minecraft.gradle

## 决策

跨工作副本共享 SQLite 队列。客户端和 GameTest 共用一个名额，默认至少 6 GiB 可用物理内存。Gradle 在匹配任务执行前申请，独立实例与 Prism 由全局 AGENTS.md 指导调用。未修改游戏、整合包、项目构建脚本或已有验证脚本。游戏行为没有变化，无需更新 docs。

## 验证与边界

本机 mcqueue/verify.py 使用隔离数据库与模拟进程验证并发顺序、低内存、取消、异常退出、未受管客户端和启动器转交。Gradle 8.1.1 空工程验证普通任务、多个模拟客户端任务及模拟 GameTest。安装后用模拟 runObservationUiClient 验证取消，预期构建终止。未启动真实游戏。其他机器需单独安装。未经入口的外部启动依靠进程识别，无法阻止用户同时手动启动。
