# 栓动步枪

- 状态：Partial。服务端计时、单枪配置和动画取样有专项回归。双人实机观察待复验。
- 最后核对：2026-12-03（UTC+08:00），Minecraft 1.20.1 / Forge 47.3.0。
- 范围：常规物品栓动步枪，以及共用动作结算与 WoodTrim 外观的开发用电能版。
- 代码入口：`GreyboxConfig`、`GreyboxItem`、`GreyboxActions`、`GreyboxHit`、`GreyboxMotion.wallLowering`、`GreyboxClient.accept`、`FrostspineHeldRenderer.firstPerson`、`FrostspineModels.draw`、`WoodTrimRig`。

## 取得和使用

栓动步枪（`frostedheart:bolt_action_rifle`）在普通客户端和服务端默认注册。打开创造模式的 FH 工具分页，或执行 `/give @s frostedheart:bolt_action_rifle`。新枪为空。将补给物放入主库存（默认原版铁粒），主手持枪，短按 V 装填，长按 V 检查余量。右键瞄准，左键射击，下一次左键完成手动循环。V 可在控制设置中改绑，R 仍用于 FH 轮盘。

旧测试世界记录的 `frostedheart:firearm_greybox_manual` 通过 Forge 缺失映射迁移到正式物品，沿用原有物品 NBT。电能原型 `frostedheart:firearm_greybox_charge` 由配对的客户端和服务端 JVM 属性 `-Dfrostedheart.firearmGreybox=true` 启用。

| 物品 | 规则 | 模型反馈 |
|---|---|---|
| 栓动步枪 | 默认 3 格容量，上手从空开始。短按 V 且主库存有补给物时开始补给。默认总时长和弹量更新点均为 36 个服务端刻（1.8 秒）。左键结算一次，下一次左键开始手动循环，默认 32 刻（1.6 秒），结束后等待新输入。 | 第一人称补给、循环与检视用独立姿态。补给使用 `held_refill`，手动循环使用 `held_cycle`。右侧操作手先从外侧抬起，掌缘随柄头移动，松开后沿外侧回握。另一只手在这段时间保持原有握点。服务端确认完成后，姿态过渡到当前的持握或瞄准位置。 |
| 电能版 | 内部 6 点起步，每次用 2 点。按下开始计时，至少 8 刻且主动松开才结算；提前松开或取消不收费。灰盒不做充电设施。 | 模型取样到对比姿态的中点并保持。状态灯区分就绪、空余量、蓄力、蓄满和拒绝，成功结算短暂亮起。 |

右键先走原版方块或实体交互。点击空处或交互返回 PASS 时，步枪接管这次按住手势进入瞄准。射击与空击反馈叠加在当前瞄准姿态上。`GreyboxClient.onCrosshair` 在第一人称专用模型可见、瞄准权重超过客户端设定时隐藏原版十字，默认阈值 0.08。退出瞄准会恢复。客户端按阶段和剩余时间取样。切走或会话失效清除旧动作，再选回不续播。

## 栓动步枪配置

服务端或单人游戏世界的 `serverconfig/frostedheart-server.toml` 使用 `[firearms."frostedheart:bolt_action_rifle"]`。Forge 首次加载世界时生成默认项。关闭世界后编辑，重新打开世界使设置生效。部署时可以把相同段落并入 `defaultconfigs/frostedheart-server.toml`，作为新世界生成的默认值。电能原型使用自己的固定动作参数。

| 键 | 默认值 | 单位及范围 |
|---|---|---|
| `reloadTicks` | `36` | 装填总时长，1–1200 个服务端刻 |
| `feedTicks` | `36` | 从装填开始到扣库存并更新枪内余量，1–1200 个服务端刻，实际值最多为 `reloadTicks` |
| `cycleTicks` | `32` | 手动循环时长，1–1200 个服务端刻 |
| `capacity` | `3` | 容量，1–64 格，读取旧物品余量时按当前容量取上限 |
| `supplyItem` | `"minecraft:iron_nugget"` | 主库存补给物的物品 ID，未知 ID 或空气回退到铁粒 |
| `range` | `24` | 最大命中距离，1–128 格 |
| `damage` | `2.0` | 命中伤害，0–2048 生命值点，2 点为一颗心 |
| `shotSound` | `"frostedheart:rifle_shot"` | 射击结算时播放的声音事件 ID |
| `cycleSound` | `"frostedheart:rifle_cycle"` | 手动循环结束时播放的声音事件 ID |
| `refillSound` | `"minecraft:item.crossbow.loading_end"` | 弹量实际更新时播放的声音事件 ID |

无法解析到已注册事件的声音 ID 使用表中默认音效。常规 20 TPS 下，每刻为 0.05 秒。例如 `reloadTicks = 36`、`feedTicks = 26` 表示 1.3 秒时更新余量，再过 0.5 秒才解除操作锁定。

`GreyboxActions` 启动补给时记录本次总时长、弹量更新时间和补给物。到更新点仍在主手且库存有可用补给物时扣一次库存。库存只剩部分补给物时装入现有数量，完全没有补给物则退出并给出拒绝反馈。更新前取消会保留库存和枪内余量，更新后取消保留已经转移的余量。`GreyboxDisplay` 对持有者和新开始追踪的玩家同步动作总时长和剩余刻数。`GreyboxMotion.Playback` 用这两个值取样 `held_refill`，动作片段的编辑器秒数用于确定取样区间。

客户端 `config/frostedheart-client.toml` 的同名段落控制 `firstPersonScale`（默认 2.8，范围 1.4–5.6）与 `hideCrosshairAbove`（默认 0.08，范围 0–1）。阈值设为 `1.0` 时始终保留原版准星。资源包通过现有 WoodTrim 路径替换模型、贴图和动作。

## WoodTrim 模型与动作

两件物品的 `builtin/entity` 模型共享显示变换。`FrostspineModels` 在模型重载时读取 `assets/frostedheart/models/item/woodtrim/parts.json` 和 `assets/frostedheart/animations/handheld/woodtrim.json`。静态网格与六个活动切片共用一张 256 × 256 图集。静止时合并绘制同一批烘焙后的面，动作时复用七组几何。`GreyboxVisuals` 负责物品栏、掉落、展示框和第三人称，`FrostspineHeldRenderer` 负责第一人称主手和原版皮肤手臂。电能版在外观上另绘一盏小灯。模型缺失时回退到原色块，动画资源缺失时可继续绘制静态 WoodTrim。

第一人称的枪身单位为 `firstPersonScale / 32` 格。默认 `2.8 / 32`，即每个编辑器单位相当于 1.4 个皮肤像素。调整尺寸时，`FrostspineHeldRenderer` 同比例移动手部接触点，保留皮肤手臂的绘制尺寸。第一人称原版皮肤手臂从同一时间线取得独立的掌心位置、腕部旋转和缩放。`fh_grip_main` 与 `fh_grip_support` 供右主手使用，`fh_grip_left_main` 与 `fh_grip_left_support` 供左主手使用。随包手臂局部 Y 比例为 1.35，另外两轴为 1。平举时掌部浅嵌在枪托握位和护木下缘。循环时右手掌缘包入柄头，左臂保持原握点。`WoodTrimRigGameTests.editorPalmsTravelWithMesh` 检查两种主手设置下的柄头在掌缘内的深度。`WoodTrimRig.Mixer.hand` 把手部样本与绑定姿态组合，游戏动作中途切换时与枪身共享混合进度。旧资源包缺少 `handBind` 时沿用 `HeldGripPose.placeArm`。

`fh_view` 的起点决定持枪位置。默认右主手平移为 `(0.190, -0.285, -0.525)` 格，偏航约 1.5604°、俯仰约 0.5410°。稳定平举以眼前 7.5 格的虚拟平面为校准距离，模型 `07 · 前端封闭金属管形` 两端中心的连线在该平面与画面中心相交。`animation.fh_aim` 的终点相对起点平移 `(-0.190, -0.025, 0.375)` 格。视图骨骼 X、Y、Z 按 16 编辑器单位每格转换，旋转单位为度。装备进度与靠墙权重叠加在持枪构图上。

| 动作片段 | 游戏内触发与时间 |
|---|---|
| `exterior_study`（27.05 秒） | 手动版查余量时，在原片段 0.70–1.45 秒区间取样，到达阅读姿态后保持，松开收回。 |
| `held_cycle` | Blockbench 的 `animation.held_cycle` 同时提供活动部件和两种主手设置的手腕轨道。默认 `cycleTicks` 为 32 个服务端刻（1.6 秒），覆盖整个片段。`middle` 是枪机体和拉柄，`head_shell` 是前端枪机头，两者共用转动和轴向位移。底部滑条 `05  Lower edge strip` 和圆环由 Blockbench 的 `front` 组带动，导出时共用 `ring_align` 切片。该切片和尾件 `tail_align`、`tail_flex` 随枪机轴向平移，并保持各自朝向。`body` 中的 `机匣外壳` 固定。归一化进度 0.30 时柄头到达顶部，0.36 之后才后移。0.72 时枪机已回到前端，再转回闭合姿势。0–0.18 和 0.79–1 留给手部接触与回握。`fx_shell` 在进度约 0.43 从开口飞出，在约 0.80 结束绘制。它是随阶段取样的显示件。原始 `middle_turn` 和 `return_to_idle` 仍在资产中。 |
| `held_refill` | 补给使用独立片段。第一人称右主手姿态的左手全程托住护木。右手打开枪机，松开柄头后送入补给道具，再合上回握。`refill_cartridge` 在片段中段贴着右手掌缘显示。该片段的 `fh_view` 提供装填时的根姿态。铁粒在提交点转移。旧外观包沿用 `parts_view`。 |
| `pose_compare`（2 秒） | 电能蓄力的前 8 刻映射到片段前半段，蓄满时保持中点。 |
| `tail_flex`（1.65 秒） | 开发用电能版有效使用后，在 4 个客户端刻的反馈窗口中取样。常规栓动步枪开火时，`WoodTrimRig.clipName` 选择闭合的静态枪机，整枪后坐由 `accepted` 视图轨道绘制。等待下一次点击时，`needs_cycle` 回到平举基准。 |

上述时间为源资产秒数和代码默认刻数。第一人称的持握、瞄准、预备、受拒和双手接触点由 FH 补足，根姿态在 `animations/handheld/woodtrim_view.json`。成功使用的反馈采用 0.5 个客户端刻混合，其余片段采用 2 刻，换物后重置。非空副手按原版显示。第三人称在副手空闲时使用双手姿态，冲刺和手动低姿时下收，循环时移动主手，补给时移动支撑手。追踪端按服务器消息内的物品 UUID 和阶段剩余刻显示补给、循环、蓄能和结算片段，检视和循环后的回位属于持有者反馈。掉落、物品栏、展示框使用静态姿态。

第一人称动作使用由 `Mosin-WoodTrimSeam.bbmodel` 派生的 Blockbench 编辑工程。`preview_main_skin`、`preview_support_skin` 及其袖口预览方块以皮肤掌心为基准，预览材质区分掌面和袖口。`held_cycle` 第一帧继承导出网格的展示姿势，`middle` 的局部 X 转角为 93°。修改几何或原道具动作时，先用 [`Scripts/export-woodtrim.js`](../Scripts/export-woodtrim.js) 导出网格、图集和原道具轨道。修改第一人称动作时，在 Blockbench 时间轴编辑 `animation.held_cycle`、`animation.held_refill` 和 `animation.fh_aim`，用内置 glTF 导出器选择 ASCII、比例 1、内嵌缓冲和动画。从仓库根目录运行 `python Scripts/import-woodtrim-first-person.py 导出的文件.gltf`（离线工具依赖 NumPy、SciPy）。它把编辑器导出的关节矩阵转换为客户端已有的 `woodtrim.json` 和 `woodtrim_view.json` 资源格式。

维护检视动作时，修改导出脚本的 `inspectionWindow`，单位是源动画的秒。导出器把该范围写入 `woodtrim.json` 对应片段的 `playback.start` 和 `playback.end`。`keysForPlayback` 在每条轨道的两端各保留一个可用的相邻样本，让边界姿态继续使用原来的插值。`WoodTrimRig.Clip.timeAt` 将动作进度映射到这段时间。旧资源包省略 `playback` 时，检视沿用 0.70–1.45 秒，其他片段沿用完整时长。

`WoodTrimRig.Mixer` 保存最近绘制的姿态。动作在回位途中被打断时，下个动作从当前可见姿态混合。回位完成时一次性恢复各部件的单位矩阵，后续静止帧直接绘制合并网格。

`FrostspinePose.ClipSet` 在整个瞄准行程使用一次平滑曲线，并在相邻瞄准关键帧之间线性取样。循环和回位也叠加当前的瞄准权重。`cycle` 的 `accent` 控制循环中枪身暂时偏离机瞄位置的程度。随包手掌由 `held_cycle` 与 `held_refill` 各自的手腕轨道控制。弹壳切片在 `FrostspineModels.draw` 中按当前动作取样。兼容旧资源包的 `WoodTrimRig.Mixer.followHandle` 使用当帧 `middle` 部件的变换。

## 手动低姿持握

默认按反斜杠 `\` 在平举与低姿间切换，可在控制设置中改绑“步枪低姿持握 / 抬起”。`GreyboxInput.TOGGLE_LOW_READY` 复用当前物品会话。服务器仅在手动步枪空闲时受理，向持有者和追踪玩家同步 `Phase.LOW_READY`。低姿会收下枪身，保留存量和待循环标志，忽略射击与补给输入。再次抬起后接受新输入。换手、换槽或关闭会话会清除该姿态。

## 第一人称靠墙与冲刺姿态

持有上述物品并在第一人称操作时，`GreyboxMotion.wallLowering` 在眼位中心方向及持枪侧偏移方向各查询一次 Minecraft 方块碰撞形状，采用较近的挡点。距离以格计。距离大于等于 1.15 或射线落空时，收枪目标权重为 0。在 1.15 至 0.35 格之间权重线性上升，到 0.35 格达到 1。冲刺直接把目标权重设为 1。每客户端刻最多增加 0.35、减少 0.20，渲染帧在相邻刻之间插值。枪身和两个手部接触点共享根变换，收枪越深，右键瞄准的显示权重越低。以上是 FH 内置显示参数。`GreyboxHit.canFire` 在服务端提交时复查冲刺和这两条短射线。受阻的射击给持有者一次空击反馈，保留余量。退回空地后需要重新点击。

## 检视与补给的分离

仅在栓动步枪持有会话有效、没有正在执行的动作时，长按 V 达到 300 毫秒开始把模型转向自己，再经过 250 毫秒显示主手物品已经同步的余量。继续按住会保持阅读姿态。按下不发补给；长按后松手不会补给。数字只在有效按住时出现，可被原版 F1 隐藏。换槽物品、打开菜单或轮盘、失焦，或开始冲突动作会取消这次手势，晚松手也不补。检视不发包、不扫库存、不改变存档；合格短按只走原有补给意图。电能版不显示弹药检视。

## 服务端边界

- 每个注册物品绑定不变型号；物品 NBT 保存实例、余量以及手动版待循环标记。服务器第一次绑定真实持有物时才写入无 ID 的灰盒实例。会话和计时不进存档。
- 启动和提交分别检查当前主手。原版接受的选槽、换手和丢弃等实际变更会让旧会话失效。客户端未上报的短暂切出无法由服务器推测；收到明确取消之后才作废未完成事务。需求的同刻行为按服务端处理顺序，不对先提交的动作倒账。
- 通过近身空间检查的射击扣费一次，落空、命中远处方块或 Forge 拒绝伤害同样已扣费。方向读取服务器最近的玩家旋转；读取已加载的方块视图，碰撞形状的邻格读取也走同一视图，缺口停止。步枪射程默认为 24 格且可配置，一次实体查询取挡点前最近交点，走原版 hurt 步骤。没有新增投射物；只监听投射物或近战专属事件的其他模组不能由此判定兼容。
- 主库存只在收到合格补给意图及到达弹量更新点时检查。计时集合只维护有待提交或收尾的动作。灰盒包同步绑定、阶段、时长、当前追踪快照和结果。原版 NBT 装备和库存包另计。不因渲染帧发包。

服务器在各音效对应的动作节点播放给附近玩家。

## 验证

Forge GameTest 命名空间 `frostedheart_firearm_greybox`。默认启动覆盖步枪注册、创造栏、装填和使用。带开发属性运行时另外覆盖电能原型的动作。测试使用本地游戏世界、真实方块和 Forge 事件，不等同于真实客户端输入、延迟、全模组包或百人压测。最新逐项结果与图形覆盖见对应开发日记。
