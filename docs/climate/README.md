# Climate And Temperature Documentation

这里归档 Frosted Heart 当前已实现的气候、世界温度、局部热区、玩家体温与热网行为。源码、服务端配置、数据包配方和存档数据仍是最终权威。

| Document | Scope | Status |
|---|---|---|
| [thermal-iteration-summary.md](thermal-iteration-summary.md) | 当前结论，以及合并历史、验证数据和后续计划的入口 | Current fixed-only production runtime and v7 contract linked; retirement validated by 157 distinct checks (full 156/157 plus source-focused 8/8); packed coverage and local mixing cut ordering measured on the local 100-player server, long-run qualification open |
| [thermal-gameplay-representation-exploration.md](thermal-gameplay-representation-exploration.md) | 默认单格焓引擎、完整推进/查询/数组成本、Q1对照与玩法误差 | Current for default fixed entry; hundred-player qualification incomplete |
| [thermal-runtime-control.md](thermal-runtime-control.md) | 固定温场、输入所有权、物理时间、查询、v7保存与恢复合同 | Current; validation scope and deferred work recorded in the linked document |
| [thermal-server-memory-evidence.md](thermal-server-memory-evidence.md) | 回调引用泄漏的因果对照、源码修复、分配/调度/计账缺陷及验证边界 | Current for reproduced retention and fix; extreme-load timing unqualified |
| [thermal-spatial-boundary-optimization.md](thermal-spatial-boundary-optimization.md) | 旧区域阶段的空间遍历、共享表盘点和关闭交接试验 | Historical; current fixed-only contract linked above |
| [thermal-residual-lifecycle.md](thermal-residual-lifecycle.md) | 材料扩张门槛、0.5°C 余温退出、Page/Chunk 交接、休眠维护和红外删除 | Current for stated validation; river comparison and limits linked within |
| [thermal-storage-optimization.md](thermal-storage-optimization.md) | 局部容量摘要、Debug盘点、热活动维护、无损存储及同配置CPU/分配/服务代价 | Current; control refactor, focused lifecycle checks and per-build performance/resource limits recorded |
| [thermal-regional-server-validation.md](thermal-regional-server-validation.md) | 当前区域架构的100温度消费者分散负载、资源代价、粗档全程构建与部署配置 | Current for stated multicore and single-worker measurements; full networked server scope stated separately |
| [thermal-validation-baseline.md](thermal-validation-baseline.md) | 简化前统一真实测试入口、温度重放、负载与分批结果 | Current for recorded baseline; startup repeatability and retirement assertion unqualified |
| [world-climate-and-temperature.md](world-climate-and-temperature.md) | 逻辑气候时钟、事件轨道、海拔与覆盖层气候滞后、世界/空气/方块温度公式、热场自然背景、局部热区 | Current |
| [infrared-view.md](infrared-view.md) | 红外数据架构、传输内容及客户端/服务端现场诊断 | Current for source; overseas-client failure unlocalized |
| [thermal-legacy-gameplay-parity.md](thermal-legacy-gameplay-parity.md) | 与旧版生存难度、供暖收益的源码数值对照及待校准项目 | Historical source comparison; survival/heating balance calibration outstanding |
| [thermal-gameplay-balance.md](thermal-gameplay-balance.md) | 原始数值差距、后续身体定标、有限食物/强风/真实供暖结果 | Current for selected cold-survival and wind calibration; broader gameplay parity unqualified |
| [thermal-runtime-architecture-and-optimization.md](thermal-runtime-architecture-and-optimization.md) | 运行时组成及按日期保留的架构/性能记录 | Transitional; current control contract linked above |
| [continuous-air-runtime.md](continuous-air-runtime.md) | 区域空气场、材料成对换热、精确位置查询、空间存档及带日期的历史试验 | Partial; current control linked separately |
| [continuous-air-overload.md](continuous-air-overload.md) | 当前过载协议入口及按日期保留的粗细/容量试验 | Transitional; current control contract linked above |
| [continuous-air-architecture-comparison.md](continuous-air-architecture-comparison.md) | 两层求解与共享单格网格的真实Forge架构对照、收益和容量失败 | Current for recorded trials |
| [continuous-air-large-base-optimization.md](continuous-air-large-base-optimization.md) | 两层128源基地、10分钟生命周期与100个玩家环境查询对象的生产结果 | Current for recorded trials |
| [continuous-air-rebuild-compression.md](continuous-air-rebuild-compression.md) | 重建分阶段计时、组件表面缓存与解析积分、实际256源结果和剩余发布缺口 | Current for recorded trials |
| [continuous-air-local-preparation.md](continuous-air-local-preparation.md) | 函数筛选缓存、实际halo位置失效、构建精度与分块因子试验 | Current for recorded trials |
| [continuous-air-regional-preparation.md](continuous-air-regional-preparation.md) | 持久区域、单一推进循环、普通/构建期间输入服务、局部构建与一次供能确认 | Current for recorded regional trials; CPU/full U1 and default gates pending |
| [continuous-air-entry-recovery.md](continuous-air-entry-recovery.md) | 新热源空间准备、空发现队列过滤、实际客户端进入恢复、温差与计时 | Current for selected implementation and real-client entry acceptance; general multiplayer/default acceptance partial |
| [continuous-air-persistence.md](continuous-air-persistence.md) | 普通保存配置、区块温度NBT、原版卸载队列、真实读盘/CT2与保存边界 | Current for implementation and recorded normal-config validation; broader capacity partial |
| [cultivated-oak.md](cultivated-oak.md) | 原版树苗放置接管、橡树多阶段生长与产量换算 | 原型；验证范围见日志 |
| [cultivated-spruce.md](cultivated-spruce.md) | 栽培云杉、原版单干与 2×2 巨型树完整示例 | 生产与测试源码编译通过；栽培树木专项27/27通过 |
| [cultivated-species.md](cultivated-species.md) | 主世界八木种栽培、原生树形预算及深色橡木2×2专属生长 | 源码和资源已验证；栽培树木专项27/27通过 |
| [crop-fertilization.md](crop-fertilization.md) | 作物生长温度、肥料与生长增产记账 | 实现完成，验证范围见日志 |
| [thin-ice.md](thin-ice.md) | 薄冰踩踏、冲击、相变温度、热裂与回冻修复 | Partial |
| [icicle.md](icicle.md) | 冰洞冰锥、生长、相变缩短、断裂坠落与振动 | Partial |
| [eave-icicles.md](eave-icicles.md) | 房檐冰溜子、供水、轻微坠落伤害，以及冰锥/冰溜子融化滴水 | Partial |
| [hot-spring.md](hot-spring.md) | 温泉液体、接触换热、湿身与采集限制 | Partial |
| [ice-cave-blocks.md](ice-cave-blocks.md) | 冰晶、荧石晶体、软锰矿与装饰热液岩 | Partial |
| [weather-rendering.md](weather-rendering.md) | 暴风雪与白幕的空间状态、天气同步、降水/雾/粒子/声音渲染 | Current |
| [weather-sound.md](weather-sound.md) | Overworld procedural spatial winter storm audio, voxel acoustic probing, OpenAL streaming, settings, and `/weatherSound` command | Current for source and GameTests; calm snowfall and non-blizzard fine-tuning open |
| [calculated-sky.md](calculated-sky.md) | Optional overworld sky calculated from air, nanobot, and ice scattering, with ice crystal halos on sky-fixed texels, the fog color taken from it; config and client command | Partial; seen in game, edge cases not yet checked |
| [clouds.md](clouds.md) | Volumetric cloud deck integrated into the calculated sky, weather-driven coverage and daylight/horizon coupling, double-buffered amortization, visibility probe, blizzard skip, config, and commands | Current for source and GameTests; overworld edge-case matrix in progress |
| [snowy-leaves.md](snowy-leaves.md) | Climate-reactive 4-tier snowy leaves (separately registered snowy blocks), chunk-promotion worldgen, runtime snowfall/thawing, procedural snow textures and mipmaps, and zero-bias client model pipeline | Current for source and GameTests; separately registered snowy blocks since 2026-12-14 (the old property on vanilla leaves broke vanilla servers), not yet checked in game |
| [snow-accumulation.md](snow-accumulation.md) | Stateless two-phase wind-drift and cohesion rules for surface snow accumulation, ambient warm thawing, block-light melting, and thermal-engine ownership boundaries | Current for source and GameTests; Overworld `runClient` check pending |
| [server-tick-cost.md](server-tick-cost.md) | Cached rule flags of the climate random tick pass, and reduced per-tick loops over far loaded chunks | Current for source and GameTests; not tested with several players or the full pack |
| [player-temperature.md](player-temperature.md) | 玩家环境查询、分部位体温、衣物、效果与同步 | Current |
| [heat-production-and-network.md](heat-production-and-network.md) | 物理 source、worker 能量、材料/phase 与独立热网 | Transitional |
| [stoves.md](stoves.md) | 无界面卡式炉、篝火兼容四食位与固体燃料暖炉 | 实现及对应验证范围见文档 |
| [data-lifecycle-and-integration.md](data-lifecycle-and-integration.md) | 配方、能力、持久化、服务端生命周期、网络与消费者 | Transitional |

2026-12-02 静态复核与配置默认值说明见[运行时复核](thermal-runtime-control.md#2026-12-02-源码与配置复核)；本次不更新历史测试成绩或性能资格。

理解当前热系统先读[运行时控制说明](thermal-runtime-control.md)，公式与单位读[世界气候与温度](world-climate-and-temperature.md)。玩家体温、机器/热网和持久化分别从表中对应文档进入；城镇温度消费者见[城镇模型](../town/town-model.md)。按日期保留的试验只证明其对应版本，不能作为当前资格。

修改前核对对应源码、配置和当前文档；行为或合同变化时同步维护拥有该规则的文档，并按[仓库约定](../../AGENTS.md)新增开发日记。具体实现步骤放在[plans](../../plans/README.md)，本README只提供入口。
