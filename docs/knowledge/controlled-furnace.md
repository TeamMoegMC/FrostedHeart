# 控温实验炉

- Status: Current
- Last verified: 2026-12-09
- Scope: 独立控温烧制、样品格、停炉结算及耐火制品观察索引。
- Code anchors: ControlledFurnaceBlockEntity、ControlledFurnaceMenu、ControlledFurnaceScreen、ControlledFiringRecipe、RefractoryObservationIndex。

## 操作与停炉结算

控温实验炉（`frostedresearch:controlled_furnace`）是独立实验设备。首次打开时归当前队伍所有，同队成员可操作。六个样品格各放一件。燃料格接受原版熔炉可用的燃料，包括通过 Forge 为熔炉注册的燃料。每种燃料使用熔炉对应的燃烧时长。可放进不同材料一起试烧。缺少烧制配方的物品保持原样。

温度可输入 400–1400°C 内的整数，按钮每次增减 50°C。点击开始时应用该设定。倒计时可填 1–86400 秒，留空或填 0 时，玩家可以手动停炉，燃料耗尽也会停炉。运行中锁定温度与样品，燃料格可随时补充或取出尚未点燃的燃料。只有区块加载期间才累计时间。拆除正在烧制的炉子会掉落炉内尚未结算的样品和剩余燃料。

燃料格上方一直显示熔炉火焰。没有燃料在燃烧时，火焰为灰色。点燃后，彩色部分随剩余燃料减少而变矮。烧制中的样品格以灰色遮罩标示锁定，鼠标划过时保持同样的遮罩。

每次点燃消耗一个燃料。烧制中会自动接上燃料格中的下一份燃料。手动、定时或燃料耗尽停炉时，每个样品在原格独立结算。已点燃的燃料停炉后继续燃烧，再次开炉可接着使用它。岩浆桶等燃料留下的容器可以从燃料格取出。炉子用开炉时设定的温度和实际烧制时长匹配配方。没有配方或没有符合两项条件的配方时，样品原样保留。

耐火黏土球烧制超过 400 游戏刻（正常速度 20 秒）时，在 1050–1150°C 得到普通耐火砖，在 600–1049°C 或 1151–1400°C 得到碎裂耐火砖。三个温区均包含端点，时长均无上限。整合包为三个温区分别定义了配方。

## 实验台授权的试烧

正式包的 `observe_fired_brick`、`observe_fired_charcoal` 和 `observe_fired_coke` 通过 `apparatus.firing` 指定配方、温度和停炉刻。仓库提供炉、试样和燃料。结果依实际有效热时选配方，再用该批产物匹配观察条件。回场后产物在炉的第一个样品格。运行中在主实验台点「接手本轮」，再打开炉子查看实物与剩余燃料。回主实验台点「交还研究员」继续同一炉。交接时实际试样、已耗燃料和累计受热刻沿用同一批次。

研究员下班后，已点燃的托管炉在炉子所在区块加载时继续消耗这份燃料。玩家走回实验室即可续烧。到设定时长或余火耗尽时试样停止受热，研究员上班后按实际受热时间验收。炉子所在区块卸载时保留剩余燃料与进度。研究员在岗时仍可在区块卸载期间完成试烧。

## 控温试烧发现

控温实验炉的拥有队伍可通过真正的试烧获得 `the_winter_rescue:controlled_firing_method`。同一台炉连续两批有可用配方的试烧，找到同物品及物品数据、同温度、有效受热时长不同且结算产物不同的一对样品即可。燃料耗尽停炉也按实际受热刻数结算。样品未烧成而保持原样也可作为一侧证据。两次都须有正的实际烧制时长。

服务端在停炉时比较，设备只保存上一批最多六份样品的输入、产物、温度和时间，学会后清除记录。不参与比较的停炉（例如无候选配方）保留上一次有效记录。`previous_trials` 随炉体存档，仅写入服务端持久数据。焦炉和普通耐火砖研究在进入试烧阶段时可引用该发现，分别验收自己的产物。

## 数据与存档

每条 `frostedresearch:controlled_firing` 配方定义单件样品 `input`、单件产物 `result`、`temperature_min`、`temperature_max` 和 `duration`（非负整数游戏刻）。输入可写 `item` 或 `tag`，产物使用 `item`。可选的 `duration_max` 必须大于 `duration`。温度区间包含两端，时长区间为大于 `duration`、小于等于 `duration_max`。省略上限时，超过下限的时长均可接受。焦炉试样见[焦炉研究](coke-oven.md)。

同一种样品可以用多条配方配置不同产物。开炉时记录符合样品和设定温度的所有候选配方，停炉时按时长匹配。多个区间都满足时，取配方 ID 排序的第一条。控温烧制配方由炉子读取，已从 JEI 移除。

`specimen_inventory` 保存格内物品，`running`、`elapsed_ticks`、`limit_ticks`、`temperature` 与 `firing` 保存本炉条件和进度。`fuel_ticks` 与 `fuel_duration` 保存当前燃料的剩余刻数和总刻数。支持样品格的旧存档会继续当前烧制并保留开炉时已保存的产物。早期三格炉中仍在运行的批次以退回原料结束。旧炉里的剩余燃料、成品和退款原料在迁移时保留，超出样品格的物品会在同队成员首次开炉界面时还给玩家。烧成的耐火砖可以用来完成正式项目的实物观察，见[耐火砖研究](refractory-brick.md)。

## 耐火制品观察索引

`RefractoryObservationIndex` 在 `KnowledgeRuntime.started` 及全局 `datapackSync` 后刷新。两者都使用安装好最终标签的服务器 RecipeManager，不依赖有在线玩家。已核对本地 Forge 47.3.0 映射字节码：`MinecraftServer.reloadResources` 的完成回调先替换资源管理器、调用 `ReloadableServerResources.updateRegistryTags`，再调 `PlayerList.reloadResources`；后者在玩家循环外派发 `OnDatapackSyncEvent(playerList,null)`，然后发送标签/配方。只读证据保存在 `build/m5-server-lifecycle-bytecode.txt` 和 `build/m5-playerlist-lifecycle-bytecode.txt`。只遍历能公开 ingredients/结果的 `CraftingRecipe`：某 ingredient 接受 `the_winter_rescue:research/refractory_bricks` 物品 tag 的任一成员时，纳入其直接输出物品；BlockItem 同时纳入对应 Block。不递归，也不扫描每 tick。

特殊机器产物通过 item/block 同名 tag `the_winter_rescue:research/refractory_products_extra` 补充。仅引用 tag 路径，不要求标签中的可选模组存在，不改注册表标签。最终 items/blocks 为不可变集合，观察时 O(1) 查询。索引内容变化或用途缺失时注册 `frostedresearch:refractory_components` ObservationUse 并增加 KnowledgeDefinitions revision；相同内容的重复生命周期刷新不额外增加 revision；失去用途仍按既有休眠/等价规则处理，不复制任意 NBT。

命中索引的新鲜观察额外派发 `frostedresearch:refractory_component_observed`。它与原 `observation_completed` 合并为一次 `IdeaAcquisitionService.fire`，保持 M2 一次实际动作最多为同一想法掷一次概率；重复记录或不收入档案不抹去动作。
