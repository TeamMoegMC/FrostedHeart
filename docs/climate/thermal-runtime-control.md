# Thermal Runtime Control: Consolidated Double-Buffered Field, Residency, And Persistence

- Status: `Current for the consolidated double-buffered TiledThermalField runtime`
- Last verified: `2027-01-02` (block-ticking pause and resume)
- Scope: production single-worker double-buffered `TiledThermalField` execution, anti-thrash `SectionResidencyManager`, `ThermalSourceRegistry` and 4-tier spill, open-sky and lateral far-field cooling, directional phase vetoes, direct queries, and non-blocking v7 chunk saves with a 64 KiB compaction budget
- Code anchors: `MinecraftThermalInput`, `ThermalDimensionWorker`, `TiledThermalField`, `SectionResidencyManager`, `ThermalSourceRegistry`, `RadiantSurfaceCache`, `ThermalSectionTracker`, `MinecraftEnvironmentCapture`, `MinecraftPhaseController`, `VetoedPhaseMap`, `NaturalProfile`, `NaturalProfiles`, `DormantChunkThermalState`, `AirFieldCheckpoint`, `MaterialSectionState`, `PendingHeatCheckpoint`

## Consolidated Runtime Contract (Current)

### Execution Model and Frame Swap

`MinecraftThermalInput` owns one `TiledThermalField` and one `ThermalDimensionWorker` per active `ServerLevel`. The worker executes `TiledThermalField` steps on the spare frame while the main thread reads the accepted frame directly with no `QueryPublication` copy layer or global read lock.

- **Single-worker cut cadence:** `CUT_INTERVAL_TICKS = 20` (1 logical second). Each `TickPacket` carries immutable emitter snapshots (`ThermalHeatStep`), `PhaseIntent[]` for analytic-floor melting across walls, budgeted dirty sections (`<= 16/cut`), and dirty sky columns (`<= 64/cut`).
- **Lag clamping without energy loss:** when a worker falls more than `60` ticks behind, simulated `dt` is clamped while queued emitter joules remain conserved.
- **Non-blocking shutdown and fault recovery:** `close()` never waits on the worker thread; uncommitted joules return to pending (`CutStep.cancel()` / `PendingHeatCheckpoint`), and an abandoned worker cleans up via `TiledThermalField.closeAbandoned()`. `/reload` flushes live heat to dormant, refreshes profiles, and warm-restarts active runtimes.

### Pausing resident chunks when block ticking stops

`ServerLevelMixin_TemperatureUpdate` reports completion of the dimension's block entity pass. At level tick end, `MinecraftThermalInput.chunkTicks` shares one result per requested chunk across resident sections, source chunks and admissions. It checks `shouldTickBlocksAt`, entity loading, `FullChunkStatus.BLOCK_TICKING` and intersection with the world border. `getChunkNow` never adds a ticket. Removing a force ticket alone does not imply a pause.

`SectionResidencyManager.syncTickingChunks` waits for the next idle boundary without blocking the server thread. A step already submitted can still commit. `TiledThermalField.freeze` retains the accepted frame and original sample time. Air, material and infrared queries can read that frame beyond the usual 100-tick freshness window. Two adjacent resident bricks exchange no energy across a paused boundary. A paused neighbour does not become a fixed-temperature reservoir. Missing bricks still use the usual boundary rules. Paused sections retain their memory allocation, skip normal retirement and do not admit new bricks.

`ThermalSourceRegistry.syncTickingChunks` closes active intervals at pause, preserving previously paid heat. Continuous sources restart from the time ticking returns. A returning section uses `resumeFrozen` at the first accepted boundary at or after its return. With all sections frozen there are no worker steps and the first returning chunk starts a fresh clock at the current game tick. The pause itself applies no half-life projection. Actual `ChunkEvent.Unload` still transfers ownership to the existing v7 store and retires the sections. After retirement, queries do not load the chunk or retain a separate border cache.

The `frostedheart_stove_chunk_ticking` GameTest uses a ticking sensor across a chunk boundary and an independently running stove. `validateThermalInvariants` covers solver isolation and restarting a fully frozen field.

### Open-Sky Ceiling, Lateral Far-Field, and Wind Scaling

- **Explicit sky height:** each `Tile` stores per-column `byte[256] skyY` (never inferred from `adjacentBase < 0`, so inactive/frozen neighbors above covered bricks never leak heat to the sky).
- **Open-sky ceiling conductance:** `FHConfig.COMMON.THERMAL_RUNTIME.farFieldConductanceWPerK` defaults to `640.0 W/K` per `32 m^2` (`20.0 W/K` per open-sky air column).
- **Lateral far-field cooling:** sky-exposed (`localY >= skyY`) air cells on open lateral frontiers (`hasAdjacentBrick` checking `activeBricks`) exchange with their own natural background at `lateralSkyConductance = airMixingWPerBlockK / 8` (`12.0 W/K` at default `96.0 W/K`), with symmetric forward and reverse sweeps. Other missing faces use the self-contact boundary described below.
- **Wind scaling:** `MinecraftEnvironmentCapture.WIND_GAIN = 1.5` scales open-sky and lateral far-field conductance continuously across `1.0..2.5x` for wind levels `0..100`.

### Anti-Thrash Residency and Worker Summaries

- `TiledThermalField` computes per-brick residency summaries (`brickMaxDepartureC`, `brickFaceMaxDepartureQ`, `phaseBrickMask`) on the worker thread during the step, with a `mutationRevision` fallback when edits occur concurrently.
- `SectionResidencyManager` protects a 1-brick Chebyshev ring around source seed bricks, expands the frontier into a neighboring brick when a boundary face departs from natural by at least `BASE_ENTER_C = 3.0 C`, raises that threshold to `6.0 C` at 85% and `12.0 C` at 95% of the memory or section budget, releases bricks below `EXIT_C = 0.2 C` after `3` cooldown steps, and evicts the coldest unprotected sections (lowest `max |T - natural|`, no seed or protected bricks) instead of oldest active cabins. Eviction never selects the section it is making room for.
- `TiledThermalField.grow` initializes newly allocated cells directly in the accepted frame, the same way `admit` does. Grow, `shrink`, and `compact` book the change in owned enthalpy against `externalEnergyJ()`, the same way `retire` does. Dormant air and material restored into those cells right after the grow (`restoreDormantIntoNewBricks`) therefore survive reads, saves, and the next step.
- `SectionResidencyManager.admitDormantChunk` restores saved air and, by default, all retained material bricks. Resource evictions return through the deferred queue. New dormant phase records request admission on random ticks. With legacy decay enabled only the material heating mask requests admission in addition to saved air.
- A worker restart after failure (`handleWorkerFailure`) closes the old residency manager and rebuilds `MinecraftRadiationOcclusion`, `BlockRadiationIndex`, and `RadiationService` against the new one, releasing the old radiation memory reservations first. It clears `MinecraftEnvironmentCapture` and bumps `infraredEpoch`. A closed `SectionResidencyManager` refuses to attach trackers.
- `MinecraftRadiationOcclusion` tracks at most `3,200` section revisions for trace witnesses. `MinecraftThermalInput.onChunkUnload` drops the unloaded chunk's sections from that table, and `onChunkLoad` bumps the revision of sections it still tracks.

### Directional Phase Waiting and Bounded Veto Re-Arming

- All four permanent phase vetoes in `MinecraftPhaseController` (`randomTickSpeed <= 0`, `guaranteedFloor >= transitionTempC`, minimum height, excluded biome) clamp enthalpy `H` at `targetEnthalpyJ` and set a per-frame `Frame.vetoed` bit.
- `TiledThermalField` enforces directional `waiting` with exact pair conservation and 2% release hysteresis (`WAITING_RELEASE_PROGRESS = 0.98D`): flux into the completed transition direction is blocked, while warming/cooling retreat out of the plateau remains smooth with no temperature discontinuity.
- `VetoedPhaseMap` (main thread, bounded primitive arrays capped at `16,384` entries) probes vetoed positions round-robin (`<= 16` real probes per cut, scanning at most `256` slots so entries still inside the grace window do not use up the probe budget), re-arms immediately on `ThermalAnalyticFieldIndex.revision()` or `RULE_RANDOMTICKING` epoch changes, and requires a 2-cut grace window before committing so 1-tick floor lapses do not flash-freeze water. Mutation (`8/tick`, changed only) and probe (`64/tick`) budgets are decoupled.

### Phase Request Queues and Cold Admission

- `MinecraftPhaseController` keeps persistent `pendingHeating` and `pendingCooling` queues (`QUEUE_CAP_PER_BRANCH = 256` each) deduplicated through `queuedPositions`. Each cut tops up only the free slots through the bounded `TiledThermalField.collectCompletedPhaseRequests` overload, which sweeps `ordered` in rounds of `PER_TILE_PER_ROUND = 8` requests per tile from a per-branch section-key cursor, so no section is skipped and one heavily melting section still fills the whole budget. `tick` spends `3/4` of `maximumPerTick` (`6` of `8`) on heating and the rest on cooling, with unused budget rolling over, so bulk freezing ground never starves snow melting beside a fire. Requests kept across cuts are re-validated in `apply`.
- An untracked cold cell admitted below its cooling transition temperature (for example `dirt` below `-10 C` or `water` below `-5 C`) starts in the `SENSIBLE` branch with the per-cell `Frame.ambientPassive` bit set, and the solver evaluates it with `MaterialThermalLaw.withoutCooling()`. It therefore does not release a phantom latent plateau into its neighbors. The bit clears once the cell warms past the cooling source enthalpy, after which it freezes physically across its real plateau. A random tick on an `ambientPassive` cell converts it at ambient through `Change.GAMEPLAY` with no injected energy, matching unadmitted terrain. For the same reason `MaterialSectionState.captureCells` stores no record for such a cell (`MaterialThermalLaw.isPassiveCold`): stored records below freezing pay their latent heat, and a released brick would come back at the freezing plateau and wake its neighbors. A conversion whose enthalpy is already past the transition target keeps its temperature instead of jumping.

### Non-Blocking v7 Chunk Saves With A 64 KiB Compaction Budget

- `onChunkDataSave` and `checkpointAllForStop` overlay the accepted frame (plus newer block edits) onto `DormantChunkThermalState` on the main thread with zero worker waits and are guarded against uncaught exceptions so vanilla chunk saves are never lost.
- `DormantChunkThermalState.encode` estimates the uncompressed thermal NBT size per chunk. At or below `MAX_CHUNK_NBT_BYTES = 65,536` the normal v7 payload is written. Larger payloads use `encodeWithinBudget`; the budget is a target, not a hard cap or the final size on disk.
- `compactAirEntry` projects each Brick mean from its own sample tick to the Section save tick using the configured dormant air rate and saved Section background. It stores one signed residual per Brick in steps of 1/16 °C, dropping within-Brick gradients. `mergeAir` expands retained residuals only on mixed-format partial writes.
- If still over budget, drop sensible materials below 10 K departure first, then those at or above 10 K, lowest absolute stored energy relative to the reference background first within each tier. Non-sensible branches, latent transitions, `BlockTags.CROPS`, sugar cane, air means and pending heat are protected even if they exceed the target. Retained material records keep their own sample ticks.
- The serialized `PendingHeatCheckpoint` includes live and cold pending heat. Only the in-memory cache is reset to `coldPending` after encoding.
- `onChunkUnload` checks `LevelChunk` identity (`current == chunk`) before removing tracked state so late unloads of replaced chunks never wipe a reloaded chunk, and marks unloaded chunks dirty (`setUnsaved(true)`) before retirement.

---

## Historical Pre-Consolidation Reference (2026-11 to 2026-12-04)

The sections below retain the historical notes from the earlier `ThermalDimensionEngine` / `SpatialHeatStore` / `QueryPublication` architecture for reference; the current production contract is defined above.

## 正式入口与数值状态

`MinecraftThermalInput.createWorker`只创建`TiledThermalField`和`QueryPublication.createFixed`。`ThermalDimensionEngine`只协调这一套固定温场；旧`RegionalAirRuntime`、`RegionJob`、`RegionBuild`、工作队列及粗细切换运行链路已经退役。没有生产后端切换选项。独立图构建/数值参照所需的六个类只在GameTest源集中，正式JAR不包含它们。

每个Tile的Accepted帧和`sampleTick`共同拥有实际值及其计算时刻。`acceptedTick()`只是现有采样时间的诊断最小值。`domains()`按已捕获邻接和已安装通路形成Section成员集，不拥有额外时钟、热量或任务。相互传热的空间一起推进；断开的基地可分别推进。实际起止区间完全相同的域可以在原已付费输入容量内共用事务。

源、输入和数值只有一条生产链路：`SpatialSourceTimeline` → `SpatialSourceIngress` → `SpatialHeatStore` → 一个范围内的Claim和`SpatialHeatBuffer` → 固定温场提交。Store拥有已接受输入，缓冲只保存可取消的准备副本及已提交的deferred J；取消不扣原输入，提交只确认一次归属。其他范围的余额不能随当前范围提交而清除。

### Page、Brick 与 Tile

一个 `Page` 对应一个 16×16×16 的 Minecraft Section。`ThermalPageHandle` 记录该处的生命周期、当前几何版本和已发布的方块布局。一个 Page 含 64 个 4×4×4 的 `Brick`。材料签名和通风布局按 Brick 更新，出热口的混合覆盖精确到其中的每一格。`TiledThermalField.Tile` 在同一 Section 内保存热量与采样时刻，两帧数值数组各为每个已分配 Brick 容纳 64 格。单个 Brick 中各格独立保存焓。 布局改动先写入工作帧。`Tile.publishWorkingFrame` 在提交改动时将新的方块签名与材料代数同步到备用帧。两帧随后共用相同的布局值，稳定温场步只准备数值状态。冻结状态下的方块编辑即时同步被修改的一格。

`FixedGeometry.prepareField` 将新增捕获的 Brick 和本次变更且仍被捕获的 Brick 交给 `PageSignatures.copyBricksTo`，填入可复用的 Section 缓冲。新建 Tile 时填入所有已捕获的 Brick。旧覆盖中撤出的格子由 `changeCell` 写为 `UNRESOLVED`。用于等待相关区域到达同一物理时刻的邻区边界，由 `TopologyUpdatePlanner.continuationBoundary` 单独计算。

### 待处理输入的影响范围

`PendingGeometryBoundaries` 按待处理输入的身份保留 `TopologyUpdatePlanner.continuationBoundary` 算出的原始 Section 集合。`WorkerPageStore` 在 Page 与 halo 的联合覆盖增加或失去一个 Section 时报告它的位置。变更落在旧集合内或六面外沿时，引擎重新搜索。这能发现从旧边缘新接入的桥，也能处理拆桥与取消 Page 安装。只改变材料值、同一 halo 还有其他持有者、或改动远离这片区域时，可以沿用这次搜索。几何和系数仍在各自的物理时刻提交。有待发现的风道、现存路由依赖或待发布草稿时，使用完整搜索。

`WorkerPhysicalSourceBindings.includeBoundOutlets` 在原始范围上加上实际跨 Section 出口的两端。增加、撤出或重定向这样的绑定会改变 `outletRevision`，使 `ThermalDimensionEngine.refreshFixedBoundaries` 重新投影待处理输入及重入边界。直接向端口所在 Section 出热时，出口无需扩展原始集合。`TiledThermalField.replaceTransport` 先替换路由和环境系数。维度内已有路由对或本次装入路由对时，重新判定温区成员。其余替换可沿用成员。冻结 Tile 在退休前继续计入持有路由的 Tile 数量。

同一组分散布局的 32 次增删中，1,632 次完整搜索减至 88 次，逐次的 Section 集合及未解析通路标志全部一致。连通建筑仍需 1,152 次完整搜索。百人服的完整线程周期、CPU 毫秒、计费墙钟和读数时效分别记录，详见[局部拓扑生产验证](validation/thermal-validation-data-2026-11-19-to-20.json#/records/thermal-local-topology-runtime-2026-11-20)。

## 输入、几何与物理时间

`transportThrough`在同批几何引用完成交接后才更新。数值截止同时考虑输入前缀、真实几何、源控制和原20tick切片。源热量可先记录到控制边界，源启停状态等实际接收方达到该边界后才生效。

营火熄灭时，`PhysicalSourceSpatialIndex.flush` 把启停变化和生效 tick 交给 `SpatialSourceTimeline.enabled`。它先按原功率结算到这个 tick，再关闭供热。`SpatialSourceTimeline.seal` 交出最后一段输入后，会把已关闭的持续功率源移出发送队列。已经进入空气和材料的热量继续由温场推进。

工作线程在 `ThermalDimensionEngine.fixedNumericalThrough` 先用已交接输入、当前区域的物理切点和 20 tick 上限确定本步终点。`SpatialSourceIngress.limitNumericalThrough` 只访问当前区域中已捕获且有源索引的 Section，同一热源只检查一次。仅当源的待处理时间**早于**当前终点，它才检查输入归属。恰好落在终点的输入留给该边界处理。若较早输入归当前温场，就缩短步长，最早停在本步起点。

`ThermalDimensionEngine.sourceFrozen` 在当前快照已经冻结输入时，通过 `WorkerPhysicalSourceBindings.portsTouchChunk` 检查快照区块是否拥有材料端口、空气出口或当前的路由终点。篝火本体的 `SOURCE_MATERIAL` 端口归篝火所在区块。已写入温场的热量随材料焓保存，尚未交付的热量由 `checkpointTarget` 和输入快照按当前材料身份保存。出口归属沿用快照与几何版本缓存。

`activeSince`是当前活动寿命的起点，不随求解推进。首次捕获或原生重入之前的控制在该起点初始化；它不代替`sampleTick`。旧Page身份不能约束或退休同坐标的新Page。

真实几何在受影响旧温场到达事件切点后安装。纯扩容留在原Page队列等待容量，已有空间继续计算；混合输入中的实际修改、收缩和退休优先作用于已付费空间。冻结写回期间不安装可选扩容。普通几何不能通过直接修改采样时间冒充补算完成。

`TopologyInbox.PageQueue.enqueue` 为每个 Page 保留最近两个输入。积压需要合并时，若先到的是本页混合系数、后到的是较晚的 Page 变更，旧输入最多占两项。先按原时刻处理本地系数，再按第一个 Page 变更的时刻处理可能影响邻区的几何。`foldThroughRetirement` 同样保留这个顺序。这样一来，已经越过本页系数时刻的邻区仍能在自己的几何变更时刻参与更新。

`WorkerPhysicalSourceBindings.bindingLimit` 读取热源所在 Section、定义的出热口和实际路由终点的时间上限。若出热口或路由终点就在已查的热源 Section，同一上限可直接复用。跨 Section 的终点仍参加取最小值。分组测试覆盖同区出口、跨区出口和积压中的两个时刻。百人服的时效、恢复与 CPU 见[本地混合切点验证](validation/thermal-100p-validation-2026-11-18-to-19.json#/records/thermal-causal-cuts-100p-2026-11-19)。

### 邻格供热与驻留判定

`AirMixingRegion.cellMask` 用一个 64 位整数表示 4×4×4 个格子的混合覆盖范围。总开关 `enableHeatSourceAirMixing` 打开时，距正在供热、参与混合的出热口中心不超过 4 格的格子进入覆盖，同格的多个出口取并集。开关关闭时，工作线程跳过覆盖源收集和启停失效标记。待更新 Brick 及其版本由实时源绑定持有，生产温场按时间切点读取。`TiledThermalField.replaceMixing` 每个常驻 Brick 存一个 `long`，换热时直接读取该格对应的位。已有 Brick 在扩缩容时复制掩码。几何安装用 `FixedGeometry.restoringBricks` 初始化新捕获的 Brick，已有 Brick 按源启停批次的 `mixing` 范围更新。12×12×12 种可能的出口偏移共享一张只读表，数组数据占 13,824 字节，由所有维度共用。

常驻维护过程中，`WorkerPageStore.requestFace` 仅对仍需决定的相邻 Brick 检查边界。`TiledThermalField.airFaceAtThreshold` 在当前已提交的温场中比较空气温度与本格自然背景的绝对差，命中首个合格面格就结束。新增驻留采用 `ThermalRetentionPolicy.ENTER_C`（1°C），已请求的驻留采用 `EXIT_C`（0.5°C）。朝上的面沿用各列的直通天空判定，材料边界请求由 `collectMaterialFrontier` 处理。

材料不再有两层深度限制或唯一表层归属。固定温场与参考编译器 `BrickTopologyCompiler.connectFace` 共用 `MaterialBoundaryRegistry.fullFaceConductance`，直接以两侧材料编号计算整面换热；第三层及更深材料可以继续传热。正常换热不保存或查询层数许可，也不再为它重建接触掩码或扩大角点/风道材料依赖。真实几何和路由仍沿原相邻面与风道依赖更新。

`WorkerPageStore.collectMaterialFrontier` 遍历 `BlockBrickLayout.materialNodeMask`，只取每个 Brick 六个边界面上的材料；中央八格不会发起跨 Brick 请求。通过 `MATERIAL_FRONTIER_BLOCKS` 过滤后，每个候选仅检查朝外方向，直接读取最终 Accepted 温度。只要相对本格材料自然初始化背景达到既有 1°C/0.5°C 门槛，完全埋藏的材料也能请求接触的下一 Brick；不要求接触空气或是篝火。邻格必须有已捕获的几何且允许实际接触，新捕获但尚未升温的 Brick 不会因此自动请求下一圈。没有新增温度摘要或候选缓存。

`PhysicalSourceSpatialIndex.refreshTargets` 仅强制保留正功率热端口的目标 Brick。篝火是本体和上方出热口，去重后最多两个；六个邻格没有额外强制驻留。其他邻格由上述通用边界规则按需纳入。较早的[两层候选测量](validation/thermal-validation-reports-2026-11-19-to-20.md#thermal-material-frontier-2026-11-20)属于已取消规则的历史记录，不能作为当前性能资格。

驻留维护沿用 `WorkerPageStore` 的 Section 队列。`TiledThermalField.commit` 只在已准备的 Tile 成为已提交值时通知该 Section，首次发布同样入队。一个基地单独推进时，其他基地保有自己的采样时钟。自然背景实际变化、已提交材料控制、恢复和激活分别通知对应的 Section。几何提交和相邻驻留需求变化仍由 `WorkerPageStore.markGeometryMaintenance` 和 `advanceMaintenance` 更新邻居。

`TiledThermalField.sweepBrick` 在进入每个 4×4×4 Brick 时定位 X、Y、Z 三个正方向的相邻 Brick。`sweepBrickFace` 对 Brick 内部邻格使用固定数组步长，对跨 Brick 的邻格复用已解析的起始下标。缺少相邻 Brick 时按该温场的隐式环境导热率处理。正扫按格序和 X、Y、Z 面序执行，反扫将两者同时倒序，每个面读取当时的焓。`ThermalSignatureTable.contactClass` 以材料档案和六面接触形状标识换热性质相同的状态。显热缓存按两侧有序接触类别匹配。未命中时 `refillSensibleFace` 才计算三个轴的整面换热权重，物理步长变化时旧权重失效。[材料接触六组对照](../../diary/2026-12-04_03-25-00_thermal-development-and-validation.md#材料六面热导)。

常规材料面和风道材料端点调用 `ThermalExchangeKernel.exchangeMaterialsInto` 时，和显热面缓存的 `refillSensibleFace` 共用 `MutableMaterialPairResult.relaxation`。它复用 `−expm1(−x)`，其中 `x = G × s × dt` 为无量纲指数，`G` 是该次接触的导热率（W/K），`s` 是两侧当前分段温度对焓的斜率之和（K/J），`dt` 是本段参与交换的时间（秒）。按 `x` 的完整双精度位匹配，命中才复用，槽冲突时用原公式重算。两侧均在潜热平台时 `s = 0`，沿用线性交换公式。每个固定温场的工作区持有 16 个槽，`DIRECTORY_BASE_BYTES` 增加 304 B。各格仍各自保存焓，存档格式不变。

`TiledThermalField.exchangeFace` 在每次竖直空气面交换时读取下格和上格的当前温度。下格热至少 1°C 时该面热导乘 2，上格热至少 1°C 时乘 0.5，温差绝对值小于 1°C 时乘 1。水平方向取 1。两侧空气热容相同，代码直接用焓差与 `C × BUOYANCY_THRESHOLD_K` 比较。倍率和交换能量都按实际温度计算。正扫与逆扫都以下方格作为第一个端点。

`TiledThermalField.sweepNextCells` 在每个物理步中按正序和逆序各处理一次相邻面。空气对共用格热容 `C`（J/K）。设该面的导热率为 `G`（W/K），半步时长为 `dt = (toTick − fromTick) / 40` 秒。`ThermalExchangeKernel.equalCapacityPairWeight` 求出 `w = (C/2) × [−expm1(−G × (1/C + 1/C) × dt)]`（J/K）。每次实际换热仍用两格此刻相对各自自然背景的温差乘 `w`，按原顺序从一格转入另一格。半步时长改变时，温场生成 9 个换热权重，对应三个浮力档位和 0、1、2 个位于热源混合区的端点。相邻面查表使用对应的权重。正式入口 `MinecraftThermalInput.createWorker` 的隐式环境导热率为 0，因此负方向的隐式边界可直接结束。非零隐式环境导热率的温场仍检查实际邻格，已安装的通风与环境通路继续由 `advanceTransport` 独立处理。[固定输入与百人服换热实测](validation/thermal-validation-data-2026-11-19-to-20.json#/records/thermal-face-sweep-2026-11-19)。

`WorkerPageStore.advanceMaintenance` 先按 `residentBrickMask` 检查常驻 Brick 的温差与材料相变，再按热源和温差形成的活动掩码检查边界。两步均从最低置位起顺序遍历，单个面完成后可以按原时间预算让出工作线程。当摄氏温差跨过 1°C 或 0.5°C 阈值，既有的驻留请求继续生效。

几何准备的 `TopologyView.prepareHaloOverlay` 顺序比较同一拥有者的新旧邻接采样位置。共有坐标沿用引用数，新增和移除坐标分别登记引用增减。新值仍按各写入者的顺序处理，`readHaloSection` 记录所依赖的 Section 版本。

### 扩容与内存压力

自 `2026-11-15` 起，"纯扩容"（`ThermalDimensionEngine.fixedStorageOnly`）有两种：已安装Page的Brick增长（`fixedGrowthOnly`），以及准入一个温场尚未表示的Section——既没有Tile、也没有已安装Page（`fixedOpenAdmission`，热量越过墙外时的邻接Section就是这种）。在安装之前，这样的准入不作用于任何已付费空间，因此和Brick增长一样：

- 不产生物理切点（`refreshFixedBoundaries` 跳过它），边界上的已有Tile照常推进；
- 应用时刻浮动为 `max(targetTick, 边界最小sampleTick)`，在边界对齐时安装，新Tile从邻居当时的时钟开始；
- 仍在自己的Page队列里按顺序：等待期间该Section之后的修改留在它后面，安装后再按序应用，不会被当作过期输入丢掉；
- 只在自己的Section上留一个存储切点（`fixedStorageCuts`，取准入tick）。它进入 `geometryBoundary`，因此只限制源绑定和热量路由：该Section里的源在Section存在之前把J留在生产者里，不在输入仓库里堆积；它不限制任何Tile的数值推进。

扩容和物理修改从不同批（`FixedGeometry` 的 `storage` 标记）：物理批次因此从不为可选扩容等内存。挑选顺序是维护、物理修改、扩容（`nextFixedGeometryInput`）。内存满时（`TiledThermalField.reserveGeometryStorage` 的 `tryReserve` 被拒）：

1. 扩容批次留在几何任务位里等容量；容量变化后的重试只是一次预留，不重新规划。它不切住任何空间，并且给维护输入和任何就绪的物理修改让位（`fixedGeometryYields`），让位时把输入退回各自Page队列。
2. 被拒后进入存储压力（`fixedStorageWait` 记录被拒时的容量版本）。压力下新的扩容批次只含一个输入，并且只在容量版本变化之后才组成；第一个成功付费的扩容批次退出压力。被跳过的扩容让空闲的协调线程登记容量等待，内存释放后再试，不轮询。

安装扩容前还检查每个扩容输入的边界都停在发布时刻（`FixedGeometry.storageAligned`）；若等待期间边界已分开，就退回重组，而不是把新Tile装在邻居已经离开的时刻。进度诊断 `regionalProgressDescription` 带 `storagePressure`、`storageCuts` 和待处理输入的 `storage` 标记。

在这之前，邻接准入被当作物理事件：它在 `targetTick` 切住整个边界，内存满时连同同批的墙体修改一起等待。100人负载（`2026-11-15` r4/r6）中，一个覆盖748个Section的批次一直等内存，这些基地的温度停在同一tick直到测试结束。GameTest `ThermalResidencyTimeGameTests.anUnpaidNeighbourAdmissionLeavesTheAdjacentBaseOnItsClock` 和 `anEditInsideAWaitingAdmissionIsKeptBehindIt` 覆盖这一情形；旧实现在两者上都停在tick 40。`TiledThermalSaturationGameTests` 覆盖等待中Section里的源（其J留在生产者里、恢复后恰好一次）和两个Section的整批等待。六次100人运行（r4–r9，含master对照）的结果、保存世界里各基地停住的tick和r6的一条停顿转储见 [validation/thermal-load-100p-2026-11-15.json](validation/thermal-load-100p-2026-11-15.json)。

仍在等待内存的物理输入（例如带新Brick的同坐标生命周期替换）保持原来的切点和等待方式；它们需要的是物理事件的存储，不是可选扩容。

### 通风材料尽头的受热表面

`AirRouteCompiler` 从有出口的风道识别相邻的零通风材料。`BrickTopologyCompiler.addRoutedSurface` 将入口空气与受热面连接，火把和漏斗本体各自按材料焓推进。连接由风道格持有，随原风道几何一起失效。相邻材料同时有其他面直接接触空气时，两条路径分别作用于各自的面。

`ThermalSignatureTable.passageSurfaceFraction` 按通风侧该面的空闲象限给出比例 `a`。完整接触面取 0，半开面取 0.5，全开面取 1。终端表面导热率 `Gs`（W/K）使用该材料朝向风道的一面。`Gs > 0` 时连接导热率为 `a / (R + 50 / (V × K) + 1 / Gs)`（W/K），其中 `R` 为入口到风道格心的热阻（K/W），`V` 为该格 0～100 的通风值，`K` 是有效空气混合导热系数。`Gs=0` 表示该面绝热。跨 Brick 的终端随有热活动的风道申请驻留，反向受热时材料边界检查也识别这个开口。

通风值为 100 且没有材料档案的方块状态按空气采样和交换热量。透气并带材料档案的格子沿用无储热空隙近似，因此短时间的冰面得热可高于同体积纯空气通道。场景数值以及建图、推进成本见[本次验证记录](../../diary/2026-12-04_03-25-00_thermal-development-and-validation.md#风道末端换热)。

## 自然背景

2026-12-27 更新。每格保存实际焓。自然温度取 `NaturalProfile.at`，无 profile 时取 Tile 的 `ambientC`。`shiftToNatural` 仅刷新参考温度并使驻留摘要和查询失效，不移动焓或推进相变。新格初始化、几何替换、温差判定和存档过滤继续参考本格背景。

- 活跃面按实际温差交换能量。空气角点重构和三线性插值使用实际气温，角点限制在相连格的温度范围内。
- 普通缺邻面的热库温度取内侧本格背景。材料热导取同材料沿该轴的完整接触热导，空气取混合热导乘通透率，两者乘 `boundaryConductanceScale`（默认 0.25，可设 0 至 1）。露天上方和水平空气面优先走原有天空换热，仅此路径受风力影响。已有相邻 Brick 即使暂未调度也不视为外界。
- 流出能量直接离场，低于背景时允许吸热，净交换记入 `externalEnergyJ()`。不保存虚拟邻格，不主动加载区块。未纳入热场的外侧隔热材料不会限制该面热导。
- `enableDormantThermalDecay` 默认关闭。空气、材料、相变分支及待消费热量按原值交接，仍受保存过滤、压缩和身份校验约束。薄冰裂纹修复独立使用相变半衰期。打开兼容选项会从原始采样时刻计算，包括曾经暂停的时段。配置修改后重启生效。

区块 v7 数据的休眠维护、重入过滤、退休捕获以及检查点后的方块编辑以本格自然背景为准（`WorldTemperature.sectionBackground`）。每条记录保留原采样时间。

## 查询与读者生命周期

`QueryPublication`只发布几何头和固定温场的实际提交版本。普通点查询直接读取Accepted，`ReadCursor`通过Page几何与世界单元地址读取温度、材料及采样时间。旧数值槽位查询、区域查询索引、区域帧租约和payload家族计账已经移除。

私有Working值不能被查询或普通SAVE读到。读者在提交后检查版本；关闭使旧读者失效，仍借用的Page元数据额度在最后一个读者释放后归还。超过原40tick有效期的数据继续按原玩法路径回退，不能给旧值重打新时间戳。

## 区块热数据v7

用户明确允许舍弃旧区块热数据，因此`FrostedHeartThermal.version`改为7，不迁移v6。版本不匹配时忽略整个旧热数据根，包括旧空气温度、材料储热和待处理热输入。这个决定只作用于该热数据根，未修改原版区块、物品或实体的存档处理。

`AirFieldCheckpoint`只保存Section原点、Brick/单元掩码、每个单元的实际温度和采样时间，不再保存旧角点、形状、模态或系数。加载当前v7值时直接恢复单元能量，仅启用休眠衰减时从原采样时刻计算冷却。合并、过滤和重新编码不能重置已保存数据的年龄。

材料继续使用`MaterialSectionState`保存状态身份、材料定律、焓、分支与采样时间。`RegionalCheckpoint`这个现有名字保留，但内容已收敛为Accepted Section空气/材料值和原输入所有者的pending J，没有旧区域帧列表、Part索引或FrameLease。

普通SAVE在原值/输入事务下取得一致快照；数值私有计算不持有这个保存事务。原生UNLOAD冻结真实Accepted值，保存不要求数值追平服务器tick。取消卸载后先完成原生回执，由worker推进相关邻区到真实重入边界，再按原休眠合同接回。

`ThermalDimensionEngine.checkpointInterruptsStep` 在区块卸载时检查当前事务的 Section 集合。对于输入已准备完毕且起止 tick 不同的事务，若卸载区块在集合之外，`TiledThermalField.freeze` 可以直接冻结几何已提交的 Tile，工作线程继续原事务。如果卸载区块与计算范围重叠、Claim 仍在遍历输入、正在处理零时长事务，或冻结时要先结算待提交的几何转换，引擎会取消私有准备。成功卸载只移交该区块的原始输入和已提交的延迟热量。若卸载被取消，`stageThaw` 为冻结的 Tile 登记重入时刻，邻区对齐后才恢复换热。

## 资源与故障

本轮没有调整进入1°C、退出/保存0.5°C、误差`max(1°C, 5% × |参照温度−环境温度|)`及工作额度。配置 `Thermal Runtime.continuousAirCpuBudgetMsPerSecond`（Java 字段 `continuousAirWorkBudgetMsPerSecond`，源码默认 1000，范围 1–4000 ms/墙钟秒）仍按任务执行经过时间计量，包含抢占和GC，不能当作纯CPU。128MiB仍是原资源计账目标，不是已证明的实际可达堆硬上限。

旧投影专用的`continuousAirCorrectionToleranceC`配置及其引擎参数已经移除。当前构建/材料/源所共用的拓扑和物理定律继续使用原实现。

worker故障取消未提交状态，原Store、已提交温场和源窗口保持一次归属，经原保存/替换链路恢复。关闭清空原生回调持有关系，不能让旧场经保存回调继续存活。

## 验证及边界

完整矩阵157项中156项通过，最后一项原区域断言遗漏了当前固定引擎持有的pending J；只修正该测试后，相关8项全部通过，严格验证40/90J余额、材料不重复吸热和完整守恒。两轮生产逻辑相同，157项不同检查均有通过证据；没有把后续专项写成又一轮完整157/157。六次实际故障均存盘读回并回收旧场，v7写入/读回及旧版本忽略通过。

本轮退役范围、迁移测试、字节码依赖检查与最终结果见[生产运行链路退役回执](validation/thermal-cell-enthalpy-validation-2026-11-14.json#/records/thermal-production-runtime-retirement-2026-11-14)。此前[提交时间批次](validation/thermal-cell-enthalpy-validation-2026-11-14.json#/records/thermal-committed-domains-2026-11-14)和[第一轮小范围清理](validation/thermal-cell-enthalpy-validation-2026-11-14.json#/records/thermal-production-cleanup-2026-11-14)只证明其对应代码。

11 月 18 日的第一组合并候选已有[历史对照](validation/thermal-100p-validation-2026-11-18-to-19.json#/records/thermal-cpu-hot-paths-100p-2026-11-18)。当前生产代码采用上述有界截止查询，同一组 52 项 Forge GameTest 通过。百人服同基线的 CPU、时效、分配和恢复实测见[当前验证记录](validation/thermal-100p-validation-2026-11-18-to-19.json#/records/thermal-bounded-source-cutoff-100p-2026-11-18)。后续局部几何改动通过 57 项测试，阶梯式改动范围与单轮百人数据见[局部几何实测](validation/thermal-100p-validation-2026-11-18-to-19.json#/records/thermal-brick-work-100p-2026-11-18)。11 月 19 日的 66 项 Forge GameTest 全部通过。同一热源历史的三组对照在 5,888 个温度样本和热量账上差异为 0。百人服的 22,453 对同采样时刻温度中，有两次读数超出该点 1°C 的容差，均来自同一位置和同一温场采样时刻。实测 CPU、时效及采样范围见[覆盖掩码验证记录](validation/thermal-100p-validation-2026-11-18-to-19.json#/records/thermal-packed-mixing-100p-2026-11-19)。完整 128 MiB 可达峰和 8h/24h 耐久资格仍待验证。

## 2026-12-02 源码与配置复核

本次为静态复核，不新增运行或性能资格。`MinecraftThermalInput.createWorker` 仍创建固定温场和 `QueryPublication.createFixed`；`DormantChunkThermalState.FORMAT_VERSION` 仍为 7，`ThermalRetentionPolicy.ENTER_C/EXIT_C` 仍为 1/0.5°C，因此保留对应合同和历史验证边界。

配置以 `infrastructure/config/FHConfig.java` 的 `ThermalRuntime` 为准：`thermalMemoryTargetMiB` 默认 128，范围 16–16384 MiB，是服务端共享准入目标；`continuousAirNativeCheckpoint` 默认 true。这些是源码默认值，本次未读取部署实例的生效配置。配置修改要求重启。`continuousAirOverloadProtection` 默认 true，其配置注释仍提旧区域粗网格，但不能据此推断生产入口支持后端切换；当前入口只有固定温场。
