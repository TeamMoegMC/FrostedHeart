# Forge GameTest sources

This directory contains reusable Forge GameTest cases, test-only observers, catalogue fixtures and resources. They use the `gameTest` source set and are excluded from the ordinary production JAR.

Production source and data under `src/main/` and `src/generated/` define implemented behaviour. These tests describe the checks they perform; successful cases do not prove untested loads.

Start with the relevant system in [docs/README.md](../../docs/README.md). The `gameTest` source set and `runGameTestServer` task are configured in [build.gradle](../../build.gradle); temperature behaviour and configuration are described in [the thermal runtime contract](../../docs/climate/thermal-runtime-control.md).

Thermal tests retain input/source ownership, query and save lifecycle, quality recovery, gameplay integration, and current two-base/scattered/overload fixtures. One-off recording clients, retired capacity variants and duplicate entry wrappers were removed; their history is recorded in [the thermal consolidation](../../diary/2026-10-29_23-38-00_thermal-development-history.md#retired-validation-tools). Other systems' test code and fixture data are separate from that cleanup.

Use Java 17 and compile the test source set with `./gradlew compileGameTestJava` (`.\gradlew.bat compileGameTestJava` on Windows). For example, select the compact-storage checks with `./gradlew runGameTestServer -PgameTestNamespaces=frostedheart_compact_storage`. Runtime worlds, logs and profiling recordings are generated outputs and stay outside Git; test source and deliberate fixtures stay versioned.

For town staffing and housing queues, use `-I Scripts/town-scheduling-validation.init.gradle` and namespace `frostedheart_town_scheduling`. The same init file provides `runTownSchedulingClient`, which creates a disposable world and checks the rendered Mayor's Seal with actual management packets and mouse events; its JSON result must pass for the task to succeed. The [town synchronization reference](../../docs/town/persistence-and-runtime.md#验证入口) owns the scenarios, evidence and controlled temperature.

That client entry also calls `TownEditorClientChecks` for controlled component reply sequences. The returned `editorReplyChecks` list records completed checks; earlier result files without that field do not cover them. These added checks are prepared but unrun as of 2026-11-09, following the user's instruction not to build this change.

Player heating equipment checks use namespace `frostedheart_equipment_heating`:
real item capabilities, sustained body curves, stacked devices, fuel cadence and
reload, vest demand, reservoir energy conservation and the actual player tick.
Their gameplay contract and validation scope belong to
[player temperature](../../docs/climate/player-temperature.md).

Knowledge observation checks use namespace `frostedresearch_observation`:
`./gradlew runGameTestServer -PgameTestNamespaces=frostedresearch_observation`.
They cover shared item sampling, 30/60-tick sessions, non-consuming inventory
inspection and interruption when targets, tools or menus change.
`./gradlew runObservationUiClient` creates a fresh local world and uses Minecraft's
keyboard/mouse callbacks with a test-only held-input device to exercise world and inventory observation, including
Shift-right-click and creative inventory. It focuses its own client window,
writes screenshots and `result.json` to `build/observation-ui-validation/`, then
exits and restores the options it changed. These client checks need a desktop
session; they do not verify physical OS input delivery. Player controls are described in
[observations and notes](../../docs/knowledge/observations-and-notes.md).

For the shared thermal comparison baseline, run [`scripts/run-thermal-baseline.ps1`](../../scripts/run-thermal-baseline.ps1). The [baseline reference](../../docs/climate/thermal-validation-baseline.md) owns its scene list, recorded configuration, clocks and result interpretation.

Project access checks use namespace `frostedresearch_m1` (`ProjectAccessGameTests`), with deliberate fixtures under
`resources/m1-fixtures/`. They exercise disclosure, learned-only prerequisites, author exceptions, result/observation
entry, legacy projects, observation uses, strict decoding and v2/v3 state round trips. Keep runtime directories under build.

M2 behavior and contact checks use `frostedresearch_m2` (`IdeaAcquisitionGameTests`), including real item pickup,
crafting/furnace/container extraction, use/interaction bridges and repeated observation sessions; fixtures live under resources/m2-fixtures/.

Shared rotor checks in `frostedresearch_drafting` use the two pack project definitions and a real `DrawingDeskTileEntity` to verify acceptance, team sharing and the following task.

M3-A trial kiln and physical submission checks use `frostedresearch_m3` (`TrialKilnGameTests`), a separate `m3_trial_kiln` batch
and trial_kiln_empty structure. They cover one-click fueling, mixed fuels, real loaded ticks, the hot stage, three baked model states per phase, settlement, sample binding and schema4 progress. The formal project accepts in-place inspections and collected samples. Tests cover premature inspection, abandoned runs, repeat credit, leaving all three kilns in place after completion and later collection. The separate submission example still consumes a physical sample.

`LegacyResearchBridgeGameTests` (`frostedresearch_m3b`) uses separate synchronous batches for legacy import/retry,
new-run prerequisite and permission projection, replaced-entry guards/removal recovery, knowledge/receipt merge,
formal companion JSON codecs/references, and zero-online final recipe reload/start lifecycle.
It uses actual server teams, RecipeManager and IE multiblock registration. Codec round trips are persistence checks,
not an independent-process restart claim. Since the legacy locks were retired, it checks that a finished old research
grants no access.

The `frostedresearch_basin` suite uses the companion knowledge definitions, a powered Create mixer and one registered basin. It checks discovery, two heat sources, temporary and permanent access, cancellation and legacy rewards. It supplies test recipes because GameTest does not run KubeJS. Check JEI rendering separately in a client.

`LockedAccessHintGameTests` (`frostedresearch_locked_hints`) checks research-lock hints: the `locked_recipes` entries in
the knowledge view and the multiblock, block and tool-action needs stay anonymous until the project is discovered, then
name the result, and an acquired result removes the hint. It also posts a real IE formation event and a right-click
event
to check the refusals, and round-trips the tip packet. Run it with
`./gradlew runGameTestServer -PgameTestNamespaces=frostedresearch_locked_hints`. The JEI locked-recipe category,
tooltips and
tips are client code and need an in-game check.

`src/gametest/resources/m3b-formal-fixtures/` contains the five earthen-smelter knowledge JSON files copied verbatim
from the companion pack on 2026-11-12, with link/project fixtures refreshed on 2026-11-14 for codec/reference checks. Their stable recipe ID is asserted; the test does
not claim that a full KubeJS pack runtime registered that recipe. Keep fixtures aligned when the formal contract changes.

M4 stage checks use `frostedresearch_m4`. Real bellows integration additionally requires `-Pm4CharcoalPitTests`
and namespace `frostedresearch_m4_cp`. Its integration sources are under `src/m4/`. Shared finding tests use pack data in `shared-field-fixtures` to verify air delivery, team isolation, timed furnace settlement, reload and the two method variants.
The two-process `frostedresearch_m4_restart` check uses `-Pm4RestartPhase=write` then `read` with the same
`-PgameTestDirectory`. Exact commands, verified results and startup-failure pitfalls are recorded in the
[M4 handoff](../../diary/2026-11-12_17-27-52_research-m4-full-stage-tuyere-handoff.md).

M5 controlled-furnace checks use `-Pm5Tests` and namespace `frostedresearch_m5`;
This includes the real Charcoal Pit runtime because formal project access now requires a sandy brick observation; see the [M5 handoff](../../diary/2026-11-12_18-10-45_research-m5-controlled-furnace-handoff.md) for the minimum run command and separate-process checks.

M6 merged-run checks use `frostedresearch_m6`; device selection checks use `frostedresearch_m6_devices` from
`src/m5/`, enabled by `-Pm5Tests`. This switch also loads Charcoal Pit for the formal sandy-brick observation prerequisite. With Java 17, the minimum Windows command is:

```powershell
.\gradlew.bat runGameTestServer -Pm5Tests '-PgameTestNamespaces=frostedresearch_m6,frostedresearch_m6_devices' '-PgameTestDirectory=build/m6-gametest'
```

The [merged-run contract](../../docs/knowledge/state-and-api.md#m6-合并记录排序与备用进度) owns the rules;
exact validation scope and evidence belong in the [M6 handoff](../../diary/2026-11-12_19-32-38_research-m6-merged-runs-final-handoff.md).

Client checks use the opt-in `runM3cClient` task or the separate `m3cValidationJar` helper for an isolated full-pack
instance. Normal `jar` excludes the helper. See the [M3-C handoff](../../diary/2026-11-12_16-58-51_research-m3c-client-prism-handoff.md)
for setup, evidence paths and the distinction between callback tests, full-pack loading and physical input.

The opt-in M4 client helper also supports `-Dfrostedresearch.m4Validation=true -Dfrostedresearch.m4DeskOnly=true`.
It creates a fresh full-pack fixture world, opens the formal project, excavates airflow through the actual screen's press/drag/release handlers,
checks Esc/button return and retained board state, then exits. The study can now be finalized after airflow planning. Survival gathering is outside this fixture. Output is `<frostedresearch.m4Root>/build/m4-client/`.

For a running Prism launcher, the helper also accepts an instance-local `research-client-m4-desk-check.txt` in the game directory.
Its UTF-8 content is the absolute output root; it enables the M4 desk-only check without changing JVM arguments.
Remove this temporary opt-in and the helper JAR after checking. Ordinary production JARs include neither the helper nor its opt-in loader.
`AirflowExcavationGameTests` covers diggable side bricks, the unmarked protected inlet and starter pocket,
cold chimney/outer-wall leaks, whole-batch failure priority, hot-only vents, partial/failed/completed saves,
format-2 migration and particle collision/warming against bricks. `AirflowParticleGameTests` additionally checks enlarged
colliders, pair momentum/energy and separation, volume-scaled births in disconnected excavations, and bounded long-running
clouds with nearby-pair filtering. It also checks quarter-cell density, fixed-speed inlet/charcoal/outlet flow after completion,
heating, recycling without interpolation streaks, completed-board reopening, reset to random motion and the empty preset furnace before ventilation.
Its `AIRFLOW_PARTICLE_PROFILE` log records computational timing without asserting machine-specific speed.
The M4 helper checks real client population growth, contact counters and completed fixed-path flow as well as both failures, resets and completion.
Before synthetic Screen press events, it updates the drawing desk's hover cache at the event coordinates, matching normal render preparation independently of the physical cursor.
Formal Charcoal Pit tests cover direct finalization after airflow, access to the bloomery and sandy tuyere, the transmission study and effective air delivery during a later real use.

Matching puzzle checks use `frostedresearch_matching` (`MatchingDifficultyGameTests`):
`./gradlew runGameTestServer -PgameTestNamespaces=frostedresearch_matching`.

`frostedresearch_energy` checks the [timed completion prices](../../docs/research/player-energy.md), cancellation, restored airflow and cylinder solutions, and one paid five-numeral board across a reroll and duplicate finish. The second win and required labor remain outstanding.

Run `frostedresearch_desk,frostedresearch_energy,frostedheart_institute` together for [drawing desk commissions](../../docs/research/player-energy.md#城镇代做). `DeskCommissionGameTests` exercises menu handover and cancellation. `DeskAssignmentGameTests` covers competing posts, partial crews and unloaded desks. `ResearchEnergyGameTests.townOffersFollowTheLoadedDatapack` covers the staffing and duration table.
They play 256 seeds for each of the eight difficulties (2048 boards) through ordinary legal moves after NBT restoration, including the final tile; no `forceWin` is used. Separate cases force the bounded fallback, check the full difficulty comparison matrix and legacy tool tiers, load the shipped opt-in debug project to verify discovery, per-task credits and persistence, and exercise actual desk starts, charcoal pencil durability, paper consumption and ordinary win credit. The player route is documented under [debug research](../../docs/research/gameplay-and-integrations.md#debug-research).

Idea-link puzzle checks use the existing `frostedresearch_m2` namespace. They now verify route-specific auxiliary groups, auxiliary tray selections (including inherited/overridden groups, tags and overlapping predicates), mandatory-only session witnesses, 0–7 number boards, ordinary win settlement, fixed difficulty and reset recalculation, no timer payload, cancellation/close/logout, loss of a selected input and already-received outputs. Old timing claims in historical diaries describe the previous implementation.
`LinkClientValidation` is opt-in through an instance-local `research-client-link-check.txt` output-root marker and the temporary `m3cValidationJar`. It creates a fresh flat fixture world and uses actual Screen events/C2S for a raw-copper + sand-auxiliary tray candidate, original 387×203 drawing desk and shared MainGamePanel, Esc cancellation, reset after auxiliary knowledge, normal final click, return to the journal and preservation of an already-running legacy board. Production JARs exclude this driver.

The focused generator heating checks use `-PgameTestNamespaces=frostedheart_generator_heat`.
They cover the smooth center boost, unchanged boundary, overlap, player/crop/town/phase queries,
infrared updates, item caches, real T1/T2 production, four horizontal outlets across Chunk boundaries,
blocked/reopened outlets, physical enclosure heating, phase acknowledgements and tower lifecycle.
The real T1/T2 cases also check per-target power at temperature levels `10` and `1`,
fixed `2,000 W` radiation and discovery of both generator profile IDs. The formed
T2 warm-up check compares an exact steam dose with a short dose.
The [temperature composition reference](../../docs/climate/world-climate-and-temperature.md#7-analytic-control-fields)
owns the formula and units.

The heat-network check uses `-PgameTestNamespaces=frostedheart_heat_pipe_revalidation,frostedheart_t2_pressure`.
It covers fallback visits on real pipes, merge/removal/reconnect callbacks,
an actual absent/reloaded adjacent chunk, and the independent T2 pressure ledger.
`heatUpgradeSendsMoreFromTheSameFuel` compares a tower at full load with and without the heat upgrade.

For infrared transport and actual GL display, run [`Scripts/run-infrared-network-e2e.py`](../../Scripts/run-infrared-network-e2e.py) with Java 17. It starts an isolated dedicated server, two rendering clients and an ordered TCP delay/rate proxy; the [infrared reference](../../docs/climate/infrared-view.md) owns its scenarios, invocation and verification limits.

The memory-lifecycle regressions use namespaces `frostedheart_preparation_retention`,
`frostedheart_geometry_input_order`, `frostedheart_checkpoint_boundary`, and
`frostedheart_persistence_overload`; `frostedheart_concurrent_save` covers accepted
and unaccepted input during a running solve. Their separate GameTest batches permit a
combined run without closing another test's live thermal runtime. They check
collection of completed builders before closing a heated world, actual adjacent
Page publication order when fair selection first visits the later input, incoming
geometry holds during unload-job cleanup, connecting Pages that are announced but
not yet installed, and a real flushed chunk save with every
thermal worker paused. The last test also reads disk NBT to check pending heat and
the changed block's material identity.

These focused checks complement the ordinary dedicated-server source/chunk
workload in [`Scripts/run-thermal-oom-repro.py`](../../Scripts/run-thermal-oom-repro.py).
The [memory evidence reference](../../docs/climate/thermal-server-memory-evidence.md)
records the confirmed reference defect, heap analysis, configuration differences,
and limits on attributing the original remote OOM.


Town connectivity and citizen road navigation checks use namespaces `frostedheart_town_connectivity,frostedheart_citizen_roads`:
`./gradlew --offline runGameTestServer -PgameTestNamespaces=frostedheart_town_connectivity,frostedheart_citizen_roads -PgameTestDirectory=build/citizen-road-gametest`.
The 28 cases cover component policy, entrance radii, building-port transfers, server-side vertical movement and dynamic obstacles,
local support/headroom checks, ladders, stairs and packet metadata. With the opt-in agent client bridge, create a disposable empty
singleplayer town and use `roads setup`, `roads populate`, `roads status` for a rendered fixture and observations.
The [citizen rendering contract](../../docs/town/citizen-rendering-at-scale.md#客户端道路站位与攀爬2026-11-13) owns the behavior and validation limits.


Section snapshot TTL checks use `frostedheart_section_cache`. Run it with the existing road suites:
`./gradlew --offline runGameTestServer -PgameTestNamespaces=frostedheart_town_connectivity,frostedheart_citizen_roads,frostedheart_section_cache -PgameTestDirectory=build/town-section-cache-gametest`.
The deterministic clock cases cover fresh/grace/hard-expiry boundaries, dirty deadlines, FIFO deduplication, coalesced cold readers,
capacity eviction, invalidation, failure and rollback. Two real-level cases exercise the state-write mixin and section-edge dirty propagation.

气温计、温度传感器与天气预报器验证使用命名空间 `frostedheart_temperature_sensor`，入口：
`./gradlew --offline runGameTestServer -PgameTestNamespaces=frostedheart_temperature_sensor -PgameTestDirectory=build/temperature-sensor-gametest`。
覆盖气温计固定测本格空气、营火升温、阈值等号、反转、六面强弱输出、负小数配置 NBT 恢复和定时重算，以及温度传感器六向取样、模式切换和预报器的时间窗口。GUI 需客户端验收。

作物肥料验证使用命名空间 `frostedheart_fertilizer`：
`./gradlew --offline runGameTestServer -PgameTestNamespaces=frostedheart_fertilizer -PgameTestDirectory=build/fertilizer-gametest`。
覆盖生长增产记账、成熟后施肥、预览、NBT 恢复、重置清理、多层根部及 Create 公共破坏掉落路径。行为与验证边界见[作物肥料](../../docs/climate/crop-fertilization.md)。

独立栽培橡树原型验证使用 `frostedheart_cultivated_oak` 命名空间；配置、试用方式和验证范围见[栽培橡树](../../docs/climate/cultivated-oak.md)。

## 研究回归

使用 JDK 17（macOS、Linux 用 `./gradlew`）。覆盖实验台与实验桌、开工后的计时、研究所岗位、用记录本登记两个流体容器、实际动力泵送水、绘图与 m2–m6 的研究设备：

```powershell
.\gradlew.bat --offline runGameTestServer -Pm4CharcoalPitTests -Pm5Tests '-PgameTestNamespaces=frostedresearch,frostedresearch_offline,frostedresearch_prepare,frostedresearch_pump,frostedheart_institute,frostedresearch_drafting,frostedresearch_m2,frostedresearch_m4,frostedresearch_m4_cp,frostedresearch_m5,frostedresearch_m6,frostedresearch_m6_devices,frostedresearch_airflow' '-PgameTestDirectory=build/research-precommit'
```

## 研究员布置实验空间回归

`frostedresearch_prepare` 覆盖派岗、领料、缺料与取消退还。`one_click_*` 验证从主台授权到装配或设备入档。`pump_split_chunks` 验证双箱分开落地，`pump_manual_handoff` 验证玩家泵送 400 mB 后研究员补足 600 mB。`furnace_handoff` 验证试样和燃料交接，`loaded_furnace_after_shift` 验证夜间回场续烧。`landing_attempt_budget` 检查受阻单元计入每刻 8 次尝试的预算。

```bash
./gradlew --offline runGameTestServer -PgameTestNamespaces=frostedresearch_prepare -PgameTestDirectory=build/experiment-prepare
```

`partially_built_rig` 检查现场预放满水箱、离场后补齐镇仓器材，同一批消耗原水并在新接收端交付。`double_pump_workflow` 核对两台泵共用一个缓冲箱、检查未来工序器材以及原位补货。`pump_then_fire` 核对一次授权后在区块外完成泵送与试烧、回场交付水和原试样的产物。`pump_split_chunks` 同时检查交付前拆掉接收箱、补箱后只交付一次。`pump_manual_handoff` 通过 `ExperimentTableActionPacket` 发送重复的接手和交还请求。

`frostedresearch_rig_load` 是可选的已加载台架测试。它保留世界中的设备，将等待输入的活跃批次从 64 调到 16、1、0，每组输出三次 `LAB_RIG_LOAD`。每次预热 100 刻，采样 200 刻，日志给出整服 P50/P95 和服务端主线程分配量。

## 实验台离线计时回归

`frostedresearch_offline` 覆盖区块卸载期间的班次、计时、入档、回场交付，以及场地被改动、末次实验竞争、拆除和恢复，还有作弊模式跳过等待（`cheatSkipFinishesARunAtOnce`）。规则见[实验台](../../docs/knowledge/experiment-table.md#开工后的计时)。

测试服平时全速走刻。用到远处实验室的用例共用 `ExperimentOfflineRunGameTests.Fixture`，它打开期间由 `RealTimeTicks` 把测试服放慢到接近每秒 20 刻，让区块加载、光照和城镇扫描跟得上。新写这类用例时沿用这个场地类，用完要 `close()`。

```bash
./gradlew --offline runGameTestServer -PgameTestNamespaces=frostedresearch_offline -PgameTestDirectory=build/experiment-offline
```

`frostedresearch_offline_restart` 用两个独立进程验证施工、运行和交付恢复。`staffed_restart` 检查托管泵已入档时，液箱重载和取水都只交付一次。第二条命令沿用第一条的世界。

```bash
./gradlew --offline runGameTestServer -PgameTestNamespaces=frostedresearch_offline_restart -PteamTownPersistencePhase=seed -PgameTestDirectory=build/experiment-offline-restart
./gradlew --offline runGameTestServer -x cleanResearchGameTestWorld -PgameTestNamespaces=frostedresearch_offline_restart -PteamTownPersistencePhase=read -PgameTestDirectory=build/experiment-offline-restart
```

## 卸载实验室的服务端负载对照

`frostedresearch_run_load` 对比卸载区块中的 0、1、64 个计时批次，另测等岗及额外 256 个闲置项目。每组重复三次。默认预热 100 刻、采样 200 刻。设置环境变量 `FH_LAB_BENCH_FULL=1` 可改为预热 1,200 刻、采样 6,000 刻。`LAB_LOAD` 记录整服 P50/P95、主线程每刻分配字节及实际推进工时。

```powershell
.\gradlew.bat --offline runGameTestServer '-PgameTestNamespaces=frostedresearch_run_load' '-PgameTestDirectory=build/lab-run-load'
```

## 想法活性与引导强化回归

命名空间 `frostedresearch_guidance`（`KnowledgeGuidanceGameTests`）覆盖[知识活性与引导](../../docs/knowledge/state-and-api.md#梦境讨论与暗示)：Day 0 空档案自动补发无前置前沿提示与完成研究零空窗过渡、跨前置不可推进想法不误判与 `idea_hint/` 读写往返、梦境修复 `findFirst()` 死循环与空窗满配梦中顿悟、绘图台零精力免费连续深化与常规扣费细想、居民低/高学历讨论上限与空窗期兜底、大档案研究所前沿回退，以及正式 TWR 数据包的图标、静态可达性、初始预报想法、序章雷达和后续随想。

`frostedresearch_pump` 通过正式项目定义检查供水容器、动力泵和接收容器的登记与替换，停泵、恢复和换泵计量，运转时仅同步增减计量、跨区块卸载后重新采初值、木桶与储罐混用、多方块共用储罐和正式动力泵带动两个木桶。`frostedresearch_prepare` 检查接手与交还、分区块结算、离线研究员和多步实验。`frostedheart_vawt` 检查风机带轴损坏时只触发一次破坏音效、锤击和改进后的复试。读取正式项目需要同级 TheWinterRescue 目录。选择涉及整套项目定义的命名空间时，Gradle 会为测试服加入 Charcoal Pit，以便解析木桶方块状态。风箱集成测试仍需 `-Pm4CharcoalPitTests`。

蒸汽能量塔用例（`frostedresearch_steam`、`frostedresearch_foldline`）覆盖沸水与本队燃烧塔的领悟条件、0.6 已完成记录、记录本登记四个朝向的近端换热管与远端气温计、拒绝错位气温计与温度传感器、拆放后重新登记、无实验台的实际锅炉和气温计、研究员从镇仓领料与交接、提前开阀、燃烧室红石锁定、断管后用 100 mB 存汽完成实验、关阀读数存档编解码和 U 形管全部镜面组合。`frostedresearch_energy` 还会重开普通题和 U 形管的一键完成图纸，核对解法与精力扣费。见[蒸汽能量塔](../../docs/knowledge/generator-t2.md)。旧档测试服以同 ID 测试配方代替 KubeJS 配方，物料和配方权限另在正式客户端核对。

蒸汽动力用例（`frostedresearch_steam`）核对真实项目的六项设计图标、汽缸拼装、等待往复运动成果时的步骤记录、四张罗马数字牌与两条临时配方。手工装配另见 `frostedheart_assembly`。

[玫瑰石英与电子管](../../docs/knowledge/electron-tube.md)使用 `frostedresearch_electron_content`（正式包定义、手持砂纸、联络、实验材料、分项承接）和 `frostedresearch_circuits`（玩家实际登记与拨杆、任意初始状态和进度下的拨杆提示、时限、重试、交接和镇仓回收）。两组都需要同级目录中的 TheWinterRescue。运行 `.\gradlew.bat --offline runGameTestServer '-PgameTestNamespaces=frostedresearch_electron_content,frostedresearch_circuits' '-PgameTestDirectory=build/electron-tube/gametest'`。

[粉碎轮、发电与炼钢](../../docs/knowledge/power-and-steel.md)和[电路、电解与工程块](../../docs/knowledge/circuits-and-electrolysis.md)和[精密构件](../../docs/knowledge/precision-and-steam-heating.md#精密构件)使用 `frostedresearch_mainline_content`，逐项检查八项研究的想法来源、临时配方的开放与收回、试制判定、永久配方、旧档的三种进度，以及两张图纸能不能照标注画出来。它还检查整合包里每一局数字演算都有够用的笔和纸。它读取整合包的正式定义。整合包不在同级目录时，在测试运行目录旁边放一个指向整合包、名为 `TheWinterRescue` 的链接。

成果是搭建许可的研究使用 `frostedresearch_machine_content`（`MachineContentGameTests`），逐项检查蒸汽加热器和 [T3 的十四项研究](../../docs/knowledge/industrial-machines.md)：想法来源、研究期间借出的搭建权限、放弃后收回、别的队伍用不到、试机的判定和旧档的三种进度。它还照标注画完冲压模具和汽轮机转子两张图纸。[蒸汽加热器](../../docs/knowledge/precision-and-steam-heating.md#蒸汽加热器)另搭一台真的，从冷到热检视两次，再让研究判定。权限按多方块唯一名核对，测试服没装的模组也能查。Immersive Industry 的机器只查权限，旧档承接要等它装上才生效，所以在这里跳过。

[能量塔改良与蒸汽核心](../../docs/knowledge/tower-upgrades.md)使用 `frostedresearch_tower_upgrades`（`TowerUpgradeGameTests`）。它检查想法的两种来源、塔边的场地和研究员、改良的相加和与旧数值取大、一级塔里一块煤的真实时长、城镇燃料天数、旧档承接，以及蒸汽核心配方的借出和收回。

[出行、牧养与动态结构](../../docs/knowledge/survival-gear.md)使用 `frostedresearch_survival_gear`（`SurvivalGearGameTests`）。它检查八项研究的想法来源、绘图台联络、借出和收回、试用时认什么和不认什么、旧档承接，并照标注画完背心和剪叉升降架两张图纸。背心和笼子写下的内容在 `CarriedItemObservationGameTests`（`frostedheart_knowledge_views`）里查。

[难民与左轮](../../docs/knowledge/refugees-and-stories.md)使用 `frostedresearch_story_studies`（`StoryStudyGameTests`）。它让测试玩家和真的难民、村民谈话，检查四种谈话结果各留下哪个想法、举起的东西叫哪个词、好感怎样加减，再走完五项研究，核对旧档承接，并照标注画完转轮。

[札记的详情页](../../docs/knowledge/workbench.md#条目的详情页)、[脉络](../../docs/knowledge/workbench.md#脉络)与[编辑模式](../../docs/knowledge/workbench.md#编辑模式)使用 `frostedresearch_journal`（`KnowledgeJournalGameTests`）。六项用写在测试里的小数据包：没有权限的玩家开不了编辑模式，开了的才收到全部定义，同队其他人收到的不变，撤掉权限后重新登录就关掉；开着时合成、搭建、使用、工具动作、视野和本队机器的研究锁都放行，关掉就恢复，同队其他人始终照旧；五种成果的内容编码后原样解回；脉络图里没当过来源的观察和没学会的想法不出现，每个想法画的是它真正的来处，定义互相绕成圈时也画得出来。另两项检查方块不重叠、线不穿过方块：一项排 250 张随机生成的图，一项读整合包的全部定义，没有整合包时跳过。画面本身要在客户端里看。

读整合包数据的测试用 `PackTags` 临时绑定整合包的 `research/` 标签，测完恢复。测试服没装的模组，条目留空。

```bash
./gradlew --offline runGameTestServer -PgameTestNamespaces=frostedresearch_mainline_content,frostedresearch_machine_content,frostedresearch_tower_upgrades,frostedresearch_survival_gear,frostedresearch_story_studies,frostedresearch_electron_content,frostedresearch_guidance -PgameTestDirectory=build/mainline-tests/run
```

自动随想用例还覆盖无手写文案时的三级提示、档案变化与读档、手写覆盖、另一个可获得的想法、并行规则及同一份记录不能重复计数。

```bash
./gradlew --offline runGameTestServer -PgameTestNamespaces=frostedresearch_guidance,frostedresearch_knowledge_login,frostedresearch_energy,frostedresearch_m2,frostedresearch_locked_hints,frostedheart_institute -PgameTestDirectory=build/knowledge-guidance-gametest
```

统一联络原料标签检查使用 `frostedresearch_knowledge_element_tags`（`KnowledgeElementsTagsGameTests`；其中 `datapackDefinitionsNeedIcons` 检查数据包里的想法、成果和项目缺图标时整个被拒），覆盖混合观察/Idea/Finding、
原生物品标签、观察入档用途/判重、非消耗联络、嵌套标签、多包追加/replace、空标签、无效重载保留快照及旧格式。
运行：`./gradlew --offline runGameTestServer -PgameTestNamespaces=frostedresearch_knowledge_element_tags,frostedresearch_m1 -PgameTestDirectory=build/knowledge-elements-tags-gametest`。
资源栈由测试内存 ResourceManager 提供，实际匹配与队伍知识服务在 Forge GameTest 中执行；不等于完整整合包或客户端目视验收。

KnowledgeElementsTags专项同时覆盖成员count贡献、数字总量阈值、不同输入求和、辅助知识不计入、回溯选择、嵌套倍率、
重叠成员取最大值、观察贡献差异、严格整数解析和旧目录迁移。不使用gt/gte/operator数量条件格式。

与新知识引导整合后，可将frostedresearch_guidance加入以上命名空间；统一标签专项还验证混合tag在静态活性与运行时引导中可达，且贡献不足时不误报为可直接联络。

灵感检查使用frostedresearch_inspiration（InspirationGameTests），覆盖链式联络、实际小游戏、单份持有/竞争、成功与失败消耗、取消与重载退款、旧存档/NBT恢复/合并、数字门槛可选。可与frostedresearch_knowledge_element_tags、frostedresearch_m1、frostedresearch_guidance、frostedresearch_m2和frostedresearch_matching一起运行。

## M0.1 Finding 信息视野与信息锁回归

命名空间 `frostedheart_knowledge_views`（`KnowledgeViewsGameTests`）覆盖未声明默认开放、天气预报 1/3/5 天分级与撤回、作物耐寒系列（通配/方块标签/单方块）及田间定性保底与 Shift 抑制、食物营养定性提示与住宅缺口诊断/仓库推荐菜单、红外 8/16/32/64 四档半径、`KnowledgeInfoLocks` 三态绕过与权限/NBT 持久化、无队伍 `FakePlayer` 回退、观察字段（能量塔、住宅，以及一台真的金属冲压机记下归属和做完的次数，存读档后还在），以及 `KnowledgeProjection`（含旧列表兼容）与 `KnowledgeSyncSnapshot` Codec 往返。

```bash
./gradlew --offline runGameTestServer -PgameTestNamespaces=frostedheart_knowledge_views,frostedresearch,frostedresearch_knowledge_login,frostedresearch_locked_hints -PgameTestDirectory=build/m0-1-views-gametest
```

同一命名空间还检查 TWR 的研究内容。`TwrKnowledgeFixtures` 从 `src/gametest/resources/twr-*-fixtures/` 读 TWR 定义的逐字副本，测试校验加载、活性零告警和从开题到解锁的整条链。修改 TWR 数据时要同步更新这些副本。

| 测试类 | 内容 |
|---|---|
| `WeatherForecastResearchGameTests` | 天气预报 |
| `CropTemperatureResearchGameTests` | 作物温度，含土壤温度计的旧研究承接 |
| `NutritionResearchGameTests` | 食物营养，含居民试吃协作 |
| `InfraredViewResearchGameTests` | 红外半径 |
| `ObservationFieldGameTests` | 用真实成形的一级能量塔和带住户的住宅核心，检查多方块和城镇建筑的观察字段 |
| `ResearchPageViewGameTests` | 研究详情页的快照：证据记录位会用上的记录与空位原因、阶段状态与用过的记录、成果卡片的类型与图标（含五类成果的图标推断） |

研究标签的副本在 `src/gametest/resources/data/the_winter_rescue/tags/`。通用的观察字段贡献者接口由 `frostedresearch_observation` 的 `ObservationContributorGameTests` 检查。
