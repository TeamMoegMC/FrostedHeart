# Scenario 团队剧情、投票、临界区与 FTB Quests 联动

- 作者为 OpenAI Codex
- 时间为 2026-12-15 23:19:14 +08:00
- 状态为已实现，已离线编译，未实机验证

## 决策与实现

沿用 Chorda 团队持久化和现有玩家 Act。新增 TeamObjectives 保存共享阶段、触发顺序、成员、选票与临界区归属。ObjectiveManager 按队伍在服务端 tick 末尾统一评估各成员样本。团队任务不要求追踪，进入实际播放才临时切换，队列清空后恢复原个人追踪。普通对白各自翻页，所有参与者结束才提交阶段。触发时记录在线成员，离线、退队移出，后来加入的从下一次触发开始参与。

选项每人第一票有效，全票立即结算。至少一票且全部读者抵达同一选择点后，无新增票 200 tick 时结算，并列最高票按先后顺序。全屏和聊天复用点击包，HUD 与全屏显示票数、等待人数和倒计时。CriticalNode 在解析时配对 @critical 与 @endcritical，首位成员登记后其他人跳过同一段内的该块。

新增 ftb_quest 与 fallback。FTB Quests 可选依赖用 ObjectCompletedEvent.QUEST 监听并在初始化或重载时核对，Scenario 正常完成后回写。指令和 FTBQ 强制完成时先写入结果并取消被替换脚本，再自动播放 fallback。团队 fallback 仍走全员播放、投票和临界区逻辑。

更新 docs/scenario/stages.md、developer-guide.md 和 user-guide.md，新增独立示例 examples/team_radio.json 与 team_radio.ks，未启用到开发存档。

## 验证与后续

- 模组仓库离线 compileGameTestJava、joinLang 成功，日志在 build/scenario-team-compile.log。核对 FTB Quests 2001.4.9 的事件、完成及队伍 API，修正 Architectury EventActor 回调返回值。静态核对示例 JSON、脚本入口和跳转标签、中英文键及 git -c core.whitespace=cr-at-eol diff --check。
- 本机整合包仓库 I:/twr/.minecraft 未找到 AGENTS.md 或同名示例和绑定，未修改整合包任务、配置和脚本。
- 沿用用户不运行测试的要求，未执行 GameTest 或启动游戏。多人同票、先后到达、离线与重启、个人剧情恢复及真实 FTBQ 进度双向同步待实机确认。
