# NPC 动作包与编辑器

- 状态为 Current。2026-12-31 按实现及单模组开发客户端核对。
- 适用于 Minecraft 1.20.1 中 Scenario 的人形临时演员、动作 JSON v1 和客户端编辑器。
- 主要入口为 `NpcActionRegistry`、`NpcAction`、`NpcBlock`、`NpcChoreography`、`NpcSite`、`NpcFlight`、`NpcPlayback`、`NpcRig` 和 `NpcActionEditor`。编辑器通过 `ActionDraft` 修改草稿，`SoundPicker` 查找音效，`ActionAudio` 负责试听与时间轴播放。

## 先看一场交接

模组自带五个动作。只需复制下表中的三个示例文件即可试演。建议用单独的测试世界，避免同时启用同样响应石按钮的七号站任务。

| 示例 | 复制到游戏或服务端目录下的路径 |
|---|---|
| [任务](examples/handover.json) | `config/fhscenario/objectives/test/handover.json` |
| [递灯](examples/handover.ks) | `config/fhscenario/npc/handover.ks` |
| [触键](examples/switch.ks) | `config/fhscenario/npc/switch.ks` |

执行 `/reload`，按 **J** 查找“巡线员交接”。在屋内离地第二格的墙面装石按钮和磨制黑石按钮，面前留出几格平地。右击石按钮看巡线员递出提灯，右击磨制黑石按钮看报务员发抖、转头、触键和点头。两个条目都能重复触发。默认按 **Z** 跳过。脚本用 `from=trigger` 读取这次点击，通过 `jump` 直接进入会缺少现场来源。

| 动作 ID | 一轮刻数 | 调用条件与效果 |
|---|---:|---|
| `twr:gesture/nod` | 12 | 头部点动，可重复，可同时注视同伴 |
| `twr:gesture/wave` | 32 | 右手挥别，可重复 |
| `twr:cold/shiver` | 16 | 躯干和双臂抖动，可重复 |
| `twr:work/tap` | 18 | 传入 `target=key`，右手触碰现场物件，第 7 刻从触点发声 |
| `twr:social/hand_over` | 26 | 传入 `other=op`，第 13 刻由主演右手交给搭档左手 |

演出只对当前读者显示。触键动作本身不会额外激活红石，交接不会改变真实库存或发放奖励。

## 做一份自己的动作包

1. 在游戏内输入 `/fh_npc_editor` 载入挥手，或用 `/fh_npc_editor twr:social/hand_over` 查看双人动作。编辑器按 ID 优先载入本机 `npc_action_pack` 目录的文件，再查找模组内置文件。若要改外部数据包，先把要改的 JSON 按原目录结构放入本机工作目录 `npc_action_pack/data/`。
2. 将顶部 ID 改为自己的名称，例如 `station:gesture/salute`。点击“新建”会创建 32 刻空白动作并重设名称。若要从现有动作另存，改名后直接编辑并导出。“载入”或在输入框按回车会读取该 ID。
3. 在右侧选择“姿势”“伸手”“声音”或“交接”，在时间轴点选要编辑的时刻。金色菱形表示当前部位的关键帧。点击轴上方的紫色标记定位交接，点击下方的绿色标记选择声音。两者可在同一刻分别点选。
4. 用左右方向键逐刻移动。“+”和“−”调整总时长，按住 Shift 每次调整 10 刻。空格播放或暂停，声音跟随预览播放，可重复动作预览至多三轮。拖动时间轴时暂停试听。Ctrl+Z 撤销，Ctrl+Y 重做。
5. 点“导出”或按 Ctrl+S。已有同名文件会要求确认。导出目录为 `<游戏目录>/npc_action_pack/`，含 `pack.mcmeta` 和 `data/`。编辑器不会改动正在运行的存档。
6. 将整个 `npc_action_pack` 文件夹复制到目标世界的 `datapacks/` 下，执行 `/reload`。用 `/datapack list enabled` 核实。若它只出现在 `/datapack list available`，执行 `/datapack enable "file/npc_action_pack" last`。使用 ZIP 时以命令补全提供的实际包名为准。更新导出文件后要同步到存档中已安装的那份。

### 在编辑器中编排动作

- **姿势**　选主演或搭档，拖动模型上的关节点调整 X 和 Y，按住 Shift 横拖调整 Z，也可用右侧滑条。拖动空白位置转动视角，“回正”恢复视角。Insert 加帧，Delete 删帧，首尾帧保持自然姿态。
- **伸手**　选演员、左手或右手，在首尾之间点“新建伸手轨”。当前刻权重为 100%，两端为 0%。选其他时刻拖动 W 滑条或上下拖动手臂，设置伸出和收回的速度。“当前刻触及目标”将该刻设为 100%。用“上一关键帧”和“下一关键帧”检查各帧。“移除伸手轨”会保留声音。剧情里要为设备触点提供 `target`。
- **声音**　选第 0 刻至结束前一刻，点“添加声音”或按 Insert。按关键词搜索已注册的音效，也可以粘贴完整 ID。点击结果或按 F5 试听，按 Enter 确定，Esc 取消。声源可选主演、搭档、设备触点，已有交接时还可选交接握点。用左右按钮或反复点击同一绿色标记切换同刻的多条声音。选中后可更换音效、试听、改声源、定位或移到当前刻，Delete 只删除选中的一条。
- **交接**　动作至少需要 4 刻。选递出手和接收手，在第 2 刻至倒数第 2 刻（`duration - 2`）间点“在当前刻创建交接”。编辑器同时建立两条握点轨，交接刻及其前后各一刻的权重固定为 100%。可换手、交换递接方向，或点“编辑权重”调节其余时刻。移动交接时，原交接刻的握点声音跟着移动。若靠近首尾导致部分权重帧放不下，编辑器会先显示受影响的帧数，等待确认。删除交接会同时移除两条握点轨及全部握点声音，保留其他声音和无关姿势。

创建伸手或交接时，编辑器会先列出需要替换的动作轨和要停用的重复设置，可取消或整步撤销。双人预览使用示例提灯和固定站位，音效在本机试听。实际道具、站位和空间声源由剧情及现场决定。

## 在 KS 里调用

声明演员和物件后，在动作块中调用。这里的两个人已站定，`lin` 右手有灯，`op` 左手空着。

```text
@npcBlock
@npcAction id=twr:social/hand_over who=lin other=op
@npcPlay
@npcBlock
@npcAction id=twr:gesture/nod who=op
@npcAction id=twr:gesture/wave who=lin at=4
@npcPlay
```

- `id` 是完整的 `命名空间:路径`。并行块每行指定 `who`，`at` 为相对块起点的非负延时，默认 0。顺序轨在 `@npcTrack` 上写 `who` 和可选 `at`，轨内省略这两项。双人动作放在并行块中。
- 按轨道与声音源的实际需要提供 `other` 和 `target`。`other` 必须是另一名演员，`target` 必须是已声明的物件。`@npcPoint id=mate slot=partner near=desk` 以先前的 `visitor` 或 `operate` 站位为参照，优先寻找同高、相距约一格且便于侧面观看的组合。
- `t` 为每轮实际刻数，默认取文件的 `duration`。`repeat` 默认为 1。两者都须为正整数，仅 `repeatable=true` 的动作可以重复。总时长为 `t × repeat`。正常 20 TPS 时一刻约 50 毫秒。[触键示例](examples/switch.ks) 共用 `16 × 2 + 6 + 18 + 16 = 72` 刻，声音在第 45 刻触发，起点为第 0 刻。
- 同一演员同一部位的占用区间为 `[开始, 结束)`，允许首尾相接。走位占用双腿。`@npcLook` 与点头可同时进行。旧 `@npcPose` 过渡占用右臂和躯干。保持举手或按压时先用 `pose=idle` 收回再伸手。伸手期间相关演员锁定走位、注视、躯干和参与的手臂。
- `@npcCast hand=...` 设右手，`offhand=...` 设左手。交接开始前来源手须有物、接收手须为空。双方肩点取站位上方 1.375 格、左右偏移 5/16 格，握点在两肩中点下方 0.22 格。实际肩点到握点须在 5/16 至 1 格内且无遮挡。换手后，新持有者延续到下一块。缺少动作、部位冲突、握点被挡或道具不符时走 `fail`，主动跳过走 `skip`。

## 动作 JSON v1

`data/<namespace>/scenario/npc_actions/<path>.json` 对应 `<namespace>:<path>`。同 ID 按数据包优先级整体覆盖。`pack.mcmeta` 用 `pack_format=15`，动作文件用独立的 `format=1`。[JSON Schema](schema/action-v1.schema.json) 检查文件结构，加载器检查跨字段约束。以下是一份可直接保存的点头动作。

```json
{
  "format": 1,
  "duration": 12,
  "repeatable": true,
  "tracks": {
    "who.head": {"rotate": [[0,0,0,0], [4,17,0,0], [9,-3,0,0], [12,0,0,0]]}
  }
}
```

- `duration` 是正整数刻数。`repeatable` 默认 `false`。`curve` 默认 `smooth`，也可填 `linear`。相邻帧间进度为 `u`，取值 0 到 1，平滑插值使用 `u²(3−2u)`，线性插值使用 `u`。变速时帧、事件和交接刻都按 `原刻 × t / duration` 四舍五入，帧重叠、事件越界或交接窗口缩没时无法播放。
- `tracks` 至少一条。键名由 `who` 或 `other` 加点和部位名组成。部位可选 `head`、`body`、`right_arm`、`left_arm`、`right_leg`、`left_leg`。左右以演员自身为准。每条轨的时间严格递增，首尾为第 0 刻和第 `duration` 刻，首尾值均为零。
- `rotate` 的每一帧写 `[刻,X,Y,Z]`，角度单位为度，相对当前模型本地姿势。正 X 使头低下，负 X 抬臂。躯干以髋部为轴带动上身。手臂可改用 `"reach":"target"` 或 `"reach":"grip"` 配合 `"weight":[[0,0],[7,1],[9,1],[18,0]]`。权重 0 保持基姿，1 对准触点。
- 可选的 `events` 是非空数组。每项写成 `{"at":7,"sound":"minecraft:block.stone_button.click_on","source":"target"}`。`at` 在 `[0,duration)` 内，声音须已注册。声源可为 `who`、`other`、`target` 或交接用的 `grip`。
- `handoff` 例如 `{"at":13,"from":"who.right_arm","to":"other.left_arm"}`。两手分属不同角色，恰好对应两条 `reach=grip` 轨。交接刻及其前后各一刻，两手权重都须为 1。交接动作不可重复，也不能包含躯干、腿部或额外的目标接触轨。

## 重载与排错

`@npcBegin` 取得当时的动作表。`/reload` 影响之后新开的场次。高优先级文件无效时该 ID 对新场不可用，其余动作照常加载。服务端日志中的 `Invalid NPC action` 包含包名、资源 ID、路径和失败原因。现场错误可查调试日志 `NPC scene`，核对动作块、部位占用、物件和手持状态。

服务端只向观看者发送本块实际使用的动作数据。客户端无需另装同一份动作 JSON，双方模组均须支持 `npc-actions-1` 协议。自定义声音还需客户端有对应素材。编辑器读取本地文件，不能直接浏览远程服务器的动作目录。
