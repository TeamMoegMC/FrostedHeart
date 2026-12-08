# 空间站信用点设置与增加指令

- Author: Codex
- Time: 2026-12-01 UTC
- Status: completed; wallet verification and actual command GameTest passed

新增 StationCreditCommand，沿用 fh/frostedheart/twr 命令根和 OP 2 级权限：station credits set <station> <amount> [player] 与 add 同形。未指定玩家时操作执行者当前队伍，显式在线玩家可由控制台选择其队伍，站点 ID 自动补全。set 可清零，add 只接受正数，未知站点或 long 溢出不改余额。

StationCredits.setBalance 仅替换余额并保留站点购买记录，StationCreditService 复用已有持久化监听及在线队员快照同步。没有新增扣款或其他管理功能。

更新 docs/space/radio-communications.md 和中英反馈。先关闭上一阶段的录像客户端，再编译测试，未修改其他系统。

验证：verifyStationCredits compileGameTestJava 通过（36秒），覆盖设置余额保持其他站点余额/已购额度及零/负金额。隔离 GameTest 命名空间 frostedheart_station_credit_commands：All 1 required tests passed，BUILD SUCCESSFUL（2m57s）。测试真实登录玩家的默认命令、控制台指定玩家、set/add、清零、long 上限及溢出、未知站点、权限与负数拒绝。日志 build/station-credit-command-compile.log 与 build/station-credit-command-gametest.log。JSON 与 git diff --check 通过。
