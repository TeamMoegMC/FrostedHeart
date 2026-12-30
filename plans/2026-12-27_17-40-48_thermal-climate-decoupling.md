# 活跃热场与气候解耦、边界换热及休眠恢复

- Time: `2026-12-27 17:40:48 UTC+0000`
- Authors: `OpenAI GPT-6 Codex，源码调查及方案整理`
- Status: `completed`
- Scope: `FrostedHeart content/climate/thermal、材料相变、热状态存档与查询`
- Related: [运行合同](../docs/climate/thermal-runtime-control.md)、[余温生命周期](../docs/climate/thermal-residual-lifecycle.md)、[温度入口](../docs/climate/world-climate-and-temperature.md)、[百人架构](2026-11-10_21-24-44_thermal-bounded-spatial-architecture.md)

## 目标与基线

基于 master d573c190d 静态调查，尚未实施。目标是寒潮刷新时不直接改变活跃格的焓，靠实际导热和开放边界消散温差。实施前按项目指引复核源码、数据、已有测试、设计与讨论。现行 shiftToNatural 对活动格补偿焓，内部换热扣除背景差，生产普通边界热导为零。区块退出保留筛选后的热状态，恢复按休眠时长投影。文档中部分旧阈值与当前 SectionResidencyManager 不一致，以源码为准。

## 温度与能量约定

- 无记录的位置使用逐格自然温度 N，继续包含覆盖滞后。首次激活以 N 初始化，有有效记录时优先恢复。解析场保持原查询语义，不把合成读数写回焓。
- 活跃材料和空气以实际焓及相变分支为准。刷新 N 只更新背景、温差摘要及相关查询缓存。保留变更几何、质量和真实热源引起的能量变化。
- 内部每对面用实际温差换热，双方等量反向记账。保留接触热导、渗透率、浮力、混合增强、相变平台及稳定的分段求解。检查所有快速路径、缓存和跨区求解。
- 未模拟面看作温度为内侧本格 N 的固定热库。以向外为正，瞬时 P = G × (T - N)。散出能量直接离开系统，只计外部收支，不写邻格、不排队、不在扩张时补回。低于 N 时允许反向回暖。交换量由现有稳定求解器积分，不能用大步长显式扣热。
- 材料 G = α × fullFaceConductance(profile, profile, axis)，普通空气 G = α × airMixingWPerBlockK。先测 α 为 0、0.25、1。0 为对照，首选候选 0.25，按实测定值。露天空气沿用原天空边界和风力，普通面不乘风力。同一面每个扫掠半步只用一种路径。
- 仅真正缺失模拟邻格时使用环境边界。区分未加载、冻结、尚未调度、暂时不可写及无效签名。仍由其他任务负责的内部面不得误判为外界。边界不读取外侧方块、不加载区块。接受由此产生的近似，未激活的外侧隔热层暂不生效。

## 实施顺序

1. 建基线。固定世界、初始温场、热源输入与气候曲线，记录当前散热、扩张、回收、卸载往返、内存及每轮耗时。先写背景跳变、双格守恒、边界正反向和重载回归用例。
2. 修改 TiledThermalField.shiftToNatural、exchangeFace、exchangeSensibleFace 及空气路径。核对 ThermalExchangeKernel、自然温差摘要和红外失效。先保持普通边界为零，单独验证背景不改焓、不同背景同温无热流。
3. 在 sweepBrickFace、negativeBoundary、exchangeEnvironment 和 MinecraftThermalInput 初建及重建路径接入自身热导。审计正负六面、跨 Brick/Section 和天空分支。保留现有 4³ Brick 调度、0.5°C 扩张、0.2°C 退出、连续三次维护、压力阈值和预算。允许寒潮唤醒，检查持续降温接力扩张和边界反复进退。先不引入气候来源标记。
4. 先补齐唤醒，再停用衰减。SectionResidencyManager 与 MinecraftThermalInput 对有效材料温差、空气、需推进的双向相变及待消费输入安排有预算的处理。现有 wakeBrickMask 仅看 HEATING，不能单独依赖它。资源驱逐复用延迟接纳队列，去重、退避、避免驱逐即重入。未成功交接不得丢弃记录。正常退休仅清理满足保留规则且无潜热、待提交相变或待消费输入责任的可丢弃记录。
5. MinecraftPhaseController.startDormantPhase 调用处及 MinecraftThermalInput.startDormantPhase 创建记录时同步申请接纳，已加载区块无需等下次加载。未完成相变由活跃求解器推进，保留直接自然冻结、游戏强制转换、否决及薄冰裂纹修复。大面积冰水随机刻验证通过后才默认关闭休眠投影。
6. 保留 DormantThermalCooling 和半衰期配置，增加统一运行策略，建议 enableDormantThermalDecay 默认关闭。先以兼容模式验证。关闭时直接读保存温度、H 和分支，跳过 factor、fraction、project，勿全局改 rate。核对 AirFieldCheckpoint、MaterialSectionState、DormantChunkThermalState、InfraredCapture、DormantThermalMaintenance、SectionResidencyManager、TiledThermalField.activate 及检查点恢复。仍执行身份、质量、替换和清理逻辑。停止只为时间衰减进行的重复扫描，保留有效记录重试。
7. PendingHeatCheckpoint 与 ThermalSourceRegistry 关闭衰减时交接原始有符号 J，沿用身份检查、窗口和防重机制，绝不补发离线产热。保留真实 sampleTick，恢复时单独对齐求解起点，防止追赶重复结算。普通保存不移交所有权。先保持 v7 格式及 64 KiB 压缩预算，记录裁剪损失。策略不做热切换。若允许恢复旧模式，须处理跨存档暂停时间，无法区分暂停时段前不开放无损切换承诺。
8. 回归、定标并更新运行合同、余温生命周期、温度入口及开发日记。若相变或重入未通过，维持旧衰减策略，不发布会永久冻结的组合。

## 验收与选择

- 隔离换热后气候瞬变 ±40°C，活跃 H、分支和外部能量账不变。恢复实际换热后，内部总焓守恒，边界焓差与外部账相抵，误差沿用数值测试容差。零导热面无流量，正反方向对称，不越过热库温度。
- 比较同温不同材料、露天、封闭地下、保温墙、跨区块和不同活跃半径。验证材料导热排序、墙体保温及传播距离。优先选能在稳定均匀气候下回收孤立无源扰动、同时对活跃范围最不敏感的倍率。另测持续自然梯度，不把有稳定外部输入的区域误判为无源。
- 单次寒潮、持续降温、回暖和多轮昼夜循环分别记录新增、退休、重复接纳、拒绝和最大半径。相同场景重复后检查有无持续累积、预算饱和或队列饥饿。对照基线报告内存、耗时和存档量，无法满足时先定位原因再改变调度。
- 立即重载、长时间卸载、保存重启、取消卸载、求解器落后、资源驱逐后恢复。未被过滤或压缩裁剪的记录按存储精度恢复，冻结期不额外演化。检查纯材料无空气、正负待消费 J、相变中途、薄冰、方块替换、红外与温度计一致性。旧模式跑原有休眠回归。
- 已知取舍为卸载可保温、有限边界会改变传播距离、超预算存档可能有损。暂不引入逐 tick 离线模拟、历史气候积分、额外建筑模型或解析热场改造。

## Outcome

已实现本轮代码和无界面对照，默认边界倍率 0.25。寒潮扩张成本显著上升。完整游戏、真实重载和多人性能仍未验证。见[开发及测量记录](../diary/2026-12-27_17-59-20_thermal-climate-decoupling.md)、[运行合同](../docs/climate/thermal-runtime-control.md)。
