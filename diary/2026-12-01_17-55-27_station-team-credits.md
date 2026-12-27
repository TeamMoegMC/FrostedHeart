# 队伍空间站信用点

- Author: Codex
- Time: 2026-12-01 UTC
- Status: completed; compile and focused verification passed

## 实现

新增 StationCredits 不可变 long 钱包与 FHSpecialDataTypes.STATION_CREDITS，复用 Chorda 队伍组件存档（station_credits/balance）。新队伍或缺失旧字段默认 0。全队共享一份钱包，所有空间站通用；余额跟随队伍，不做个人余额转移。

StationCreditService 提供服务端主线程 deposit/withdraw，非正金额、余额不足、溢出均不改变余额。使用 holder.setData 触发既有组件持久化流程，成功后向在线队友发余额快照。新增请求和同步消息，平板每 20 tick 请求当前队伍余额，打开时清空展示快照，不显示上次余额；快照检查当前连接。面板在信息区增加信用点，简介限制三行避免覆盖。未添加货币获取、消费或管理指令。

## 验证

bash gradlew --offline verifyStationCredits -I build/verify-station-credits.init.gradle 通过，包含 compileJava 和 compileTestJava。验证程序为 src/test/java/.../StationCreditsTest.java 的独立 main；临时 JavaExec 入口位于 build。覆盖存取算术、非法金额、余额不足、溢出、缺省字段、long 最大值编解码、独立 TeamDataHolder 组件隔离与编码后还原。

初版测试引用全局类型注册，因无游戏 Bootstrap 失败；改用独立测试类型验证同一钱包 codec 与队伍组件 API 后通过。未进行真实服务器磁盘重启、多人联机或新版 UI 实机验证。JSON 与 git diff --check 通过。

## 文档

更新 docs/space/radio-communications.md，说明存档键、服务端接口、全队共享语义和同步范围。
