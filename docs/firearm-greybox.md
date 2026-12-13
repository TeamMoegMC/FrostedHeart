# 栓动步枪

- 状态：Partial。Forge 枪械专项 79 项通过。已验证可配置视角过渡和 16 个观察者的独立采样。此前 Minecraft 客户端已复核举枪、循环、空膛连续装填的 GIF，以及平举开火、机瞄开火与空击的无损 WebP。完全举枪时已对照编辑器和宽、细两种原版皮肤的掌缘投影。其余动作的编辑器像素对照及多人动画负载仍待验证。
- 最后核对：2026-12-13（UTC+08:00），Minecraft 1.20.1 / Forge 47.3.0。
- 范围：常规物品栓动步枪、型号定义、可拆弹匣、双槽蓄能和显示资源。
- 代码入口：`WeaponDefinitions`、`MagazineItem`、`MagazineExchange`、`WeaponItem`、`WeaponServer`、`WeaponActions`、`ViewmodelMotion`、`LooseRoundReload`、`WeaponClipBindings`、`WeaponHit`、`WeaponMotion.WallProbe.weight`、`WeaponClient.accept`、`FirstPersonRenderer.firstPerson`、`WeaponModels.draw`、`FirstPersonDisplay`、`WeaponRig`。

## 取得和使用

栓动步枪（`frostedheart:bolt_action_rifle`）在普通客户端和服务端默认注册。打开创造模式的 FH 工具分页，或执行 `/give @s frostedheart:bolt_action_rifle`。新枪为空。将补给物放入主库存（默认 7.62×54R 子弹），主手持枪，短按 V 装填，长按 V 检查余量。右键瞄准，左键射击，下一次左键完成手动循环。V 可在控制设置中改绑，R 仍用于 FH 轮盘。

7.62×54R 子弹（`frostedheart:cartridge_762x54r`）是 FH 工具分页的普通物品，每组可堆叠 64 发，也可使用 `/give @s frostedheart:cartridge_762x54r` 取得。独立物品模型继承 WoodTrim 装填用的网格与贴图。随包型号已经指定这个物品，新世界直接使用。

电能原型 `frostedheart:firearm_greybox_charge` 由配对的客户端和服务端 JVM 属性 `-Dfrostedheart.firearmGreybox=true` 启用。

| 物品 | 规则 | 模型反馈 |
|---|---|---|
| 栓动步枪 | 默认 3 格容量，上手从空开始。短按 V 且主库存有补给物时开始补给。默认每段装入一发。空膛起步时首发第 31 刻入账，膛内已有整弹时首发第 50 刻入账。左键结算一次，下一次左键开始手动循环，默认 32 刻（1.6 秒），结束后等待新输入。 | 第一人称补给、循环与检视用独立姿态。补给根据初始膛位选择 `reload_chamber_empty` 或 `reload_chamber_loaded`，手动循环使用 `cycle_magazine_empty`。右侧操作手先从外侧抬起，掌缘随柄头移动，松开后沿外侧回握。另一只手在这段时间保持原有握点。服务端确认完成后，姿态过渡到当前的持握或瞄准位置。 |
| 电能版 | 内部 6 点起步，每次用 2 点。按下开始计时，至少 8 刻且主动松开才结算；提前松开或取消不收费。灰盒不做充电设施。 | 模型取样到对比姿态的中点并保持。状态灯区分就绪、空余量、蓄力、蓄满和拒绝，成功结算短暂亮起。 |

右键先走原版方块或实体交互。点击空处或交互返回 PASS 时，步枪接管这次按住手势进入瞄准。第一人称瞄准由自有姿态混合器驱动，初次右键不会触发原版手持物下沉。有效射击的后坐叠加在当前瞄准姿态上。`WeaponClient.onCrosshair` 在第一人称专用模型可见、瞄准权重超过客户端设定时隐藏原版十字，默认阈值 0.08。退出瞄准会恢复。客户端按阶段和剩余时间取样。切走或会话失效清除旧动作，再选回不续播。

## 栓动步枪配置

在 [weapon.json](../art/weapons/bolt_action_rifle/weapon.json) 的 `gameplay` 中指定型号规则。美术导出生成 `data/frostedheart/firearms/models/bolt_action_rifle.json`。整合包可以用同路径数据包文件覆盖，执行 `/reload` 后新动作读取新定义。旧世界 `serverconfig/frostedheart-server.toml` 中的步枪段已停用。

| 键 | 默认值 | 单位及范围 |
|---|---|---|
| `reloadTicks` | `36` | 未配置 `reloadCadence` 时的一次送弹加收尾用时，1–1200 个服务端刻。收尾只执行一次。随包栓动步枪使用型号的分段时长。 |
| `roundsPerStep` | `1` | 每段转移的数量，范围 0–64。0 表示本次预算在一段内入账。 |
| `feedTicks` | `0` | 每次送弹时长，0–1200 个服务端刻。`0` 使用型号节拍。正值应用于首发及后续发。无型号节拍时回退到 24 刻，并取 `reloadTicks` 上限。 |
| `cycleTicks` | `32` | 手动循环时长，1–1200 个服务端刻 |
| `capacity` | `3` | 容量，1–64 格，限制新增余量，旧物品超容部分仍可读取和消耗 |
| `supplyItem` | `"frostedheart:cartridge_762x54r"` | 可接受的物品 ID、`#命名空间:物品标签` 或二者的列表。缺省为空集合 |
| `range` | `24` | 最大命中距离，1–128 格 |
| `damage` | `2.0` | 命中伤害，0–2048 生命值点，2 点为一颗心 |
| `shotSound` | `"frostedheart:rifle_shot"` | 射击结算时播放的声音事件 ID |
| `cycleSound` | `"frostedheart:rifle_cycle"` | 手动循环结束时播放的声音事件 ID |
| `refillSound` | `"minecraft:item.crossbow.loading_end"` | 弹量实际更新时播放的声音事件 ID |

无法解析的开火和循环声音静音，补给声音回退至原版弩加载结束音。常规 20 TPS 下，每刻为 0.05 秒。`reloadCadence.empty` 的准备、每发和收尾分别是 18、13、16 刻。空膛补三发在第 31、44、57 刻入账，第 73 刻回位。`reloadCadence.loaded` 的三段分别是 37、13、15 刻。有弹补两发在第 50、63 刻入账，第 78 刻回位。有弹只补一发在第 65 刻回位。型号的 `feedTicks` 为正值时，该值作为每发送弹时长。

`WeaponActions` 启动补给时记录本段时长、入账时刻、补给物和本次可补数量。每个提交点复查主手与库存后扣除该段实际转移量。库存只剩部分补给物时装入现有数量，完全没有补给物则退出并给出拒绝反馈。更新前取消会保留库存和枪内余量，更新后取消保留已经转移的余量。`WeaponSnapshot` 对持有者和新开始追踪的玩家同步动作总时长和剩余刻数。`WeaponMotion.Playback` 提供服务端进度，`WeaponClipBindings.sourceTime` 把提交时刻映射到所选片段的标记。

客户端 `config/frostedheart-client.toml` 的 `[firearms."frostedheart:bolt_action_rifle"]` 段落控制 `hideCrosshairAbove`（默认 0.08，范围 0–1）。第一人称枪身比例由型号显示文件的 `firstPerson.scale` 控制。阈值设为 `1.0` 时始终保留原版准星。资源包通过现有 WoodTrim 路径替换模型、贴图和动作。

## WoodTrim 模型与动作

枪械型号通过 `builtin/entity` 进入共用绘制流程。`WeaponModels` 在模型重载时读取 `assets/frostedheart/models/item/bolt_action_rifle/bolt_action_rifle.json` 和 `assets/frostedheart/animations/handheld/woodtrim.json`。静态网格与动作切片共用一张 256 × 256 图集。`WeaponModels.evaluate` 向每个视图的 `Frame` 写入姿态，`draw` 提交已计算的切片或静态合并网格。`WeaponItemRenderer` 负责物品栏、掉落、展示框和第三人称，`FirstPersonRenderer` 负责第一人称主手和原版皮肤手臂。电能版在外观上另绘一盏小灯。模型缺失时显示 Minecraft 的缺失模型。单个动作文件、轨道、槽位或效果出错时，只对相应引用使用默认结果。

第一人称的 WoodTrim 枪身单位为 `firstPerson.scale / 32` 格。随包值为 `2.8 / 32`，即每个编辑器单位相当于 1.4 个皮肤像素。调整尺寸时，`FirstPersonRenderer` 同比例移动手部接触点，保留皮肤手臂的绘制尺寸。第一人称原版皮肤手臂从同一时间线取得独立的掌心位置、腕部旋转和缩放。`fh_grip_main` 与 `fh_grip_support` 供右主手使用，`fh_grip_left_main` 与 `fh_grip_left_support` 供左主手使用。随包型号的主手臂保持原长，支撑臂沿局部 Y 轴为原长的 1.20 倍，宽度和厚度不变。宽臂与细臂的支撑臂尺寸分别为 4 × 14.4 × 4 和 3 × 14.4 × 4 个皮肤像素单位。平举时掌部浅嵌在枪托握位和护木下缘。循环时右手掌缘包入柄头，左臂保持原握点。`WeaponRigGameTests.editorPalmsTravelWithMesh` 检查两种主手设置下的柄头在掌缘内的深度。`WeaponRig.Mixer.hand` 把手部样本与绑定姿态组合，游戏动作中途切换时与枪身共享混合进度。

在 Blockbench 以 `first_person_eye` 为作者眼位，在 `animation.cycle_magazine_empty` 第 0 帧摆放整枪。导入器把该帧的 `first_person_root` 相对眼位的完整变换写成 `woodtrim.json` 的 `hipView`，并从同一帧生成四个手部绑定。随包右主手的 `hipView` 位置约为 `(0.177, -0.289, -0.245)` 格，偏航为 −4°。普通条件下可以用 70° 垂直视野、16:9 画幅复核手持构图。Minecraft 的世界视角继续响应鼠标，运行时按配置叠加机瞄、手部环境效果和装备过渡。`SightAnchor.solve` 读取 `sights.iron` 与当前模型骨骼，按瞄准权重对齐机瞄。`fovScale` 默认 1。HUD 读取本帧的有效瞄准权重、当前装备会话和瞄具。按住机瞄开火时，普通十字继续隐藏。

| 动作片段 | 游戏内触发与时间 |
|---|---|
| `inspect_chamber_loaded` / `inspect_chamber_empty` | 长按 V 检视。两者共享源片段，空膛变体移除 `refill_cartridge` 并隐藏该显示件。 |
| `cycle_magazine_empty` | `cycleTicks` 默认 32 刻，映射到源片段的 1.6 秒。关键帧、手腕、根姿态和 `fx_shell` 沿用 Blockbench 的源时间。随包工程的打开、后移起点、后移终点、前移起点和前移终点约为 0.387、0.465、0.619、0.710、0.929 源秒。`fx_shell` 在 1.35484 源秒关闭显示。 |
| `reload_chamber_empty` | 补给使用独立片段。第一人称右主手姿态的左手全程托住护木。右手打开枪机，松开柄头后送入补给道具，再合上回握。`refill_cartridge` 在片段中段贴着右手掌缘显示。装填时的整体姿势由工程内的 `first_person_root` 提供。服务器在提交点从背包扣除型号指定的子弹。 |
| `pose_compare`（2 秒） | 电能蓄力的前 8 刻映射到片段前半段，蓄满时保持中点。 |
| `tail_flex`（1.65 秒） | 开发用电能版有效使用后，在 4 个客户端刻的反馈窗口中取样。常规栓动步枪开火时，栓动型号使用闭合的静态部件姿态，整枪后坐由 `accepted` 视图轨道绘制。等待下一次点击时，`needs_cycle` 回到平举基准。 |

`woodtrim_view.json` 中的 `aim`、`accepted`、`equip` 和 `lowered` 由同名 Blockbench 片段生成。循环、检视和装填把根轨写进各自的刚体片段。`ViewmodelClips.linear` 按源时间采样。视图混合按状态、装备进度和低姿权重分别取样，循环和开火可叠加机瞄。开发样例仍有独立的 `charge` 和 `recover` 配置。第三人称、世界相机及物品栏沿各自路径绘制。

两种 WoodTrim 拉栓片段都由 `first_person_root` 提供枪身与双手的整体运动。动作轨先驱动手部，整组构图稍后跟进。固定 `first_person_eye` 时，枪口在约 0.425 源秒降到最低点，约 0.500 源秒偏到画面最左，约 0.655 源秒抬到最高，之后缓回平举。随包有余弹变体共享同一条 `view` 构图曲线。

按住瞄准拉栓时，`animation.cycle_aim_clearance` 在 `first_person_scene` 上移动整组枪和手，为后移的枪机留出第一人称画面空间。`aimOverlayClips` 为两种循环引用这条 Blockbench 轨道。导入器在同一源时刻合成父节点位移和原片段的根运动，将合成构图存入 `woodtrim_view.json`。循环的 `viewAimedVariant` 引用该构图。客户端按当前瞄准权重在平举和瞄准构图间混合。动作首尾接回原来的机瞄位置。

### 制作入口与生成目录

制作 WoodTrim 时编辑型号配置和本地 `.bbmodel` 源工程。源工程可放在 `art/weapons/bolt_action_rifle/`，Git 会忽略该位置的 `.bbmodel` 文件。仓库提交可重新打包的 `generated/` 资源。[型号配置](../art/weapons/bolt_action_rifle/weapon.json)

| 字段组 | 作者维护的内容 |
| --- | --- |
| `gameplay` | 服务端型号覆盖项，例如 `capacity` 与 `supplyItem`。随包 WoodTrim 明列容量、弹种、循环时长、射程、伤害和音效。装填节拍由工程标记生成。 |
| `presentation` | 动作槽到片段的绑定、第一人称显示参数、效果设置、资源 ID 与 `itemModel` 的物品展示设置。 |
| `bindings` | `parts`、`hands`、`eye`、`sights`、`muzzleAnchor` 对应工程中的节点。`clips`、`viewTracks`、`readyClip`、`reload` 和 `reloadMarkers` 对应动画与事件。`aimOverlayClips` 将瞄准位移层绑定到普通动作。`coordinates` 定义右手正交坐标轴、每格工程单位数和物品坐标原点。 |

保存本地 `.bbmodel` 后，从同一工程状态导出原生 glTF，选择 ASCII、比例 1、嵌入贴图与动画。仓库根目录运行 `python -B Scripts/import-woodtrim-first-person.py <glTF> --marked-project <本地源工程.bbmodel> --publish`，需要 Python、NumPy 和 SciPy。`--publish` 更新该型号目录下的 `generated/assets/` 与 `generated/data/`。`--check` 重新生成并只比较结果，差异返回退出码 1。`--output <临时目录>` 可单独输出候选。Gradle 从 `art/weapons/*/weapon.json` 的同级 `generated/` 收集打包资源。`Scripts/export-woodtrim.js` 的 `exportWoodTrimExperiments` 从同一配置的 `bindings.studies` 读取开发样枪使用的片段及窗口。`middle_turn` 和 `exterior_study` 的采样对照放在 GameTest 资源目录。

`write_meshes` 将整个型号写入一份 `models/item/bolt_action_rifle/bolt_action_rifle.obj`。每个顶层 `g` 对应一个独立网格，`bolt_action_rifle.mtl` 把枪身和弹药映射到各自的贴图。WoodTrim 有六个枪身组、一个 `fx_shell` 弹壳组和一个 `refill_cartridge` 整弹组。`bolt_action_rifle.json` 模型描述只组装六个枪身组。道具的 JSON 各选一组，库存中的 `cartridge_762x54r` 继承整弹模型。`refill_cartridge` 和 `refill_supply_round` 共用整弹几何，各自采样动画与显隐。作者新增独立活动件时，在工程里制作并在 `bindings.parts` 登记，导出器生成组和引用。

完整克隆型号时分配新的 `weapon` ID 和物品注册，给独立输出的 `presentation.model`、`rig`、`view` 设置独立资源 ID，并更新 `itemModel` 中对应的纹理引用。单纯更换参数时可沿用现有客户端 `parent` 继承入口，共享原型号的模型和动画。当前制作工具仍按完整模型编译；共享外观的现成例子见 `firearms/displays/firearm_greybox_field_rifle.json`。运行时加载阶段解析资源引用，播放阶段按动作取样。

WoodTrim 的双手以编辑模式的腕部变换为默认握姿。`cycle_magazine_empty` 第 0 帧、空膛待机和有弹待机都沿用这组位置、旋转和单位缩放。右手主手与左手主手各用自己的两条腕轨。制作时可切换 Edit 和 `animation.chamber_pose_loaded` 第 0 帧核对掌缘及手臂末端。右手为主手时，`fh_grip_support` 围绕护木上的掌缘放置左臂。调整支撑臂长度时，固定掌缘和腕部，只同步移动 `preview_support_skin` 与 `preview_support_sleeve` 靠肩的端面。用 `first_person_eye` 检查平举、检视、装填和瞄准过渡中，裸臂和衣袖靠肩一端的四个角是否落在画面底边以外。瞄准中的循环要按实际混合姿态检查。

`woodtrim.json` 的 `handBind` 保存腕部绑定，`skinMount` 保存手腕到掌缘的变换。导入器从 `preview_main_skin` 和 `preview_support_skin` 读取方臂几何，计算各轴比例、朝向和掌缘位置。手臂长度随 `skinMount` 导出，腕部动画仍可使用单位缩放。另一主手使用镜像的掌缘并保留其独立腕部轨。`FirstPersonRenderer` 从原版玩家模型取宽臂或细臂，把同侧掌缘贴在该位置。皮肤、袖层开关和臂宽由玩家决定。缓存的方臂在资源重载时更新。

网格、挂点和刚体轨在共同的枪身局部坐标系中烘焙，整枪旋转由根轨播放。各节点按自身及运动父节点的源键和 60 Hz 采样点烘焙，给道具加键不会改变手腕采样。

导入器从同一次 glTF 导出生成网格、贴图、四个腕部挂点、各动作的刚体与根轨以及道具显隐。`first_person_root` 的运动独立保存，整组绘制时应用一次。连续曲线以源关键帧和 60 Hz 的网格采样。刚体矩阵键可以额外保存阶跃边界的左极限，视图键用 `before` 表达同一规则，显隐使用源秒数和布尔值。运行时沿用现有播放和过渡对象。

WoodTrim 尾盖的 `02  Flat tail cap face` 是可整块选择的平面网格。16 边轮廓内使用 7 个共面四边形，glTF 将它们导出为 14 个同法线三角形。`02  Smooth tail cap rim` 使用平滑法线，端面与外圈之间保留硬边。两者与颈部共用 `尾段显示对齐` 的刚体变换。整枪按连续曲面和结构棱线设置平滑边界。同一网格内需要保留的硬边使用位置重合、法线独立的顶点。`Scripts/import-woodtrim-first-person.py` 将 glTF 的 `NORMAL` 转换后写入 `models/item/bolt_action_rifle/bolt_action_rifle.obj`。

`WeaponRig.Mixer` 保存最近绘制的姿态。动作在回位途中被打断时，下个动作从当前可见姿态混合。同一次装填里切到下一段时，腕部与整枪根姿态都以切段前最后显示的一帧为起点，再跟上新段的进度。装填内嵌构图与刚体使用同一个 `firstPerson.blendTicks` 和线性权重。随包值为 2 个客户端刻。独立视图轨仍使用各自的 `blendTicks`。回位完成时一次性恢复各部件的单位矩阵，后续静止帧直接绘制合并网格。

`WeaponRig.Mixer` 将同一动作段内持续可见、带有效变换的同一道具通道视作同一对象。检视中按右键时，整弹和其他部件使用相同的过渡权重。道具轨缺失、隐藏、缩放到零或切换装填段时，中断旧姿态的混合。重新出现时直接使用当前片段的姿态。`WeaponModels.evaluate` 直接使用混合结果，显隐仍由当前片段决定。

`WeaponModels.Frame` 通过 `WeaponClipBindings.sample` 每帧选段一次。活动装填根据快照的槽位和入账刻选定一个源时间。刚体、腕部、显隐和内嵌构图共同使用该时间。`FirstPersonRenderer` 对装备和低姿按当前权重采样 `equip`、`lowered`，并把结果作用在整组枪和手臂上。方形手臂使用玩家的 Minecraft 皮肤。Blockbench 中的 `iron_anchor` 和 `muzzle_flash_anchor` 分别导出为 `sights.iron` 和 `muzzle.position`。枪口特效大小和持续刻数仍是显示参数。

接触标记以 `seconds` 记录片段内的绝对源秒数。装填快照提供该标记发生的服务端刻，客户端分段映射到源动画时间，确认入账时精确取到对应的阶跃显隐关键帧。尚未收到确认时最多采样到接触前。切换到机瞄、回位或动作拒绝时，可沿用带膛内整弹的待机刚体片段。借用的待机片段只提供部件、双手与道具，当前动作仍由自己的构图轨控制。

### 第一人称显示参数

`assets/frostedheart/firearms/displays/bolt_action_rifle.json` 的 `firstPerson` 由 `FirstPersonDisplay.read` 在资源烘焙时读取。子型号可用 `parent` 继承，逐键覆盖该段。

| 字段 | 用途 | WoodTrim 随包值 | 缺省值 |
| --- | --- | --- | --- |
| `pivot` | 烘焙模型坐标中的枢轴，绘制和机瞄对齐共用 | `[0.5, 0.483, 0.835]` | 模型格中心 |
| `scale` | 枪身与手部接触位置的缩放倍数，正数 | `2.8` | `1` |
| `handReferenceScale` | 烘焙手部挂点时使用的比例，正数 | `2.8` | `1` |
| `blendTicks` | 客户端刻数，可为小数。设为 `0` 时立即采样新段 | `2` | `2` |
| `aimInTicks`、`aimOutTicks` | 瞄准权重从 0 到 1、从 1 到 0 的时长 | 沿用默认值 | 每刻 +0.24、−0.31 |
| `lowerTicks`、`raiseTicks` | 收起和恢复的完整时长 | 沿用默认值 | 每刻 +0.35、−0.20 |
| `recoveryTicks` | 动作结束后的本地回位时长，0 关闭 | 沿用默认值 | 7 刻 |
| `wallReach`、`wallFullAt` | 视觉响应开始距离和满权重距离，单位为格 | 沿用默认值 | 1.15、0.35 |

这些字段放在型号制作文件的 `presentation.firstPerson` 内。时长使用非负客户端刻数，支持小数。进出瞄准和收放的 0 至 1 刻都在下一个逻辑刻到达目标，渲染帧对相邻状态插值。距离需满足 `0 ≤ wallFullAt < wallReach ≤ 16`，无效距离组合沿用默认值。客户端展示只影响姿态，服务端 `WeaponHit.canFire` 独立使用 `WeaponMotion.WallProbe.DEFAULT`。回位开始时保存持续时间，动作中刷新显示资源不会改变已开始的回位进度。


手部挂点的位置按 `scale / handReferenceScale` 缩放。修改枢轴或手部参考比例时，需用同一份显示定义重新导出手部轨道。在 `animation.aim` 最后一帧，用照门缺口两侧内缘的中点与前准星柱的顶面中心核对构图。两个点应同时投到 `first_person_eye` 的屏幕中心，且视线在模型中无遮挡。`iron_anchor` 随举枪轨道导出，`SightAnchor.solve` 根据挂点和瞄准权重应用对齐。

在 Minecraft 原版光照路径中，`FirstPersonRenderer.firstPerson` 用 `RenderSystem.getInverseViewRotationMatrix()` 的转置修正持枪和双手的法线矩阵。方向光与第一人称法线使用相同的坐标系。光照贴图仍由玩家所在位置提供，枪身与腕部的姿态也继续参与着色。启用 Oculus 光影包时沿用光影包的手部光照路径。

## 手动低姿持握

默认按反斜杠 `\` 在平举与低姿间切换，可在控制设置中改绑“步枪低姿持握 / 抬起”。`WeaponInput.TOGGLE_LOW_READY` 复用当前物品会话。服务器仅在手动步枪空闲时受理，向持有者和追踪玩家同步 `Phase.LOW_READY`。低姿会收下枪身，保留存量和待循环标志，忽略射击与补给输入。再次抬起后接受新输入。换手、换槽或关闭会话会清除该姿态。

## 第一人称靠墙与冲刺姿态

持有上述物品并在第一人称操作时，`WeaponMotion.WallProbe.weight` 在眼位中心方向及持枪侧偏移方向各查询一次 Minecraft 方块碰撞形状，采用较近的挡点。距离以格计。距离大于等于 1.15 或射线落空时，收枪目标权重为 0。在 1.15 至 0.35 格之间权重线性上升，到 0.35 格达到 1。冲刺直接把目标权重设为 1。每客户端刻最多增加 0.35、减少 0.20，渲染帧在相邻刻之间插值。枪身和两个手部接触点共享根变换，收枪越深，右键瞄准的显示权重越低。以上是 FH 内置显示参数。`WeaponHit.canFire` 在服务端提交时复查冲刺和这两条短射线。受阻的射击给持有者一次空击反馈，保留余量。退回空地后需要重新点击。

## 检视与补给的分离

手动枪械的持有会话有效且空闲时，长按 V 达到 300 毫秒开始检视。再经过 780 毫秒到达阅读姿势，继续按住会保持该姿势。松手隐藏读数，`WeaponMotion.InspectionGesture` 从当前进度回放检视，完整回程约 420 毫秒。切枪、失焦、打开菜单或开始冲突动作会取消手势。短按 V 松手发送补给意图，服务端进入 `REPLENISHING` 后才播放装填。长按 V 读取同步状态，无弹药结算。数字支持 F1 隐藏。

在 Blockbench 的动画模式查看 `animation.inspect_chamber_loaded`，其中 `first_person_root` 带动枪身、双手与道具。导出后的 `woodtrim/inspect_chamber_loaded.json` 同时保存根姿态和各部件轨道。修改检视后，使用上述完整导出命令重建。

`bolt_action_rifle.json` 的 `inspect.loaded` 与 `inspect.empty` 共用检视动作，空膛变体 `inspect_chamber_empty` 隐藏 `refill_cartridge`。入场时双手把枪身带向画面左上。支撑手保持握点，操作手从画面右下接触拉柄。阅读姿势把机匣开口摆在画面中央附近。HUD 与片段共用 `WeaponItem.inspection()`。`WeaponClient.lensView` 在检视入场、停留和回位期间让世界视角和 FOV 继续由常规输入控制。逐帧验收规格见 [WoodTrim 膛内道具运动](../art/woodtrim-chamber-motion.md)。

拒绝请求时，服务器向持有者发送 `REFUSED`，客户端播放失败提示音。第一人称只有在当前视图或镜头资源定义了 `refused` 轨道时才切换到该轨道，随包栓动步枪保持原姿态。已有的开火反馈优先于拒绝反馈。

## 开火特效

已确认的 `WeaponSnapshot.SHOT` 用收到事件时的客户端刻和刻内小数启动开火反馈。`animation.accepted` 的位置和旋转轨道分别控制后移和上抬。随包 `accepted` 进入混合时间为 0，允许叠加机瞄。在 20 TPS 的 4 刻反馈窗口内，位移和俯仰峰值分别在约 19 和 64 毫秒，随后有一次小幅反向收束。

显示定义用 `muzzle.position` 定位闪光，坐标和 `muzzle.size` 使用导出网格单位。随包栓动步枪的大小为 0.135，持续 `muzzle.ticks = 1.6` 客户端刻，20 TPS 下约 80 毫秒。`muzzle.texture` 指定可替换的透明贴图。强度按剩余时间比例的平方衰减。`muzzle.surfaceLight` 是局部方块光亮度，范围 0–15，默认 0，此型号为 12。该亮度作用于当前绘制的枪身和第一人称手臂。第一、第三人称共用闪光时钟。`REFUSED` 继续播放提示音。真实方块接触生成该表面的碎屑，已结算的实体命中显示原版 `CRIT` 粒子。落空时只有开火反馈。

## 服务端边界

- 每个注册物品绑定不变型号；物品 NBT 保存实例、余量以及手动版待循环标记。服务器第一次绑定真实持有物时才写入无 ID 的灰盒实例。会话和计时不进存档。
- 启动和提交分别检查当前主手。原版接受的选槽、换手和丢弃等实际变更会让旧会话失效。客户端未上报的短暂切出无法由服务器推测；收到明确取消之后才作废未完成事务。需求的同刻行为按服务端处理顺序，不对先提交的动作倒账。
- 通过近身空间检查的射击扣费一次，落空、命中远处方块或 Forge 拒绝伤害同样已扣费。方向读取服务器最近的玩家旋转；读取已加载的方块视图，碰撞形状的邻格读取也走同一视图，缺口停止。步枪射程默认为 24 格且可配置，一次实体查询取挡点前最近交点，走原版 hurt 步骤。没有新增投射物；只监听投射物或近战专属事件的其他模组不能由此判定兼容。
- 主库存只在收到合格补给意图及到达弹量更新点时检查。计时集合只维护有待提交或收尾的动作。`WeaponSnapshot` 同步绑定、阶段、时长、当前追踪快照和结果。原版 NBT 装备和库存包另计。不因渲染帧发包。

服务器在各音效对应的动作节点播放给附近玩家。

## 数据归属与动作边界

`WeaponServer` 负责 Forge 事件订阅、网络收发和每台服务器的调度器生命周期。`WeaponActions` 处理输入及各动作的提交和取消。`ViewmodelMotion` 只在客户端刻推进权重，渲染读取已保存的相邻姿态。

公共代码在 [firearms](../src/main/java/com/teammoeg/frostedheart/content/handheld/firearms) 和 [firearms/client](../src/main/java/com/teammoeg/frostedheart/content/handheld/firearms/client)。型号制作入口仍为 [weapon.json](../art/weapons/bolt_action_rifle/weapon.json)。

| 数据 | 所有者 | 生效时间 |
|---|---|---|
| 物品固有存储方式、初始值及默认规则 | `WeaponItem.Defaults` | 物品注册 |
| `input`、`storage`、`reload`、`feedback` | `WeaponDefinitions.Model` | 数据加载时解析一次，各物品实例共享。作者继续使用原有 JSON 键 |
| 持久库存与当前存储形态 | `WeaponItem` 的物品 NBT | 在提交标记或重新绑定时更新 |
| 按住的操作、当前动作、计时与取消 | `WeaponActions.Session` | 更换物品或取消会话时释放 |
| 展示片段与附加动画 | `WeaponModels`、`WeaponRig` | 客户端烘焙时加载。原版皮肤套用工程手腕轨，取消额外的 `supportOffset` 修正 |

`WeaponDefinitions.readModel` 在载入时核对内置 `loose` 和 `magazine_exchange` 与 `store` 的组合。发生冲突会给出型号和字段警告，沿用上次可用定义。缺少有效的 `shotSound` 或 `cycleSound` 时对应事件静音，补给声音缺省为 `minecraft:item.crossbow.loading_end`。

`WeaponItem.applyDefinition` 在重新装备或开始新动作时恢复已经提交但收尾被取消的自动循环状态，不再扣库存。手动循环仍保留待循环状态。取消由装备会话先行处理，自定义输入无法拦截取消。

`firearms-9` 要求客户端与服务端同步更新。`WeaponInput.bind` 传递槽位及注册物品 ID，普通意图只传操作、会话和序号。主输入成对发送按下、松开，由服务端将松开交给此次按下持有的行为。普通单击会多一个松开意图，持续按住期间没有每刻输入包。服务端快照已移除 `releaseInput`。检视与低姿态分别通过 `supportsInspection()`、`supportsLowReady()` 决定。

开发样例用自己的显示配置声明 `extraClips` 和 `chargeIndicator`。附加片段共享基础轨道，不能将样例片段写入正式骨架。`WeaponRigGameTests.dataDrivenWeaponSlots` 覆盖基础轨道复用和附加片段隔离。

AgentBridge 的 `inspection` 同时读取最新客户端状态和最近绘制的画面。先对照 `action`、`step` 与 `renderedAction`、`renderedStep`，再比较 `slot` 与 `renderedSlot`。动作边界可能先更新状态，下一帧才刷新画面。`clientTick` 和 `renderedAtTick` 分别标明两个采样时间。

## 添加型号与机制

固定仓与可拆匣型号都通过 `WeaponItem` 注册。单枪服务端定义位于 `data/<namespace>/firearms/models/<物品路径>.json`。省略行为字段时沿用注册机制的默认规则，物品兼容关系由数据明确指定。服务端在动作开始时固定本次补给种类、数量上限、时长与标记。在当前动作中已排队的输入沿用接收时的规则，热重载后新发起的动作读取新定义。外观位于 `assets/<namespace>/firearms/displays/<物品路径>.json`。

| 维护任务 | 入口与约定 |
|---|---|
| 添加沿用规则的型号 | 注册一件物品。用 `trigger`、`reload`、`capacity`、`roundsPerStep`、`reloadTicks`、`feedTicks`、`cycleTicks` 定义行为。`supplyItem` 为物品选择条件，`shotSound`、`cycleSound`、`refillSound` 为声音事件 ID。`firearm_greybox_field_rifle` 是固定仓型号示例，其服务端资源与开发物品一同打包。 |
| 增加 Java 机制 | `WeaponDefinitions.registerTrigger`、`registerReload` 接受具名规则。`WeaponTrigger.Context.wakeAfter` 可以按服务端刻唤醒持续输入。`ReloadMechanism.Action` 定义分段、提交、推进、退出回调、会话取消和实际转移数量。`WeaponItem.createHeldMechanism` 建立每次装备的 Java 输入处理器。`HeldMechanism.snapshot` 在状态边沿发送具名 NBT 展示字段，`MechanismState` 保存物品的持久数据。 |
| 调整装填与打断 | `reloadCadence.empty` 和 `reloadCadence.loaded` 分别设定 `prepareTicks`、`insertTicks`、`finishTicks`。准备和收尾可为 0，每次送弹至少 1 刻。`contactTicks` 默认等于 `insertTicks`，可在 1 到 `insertTicks` 刻之间设定更早的提交，`feedTicks` 覆盖送弹时长时同比缩放提交位置并取整。`roundsPerStep` 控制每段送弹数量。允许部分转移时，`splitMarkers` 可将批次拆为分笔提交。`interruption` 可设为 `reject`、`at_marker`、`after_step`。逐发装填在完成对应边界与收尾后执行暂存的主输入，切槽时清除暂存。 |
| 更换外观 | 显示定义可用 `parent` 继承。`model`、`rig`、`view` 分别引用网格、刚体动作和独立的第一人称构图曲线。`props` 按部件名声明临时道具。道具可设 `model` 指向单独网格，空对象使用组合模型中的同名网格。当前动作优先使用片段内的 `view`。借用待机片段时，当前动作保有自己的构图。`observer` 可覆盖观察者的显示定义。`clips` 的名称、`window`（源秒数）和 `markers`（`event` 对应的 `seconds`，单位为原片段秒且必须落在该窗口内）在烘焙时解析。`requires` 列出需要共同存在的接触通道，缺失时仅该绑定改用父槽或基础动作。可选 `camera` 曲线清单仅向持有者的显示相机提供角度偏移。 |
| 增加叠加动画或效果 | 图层声明 `bones`、`clip`、`time` 和可选的 `weight`（默认 1）。驱动值可以是常量、快照字段、`aim`、`empty`、`loaded`，或 `{ "clock": "primary_charge", "ticks": 8 }`。`additive` 表示相对绑定姿态的增量。`effects` 用动作槽和具名标记绑定效果；`WeaponCueEffects.register` 登记客户端回调。 |

持续输入的 `frostedheart:repeating` 和固定次数的 `frostedheart:burst` 支持 `repeatTicks`（默认 6 刻）。`burstCount` 默认 3，`finishBurst` 默认 true，即松开可完成本轮；失去装备会话会取消之后的预约。`WeaponItem.chamberSupply` 读取实际入膛的物品 ID。

### 组合触发、供弹和装填

| 字段 | 作用 | 常用值 |
| --- | --- | --- |
| `trigger` | 解释玩家输入 | `frostedheart:semi` 每次按下请求一次动作，`frostedheart:repeating` 长按重复，`frostedheart:burst` 点放，`frostedheart:charged` 蓄力 |
| `store` | 决定供应来源与状态写入 | `fixed` 使用枪内仓，`detachable` 读取实际装入的弹匣。电能样枪使用 `energy` |
| `cycle` | 决定射击后的供弹方式 | `automatic` 在本次射击结算时送下一发，`manual` 等待下一次主输入执行循环，电能样枪使用 `none` |
| `reload` | 决定如何补给 | `frostedheart:loose` 从物品栏逐发补给固定仓，`frostedheart:magazine_exchange` 交换可拆匣 |

制作半自动弹匣枪时，在型号定义中同时指定 `trigger: frostedheart:semi`、`store: detachable`、`cycle: automatic`、`reload: frostedheart:magazine_exchange`，以及兼容的 `magazines` 和换匣时刻。固定仓半自动可配 `store: fixed`、`reload: frostedheart:loose`，再提供 `supplyItem` 与容量。`WeaponItem.spend` 只消耗当前用量，`WeaponActions` 按型号触发内部供弹。半自动持有主输入期间无射击预约。切换存储类型时，仍有内容的旧物品保留原容器并可消耗其内容。保持装有旧容器的物品需要原兼容定义才能继续补给。

手动循环可在 `bindings.actions` 绑定 `cycle.feed`（有余量，须有 `chambered` 标记）和 `cycle.empty`（无余量）。导出器写出 `cycleTiming`。`WeaponActions` 到事件刻更新膛位，片段结束时恢复主输入。省略该变体时走 `cycleTicks`，在结束点更新膛位。`inspection` 提供请求槽、下一事件，以及最近第一人称渲染的片段、源秒数和回退原因。

### 指定子弹、弹匣与换匣时刻

| 作者要改的内容 | 入口 | 示例 |
|---|---|---|
| 固定弹仓接受哪些散弹物品 | 枪的 `gameplay.supplyItem` | `"frostedheart:cartridge_762x54r"` |
| 这把弹匣枪接受哪些匣 | 枪的 `gameplay.magazines` | `"#frostedheart:greybox_carbine_magazines"` |
| 一个弹匣装多少、装哪些物品 | 为已注册的 `MagazineItem` 写 `data/<namespace>/firearms/models/<弹匣路径>.json`，填写 `capacity` 与 `supplyItem` | [短弹匣，5 发](../src/main/resources/data/frostedheart/firearms/models/firearm_greybox_short_magazine.json)、[标准弹匣，12 发](../src/main/resources/data/frostedheart/firearms/models/firearm_greybox_magazine.json) |

`supplyItem` 和 `magazines` 可以是一个物品 ID、一个以 `#` 开头的物品标签，或混合列表。枪从背包选装弹最多的兼容匣，平手按背包槽序。实际枪容量取已装匣容量加一个膛位，取下弹匣后仅剩膛位。新装入的同种子弹以物品 ID 和数量保存，混装时记录具体物品的次序；取弹从最后装入的一发开始。更改兼容规则影响后续装入，已装入的子弹和已拆下的匣保留各自的内容。

换匣样例见[开发卡宾枪](../src/main/resources/data/frostedheart/firearms/models/firearm_greybox_carbine.json)。`magazineTiming` 支持 `stow`（收匣）、`insert`（插匣）、`drop`（弃匣后插匣）、`retain`（一个完整片段中收匣后插匣）和 `swap`（背包满时成对交换）。可在动作名后加 `.loaded` 或 `.empty`，按动作开始时的膛位选择时序和动画。`ticks` 和各事件刻从片段起点计时。`magazineRemoved`、`magazineInserted` 和 `magazineExchanged` 转移对应库存。除单独收匣外，可在最后一个所有权事件后绑定 `chambered`。自动循环枪在完整换匣结束时也会填补空膛。收匣提交时背包变满，会进入已定义的 `swap` 动作，配对交换在自己的事件刻发生。省略 `swap` 时，当前收匣结束并保留原匣。

从 Blockbench 制作时，示例写法为 `bindings.actions["reload.magazine.insert.empty"] = {"clip":"insert_short","markers":{"magazineInserted":"new_mag_seated"}}`。`insert_short` 是 `bindings.clips` 中的片段，`new_mag_seated` 是片段里的标记名。从同一标记导出客户端源秒数和服务端提交刻，工程生成的同名动作替换 `gameplay.magazineTiming` 或 `gameplay.cycleTiming` 的对应条目。开发卡宾枪仍继承栓动步枪外观，完整换匣画面需要对应模型和片段。

### 逐发装填

`LooseRoundReload` 按初始膛位选择 `reload.empty` 或 `reload.loaded`，依次调度 `start`、一次或多次 `insert` 和 `finish`。接受请求时记录可装空间和补给量的较小值作为上限。`roundAccepted` 由服务端转移库存。每次 `insert` 结束前保留该段的播放时长，结束时按实际余量和剩余上限决定是否继续。下一段从同一服务端刻起算。`WeaponActions.tickReload` 先发布当前段的成功入账，再发布下一阶段。`WeaponSnapshot.ReloadView` 携带阶段序号、槽位、提交时刻和游标。

装填中途耗尽补给时，如果当前段成功送弹，从该段末尾接 `finish`。如果起手后无补给或下一次提交失败，则按已成功转移的数量选择 `abort` 或 `abort.loaded`。零入账使用当前持握姿态做过渡并保留原膛位。已入账的回位复用作者的收尾动作，由 `closeAction` 在收尾结束时写入最终膛位。中途切槽撤销剩余步骤，已入账余量保留在原物品。待机 `idleSlot` 和长按 V 检视读取物品上的实际膛位。显式装填槽可沿用配置的父槽。缺少阶段绑定或提交标记不匹配时，该阶段回退到持握姿态。

在两条装填动画分别标记 `feedStart`、`roundAccepted` 和可选的 `insertEnd`。空膛的前两个标记为 0.900、1.550 源秒，片段长 2.350 秒。有弹分别为 1.831、2.490 源秒，片段长 3.240 秒。默认以 `roundAccepted` 结束送弹。在每秒 20 刻时，空膛的起手、单次送弹和收尾分别为 18、13、16 刻，有弹分别为 37、13、15 刻。导入器从相同标记生成客户端窗口和服务端默认节拍。`idle.loaded` 定格在单独的 `chamber_pose_loaded` 第 0 帧。

`animation.reload_chamber_empty` 的 `refill_cartridge` 在 `feedStart` 前隐藏。默认在源时间 0.900 秒、操作手已到达取弹位置时，以原尺寸显示并继续沿作者的位移曲线运动。重复送弹段从同一 `feedStart` 取样。

`animation.reload_chamber_loaded` 使用两条道具轨。`refill_cartridge` 在起手代表取回的旧弹，在后续送弹段起点代表已经留在开口的上一发。`refill_supply_round` 随送弹手进入半埋位。前一次送弹的末帧和下一段起点共用相对机匣的半埋位，下一发压入时上一发才向下让位。最后一次成功送入的弹保持半埋，直到收尾的前推开始。`finish` 和 `abort.loaded` 都从同一位置接续，收尾轨终点对齐 `idle.loaded`。`roundAccepted` 仍是库存提交点。

空膛装填、膛内有弹补弹与射后拉栓时从弹仓送入下一发，都以有弹补弹第二发在 Blockbench 的半埋姿势为准。空膛和有弹两种补弹在前移前保持该枪身局部姿势，射后拉栓先从仓内低位过渡到这个位置。弹体前移和活动部件沿枪身方向同步，高度随前移平滑接到 `idle.loaded`。`--marked-project` 同时读取完整片段长度和标记，保留 glTF 最后一个关键帧之后的停留。

该片段的 `middle` 位置和旋转、`front` 位置在首帧使用线性插值。这样 Blockbench 的原生 glTF 导出会保留前推区间的连续动作。道具的二值显隐仍用阶跃轨。

`WeaponClipBindings.resolveHeld` 在 `Cue.CYCLE` 没有显式动作槽且还有余量时选择 `cycle.feed`，其绑定为 `cycle_magazine_loaded`。两种循环均按各自的源片段生成。源片段的共用轨完全一致时，运行包只保存有余弹版本的差异轨，当前差异为整弹和显隐。编辑某个源片段使构图或时长分开后，导入器会生成独立片段。服务端仍在 `closeAction` 写入最终膛位。循环中的机瞄叠加由制作配置的 `bindings.aimOverlayClips` 指定。

可拆匣规则 `MagazineExchange` 在有空槽时分开提交旧匣和新匣。背包已满时与新匣的槽位配对交换。按住潜行装填会选择显式丢弃路径。库存、枪内和地面在各自节点接管整件弹匣和其中的 NBT。膛位单独保存。`ChargeChannels` 的余额保存在物品内，两个按住计时器只属于当前装备会话。开发型号用主输入与副通道键（默认 G）分别蓄能，反斜杠切换两路的分配并取消已有手势。

观察者首次追踪时收到当前阶段，包括待机。`TrackedWeapons` 按持有者保存播放和修订号，并把物品 UUID 指向当前持有者。旧持有者离开或发来迟到状态时，新持有者沿用自己的播放进度。后续更新按装备会话和修订号排序。`WeaponItemRenderer.poseArms` 按实体 ID 读取会话，并直接比较主手物品的 UUID 数据，处理装备和动作快照到达顺序不同的情况。只有物品上下文的模型渲染继续使用物品索引。`TrackedWeapons.View` 随装备会话持有观察者的播放对象，并在第一次绘制时创建 `WeaponModels.Frame`。同一会话沿用该帧的过渡历史，解绑、换持有者、离场和切换世界时释放。新观察者按当前标记恢复持续表现，已经过去的一次性标记从下一次新提交继续。开发桥的 `inspection` 命令可读取当前输入条件、绑定、HUD 时钟、片段槽位和提交游标。

## 验证

Forge GameTest 命名空间 `frostedheart_firearm_greybox`。默认启动覆盖步枪注册、创造栏、装填和使用。带开发属性运行时另外覆盖电能原型的动作。测试使用本地游戏世界、真实方块和 Forge 事件，不等同于真实客户端输入、延迟、全模组包或百人压测。逐帧对照使用相同画幅、手持投影、主手、源片段和源秒数。录制完整动作，检查道具显隐、手部接触是否连续，并核对输入打断后的恢复。导出回归用 `python -B Scripts/tests/verify_weapon_export.py <glTF> <本地源工程.bbmodel>`。


## 连续实机诊断

开发客户端 AgentBridge 的 `heldframes <1..240>` 在各客户端刻的首个可用渲染帧保存完整视野 PNG 及同帧 `inspection` 数据。使用 `clientTick` 差值检查漏刻，按 `action`、`step` 和渲染编号核对阶段，再查看连续 GIF。图像读回会占用渲染线程，PNG 由最多四项在途写入处理。帧时间测量应与录屏分开。观察者回归 `WeaponRigGameTests.observerAnimationIsolation` 验证 16 个独立时钟的矩阵及缓存，实际多人联网和 GPU 负载仍需单独测试。
