# ScenarioScript 现场演出和界面生物预览

OpenAI Codex，2026-12-31 12:27:42 UTC。对应[演出方案](../plans/2026-12-31_05-39-32_scenario-npc-scheduling.md)。

## 实现

- 扩展 `PlayerTriggers.Interaction` 的可选 `block` 过滤。把方块命中或玩家脚格写入胜出任务条目的进度，重入时重新核实现场。`NpcRoom` 利用 `LoadedTownWorld` 的只读访问构建适合演员体型的通行图，`NpcSite` 和 `NpcProp` 联合求解操作面、站位及路线。建筑无需加标记。
- `NpcSyntax` 在加载期检查块和引用。`Act` 持有 `NpcStage`，`NpcBlock` 和 `NpcFlight` 排出并行或分轨动作，用现有剧情等待状态衔接对白。`NpcFrame` 的场次和序号隔离迟到回执。`NpcPlayback` 只为当前阅读者绘制演员和手持物，场次结束时撤下动作及声音。
- `@EntityLayer` 复用 `LayerManager` 的命名、层次和转场，`GLEntityContent` 负责按注册名创建独立生物预览。沿用 ScenarioScript，没有接入日常调度或镜头系统。

## 验证

- `compileJava`、`compileTestJava` 与 `compileGameTestJava` 已完成。用项目中的 `docs/scenario/examples/lineman.ks` 运行 `NpcScriptTest`，另跑 `ActReloadTest`、`ScriptValuesIntegrationTest`、`LayerFadeTest`，四项均返回 0。
- 剧情命名空间 `frostedheart_scenario` 的 GameTest 通过 25 项。新用例 `switchboard` 和 `unloadedOrigin` 覆盖现场绑定、配对歧义、挡路改道、回退和未加载区块。开发中一次并行编译干扰运行中的测试，另一次构建客户端中断，最终分开编译和运行。
- 原开发配置 `run/config/frostedheart-client.toml` 有无法解析的值，保持原文件不动。使用独立开发目录与测试研究目录，在单模组客户端用命令搭建房间，实际右击按钮、点击两条选项，核对双人入场、单人举灯、正常退场、移除钟后入场、按 Z 跳过及值班记录。用调试命令单独运行 HUD 和全屏示例，看到狼、同名替换的牛以及移除后的画面。测试客户端已退出。
- 实机截图来自开发客户端，最后一轮脚本校验、失效重排与生命周期修订经重新编译和自动化测试，未重启客户端逐项复现。未验证整合包、多人同时观看、断线重入、第三方生物渲染器和音效听感。首次离线构建仍触发 Forge 自动版本检查，后续进程将外部 HTTP(S) 请求指向不可用的本机代理。

## 文档

更新了 [剧情入口](../docs/scenario/README.md)、创作手册、玩家指南与开发指南。新增[演出手册](../docs/scenario/npc-performance.md)、[任务](../docs/scenario/examples/lineman.json)、[演出脚本](../docs/scenario/examples/lineman.ks)和[生物图层脚本](../docs/scenario/examples/npc_wildlife.ks)。任务样例会重复响应石按钮，正式使用时应由站点任务限定启用阶段。
