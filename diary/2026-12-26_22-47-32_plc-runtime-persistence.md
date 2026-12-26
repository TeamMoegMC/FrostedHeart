# PLC 区块卸载和重启续跑

- 时间 2026-12-26 22:47:32 +08:00
- 作者 OpenAI Codex
- 状态 已完成

## 完成与决策

KScript 已有调用栈快照，PLC 原来只保存配置、电量、暂停标记和错误。扩展 `ScriptSnapshot`，让 `ScriptProgram.saveState` 和 `restoreState` 用同一张引用表处理全局数据与执行栈。这样能保留数组里的闭包和循环游标引用，也能保存超过 NBT 短字符串长度的值。原有独立调用栈快照继续沿用旧格式。

`Plc` 在区块存盘时保存现场，执行免费指令后也标记区块需要保存。断开 Create 网络时保留已发布、排队和未提交的输出。重载时先恢复强度再注册端点，重新采样输入。`PlcFaces` 保存文本输出、草稿和收到的最后一条消息。旧存档从头启动，重置和成功应用仍清空状态。

更新 [PLC 文档](../docs/plc.md)、中英帮助和 Agent 提示词。新增 `PlcPersistenceGameTests`，专门验证运行状态跨越卸载和独立服务器进程的行为。原有掉落测试保持独立。

## 验证

- Java 17 离线编译通过。`frostedheart_plc_restart` 的 seed 进程通过，随后使用同一世界及 `-x cleanResearchGameTestWorld` 运行 read 与 `frostedheart_plc`，6 项全部通过。覆盖真实区块卸载、函数循环、跨进程闭包、暂停和单步、预算耗尽后的 PIN 与文本草稿、延迟发送、长字符串、重置和重新应用、旧存档和掉落。
- 启用断言运行 KScript 的 reload、functions、arrays、language、program、strings 和 PLC 的 faces、limits 独立检查，全部通过。中英 JSON 均能解析，各 165 项。本次改动的 `git diff --check` 通过。
- 未启动客户端，未实测帮助页排版和外部 Create 接收器。仓库没有 `diary/README.md`，本条沿用近期日记格式。

## 22:50:21 补充验证

按用户要求，将变量和运行快照仅保存在服务端的约定写入 [PLC 文档](../docs/plc.md)。新增 `executionStateStaysOnServer`，用长字符串、挂起的调用现场和两种输出草稿验证存档含运行数据、区块更新标签及方块更新包不携带 PLC 数据、菜单仅提供配置和界面状态。重新运行 `frostedheart_plc`，6 项通过。验证使用服务端生成的包和菜单数据，未做客户端抓包。
