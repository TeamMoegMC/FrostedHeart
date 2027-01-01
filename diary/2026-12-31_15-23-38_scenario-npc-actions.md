# Scenario 剧情 NPC 动作包与游戏内编辑器

OpenAI Codex，2026-12-31 15:23:38 UTC。

## 实现与取舍

- `NpcActionRegistry` 读取服务端 `data/<namespace>/scenario/npc_actions/` 及子目录。`NpcAction` 统一处理 JSON、采样、变速、交接约束和网络编解码。`NpcStage` 建场时保存当前动作表，沿用原来的任务进度、现场求解、等待和退场机制。内置点头、挥手、发抖、触键和交接五个动作。
- `NpcSyntax` 和 `NpcBlock` 识别 `@npcAction`，`NpcChoreography` 在走位时间确定后检查部位占用和接触。`NpcSite` 联合选取 `slot=partner`，按实际手臂复核遮挡。实测发现前排演员会遮住后排，改为优先侧面对观众，握点处统一物品朝向。
- `NpcFrame` 带块标识、绝对进度、共享动作和左右手快照。`NpcFlight` 裁剪普通指令的余段，保留动作轨起点。`NpcPlayback` 按场次、块、步骤、轮次和事件序号去重声音。交接只更新展示物挂点。联机协议增加 `npc-actions-1`。
- 客户端 `/fh_npc_editor` 与世界内演出共用 `NpcRig`。`ActionDraft` 和 `ActionPreview` 分离文件编辑与模型预览。可以拖关节、编辑时间轴、调整旋转和权重、撤销、重做、预览与导出。导出目录为游戏目录下的 `npc_action_pack`。

## 验证

- 离线完成 `compileJava`、`compileTestJava` 和 `compileGameTestJava`。独立运行 `NpcActionTest`、`NpcChoreographyTest`、`NpcScriptTest`、`ActReloadTest`、`ScriptValuesIntegrationTest`、`LayerFadeTest` 和 `ActionDraftTest`，7 项通过。覆盖旧脚本、资源重载、网络往返、缩放、排期冲突、首条轨及导出回读。
- `runGameTestServer -PgameTestNamespaces=frostedheart_scenario` 的 25 项必测用例通过。`NpcSiteGameTests.switchboard` 扩展验证内置数据、双人站位、空手和占用拒绝、左右手握点、交接第 12、13、14 刻重发、新遮挡及触键距离。最后的物品朝向修订由第二次 `runClient` 编译和实测。
- 两轮单模组客户端使用独立的 `build/npc-actions-client` 和临时平坦世界 `ActionStudio`，已正常关闭。用命令建房、放置按钮、移动观察点。实际右击石按钮触发递灯和磨制黑石按钮触发触键，检查换手、收尾并按 Z 跳过。第二轮确认双人同框，交接时只有一盏灯，接收者随后持灯。看到了伸手过程，低帧率截图没有精确截到按钮接触刻。
- 打开挥手与双人交接编辑器，预览、调整滑条、导出并重读第 16 刻。新建动作并拖头部关节点，确认导出仅含 `who.head`。复制导出目录到存档后执行 `/reload`，再用 `/datapack enable "file/npc_action_pack" last` 启用。重新打开世界时自动识别交付 ZIP，启用列表包含导出目录与 ZIP。五份内置动作和两份客户端导出通过 Schema 检查，核对示例引用、文档链接和 ZIP 完整性。

## 范围与文档

- 新增[动作包手册](../docs/scenario/npc-actions.md)、格式定义和三个试演文件。同步更新[剧情入口](../docs/scenario/README.md)、创作手册、演出手册、使用及开发指南。任务文件需要单独安装，两条示例使用可重复的测试触发条件。
- 编辑器静音预览，新增伸手轨、音效和交接定义需写 JSON。未验证完整整合包、多人同时观看、断线重入及音效听感。开发客户端有离线认证与其他配方数据的警告，未发现动作资源加载或演出失败日志。
