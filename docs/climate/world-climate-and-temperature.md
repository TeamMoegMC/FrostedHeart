# 世界气候与环境温度

- Status: `Current`
- Last verified: `2026-12-20` (sections 6 and 7: open-sky `20 W/K` + lateral `12 W/K` far-field cooling with `1.0..2.5x` wind scaling, explicit per-tile `skyY`, spatially-bucketed order-preserving analytic field index, and decoupled `1,800 s` sensible / `30 s` phase dormant half-lives); `2026-12-28` (section 9: climate tracks and forecast band in the save); `2026-11-28` (section 3, the wind), `2026-11-20`（第5、8节和气温计小节的取温接口），`2026-11-19`（统一背景、材料读数、固体接触与相变），`2026-11-17`（第7节：能量塔中心额外5°C、到边缘归零的平滑增温及消费者接线）；`2026-11-15`（第4–6节：连续海拔、覆盖层气候滞后、逐格热场背景）
- Scope: 逻辑气候时钟、长期事件、局部白幕、覆盖层气候滞后、自然/mesh/analytic 温度合成、红外视野、方块状态消费者
- Primary code anchors: `WorldClockSource`, `WorldClimate`, `CoveredClimateHistory`, `ClimateCover`, `ClimateCoverColumns`, `LevelChunkMixin_ClimateCover`, `NaturalProfile`, `MinecraftEnvironmentCapture.naturalProfile`, `ClimateEventModel`, `ClimateEventTrack`, `InterpolationClimateEvent`, `WhiteCurtainDescriptor`, `WhiteCurtainFieldModel`, `WhiteCurtainInfo`, `WorldTemperature.getTempAtBlock/naturalAir`, `ThermalAnalyticField`, `ThermalAnalyticFieldIndex`, `MinecraftThermalInput.sampleAirTemperature`, `MinecraftThermalInput.captureInfraredSnapshot`, `BlockScanner.RoomData.calculateTemperature`, `TownThermalProjection`, `MinecraftThermalInput.sampleWeightedAirTemperature`, `InfraredViewRenderer`

本文只描述当前源码行为。所有温度若无特别说明均为摄氏度；“修正”表示摄氏度增量。

当前公式与新热模拟引入前的旧玩法并不等价；保留原配方不代表原供暖、作物和玩家效果已还原。具体差异、公式反例和验证边界见[旧玩法数值对照](thermal-legacy-gameplay-parity.md)。

正式运行时按请求的精确xyz求值区域共享空气场。旧`continuousAir`及`continuousAirBackend`选择项已经退役；当前配置、区域粗细档和保存合同见[运行时控制](thermal-runtime-control.md)。
同 Brick 的空气不再只有一个温度；live/dormant 查询、依赖失效和新版空间存档见
[连续空气实现](continuous-air-runtime.md)。现有解析场、辐射和材料红外合成规则继续适用。

## 1. 气候状态与更新节奏

`ClimateCommonEvents.attachToWorld` 给所有 `dimensionType().hasFixedTime() == false` 的维度挂载 `FHCapabilities.CLIMATE_DATA`。初始预设事件只在主世界创建，但能力本身不限于主世界。

`WorldClockSource` 从 Minecraft `dayTime` 派生逻辑秒数，并显式吸收 `/time` 与睡眠跳时：

```text
1 logical second = 20 game ticks
1 climate hour   = 50 logical seconds = 1000 game ticks
1 climate day    = 24 climate hours    = 1200 logical seconds = 24000 game ticks
1 climate month  = 30 climate days
```

每个服务端维度 tick 的 START 阶段先调用 `WorldClimate.updateClock`。`dayTime` 停止时逻辑时钟也停止；时间向后跳时，`WorldClockSource.elapsedDayTimeTicks` 把它解释为跨到下一日相同日内时刻。每 20 game ticks 调用一次 `updateCache` 和 `trimTempEventStream`：每次都会检查并移除已经完全结束的白幕；逻辑小时变化时切换小时缓存并更新预报。小时变化或 `WorldClockSource.update` 检出的 `>20 dayTime ticks` 大跳都会向该维度玩家发送一次现有 `FHClimatePacket`，供客户端按同源 `clockDayTime` 重锚。

`WorldClimate.DAY_CACHE_LENGTH` 为 `8`。内部 `dailyTempData` 保留前一日、当前日和未来日队列，并按 `populateDays` 的 `size <= DAY_CACHE_LENGTH` 条件填充。温度在同一气候小时内不插值更新，查询值整小时保持不变。

预报栏当前温度读取 `FHClimatePacket` 新增的 `climateDeciC`（0.1°C的short），来自玩家区块的 `WorldClimate.getTemp(ChunkPos)`，客户端存于 `ClientClimateData.climateTemperatureC`。它含当前普通气候及该区块白幕的合成，排除维度、生物群系、海拔、局部篝火/房间与辐射；是天气系统的气候基准，不是叠加全部条件后的室外空气实测。沿用上述气候同步及登录/重生/切维度同步，数字表示上次同步的当前地点气候样本。以前这里复用了玩家局部空气，室内供暖会抬高天气栏读数；现已分开。温度球仍显示局部空气与辐射折算的合成值，见[玩家显示合同](player-temperature.md#player-facing-values)。

## 2. 长期事件模型

默认有三条独立 `ClimateEventTrack`。每条轨道串接冷期或暖期，再接平静期；事件温度由 `ClimateEventModel.temperatureAt` 使用端点导数为零的三次 Hermite 曲线：

```text
u = (t - t0) / (t1 - t0)
T(t) = T0 * (1 + 2u) * (1-u)^2 + T1 * (1 + 2(1-u)) * u^2
```

默认事件参数的唯一策划默认来源是 `TownModelParameters.Defaults`，运行时由 `FHConfig.SERVER.CLIMATE.eventModelParameters()` 读取：

| Parameter | Default | Current meaning |
|---|---:|---|
| `trackCount` | `3` | 独立事件轨道数 |
| `eventChoiceRollBound` | `10` | 冷暖选择随机数上界 |
| `warmEventMinimumRollInclusive` | `8` | 随机结果达到该值时生成暖期 |
| `openingWarmRollBonus` | `3` | 开局偏暖加值 |
| `openingBiasThroughDayInclusive` | `15` | 第 0 至 15 日应用开局加值 |
| cold bottoms | `-40,-30,-20,-10` | 极端、严重、强、普通冷谷 |
| cold weights | `1,2,3,4` | 对应冷谷权重 |
| `eventMinimumDays` | `2` | 事件最短时长 |
| `eventMaximumDaysExclusive` | `7` | 事件时长排他上界 |
| padding hours | `[8,24)` | 事件开始到首个峰值的随机范围 |
| calm days | `[2,7)` | 平静期时长范围 |
| `coldPreludePeakCelsius` | `-5` | 冷期开始后的短暂峰值 |
| `warmPeakCelsius` | `8` | 暖期峰值 |
| event noise sigma | `1` | 冷谷/峰值高斯扰动尺度 |
| `warmNoiseScale` | `2` | 暖期噪声附加倍率 |

开局期之后，默认随机数 `0..9` 中 `8,9` 为暖期，即暖期基础概率 `20%`；开局加 `3` 后，原随机数 `5..9` 为暖期，即 `50%`。冷期结束前约四分之一位置达到冷谷；暖期约在事件中点达到峰值。

每个小时聚合轨道时，`WorldClimate.generateDay` 分别取所有轨道的最大正贡献 `max` 和最小负贡献 `min`，最终气候温度为：

```text
C_hour = max + min
```

这不是轨道总和。天气类型通过 `ClimateType.merge` 按内部优先级合并。普通事件温度不高于 `-13` 时为雪；显式 blizzard 事件不高于 `-30` 时为暴风雪，`[-30,-13]` 区间为 `SNOW_BLIZZARD`。

新世界默认由 `addInitTempEvent` 写入一段显式开局事件：第一条轨道从暖峰 `8` 进入 `-50` 冷谷，其余轨道以 `EmptyClimateEvent` 对齐。管理员命令也可以追加普通暖/冷事件或旧式 blizzard 事件。

## 3. 湿度、风与局部白幕

每日湿度由前一日值叠加标准差 `5` 的高斯随机游走，并限制在 `[0,50]`。`dayNoise` 同样在 `[-5,5]` 随机游走，但 `generateDay` 当前明确没有把它加到小时温度。

The wind level (0 to 100, where 100 is 19.444 m/s in `PlayerThermalModel`) has a base value by climate type: `NONE=0`, `SUN=30`, `CLOUDY=40`, `SNOW=50`, `SNOW_BLIZZARD=65`, `BLIZZARD=90`. The core of a blizzard event (`BLIZZARD`) is the windiest weather, and its snowy shoulders (`SNOW_BLIZZARD`) blow less. Each hour then takes:

```text
wind(h) = clamp((int) (0.5 * baseWind(h) + 0.5 * wind(h - 1)) + (int) (gaussian * 3), 0, 100)
```

`wind(h - 1)` is the previous hour of the same day, and for hour 0 the last hour of the day before, so the gap to the base halves every climate hour and the wind builds up and dies down over a few hours. The noise comes from a fork of the day's `generateDay` random source, taken after the hourly temperatures and types are computed, so it does not change them. That source is seeded from the climate clock, so a day generated at the same clock time gets the same winds.

`WhiteCurtainDescriptor` 保存矩形走廊、水平传播方向和局部 `ClimateEvent`；`WhiteCurtainInfo` 是保留预报缓存和旧 Codec 外形的运行时包装器。`WhiteCurtainFieldModel` 统一计算四方向传播，延迟为每区块 `6` 个气候小时，即 `300 logical seconds/chunk`。查询某区块时：

```text
local climate type = merge(global type, white-curtain type)
local climate temp = min(global temp, white-curtain temp)
```

没有白幕经过的区块，`white-curtain temp` 取 `ClimateResult.EMPTY` 的 0 °C（`WorldClimate.getTemp`、`getCoveredTemp` 和 `OPEN_CLIMATE` 都是这样），所以普通气候只能降温：暖流的正温度被抹成 0，地面不会变暖，预报栏旁边的气温也停在 0 °C。2026-02-10 引入白幕以前没有这个限制，2026-12-28 在客户端里核对到，尚未修。

权限等级 2 可用 `/climate white_curtain query` 按玩法优先级查询当前区块全部白幕走廊、方向、相位、最低温和到达时间。用 `/climate white_curtain add [x y z] [strength <5..8>] [delay <seconds>]` 创建。省略位置使用执行位置，T5–T8 最低温依次为 −40、−50、−60、−70°C。delay 为目标区块首次进入 BLIZZARD 前的非负气候秒数（每气候小时 50 秒），0 表示立即到达。省略参数沿用原生成规则。将 add 换成 force 可保留已有白幕并插入列表首位，重叠区玩法采样优先使用新走廊，即使它尚未到达。

普通创建拒绝相交，含末端区块也不能与另一走廊共享。白幕在事件结束并完全越过影响矩形后移除。区块结果继续按整气候小时采样；`WorldClimate.whitecurtainCache` 会在该区块下一玩法相位精确过期，并在创建、清除、载入和自然移除时通过 generation 立即失效。`getTemp(BlockPos)` 的 cache hit 直接从 block 坐标计算 packed chunk key，只在 miss 时构造 `ChunkPos`。客户端连续视觉场不反向参与这里的温度、作物或玩法查询，具体见 [weather-rendering.md](weather-rendering.md)。

## 4. 世界温度分层

`WorldTemperature` 由以下来源组成：

| Symbol | Source | Fallback/default |
|---|---|---:|
| `D` | `WorldTempData` recipe，按维度 ID | `overworldBaselineCelsius = -10` |
| `B` | `BiomeTempData` recipe，按群系 ID | `0` |
| `A(y)` | `WorldTemperature.altitude`，源码常量 | 见下式 |
| `C(pos)` | `WorldClimate.getTemp` 当前小时/区块的露天气候 | 无能力时 `0` |
| `c(pos)` | `ClimateCover.coverAbove`，上方的覆盖层厚度，见4.1节 | 不在服务端世界线程或区块未加载时 `0` |
| `C_c(pos)` | `WorldTemperature.coveredClimate`：经覆盖层滞后的气候 | `c = 0` 时等于 `C` |

海拔修正是以 `WorldTemperature.ALTITUDE_REFERENCE_LEVEL = 64` 为折点的一条连续折线，取现实的长期梯度。
斜率是源码常量 `TEMPERATURE_CHANGE_PER_BLOCK_ABOVE_REFERENCE = -0.006` 和
`TEMPERATURE_CHANGE_PER_BLOCK_BELOW_REFERENCE = 0.03`（°C/格），不是配置：

```text
y > 64  : A = -0.006 * (y - 64)    // 每100格 -0.6°C；y = 320 处 -1.536°C
y <= 64 : A =  0.03  * (64 - y)    // 每100格 +3°C；y = -64 处 +3.84°C
```

没有平流层段和岩浆层段，也不按建筑高度截断。两段在 `y = 64` 相接，整条线连续。地热因此很弱，
地下真正的优势是4.1节的气候隔离。

**超平坦维度没有地下。** 维度的区块生成器是 `FlatLevelSource` 时（`WorldTemperature.hasNoUnderground`），
`y <= 64` 一律 `A = 0`，`y > 64` 与普通地形相同。这是按维度判断的，所以超平坦存档里的下界和末地照常。
覆盖层规则在超平坦里也一样。GameTest 服务端没有超平坦维度；这条规则用纯函数 `altitude(int, boolean)`
和真实的 `FlatLevelSource` 来测（`ClimateCoverGameTests.superflatHasNoGeothermalHeat`）。
`src/gametest/resources` 里的 `flat.json` 只影响用超平坦预设新建的世界，例如 bridge 的 `newworld`。


### 4.1 覆盖层与气候滞后

覆盖层 `c(pos)` 是同一列中、严格高于该位置的不透光满方块数（`BlockState.isSolidRender`），上限为
`coverMaximumBlocks`。玻璃、树叶、冰、液体和空气都不算覆盖。`ClimateCoverColumns` 给每个区块的每一列
记录自上而下至多上限个不透光满方块的高度：第一次查询时从 `Heightmap.Types.WORLD_SURFACE` 往下扫描，跳过
全空气的 section。`LevelChunkMixin_ClimateCover` 在 `LevelChunk.setBlockState` 改变不透光性时丢弃该列，除非该列
已记满上限而且改动位于最深一条记录之下（这种改动不改变任何位置的封顶覆盖）。`ClimateCover.coverAbove`
只在服务端世界自身线程、区块已加载时计数，否则返回 `0`，按露天处理。

被覆盖处的气候是露天气候的一阶低通（`CoveredClimateHistory`）。`WorldClimate.updateCache` 每进入一个新的
气候小时，就把全局小时气候 `g(h)`（`dailyTempData` 中该小时的值，不含白幕）写入环形历史；历史长度取上限覆盖
的窗口。查询时：

```text
τ(c)  = coverResponseDaysAtTenBlocks × 24 × (c/10)²     // 气候小时
W(τ)  = ceil(4τ) + 1        // τ = 0 时为 1，最多 2^20；四个τ以外的权重不足2%
k     = exp(-1/τ)
n     = min(已记录的小时数, W(τ))
C_c(h) = Σ_{a=0}^{n-1} k^a · ℓ(h-a)  /  Σ_{a=0}^{n-1} k^a
ℓ(h)  = min(g(h), T_curtain(h, chunk))    // 此刻仍影响该区块的白幕在第h小时的温度
ℓ(h)  = min(g(h), 0)                      // 没有白幕；与 getTemp 的 min(global, ClimateResult.EMPTY) 相同
```

权重在已记录的小时上归一，所以低通的稳态增益是 1：持续的气候原样到达，覆盖层只把比 τ 短的变化削弱并推迟，
不改变长期平均。`c = 0` 时 `WorldTemperature.coveredClimate` 直接返回 `C`。默认
`coverResponseDaysAtTenBlocks = 3.0`、`coverMaximumBlocks = 16`：

| c | τ |
|---:|---:|
| 1 | 0.72 h |
| 3 | 6.5 h |
| 5 | 18 h |
| 10 | 72 h（3天） |
| 16 | 184 h（7.7天），更深不再增加 |

结果按小时、覆盖厚度和白幕 generation 缓存：没有白幕的区块共用一张表，有白幕的区块各自一张。已被移除的白幕
不再出现在过去的小时里。历史存于 `WorldClimate` 的NBT `coveredClimate`（`newestHour`、`hourlyCelsius`，
float位），不进入网络包；`addInitTempEvent` 清空历史。没有历史的旧存档从当前小时开始记录，因为权重只在已记录的
小时上归一，升级后最初几小时读到的就是当前气候。

## 5. 方块位置与材料测量

`WorldTemperature.getTempAtBlock(level, pos)` 是只凭方块位置取温的统一入口，返回 °C。服务端主线程优先返回可读的活动或休眠材料温度，由材料的焓和相变分支求得，再在方块中心合成解析热场。`materialTemperature` 和 `sampleMaterialTemperatureWithEstimate` 的数值返回遵循此规则；环境估算已合成场，不重复叠加。`sampleMaterialTemperature` 保留原始材料记录，红外批量路径自行合成一次，不回写材料焓。环境路径通过 `MinecraftThermalInput.sampleAirTemperature` 读取可用的空气温度（含区块的休眠余温），以 `WorldTemperature.naturalAir` 兜底，再在方块中心合成解析热场。客户端和非服务端主线程返回自然背景。

土壤温度计、作物生长和悬浮提示、栽培橡树随机刻及蘑菇扩散温度判定都使用此顺序。旧版 `VanillaClimate.getTemperature` 也直接返回该位置读数。

需要特定物理量或采样方式的调用使用对应入口。

| 入口 | 用途与结果 |
|---|---|
| `getTempAtBlock(level, pos, SURROUNDINGS)` | 降雪和冰体热裂按当地空气判断。气温计固定读取本格气温，背包蓄热物品用它与空气换热。`SURROUNDINGS` 来自 `WorldTemperature.BlockTemperatureUse`。 |
| `getTempAtBlock(level, pos, PHASE_CHANGE)` | 冰体相变、生长和滴水读取材料温度。确实没有记录的已加载材料采用位置环境估算，归属待发布或存档不匹配时返回 `NaN` 并等待下次采样。 |
| `getTempAtBlock(level, pos, materialSample)` | 与两参数入口取同一个温度。土壤温度计用 `MaterialSample.Source` 标明读数来自材料记录（`LIVE` 或 `STORED`）还是当地环境气温（`UNAVAILABLE` 表示没有可读材料记录）。 |
| `getTempAtBlock(serverLevel, pos, biomeView)` | 城镇按室内坐标取环境温度，通过 `LoadedTownWorld` 查询群系，服务端世界提供覆盖、海拔、维度与热场。 |

`MinecraftThermalInput.sampleMaterialTemperature` 为已有的材料热记录填充 `MaterialSample`。`sampleMaterialTemperatureWithEstimate` 供相变规则在已加载材料缺少热记录时用位置环境温度初始化。玩家、掉落物及放置的蓄热块使用各自的空气与辐射采样。`WorldTemperature.naturalAir` 提供求解和回退的自然背景，天气预报读取气候轨道，红外读取批量热场快照。

## 6. 空气温度

```text
T_natural = max(absoluteZero, D + B + A + C_c)
```

空气与材料共用自然背景。`C_c` 是覆盖层影响下到达该处的气候温差，单位 K。位置读数采用完整的 `C_c`。旧配置 `blockMaximumClimateAffection` 和 `blockHeatApplicationMultiplier` 已移除。空气探针与气温计使用同一无随机扰动的环境查询。

**热场的自然背景。** 活跃空气和材料按实际温差换热。自然背景用于初始化、环境边界、驻留及保存判定，见[运行时控制](thermal-runtime-control.md#自然背景)。
背景由主线程按 Section 发布为 `NaturalProfile`，由 `MinecraftEnvironmentCapture.naturalProfile` 在 Page
capture 时生成：

```text
brickBase[b]   = D + B(Brick b 中心)                          // 64个
cover[block]   = c(block)                                     // 4096个
climate[c]     = WorldClimate.getCoveredTemp(Section中心, c)，c = 0..coverMaximumBlocks
NaturalProfile.at(block) = max(absoluteZero, brickBase[b] + A(y) + climate[min(cover, limit)])
```

群系按 Brick 取样，覆盖气候按 Section 中心所在区块取样，海拔和覆盖按方块计算。

已 admission Page 按 section hash 错峰排入刷新队列，同一 Page 两次刷新至少间隔 `200` ticks，每 tick
最多出队处理 `16` 个到期项；已 withdraw 或 generation 不匹配的 stale 项同样占用该预算；其Entry中的handle
与天空列数组在出队时释放。每次实际采样后以当前gameTick加200安排下次刷新，不追赶历史截止时间。每次刷新：

- 任一覆盖厚度的 `climate[c]` 变化达到 `MinecraftEnvironmentCapture.CLIMATE_DELTA_C = 0.05 degC` 时，
  发布换了气候表的新 profile（`NaturalProfile.withClimate`）；
- Section 中心的 `T_natural_air` 变化达到 `0.25 degC` 时才交给 worker，作为 Tile 的 `ambientC`。
  有 profile 的 Tile 只用它作诊断；没有 profile 的 Tile 用它作为所有格的背景；休眠存档也仍以它为编码基准。

覆盖层变化不等刷新：`LevelChunkMixin_ClimateCover` 经 `MinecraftThermalInput.onClimateCoverChanged`
调用 `MinecraftEnvironmentCapture.markCoverColumn`，每 tick 最多处理
`MAX_COVER_COLUMNS_PER_TICK = 64` 列，复制并更新该列经过的已跟踪 Section 的 `cover` 数组
（`NaturalProfile.withCover`），再发布。新 profile 经 `NaturalProfiles` 交给 worker，在下一个推进边界生效
（`TiledThermalField.refreshNaturalProfiles`）：每格保留实际焓，刷新自然背景不会注入或移除热量。
几何、coverage slot、Air 邻接都不重建。

全维度风力仍每 `200` ticks采样一次，作为一个有界 FarField scale 输入交给 worker；不会遍历房间或全局连通集合。
天空截面不做周期全 Page 重采样：方块 mutation 在 heightmap 更新完成后于 tick-end 合并查询实际变化的 XZ 列，
每 tick 最多处理 `64` 列；积压列留到后续 tick，并只重编该列穿过的 Brick open fragment。

The gameplay runtime installs the same open-space far-field conductance model across dimensions, using each exposed cell's own natural temperature as the bath temperature so dimensions act through their natural background. Each `Tile` stores an explicit per-column sky-exposure height `byte[256] skyY` (never inferred from missing/inactive neighbors, so covered bricks never leak heat to the sky). True sky-exposed top faces use `farFieldConductanceWPerK` (default `640.0 W/K` per `32 m^2`, i.e., `20.0 W/K` per column), and sky-exposed (`localY >= skyY`) lateral open-frontier air faces additionally exchange at `lateralSkyConductance = airMixingWPerBlockK / 8` (default `12.0 W/K`), while indoor and solid frontiers remain adiabatic. `MinecraftEnvironmentCapture.WIND_GAIN = 1.5` scales far-field conductance continuously from `1.0x` to `2.5x` across wind levels `0..100`. Player, crop, and display queries do not directly admit sections.

## 7. Analytic control fields

`MinecraftGameplayFields` 在服务端主线程按实际 `ServerLevel` 身份持有一份世界生命周期的
`ThermalAnalyticFieldIndex`；`MinecraftThermalInput` 缓存同一索引引用。命令和 Curiosity
直接使用 `MinecraftGameplayFields.upsert/remove`，能量塔仍使用原 `upsertSphere/remove`。
field 可为
`CUBE`、`PILLAR` 或 `SPHERE`，默认范围内为常值；球形场可显式指定 `centerBoostC`，在原值上叠加平滑中心增温。
能量塔使用中心增温，命令和 Curiosity 仍使用原有常值。场没有遮挡，不会复制到覆盖区块、挂 capability、
创建 Page，也不参与 `H/C/P/G` 守恒账本。键为 `ThermalFieldKey(provider, ownerHigh, ownerLow, channel)`：
generator 使用团队数据完整 UUID，Curiosity 使用实体完整 UUID，命令使用独立命名空间内的位置。
更新 map 与有序列表引用同一 Entry；重复球形报告不创建定义，不排序；仅新增、删除、mode/priority
变化需要移动列表。`ThermalAnalyticFieldIndex` spatially buckets entries by chunk/section while preserving exact mode/priority/key composition order, so queries scan only matching buckets.

合成发生在 natural/mesh 选择之后，固定顺序为：

```text
FLOOR_FROM_NATURAL -> OVERRIDE -> MAX_HEAT -> MIN_COOL -> ADD_DELTA
```

同一 mode 内按 priority 和完整 key 排序。Generator 使用 `FLOOR_FROM_NATURAL`：令 N 为当前消费者
在查询点的自然温度，P 为原有 live/dormant/natural 选择，D 为命中保底场在该点的最大有效温差，先求
`max(P, N + D)`；没有保底场时保留 P。N/P 是摄氏温度，D 是摄氏温差。Curiosity 的负值
`ADD_DELTA` 在后续扣减；`/heat_adjust` 创建 `OVERRIDE`，删除时只删除命令自己的场。
保底适用于区域玩法，包括人物、作物和城镇，并不向物理网格注入能量。

Generator 的半径/温差来自 `GeneratorData.getRadius/getTempMod` 和 `GeneratorHeatFieldModel`：
默认半径为 `floor(16 * Lr)`（`0 < Lr <= 1`）或 `floor(16 + 8 * (Lr - 1))`（`Lr > 1`）个方块，
按默认配置，令 `q = floor(10 * Lt)`。`q ≥ 1` 时边界温升为 `q + 5°C`，`q = 0` 时为零。这个固定的 5°C 增温覆盖整个球体，普通与超频模式共用。配置属于 `FHConfig.SERVER.TOWN.GENERATOR_T1` 的
`baseRadiusBlocks`、`additionalRadiusPerLevelBlocks`、`temperaturePerLevelCelsius`。
令 `R` 为该塔半径、`d` 为查询点到球心的三维欧氏距离，单位均为方块，`D0 = getTempMod()` 为基础温差，
范围内的有效温差为 `D(d) = D0 + B * (1 - d²/R²)²`（`0 <= d <= R`）。
`B = GeneratorHeatFieldModel.CENTER_BOOST_CELSIUS = 5°C` 是源码固定增益，不是运行时配置；球心沿用
`(actualPos.x + 0.5, actualPos.y - masterYPosInMB + 0.5, actualPos.z + 0.5)`。
T1、T2 共用 `GeneratorData.publishGameplayHeat`，均使用这一规则。
中心额外5°C，半径一半处额外2.8125°C，边缘额外0°C；增益在中心和边缘的斜率均为零。
`ThermalAnalyticField.temperatureCAt` 合并范围判断与增温取值，复用一次距离平方计算；半径平方的倒数
在定义创建时预计算，查询无需除法或开平方，未变化的塔报告继续复用原定义。
温度保底只在球体范围内生效。多个塔按各自在查询点的 `D(d)` 取最大值，不相加。
例如 N=-40、D0=30 时，中心保底是-5°C，半径一半处为-7.1875°C，边缘仍为-10°C；
室内物理温度超过当地保底后可继续提高合成温度。
城镇阶段四推演对建筑各格取相同的球内升温，再计算建筑均值。

解析场不会触发物理 runtime 启动，物理关闭/配方重载不清场。实际世界卸载和服务器停止清理索引；
服务器重启后 generator 从团队数据重建，Curiosity 从实体状态重建，命令场不持久化。
红外温度数据的基础为已有方块材料表层平均温度，
再在服务端按原顺序合成玩法解析场。无解析修正的材料值采用黑体近似`epsilon=tau=1`，
无需额外距离平方、视角余弦或辐射求解。解析修正后的`displayTemperature`是玩法显示值，
不能称为实测材料温度；它不回写材料H/C/T。现有节点六面共用，不代表六面独立或内部温度。

`MinecraftThermalInput.captureInfraredSnapshot`通过`BlockBrickLayout.materialNodeMask`
读取材料本体节点的H→T，包括普通材料、相变平台与相变后的状态。楼梯本体不再与空气
共用温度；实际Air和休眠Air均温不作为材料基础。材料本体H/分支/时间另存于区块热格式 v7，
不通过Air均温恢复。旧相变池和旧存档兼容读取已移除。

活动Brick优先使用当前材料发布；未驻留的Brick可直接读取已加载Chunk中
`DormantChunkThermalState.materials`的既有材料记录，并验证当前BlockState一致。
这与温度计使用同一`MaterialSectionState.read`关系。活动Page正在更新时不以旧记录覆盖它。
默认直接读取有效保存值。重启启用 `enableDormantThermalDecay` 后才按原采样时间投影，普通材料和空气默认半衰期 1800 游戏秒，相变材料默认 30 游戏秒。薄冰冷裂修复继续使用相变半衰期。
普通余温低于0.5°C后由捕获/有限维护释放，相变和未消费输入继续按其责任保留。
具体退出、保存与红外删除合同见[余温生命周期](thermal-residual-lifecycle.md)。
启用衰减时，休眠查询朝方块自己当前的自然温度（`WorldTemperature.naturalAir`，含覆盖层滞后）衰减，
不回放休眠期间的背景变化，也不累计服务器停止的现实时间。

局部几何变化不等于材料温度消失。红外和`sampleMaterialTemperature`读取`ThermalPageHandle.lastPublication()`
这份既有材料发布，并继续检查slot generation及query cut一致性。材料变更日志只排除发布之后
真正替换、物质量变化或转换的位置；未变化方块在同Brick/同Page重建期间仍可读。
当Page发布先于查询缓冲完成切换时，`sampleMaterialTemperature`可从`previousPublication`读取未改变方块，
但必须同时匹配当前BlockState，并要求查询拓扑版本早于新Page；旧slot在新拓扑中复用后不能被误读。
红外通过`collectMaterialChangesSince`一次展开到共用的64个long（512 bytes）临时位图，
只重发受影响Brick，不为每Page/玩家保存额外物理温度状态。下述有界编码缓存仅用于显示去重。
被删除或A→Air→A替换的旧物体不会保温串值；
整段替换仍排除整段旧材料。这不允许空气传输查询复用已失效的几何路线。

`storedEpoch`只用于同步变化：客户端在完整响应的最后一片提交后回传编号，服务端按Section
变化编号更新，删除记录和替换/重载Chunk也会清除旧热色。编号不写入存档；协议不保留旧格式读取。
协议另带`storedSampleTick`，LAST时一起提交。即使记录未编辑，两个时刻的量化温度不同也会更新
对应Brick。解析场重新计算后，`InfraredDisplayCache`逐字节比较最终量化的编码记录，
没有热色变化时只回复ACK；材料变化、自然温度变化和场缩小/删除仍产生需要的更新。
客户端回传最后在LAST提交的`knownDisplayRequestId`，仅匹配该基准才允许省略已有记录。
相同世界Page的编码由多个观察者共享；全服缓存计量上限8MiB、最多256个观察基准，
淘汰仅导致重发，不影响温度权威。离线、换维度、Level卸载和停服释放相关引用。

有材料且无场时显示材料温度；无材料且无场时发送`Short.MIN_VALUE`。客户端用自己算出的
逐块自然温度（空气公式，与热场背景相同）填这些方块，见[自然温度底色](infrared-view.md#自然温度底色)。
现场判别与收包/提交状态见[红外视野架构与诊断](infrared-view.md)。仍没有值的位置
（空气、未加载区块、尚未算到的Page）不着色，保持原画面。`InfraredViewRenderer.toggleInfraredView()`
切换开关后，扫描半径仅由`open`推进或收回，不以材料或解析场Page覆盖作为开启条件；
附近没有篝火、整个窗口没有温度覆盖或首个响应尚未到达时也能展开扫描。首次捕获前按需
创建全INVALID显示纹理；重新进入世界时会清除复用mirror中的旧样本。后续材料/解析场响应
直接更新已有显示，覆盖变空不关闭视野。真正不高于色标下限的有效温度同样呈紫色；色标见
[红外色标](infrared-view.md#色标)。
旧的全窗口自然背景估计、729值背景包和第二张背景纹理已删除；`2026-11-15`起改为上面的客户端逐块计算。

命中场的块中心使用`ThermalAnalyticFieldIndex.Sample`合成。能量塔仍是
`max(base, naturalAir + maximumMatchingDeltaAtPosition)`保底，包含上述中心增温；有冷材料也执行，较热材料不被降低。
没有材料而公式需要base时，仅在场范围内用`WorldTemperature.naturalAir`作原公式基准；
OVERRIDE不需要这项读取。场合成后统一量化0.25°C，保留原priority/key排序及其他场模式。
自然读取只在命中且需要时发生，复用精确同biome Brick按Y层计算；未加载的必要邻区不会
被强制加载，也不拿Page中心值替代。能量塔显示与物理runtime的可用性独立。

客户端仍用单张`GL_R16I 144³`最终显示纹理、一个direct mirror和部分Page上传scratch。
稳定窗口每40 ticks错峰请求；无场窗口按材料epoch增量，场窗口重算上次/当前场Page并集，
使关闭或缩小范围后恢复材料/蓝底。材料presence不会在客户端直接擦掉场热色。
跨Section移动且窗口仍重叠时，`InfraredWindow`保留旧144³镜像的绝对位置重叠，
只补进入区域和发生变化的记录；进入位置初始化为INVALID。无重叠远跳、失效或新generation
仍使用full。移动后的本地GPU镜像在FIRST按新origin完整上传，后续逐片上传变化Page；
完整增量基准在LAST确认。网络节省不等于省掉移动时的本地完整上传。
同一客户端最多一个未完成请求，慢响应和分片接收期间不换requestId，也不因跨Section移动
取消该响应；完成后再请求当前窗口。服务端无变化或暂未取得一致快照时仍发送ACK，
只结束等待而不改变既有热色。41..59tick是缺少完整基准时在完成回复后的重试节奏，
不是丢弃慢响应的超时。ACK正文只有requestId与flags；掩码按空/稀疏/完整选择，
分包的presence、场footprint和休眠版本只在LAST发送。首片上限32KiB、后续128KiB，附近Section优先；
客户端处理一片后通过`FHContinueInfraredViewPacket`继续取下一片，LAST也发送最终回执。
传输期间保留变化跟踪，取消/离线/换维度时释放回复。两端都需要实现`:infrared-stream-1`合同，
详见[网络合同](data-lifecycle-and-integration.md#network-and-consumers)与
[带宽记录](validation/infrared-bandwidth-2026-11-07.json)。
`QueryPublication.installRegions()`同时标记退出区域的旧Page/Brick范围与新区域范围；
同Page仍有其他材料、区域完全退出或同一region缩小时，旧范围也进入下一次增量回包。
已无材料与解析场的Brick发送显式INVALID，清除客户端旧热色，不依赖重新登录或整页presence改变。
并发发布导致Page/slot/cursor不一致时，整份读取最多重试两次；仍未读到一致cut则返回null，
请求处理器发送ACK，客户端保留显示并按原节奏请求，不把读竞争编码成材料删除。客户端没有可读材料基准
（`knownReadable=false`）时没有可被误删的东西：此时一个尚未发布过的温场（`QueryPublication.beginRead`失败，
例如新世界里运行时已启动、但还没有任何驻留）按“没有温场”抓取，窗口、休眠材料、解析场和自然温度气候照常送达。
全局物理cut稳定invalid或超过40 ticks时
返回field-only full，恢复后full重建。同一不可读状态可以继续delta。FIRST切换显示origin，
收到的Page立即上传；只有LAST才确认epoch、generation、两个Page位图及完整增量基准。
真实慢网复现、修复与画面证据见[红外验证](infrared-view.md#验证边界)。

`FHClientEvents.onRenderSurfaceInfrared`在`AFTER_LEVEL`直接混合到主颜色附件。
`InfraredChunkRenderer`继承Embeddium原地形renderer，沿用原网格、可见性、排序和multiDraw。
`InfraredBlockScopeMixin`在实际`BlockRenderer.renderModel`调用期间设置`BlockOwnerScope`，
普通/Forge fallback/FRAPI模型产生的顶点由同一encoder携带真实源方块归属。
不再从像素深度、表面法线、整数面或相邻温度猜方块，跨块伸出的普通模型也使用源方块温度。

`OwnedChunkVertexType.COMPACT`仍为20 bytes/vertex：原前16 bytes不动，block/sky light
各占byte 16/17，独立`UNSIGNED_SHORT`归属属性占18..19。高精度型保留原28 bytes，
尾部增加4 bytes，总32 bytes。归属为`0x1000 | x | (z << 4) | (y << 8)`，其中xyz
是0..15的Section局部坐标；0表示没有模型归属。原格式常量与普通shader不改。
有4个生产Mixin桥接：renderer创建、GPU arena高精度步长、自有属性绑定、模型归属scope。

开启期间，SOLID/CUTOUT的同一次地形draw额外写屏幕尺寸`R16I`；原材质alpha discard和
深度测试同时约束颜色与温度，顶点shader查询144³纹理后用`flat int`传递温度。
`InfraredSurfaceTarget`拥有温度图、地形深度快照和两个FBO，借用主颜色/深度；最终混合FBO只挂颜色，
采样主深度不会形成读写反馈。每活动帧第一次地形pass清温度为INVALID，后续pass保留已有结果。
Embeddium在同一solid调用中依次绘制SOLID/CUTOUT；自有renderer在CUTOUT完成后、实体绘制前，
用`captureTerrainDepth()`复制一次实际深度存储。快照沿用主深度精度；不使用低精度压缩或epsilon。
最终shader逐像素比较快照与主深度：相同才使用地形热图，较晚的深度写入者不能继承身后的冷热轮廓。
没有重新绘制地形或实体。
保留原精度复制经过对比：D24下同次MRT输出的`gl_FragCoord.z`未通过原生深度一致性测试，
简单量化也不等价，故未替换生产路径。`verifyNativeDepth`另覆盖12,441,600个默认/D24/D32F
渐变像素，要求全部保持正确地形温度；资格和GPU成本结果见IR plan末尾。

实体等遮挡像素采用环境显示近似：从自己的可见表面位置重建camera-relative坐标，加
`cameraToTemperatureOrigin`，直接读取既有144³显示纹理。已有能量塔等解析场显示可直接复用；
取样点先沿屏幕空间法线退到表面后面0.05格（见[非地形像素](infrared-view.md#非地形像素读表面后面的方块)），没有有效值时不着色。此路径不查询/同步真实空气温度，不取脚下块，不建立实体体温或逐实体缓存。
其目的仅是实体融入环境，不能称为实测空气温度或体温；方块本身仍通过精确owner取材料温度。
不写深度的透明介质/粒子的独立遮挡与热成像尚未实现。

`InfraredRasterValidation`使用实际encoder、属性和捕获shader，覆盖两种顶点格式、D24/D32F、
平面、完整块、楼梯及cutout，共8,640场景、353,123,074个分类像素，归属错误0，GL error 0。
此结果验证精确归属，不能代替真实整合包性能与所有特殊模型验收；实际接入进度见
[实施plan](../../diary/2026-10-29_23-38-00_thermal-development-history.md)。
独立开发客户端已通过两种格式的真实接入、resize、资源重载、缩圈释放及重开；原图与红外图
37,246个热表面像素对照RGB误差≤1色阶、alpha精确相同。Forge AFTER_LEVEL与地形入口的
PoseStack不是同一个对象；最终显示使用已捕获camera pose和本帧主FBO/terrain访问标志。
稳定圈内使用−50..50°C的紫→红色标（`2026-11-15`前为−20..20°C）和`mix(originalRGB,heatColor,0.43)`；最终RGB受原图影响，
不是定量温度图。天空/圈外保留原图，前沿3 blocks保留原扫描动画。
RGB使用预乘`ONE, ONE_MINUS_SRC_ALPHA`，alpha使用`ZERO, ONE`保留目标alpha。
混合结束恢复进入前的GL program，保持`ShaderInstance`编号缓存与实际绑定一致；不调用
只解绑到0的`ShaderProgram.release()`。自有program使用raw GL绑定，因此也用raw GL恢复，
不让Oculus的绑定缓存跳过恢复。纹理、viewport/scissor及depth/blend状态也恢复。
删除了旧RGBA8中转图和颜色复制；当前自有图像为2P-byte温度图加原精度深度快照。
D24/D32F快照通常按4P bytes计，总预算6P bytes（P为屏幕像素数）；比此前未处理实体遮挡的2P多4P。
快照是GPU→GPU复制，没有CPU整屏读回；实体环境取色每个遮挡像素最多增加一次3D纹理读取。
关闭并完成缩圈后释放屏幕附件；资源重载重建program，卸载时删除自有资源，不删除借用附件。
逐面温度图只在不启用光影时可用，光影包下改为整屏深度重建，见[红外视图](infrared-view.md#光影包)；特殊BE和实体的独立热状态留待以后。
Campfire、Generator 和蒸汽喷泉仍由 `PhysicalSourceSpatialIndex` 注册为显式功率 source。
T1/T2 Generator 从底座中心偏移 `(±2, 2, 0)`、`(0, 2, ±2)` 的四个水平出口排热，
T1每口固定6,000W、T2每口固定8,000W，两种塔的辐射功率均固定2,000W；
具体功率分配、绑定与堵口行为见[热源说明](heat-production-and-network.md#generator-horizontal-exhaust)。
Generator 另外提供上述解析保底；其物理功率和传播范围不受解析场半径裁剪。
`ChunkHeatData`、`IHeatArea`、chunk capability、周期 revalidation 和旧失效包均已删除。

## 8. 主要消费者

动物、蜂巢、村民交易、战利品条件、温度探针对准的方块和研究观察使用 `WorldTemperature.getTempAtBlock`。玩家体温通过 `WorldTemperature.samplePlayerAirTemperature` 读取眼部环境和辐射数据。当前仍使用 `BlockTempData` 配方。详见[玩家体温](player-temperature.md)。

`MinecraftPhaseController.tryAtRandomTick` 用环境值初始化无记录材料的焓，达到相变阈值后根据潜热进度保留或转换材料。降雪和覆雪判定也直接读取环境温度。

`WorldTemperature.checkPlantStatus` 与 `SoilThermometerUpdatePacket.sample` 共用 `WorldTemperature.getTempAtBlock(level, pos)` 读取作物坐标的生长温度，先读材料记录，读不到时取当地环境气温。天气可单独决定植物状态，保温肥料调整作物配方的最低温度。玩家规则和默认小麦区间见[作物温度与肥料](crop-fertilization.md#生长温度)。

`WorldTemperature.sampleDroppedItemAirTemperature` 为掉落暖石和热水袋读取已有 live/last
publication，未命中时使用已加载 chunk 的 dormant 温度，再回退 `WorldTemperature.naturalAir`。
方块形态通过 `WorldTemperature.samplePlacedReservoirAirTemperature` 复用同一查询和预算，在方块相对坐标
`(0.5, 0.3125, 0.5)`（模型上方）采样。两种形态使用相同的暴露换热速率。
随后在接收点按当前 `MinecraftGameplayFields` 合成解析场：能量塔取
`max(physicalOrFallback, naturalAir + maximumMatchingDeltaAtPosition)`，包含上述中心增温，再执行命令和 Boss 控制。
即使物理 runtime 不存在或刚关闭，世界拥有的解析场仍然生效；查询不会启动 runtime 或加载区块。
有 runtime 时，同 tick 最多缓存 64 个四分之一方块位置的原始空气/直接辐射结果；解析场不缓存，
每次按精确位置重新合成，保留同 tick 场更新、移除与边界变化。连续空气后端命中该缓存时仍按实际 xyz 重新读取空气场，避免四分之一方块位置合并丢失空间细节。缓存满后仍采样空气并合成解析场，
新增位置的直接辐射为零。`RadiationService.sampleItem` 保留独立的物品辐射预算。

城镇建筑调用关系（2026-10-18 局部复核）：`HouseBlockEntity.scanStructure` 与
`HuntingBaseBlockEntity.scanStructure` 使用 `BlockScanner.RoomData.calculateTemperature`，
逐个用 `WorldTemperature.getTempAtBlock(serverLevel, position, loadedWorld)` 读取 `OccupiedCell.reachableIterable()` 中位置的环境温度并取平均，结果驱动评分与日结算。
`MinecraftThermalInput.sampleWeightedAirTemperature` 按 `TownThermalProjection` 的代表点和体素权重计算气温。
当前建筑使用上文的逐点采样。验证建筑扫描和日结算需覆盖实际调用链。`MineBlockScanner` 中的旧温度累积当前没有生产调用者。`MineBaseBlockScanner` 不计算温度，矿井基地当前没有温度工作条件。

`MinecraftPhaseController` 对编译升温边检查显式解析下限：
`L = compose(natural, -Infinity)`。被物理 phase 接管的方块，仅当解析下限自身达到对应阈值时，
才允许原有玩法相变路径执行该升温变化；融化下限不能越权触发更高阈值的蒸发。Boss 负温差会降低 L，
单独 `ADD_DELTA` 没有绝对下限，不绕过潜热。方块变化仍走原有 mutation/phase ACK 失效路径。

## 9. 持久化与当前约束

`WorldClimate.save` 当前保存 `WorldClockSource`、`dailyTempData`、`whitecurtains` 和 `isInitialEventAdded`；存盘（不是网络包）还保存覆盖层气候历史 `coveredClimate`（见4.1节）、各条 `ClimateEventTrack` 的事件流 `climateTracks`，以及预报栏当前是冷是暖和从何时开始（`forecastBand`、`forecastBandStart`，供研究辨认同一场寒潮）。载入时先还原轨道再补日期，之后的天气与没有退出时一样，由 `ClimateWindGameTests.aReloadedWorldGoesOnWithTheSameWeather` 核对。2026-12-28 之前的存档没有轨道：已缓存的日期照常用完，轨道在第一次补更远的日期时从当前时刻重新增长，接缝处气温会跳一次。预报帧不持久化，而是从缓存重建。

`WorldTemperature.worldCache` 和 `biomeCache` 分别按 `Level` 和 `Biome` 缓存数据配方结果。当前数据重载监听器会替换 `WorldTempData.cacheList`/`BiomeTempData.cacheList`，但源码中没有调用 `WorldTemperature.clear()`；已缓存的维度和群系值可能在 `/reload` 后继续沿用到进程或对应对象生命周期结束。

## 气温计与温度传感器

- Status: `Current`（实现已核对，验证结果见开发日记）
- Last verified: `2026-12-31`（两种测温方块及天气预报器），`2026-12-18`（本格气温、通风与镂空模型），`2026-11-16`（客户端界面与操作）
- Scope: `frostedheart:temperature_sensor`、`frostedheart:directional_temperature_sensor` 方块、菜单、保存、红石与配方。
- Code anchors: `TemperatureSensorBlock`, `TemperatureSensorBlockEntity.refresh`, `TemperatureSensorMenu`, `TemperatureSensorScreen`, `WorldTemperature.getTempAtBlock`, `GameplayMaterial.classDefault`, `GameplayMaterial.OPEN_FRAME`, `StateStaticThermalResolver.ventilation`。

气温计保留原 ID `frostedheart:temperature_sensor`。表盘水平朝向放置者，旧存档缺少朝向时默认朝北。气温计固定通过 `WorldTemperature.getTempAtBlock(level, worldPosition, SURROUNDINGS)` 读取所在格的气温。取不到空气数据时使用当地自然气温，随后叠加局部解析热场。界面与红石输出共用这个读数。上方可以紧贴天花板。

温度传感器 `frostedheart:directional_temperature_sensor` 默认读取本格气温。放置时探头沿被点击面的方向朝外，支持六向，方块状态 `facing` 默认为 `up`。点击读数旁的探头图标切换到方块模式，通过 `WorldTemperature.getTempAtBlock(level, worldPosition.relative(facing))` 测量探头正前方相邻格。点击石头图标切回本格气温。仅温度传感器以布尔字段 `MeasureBlock` 保存选择，缺省为 false。切换后立即刷新读数与红石输出。

通电和断电时，两种仪表在热模拟中都与空气共用同一套参数。通风率为 100%，框架不单独蓄热，也不遮挡热辐射。方块保留整格碰撞。要保持房间密封，请将气温计放在室内，直接用它代替一格外墙会漏热。气温计输出时表盘上的指示灯亮起，温度传感器输出时顶框变红。天气预报器使用温度传感器的模型和独立配色。

摄氏目标温度默认为 `0`，支持负值和小数。主手右键（不潜行）打开 GUI，输入目标值后点击“应用”。模式按钮切换正常/反转。界面显示当前温度与输出强度。

服务端首次 tick 和随后每 20 tick 采样一次，修改配置立即采样。正常模式 `T >= target` 输出 15，反转模式 `T < target` 输出 15，其余输出 0。六面均提供强、弱红石信号。输出变化和拆除会通知邻居。区块卸载期间不采样，重新加载后首次 tick 重算。此比较不设置回差。

方块实体 NBT `TargetTemperature`（float，摄氏度）与 `Inverted`（boolean）保存配置；输出保存在方块状态 `powered`。非有限温度输入不改变配置。菜单通过 Chorda `CDataSlot<Float>` 将浮点位模式拆成两个 16 位菜单属性同步目标/当前温度，并同步模式和输出，配置消息在服务端应用。破坏掉落方块物品，重新放置使用默认配置。

`src/main/resources/data/frostedheart/recipes/temperature_sensor.json` 为有序合成，形状 `PPP / TCT / IVI`：P 为 `forge:plates/iron` 或 `forge:plates/steel`，T 为红石火把，C 为 `forge:plates/copper`，I 为 `forge:ingots/iron` 或 `forge:ingots/steel`，V 为 `forge:plates/invar`。各格铁/钢可独立混用，产出 1 个。

温度传感器配方 `directional_temperature_sensor.json` 沿用相同形状。两个 T 均为电子管 `create:electron_tube`，C 为铜线 `forge:wires/copper`，V 为康铜线 `forge:wires/constantan`。两种仪表均由模组提供配方。

验证入口：`./gradlew --offline runGameTestServer -PgameTestNamespaces=frostedheart_temperature_sensor -PgameTestDirectory=build/temperature-sensor-gametest`。2026-11-16 已通过真实图形客户端创造世界验收：实际右键放置、打开 GUI、输入并应用 -12.5℃、切换反转、关闭重开后保留设置；默认外观和界面已截取原始 1280×720 游戏帧。详见 `diary/2026-11-16_15-07-00_temperature-sensor-client-acceptance.md`。

### 气温计实现复用（2026-11-16）

`TemperatureSensorBlock` 复用 `CGuiBlock` / `CEntityBlock` 的 GUI 打开、方块实体工厂与 tick 分发；实体使用 `CBlockEntity.readCustomNBT/writeCustomNBT` 和 `CTickableBlockEntity`，配置字段名和存档格式不变。菜单使用 `CBlockEntityMenu`、其 `buildValidator` 提供的实体存在/同维度/8 格距离检查、`CBaseMenu.getPlayer/sendMessage(int,float)`、`CCustomMenuSlot.SLOT_BOOL/SLOT_INT` 与 `MultipleDataSlotConverter`。没有新建网络通道或保存文件。

温度读数的双 16 位属性转换仍是本方块的薄适配：现有 `CCustomMenuSlot.SLOT_FLOAT` 只占一个属性，当前 `ClientboundContainerSetDataPacket` 使用 `writeShort/readShort`，不能完整携带 IEEE float 位模式。界面继续复用 `AbstractContainerScreen`、`EditBox`、`Button`；CUI `RealBox` 需要 `UIElement`/CUI screen adapter，不能直接替换当前原版控件。注册沿用 `REGISTRATE`、`FHBlockEntityTypes.makeType`、`FHMenuTypes.register`、`MenuScreens.register`。红石六面输出和传播没有找到匹配的仓库通用基类：`WarehouseLevelEmitterBlock` 绑定仓库授权/城镇行为，`CBlockEntity.syncData` 只更新中心邻居，不包含强充能经实体方块传播所需的外围通知，因此保留气温计的简短方块状态输出实现。

### 气温计原版风格界面（2026-11-16）

`TemperatureSensorScreen` 使用 180×90（气温计、温度传感器）和 180×134（天气预报器）的紧凑布局，直接调用 Chorda `VanillaTheme.INSTANCE.drawUIBackground` 和主题文字配色/阴影设置，不改变 `AbstractContainerScreen`、菜单、数据槽或消息。`Theme` 绘制接口接受 `GuiGraphics` 与坐标，不依赖 `UIElement`，因此可用于原版容器屏幕；这是主题绘制层复用，不会接入 CUI 元素树或其自动主题继承。

温度计物品图标表示当前温度；“目标温度”标注目标输入，`✓` 应用；反转图标按钮用上升阶梯表示正常输出、下降阶梯表示反转输出，悬停说明当前模式的输出温度条件、有无信号及点击切换动作；三个界面均在温度读数同一行的右侧从左到右显示输出指示灯和模式按钮，模式按钮与下方确认按钮对齐。指示灯通电亮红、断电暗灰，悬停显示红石输出开关状态。说明文本保留在悬停提示，输入框和按钮仍复用原版控件。界面不新增纹理或图标文件，复用已有温度计物品。

`./gradlew --offline assemble` 构建通过；使用 `./gradlew --offline runClient -I Scripts/dev_client_bridge.init.gradle` 启动真实图形客户端，在已有创造测试世界右键打开界面、输入并应用目标值、切换模式，确认布局和图标正常。原始 1280×720 截图：`run/agent/screenshots/01794842807532683100-temperature-sensor-vanilla-final.png`。客户端通过 bridge `quit` 正常退出，Gradle 成功结束。

2026-11-16 文案排版补充：目标标签改为“目标温度”，输入框右移并缩窄；反转开/关提示中的点击动作说明使用显式换行。已离线构建并在中文真实客户端悬停验收，截图 `run/agent/screenshots/01794843699030940000-temperature-sensor-target-label-tooltip-newline-zh.png`。


## 材料热物性完整表

The block registry, its values and its precedence are current in [Material registration and precedence](heat-production-and-network.md#material-registration-and-precedence). The table below keeps its dated provenance.

本节状态：`Transitional`；最后源码核验：`2026-12-02`。范围：材料默认分类、热容换算与数据覆盖；源码锚点：[MinecraftThermalProfiles](../../src/main/java/com/teammoeg/frostedheart/content/climate/thermal/profile/minecraft/MinecraftThermalProfiles.java) 的 `GameplayMaterial`、`classify`、`bodyCapacity`、`prepare`，同目录 `MinecraftMaterialLawCompiler`，以及 `StateTransitionData.updateCache`。

以下均为源码默认值，不是现实材料常数。G 是每个完整面/接触使用的导纳（W/K），不是 W/(m·K) 的导热系数；实际接触还受几何面积与两端材料组合影响。枚举的 `capacity` 是热容基数 c；普通材料实际热容为 **C = 6 × c × V**（J/K），V 为相对整方块的占用体积分数。整方块 V=1；`occupiedOctants` 可用时 V=占用八分体数/8，否则取 1。不能把枚举 capacity 直接当作方块热容。

| 类别 | G（W/K） | 枚举 c → 整方块 C（J/K） | 主要归类依据（先命中优先） |
|---|---:|---:|---|
| `INSULATING_FABRIC` | 0.12 | 120 → 720 | LeavesBlock、树叶、树苗、花、可替换植物；羊毛与羊毛地毯 |
| `CROP` | 2.5 | 120 → 720 | `minecraft:crops` |
| `WOOD` | 0.45 | 450 → 2700 | 木质机器、原木、木板及下述木材标签 |
| `CAMPFIRE` | 3.0 | 150 → 900 | 原版营火、灵魂营火；有效热格具有六个换热面 |
| `EARTH` | 1.0 | 1100 → 6600 | `FHTags.Blocks.SOIL`、泥土、沙、Forge 砾石、铲类可挖 |
| `MASONRY` | 1.4 | 900 → 5400 | `FHTags.Blocks.STONE`、石砖、陶瓦、主世界/下界基岩类、Forge 石头/圆石/末地石/下界岩/黑曜石/砂岩、镐类可挖 |
| `GLASS` | 0.8 | 250 → 1500 | Forge `glass`、`glass_panes` |
| `METAL` | 6.0 | 700 → 4200 | 金属机器、铁砧、铁/金/铜/下界合金储存块及粗铁/粗金/粗铜储存块 |
| `GENERIC_SOLID` | 1.0 | 650 → 3900 | 未被前述规则命中的通用材料回退 |

判定顺序为：**空气/特殊方块 → 作物 → 植物羊毛 → 玻璃 → 营火 → 金属 → 木材 → 土 → 砖石 → 通用固体**，先命中优先。空气、`BaseFireBlock`、下界传送门、末地传送门、末地折跃门、结构空位和光源方块返回无材料，不属于第十类。

木材判定使用 `FHTags.Blocks.WOODEN_MACHINES`（`frostedheart:machines/wooden`）及 `minecraft:logs`、`minecraft:planks`、`minecraft:wooden_doors`、`minecraft:wooden_stairs`、`minecraft:wooden_slabs`、`minecraft:wooden_fences`、`minecraft:wooden_trapdoors`、`minecraft:mineable/axe`。因此木板和原木属于 WOOD，不能按 earth/masonry 两档理解；同时命中更早类别的方块仍以前者为准。

热容特殊处理：`LiquidBlock` 使用 `6600 × fluidAmount/8` J/K；非液体的含水状态在几何缩放后额外加 `1650 J/K`。作物与营火按有效热格解释，不能用外观大小直接推算 V。

### 配方与数据包覆盖优先级

`frostedheart:state_transition` 数据的有限显式 `conductance_w_per_k` 覆盖类别 G；未提供则保留默认值。显式 `capacity_j_per_k` 覆盖默认 C，单位已经是 J/K，**不再乘 6**。精确状态声明直接使用该值；`all_states` 声明按 `quantity = 当前状态默认热容 / 声明基准状态默认热容` 缩放显式热容（`offset_j` 也同样缩放）。这保留状态间体积/流体数量差异，不是再机械乘一次 V。无材料、默认热容为零的特殊状态不会因此凭空获得材料热容。

同一状态的数据选择由 `StateTransitionData.updateCache` 决定：精确状态声明优先于 `all_states`；同层声明按配方 ID 字符串升序写入，后写覆盖前写。选择的是整条定义，不逐字段合并；获选定义省略的字段回退类别默认，不继承另一配方字段。数据包先经 Minecraft 配方加载得到有效配方，再执行此规则。是否有升温/降温相变边不改变导纳优先级。

### 验证边界

完整九类表、木材标签与 ×6 换算本次依据源码逐项核对，未发现覆盖全部九类数值的参数化自动测试。已有 `ThermalCropGameTests` 对作物/植物导纳与 720 J/K 有断言，`ThermalTransitionDataGameTests` 对显式配方导纳覆盖有断言；这不是完整表的自动测试证明。本次仅改文档，未运行 GameTest 或构建，也未新增测试。

### 天气预报器 `frostedheart:weather_forecaster`

气温计与时钟无序合成。右键打开界面，拖动同一条时间轴上的两个滑块设置相对当前气候小时的起止偏移 A、B（0 ≤ A ≤ B ≤ 48，默认 0～48，步长 1 小时，松手生效）。两端都计入，A=B 只查一个小时。输入摄氏温度后点 ✓，默认 0°C。

`TemperatureSensorBlockEntity.forecast()` 每 20 tick 或设置变化时读取 `WorldClimate.getFutureTemp(int)` 的世界逐小时气温，不含局部热源。默认最高气温严格大于目标时六面输出 15，切换后最低气温严格小于目标时输出 15，否则输出 0。界面显示所选极值。模式按钮与气温计共用阶梯图标，上升表示最高气温，下降表示最低气温，悬停可查看输出条件和切换说明。存档用 StartHour、EndHour、TargetTemperature 和 Inverted。
