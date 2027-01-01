# ScenarioScript 演出与生物图层

- 状态为 Current，2026-12-31 按源码核对。
- 适用于剧情任务的临时演员、无标记现场选点和界面对话框中的生物预览。
- 代码入口为 `PlayerTriggers.Interaction`、`NpcSyntax`、`NpcSite`、`NpcBlock`、`NpcStage`、`NpcPlayback` 和 `ClientControl.EntityLayer`。

## 在对白里展示生物

`@EntityLayer` 使用客户端已注册的生物渲染器。打开 HUD 或全屏对话框后，和图片一样放在 `@startLayer` 与 `@showLayer` 之间。下例先显示狼，翻页后替换成牛，最后清理。可将[这段脚本](examples/npc_wildlife.ks)保存成 `config/fhscenario/npc_wildlife.ks`，执行 `/fh scenario jump npc_wildlife` 单独预览。

```text
@hudDialog show=1
@startLayer
@EntityLayer n=animal type=minecraft:wolf x=624 y=64 w=800 h=720 yaw=25 scale=0.68 z=2
@showLayer
巡线员「这种脚印是狼留下的。」[l]
@er
@startLayer
@EntityLayer n=animal type=minecraft:cow x=624 y=64 w=800 h=720 yaw=-25 scale=0.68 z=2
@showLayer
巡线员「牛的蹄印宽得多，前面还分了叉。」[l]
@er
@startLayer
@freeLayer n=animal
@showLayer
@hudDialog show=0
@end
```

| 参数 | 含义 |
|---|---|
| `n` 或 `name` | 图层内的元素名。同名替换，异名可以并排显示。 |
| `type` | 生物的注册名。支持能在客户端创建且有可用渲染器的 `LivingEntity`，包括模组生物。 |
| `x y w h z` | 图层逻辑画布为 2048 × 1152。矩形以左上角和宽高指定，`z` 越大越靠前。这些是界面排版参数。 |
| `yaw pitch` | 模型相对正面的水平角和头部俯仰角，单位度，默认均为 0。 |
| `scale opacity` | `scale=1` 按包围盒等比适配，超过矩形的内容会裁剪。`opacity` 为 0 到 1，默认 1。 |

模型只在客户端创建，使用该类型的默认外观。不会生成世界实体、执行生物 AI 或参与物理碰撞。未知类型、无法创建的生物或不适配的第三方渲染器会在日志里留下原因。

## 让角色在实际房间里表演

完整脚本见 [七号站的回铃](examples/lineman.ks)。放到 `config/fhscenario/npc/lineman.ks`，用任务条目 `"script": "npc/lineman#dispatch"` 启动。把[试验任务](examples/lineman.json)放在 `config/fhscenario/objectives/test/lineman.json`，执行 `/reload` 后追踪它。此任务可重复触发，正式任务应另外限定到站条件。用默认键 **Z** 跳过正在播放的演出会直接进入值班记录。

在一间有净空的屋内，把石按钮装在手臂能碰到的墙面，桌边留出两人的位置。可选放一口钟和一扇门。右击石按钮后选重发或静听。重发时两人先碰面再发报，静听时只有巡线员在场。没有独立钟时，两声回铃改从按钮发出。

**位置取自点击时的现场。** `{"type":"interact","block":"minecraft:stone_button"}` 只接受符合条件的方块右键。原有无过滤的 `interact` 继续响应一般交互。选中任务触发条目后，改变位置或再点别的物件不会改变这一次的来源。从普通调试剧情直接跳进脚本没有点击来源，`from=trigger` 会走失败标签。

| 指令 | 用法 |
|---|---|
| `@npcBegin site=current skip=report fail=report` | 按本次触发来源建场。失败和主动跳过使用同文件的标签。省略 `skip` 时沿用 `fail`。 |
| `@npcPoint id=key from=trigger` | 引用选中任务的原方块，读取当前轮廓、安装面和触点。 |
| `@npcPoint id=ring block=minecraft:bell near=key fallback=key` | 在同一区域内按可达距离查找互为唯一最近的配对，失败时复用先前物件。省略 `near` 时要求唯一候选。 |
| `@npcPoint id=desk slot=visitor near=key` | `slot` 的 `operate` 是操作位，`visitor` 是旁观位，`entrance` 是靠近指定站位的可达入口。入口可设置 `fallback=desk`。 |
| `@npcPoint id=mate slot=partner near=desk` | 在已声明的旁观位或操作位旁联合选择搭档站位，供[双人交接](npc-actions.md)使用。 |
| `@npcCast id=lin skin=kai spawn=desk face=key hand=minecraft:lantern` | 绑定演员、站位和初始朝向。`face` 指向物件或已声明演员。`hand` 指右手，`offhand` 指左手，两者默认都空。 |
| `@npcEnd fade=6` | 取消后续动作和声音，释放临时演员。淡出时间单位为刻，默认立即撤场。没有在场演员时也可执行。 |

内置外观可选 `steve`（默认）、`alex`、`ari`、`efe`、`kai`、`makena`、`noor`、`sunny`、`zuri`。项目不要求建筑模板登记位置。房间开放或扫描越界时，只有实际点击过设备才能尝试其附近的局部站位。

## 写并行动作

在 `@npcBlock` 和 `@npcPlay` 之间直接列动作，各行从同一时刻起算，可用 `at` 延后。要让两个人各执行一串动作，就用 `@npcTrack who=演员名` 开轨。轨内每行等上一行结束。下段接在示例的演员声明后，巡线员实际走到桌边才转头，报务员则从第 6 刻开始看他。

```text
@npcBlock
@npcTrack who=lin
@npcMove to=desk speed=2 max=80
@npcLook target=op t=6
@npcTrack who=op at=6
@npcLook target=lin t=8
@npcPlay wait=0
巡线员「等我走近点。」[l]
@npcWait
@er
```

- 同一块只用一种写法。直接列动作时在动作上写 `who` 与 `at`，顺序轨写在轨首。声音用 `source` 指定发声对象，起音后立即执行下一行。
- `@npcMove to=站位` 默认速度每秒 2 格，时限 80 刻。按实际路径计算时长，同一演员的走位按时间顺序书写。
- `@npcLook target=目标` 转头，`@npcPose pose=press target=物件` 触碰物件，`pose=raise` 举起手持物，`pose=idle` 收手。转头和姿态默认用时 `t=6` 刻。走位、转头和姿态可并行，同一通道的动作不能重叠。
- `@npcAction id=twr:gesture/nod who=lin` 调用[数据包动作](npc-actions.md)，顺序轨内省略 `who`。可与注视同时播放。
- `@npcSound n=minecraft:block.bell.use source=ring` 从指定物件或演员播放一次。演出触键不会实际激活红石。
- `@npcPlay` 等整块结束，`min` 设最短时长。用 `wait=0` 时可以先显示台词，再用无参数 `@npcWait` 等待完成。一个场次只保留一个未收尾的异步块。
- 把标签、选项和存档点放在能重新建场的位置。切走当前剧情前先 `@npcEnd`。玩家主动跳过、切换任务或断线时会清理临时演员。正常 20 TPS 下每秒 20 刻。

## 实测范围

在单模组开发客户端以命令搭建测试房间，右击石按钮后分别选择重发和静听，检查双人入场、单人举灯和正常退场。拆掉钟后再次入场并按 **Z**，演员退场并显示值班记录。HUD 和全屏对白均验证了狼、牛的同名替换及清理。没有逐一验证第三方渲染器、多人同时观看或断线重入。
