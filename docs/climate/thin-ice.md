# 薄冰开裂与回冻

- Status: `Partial`（相变与裂纹规则见下文，客户端观感、音效和大面积冰面的性能仍待实测）
- Last verified: `2026-12-02`（0°C 融化与潜热裂纹）
- Scope: `frostedheart:thin_ice`、`frostedheart:layered_thin_ice` 的踩踏、冲击、温度裂纹与堆叠
- Primary code anchors: `ThinIceBlock`、`LayeredThinIceBlock`、`ThinIceEvents`、`ThinIcePhaseData.meltCrackStage`、`MinecraftThermalInput.sampleMaterialTemperatureWithEstimate`、`EntityMixin_ThinIceLanding`、`FHBlockStateGen.thinIce`、`ThinIceGameTests`

## 阶段与踩踏

完整薄冰为 `crack=0..3`：0 完好，1/2/3 为三级裂纹；再推进一次破碎。分层薄冰的总承受次数为 `ceil(L/2)`，L 为厚度 1..8：1–2 层承受 1 次、3–4 层 2 次、5–6 层 3 次、7–8 层 4 次。裂纹级数记录已经承受的推进次数，不是厚度。

服务端 `stepOn` 与 `LivingTickEvent` 收集当 tick 的接触（后者补齐 1.20.1 静止服务端玩家可能不逐 tick 调用 move/stepOn 的情况），`ThinIceEvents.endTick` 对每块被踩冰仅判定一次。同踩取最剧烈动作，不叠加人数。活体触发，包括创造模式玩家；旁观玩家与非活体不触发。创造玩家实际站在冰面上时使用相同规则，悬空飞行不算踩踏。潜行优先；否则水平位移平方小于 `1e-6` 视为站立，移动时按 sprint 标记区分跑步。

| 动作 | 每 tick 成功概率 | 成功后的冷却 |
| --- | --- | --- |
| 潜行站立/移动 | 1/96 | 96 ticks |
| 正常站立 | 1/24 | 24 ticks |
| 走路 | 1/12 | 12 ticks |
| 跑步 | 1/4 | 4 ticks |

单位为 game tick；20 TPS 下 24 ticks 为 1.2 秒。失败不进入冷却。scheduled block tick 仅为冷却令牌，到期不自动推进裂纹。离开后停止普通踩踏推进，保留裂纹。站立首次成功平均约 24 次抽样，成功之间再加约 24 ticks 冷却；整块破碎时间随机，不保证固定撤退时间。

分层碰撞与外观一致，每层 2/16 格。低层通过 `entityInside` 补充触发：实体落地且脚底距冰面小于 0.05 格，避免 vanilla `stepOn` 指向下面的方块。`ThinIceBlock.stepOn` 仅接受与实体 `getOnPos()` 实际支撑位置一致的接触，防止单层薄冰上方的普通踩踏同时损伤下方完整薄冰。

## 冲击、堆叠与破碎结果

`LivingJumpEvent` 起跳按高度 1 格冲击，落地用 `fallOn` 的实际坠落距离 h（格）；单层低表面通过 `EntityMixin_ThinIceLanding` 更正 `Entity.checkFallDamage` 中 `Block.fallOn` 的目标，补齐 legacy 采样落到下面方块的情况。此补丁在摔落伤害判断之前执行，创造模式免伤仍可产生冲击；它只更正单层采样错位，并且只调用一次 `fallOn`，不把同一次冲击传给下方的冰。h<1 没有冲击；否则推进 `floor(h/2)` 级，小数部分再作为概率推进一次。最多计算 4 级，足以破坏任何厚度。冲击绕过已有冷却；有效冲击后，只要冰仍存在，就重新开始 24 ticks 冷却，包括概率未造成裂纹的冲击。后续冲击仍能绕过。普通摔落伤害继续交给父类。

两种方块机械破碎均无掉落。完整薄冰检查六面相邻的实际 `minecraft:water` 方块（含水源、流水，含上下，不含含水方块）：有水则原位变水源，否则变空气。分层薄冰无论是否邻水，均按自身层数生成非水源流水：1～7 层对应流水 amount 1～7，8 层封顶为 amount 7，绝不直接生成水源。后续水流传播和水源再生仍遵循原版流体规则。检查不主动加载邻区块。不传播裂纹。破碎粒子和声音使用 level event 2001；阶段声音仅在成功改变裂纹时播放，1/2 级音量 0.15，3 级 0.9，音调均为 1.0，音源 `FHSoundEvents.ICE_CRACKING`。一次冲击跨级仅播放结果阶段的声音。

分层可继续堆叠至 8 层。`LayeredThinIceBlock.inheritedCrack` 以
`newCrack=ceil(oldCrack * newTotalStages / oldTotalStages)` 继承损伤比例；完好仍为完好，同一承受次数档位不改变损伤。已有冷却保持到期时间。

## 0°C 融化、热裂与冷修复

默认 `frostedheart:state_transition` 配方把普通冰、完整薄冰、分层薄冰的加热相变平台设在 **0°C**。普通冰吸满 390800 J 潜热变成完整薄冰，完整薄冰再吸满 369200 J 变成水源。分层薄冰的加热相变目标为空气。水源冷却到 −5°C 进入结冰相变，完整薄冰冷却到 −20°C 进入变成普通冰的相变。源表为 `src/datagen/resources/data/frostedheart/data/state_transition.xlsx`，生成配方位于 `src/generated/resources/data/frostedheart/recipes/state_transition/`。

- `ThinIcePhaseData.meltCrackStage` 从现有材料的加热分支读取融化进度 `p = (H − Hs) / (Ht − Hs)`。`H` 是当前焓，`Hs`、`Ht` 是编译后的起止焓，单位均为 J。`MaterialThermalLaw.Transition.progress` 将 `p` 限制在 0–1。局部环境估值可以用于冷修复，热裂需要实际加热分支。
- 融化进度达到 25%、50%、75% 时，完整薄冰显示一、二、三级裂纹。分层薄冰最多显示 `fractureStages(state) − 1` 级热裂，融化完成时由材料相变移除。机械损伤更高或融化进度回退时，已有裂纹保留并按冷修复规则愈合。
- 修复按材料温度 `T` 判定，要求 `T < −5°C`、六面邻水且冰面没有可触发踩裂的活体。每秒累积 `G × (−5 − T)` J，`G = ln(2) × C / tHalf`（W/K），`C` 为完整薄冰容量（源默认 5400 J/K），`tHalf` 取 `FHConfig.COMMON.THERMAL_RUNTIME.dormantTemperatureHalfLifeSeconds`（源默认 1800 秒）。每级修复消耗水源冻结潜热的 1/4（源默认 90800 J）。

## 生命周期与性能边界

随机刻发现进入融化分支或满足冷修复条件的位置，每 20 刻更新活跃位置。强热流可能在两次更新间跨多个裂纹阶段。材料暂不可读时热裂等待下一次采样，未加载或非 entity-ticking 的区块暂停玩法更新。材料焓由热场及休眠材料存档持有，薄冰附加存档只记录部分修复进度。

存档位于各维度 SavedData `frostedheart_thin_ice`，NBT `progress` 列表记录 `position` 与负数 `work_j`，方块更换时清除该位置进度。旧存档中的正数热裂工作值在读取时丢弃，已有方块裂纹和材料焓继续由各自的存档持有。裂纹保存在 BlockState，冷却由 vanilla scheduled ticks 保存。`randomTickSpeed=0` 停止热裂与修复，普通踩踏与冲击继续生效。

旧世界相同 ID 使用新规则，新增 crack 默认 0、既有层数保留。普通挖掘、精准采集和掉落继续使用既有 loot 与 `IceBlockMixin_Melt.playerDestroy`。保留随机冰面，顶面使用原版 `destroy_stage` 纹理叠加裂纹。`FHBlockStateGen.thinIce` 为裂纹叠层使用 `translucent` 和顶面 `ForgeFaceData.color=0x66FFFFFF`（40% 不透明度），让裂纹透出冰面颜色、降低黑色对比度，阶段仍由纹理密度区分；没有新冰锥或通用碎裂框架。

## 验证与反馈

自动测试入口为 `ThinIceGameTests`，测试 namespace `frostedheart_thin_ice`，已列入 `build.gradle` 的默认测试 namespace 列表，沿用 `phase0a_empty.snbt` 空结构。温度统一与创造交互修正通过 110 项回归，最后细化落地目标后 7 项薄冰专项全部通过，包含本体/环境温度反差、陈旧 checkpoint 和上下叠冰落地；详细记录见[本轮开发日记](../../diary/2026-10-18_16-16-28_thin-ice-material-temperature-and-creative.md)，此前原型验证保留于[原型日记](../../diary/2026-10-18_14-30-27_thin-ice-mechanics-and-phase-work.md)。

已收到用户观感反馈：原裂纹颜色过深，现已调为 40% 不透明度；调整后的客户端效果待复核，资源检查见[调浅日记](../../diary/2026-10-18_16-51-46_thin-ice-lighter-cracks.md)。系统性试玩仍需覆盖潜行/走跑/起跳的节奏、顶面裂纹透明排序、细微/明显音效的辨识度、流体更新及多人表现；热裂/修复的实际等待时间与大量冰面下的性能也尚未实测。设计确认与后续真实反馈追加在[讨论](../../discussion/2026-10-17_23-27-52_ice-caves-and-thin-ice.md)。

最后代码检查修正了普通踩踏沿 legacy 位置误传给单层冰下方完整薄冰的问题，新增真实移动/碰撞路径回归，最新 8/8 薄冰专项通过。2026-10-18 16:39–16:55 的客户端正常保存退出，没有薄冰加载或执行异常；现有 ERROR 与前一轮客户端日志一致。该会话唯一资源加载在 16:40，早于 16:51 调浅调整，因此不作为调浅效果验证。日志存在一次保存之后的 4.4 秒 tick 落后，不能据此归因于薄冰或确认性能。详见[代码与日志检查日记](../../diary/2026-10-18_17-07-48_thin-ice-code-and-client-log-review.md)。
