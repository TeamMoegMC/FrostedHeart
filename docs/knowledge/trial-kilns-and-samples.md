# 小炉试烧与研究实物提交

- Status: `Current`，与当前方块状态、试烧和研究判定实现对应。
- Last verified: `2026-12-19`
- Scope: 试烧小炉的三种配比、试烧、收取、拆除、保存、研究绑定与实物提交。正式路线见[土制冶炼炉](earthen-smelter.md)。
- Code anchors: [TrialKilnBlock](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/TrialKilnBlock.java)、[TrialKilnBlockEntity](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/TrialKilnBlockEntity.java)、[试烧小炉方块状态](../../src/main/resources/assets/frostedresearch/blockstates/firing_prototype.json)、[KnowledgeService.observeResearchTarget](../../src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeService.java)、[ResearchSampleBinding](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ResearchSampleBinding.java)、[ProjectRequirement](../../src/main/java/com/teammoeg/frostedresearch/knowledge/definition/ProjectRequirement.java)、[KnowledgeService.submitSample](../../src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeService.java)。

## 制作与试烧

三条 FH 原生 shapeless 配方均适用于随身 2×2 合成格。TWR 队伍在土制冶炼炉研究中定稿炉壁截面图后获得临时制作权限。

| 配方与未烧物品 ID（frostedresearch:） | 黏土球:沙 | 固定结果 |
|---|---|---|
| trial_kiln_clay_rich | 3:1 | cracked_trial_kiln：炉壁收缩开裂 |
| trial_kiln_sand_rich | 1:3 | cracked_trial_kiln：炉壁局部坍塌 |
| trial_kiln_balanced | 2:2 | fired_trial_kiln：炉壁保持完好 |

输入使用 minecraft:clay_ball 与 minecraft:sand；每配方输出1座未烧小炉。这里是固定玩法配比，不是材料物理模拟。
放置后主手持熔炉燃料右键。门槛为当前木棍的熔炉燃烧值乘以 4，原版共 400 游戏刻。木棍不可燃时按每根 100 计算。每次按 `ForgeHooks.getBurnTime(stack, RecipeType.SMELTING)` 取得手中燃料每件的燃烧值。用尚缺的燃烧值除以每件燃烧值，向上取整，最多取手中现有数量。燃料不足时显示累计值与门槛，可混用其他燃料补足。岩浆桶等燃料的剩余容器逐件掉在炉边。达到门槛自动点火，不保留多余燃烧值，试烧期间右键显示剩余秒数。

三种未烧物品在放置时直接确定共用方块 `frostedresearch:firing_prototype` 的 `variant`，可取 `clay_rich`、`sand_rich` 或 `balanced`。另一个方块状态为 `phase`。外观见[试验原型的客户端外观](prototype-appearances.md)。

| 阶段 | 切换时机 | 发光等级 | 现场表现 |
|---|---|---:|---|
| `raw` | 放置后，燃料尚不足 | 0 | 炉壁颜色随配比变化 |
| `burning` | 点火 | 7 | 火焰、烟雾和火星 |
| `hot` | 点火后第 200 刻 | 10 | 黏土偏多的开始开裂，沙偏多的掉砂，均衡配比的炉膛更亮 |
| `finished` | 第 400 刻 | 0 | 熄火，分别呈现收缩开裂、局部坍塌和完整烧结 |

每座只在 `burning`、`hot` 运行服务端计时，区块卸载暂停。400 个加载中的游戏刻在 20 TPS 下为 20 秒。未烧及烧后陈列均无设备计时。放置配比跟随普通方块状态同步。方块实体保存燃料、剩余刻数、研究绑定和结算标志。

## 关联本次研究

保留的消耗提交模式使用实验标识 frostedresearch:trial_kiln；正式三配比观察使用各自的子实验ID，见文末。小炉通过 KnowledgeService.sampleTargets 查询当前队伍的开放 run 中，
尚未完成且 sample.experiment 匹配的消耗提交任务；同时按本炉配比查找 observation.experiment 匹配的观察任务，不引用任何 the_winter_rescue 项目 ID。

- 只有一个待交目标：投入燃料时自动关联。
- 多个目标：先空手右键循环选择，提示项目及任务标题，再持燃料起烧；若即将点火而目标未选，保留已投入的燃料值，本次手中的整叠燃料不扣除。
- 没有目标：仍可试烧，明确提示未关联；这种结果不能用于之后才开始的研究。

未烧小炉可以预先制作；是否能提交取决于本次起烧时的绑定。燃烧期间目标不会换绑；遗忘想法不清空进行中 run，
但放弃、完成或重新开始后的旧样品不满足新的开放任务。换队后的其他队伍不能提交旧队伍样品。

## 收取与拆除

完成后可直接检视并保留原地陈列。空手右键收取一件试样，并移除世界小炉。背包装不下的剩余物品掉落到玩家附近；同一 settle 方法先标记结算，
之后移除方块不会再掉第二件。烧完直接拆除也只给一件对应结果。结果物品每堆最多1件。

未烧或烧制中拆除只返还同配比的未烧小炉；已经投入的燃料已消耗，剩余进度和选择归零。重放后重新供燃料。
正常区块卸载和保存保留配比、阶段、累计燃料值 `fuel_value`、剩余时间和研究绑定，恢复后按加载中的游戏刻继续。
背包里的未烧小炉、三条配方和已烧试样沿用原有 ID。本次没有为 0.7 开发版本里已经摆放的旧版试验小炉添加状态迁移。

## 实物任务与提交

ProjectRequirement 增加独立 type=sample，例如：

```json
{
  "id": "submit_intact",
  "type": "sample",
  "title": "提交本次试烧的完好小炉",
  "sample": {
    "experiment": "frostedresearch:trial_kiln",
    "item": "frostedresearch:fired_trial_kiln"
  }
}
```

一次提交固定消耗1件。sample 任务不接受额外 level、count 覆盖、观察槽或实验台时长，不把它当实验台计时/观察知识。
起烧绑定仅含 team、run、requirement、experiment，结果物品以 ResearchSample 标签保存这四项，不复制全量世界/玩家 NBT。
坏样即使带绑定也不符合指定的成功物品 ID；未绑定样、旧 run 样、错误队伍/任务/实验的样品不扣除。

把实际试样留在玩家主背包或快捷栏，打开绘图台研究详情，选中实物任务，点击“提交试样（消耗1件）”即可；也可继续使用绘图台工具页的检视物槽。无需点击检视或记入知识档案。
SUBMIT_SAMPLE仍只发送run与任务ID，服务端先尝试桌上实际物品，再按玩家Inventory.items的顺序查找36格主背包/快捷栏；不遍历装备、副手、鼠标携带物或嵌套容器。桌上无效样不会挡住背包中的合格样。
检查全部通过后，同次操作扣1件并写任务回执；任务已满足或 run 已关闭时不再扣物。之后点击正常完成研究按钮取得项目成果。
本节描述保留的 sample 消耗提交模式及独立示例；正式土制炉采用三种烧后炉体或试样观察，不再采用本节提交操作。

ResearchHistory.samples 保存任务 ID 到 {experiment,item} 的回执。存储 schema_version=5，v3以及更旧存档缺这个可选映射时
读为空，不改变既有 origins/证据/演算/实验进度；v2单 idea 到 origins 的兼容继续保留。所有 with*/完成复制保留 samples，放弃清空任务进度。
若作者后来改变该任务的实验或物品，旧回执不会自动满足改变后的要求。

## 示例与验收边界

[example:trial_kiln](example-datapack/data/example/frostedresearch/knowledge/projects/trial_kiln.json) 是完整的独立示例：
实际取得黏土球可按 M2 得到想法，黏土球与沙观察入档后开始，起烧均衡小炉，收取成功样留在背包或放检视物槽提交，再正常完成获得 Finding。
示例包不自动加载；也可用开发 grant 验证入口，但不把命令授予当作生存获取证明。正式 Design/Construction、IE 配方/成型权限和旧研究桥接留 M3-B。

TrialKilnGameTests 使用独立批次，验证加载中的 400 游戏刻、三种配比结果、燃料累积与点火门槛、容器返还与拆除、BE NBT重建、一次结算、实际槽位消耗与绑定回归；
独立整合包客户端通过三座炉子并排试烧和原地观察，详见[验收记录](../../diary/2026-12-19_15-32-00_earthen-smelter-in-place-kilns.md)。人工键鼠、跨进程重启、正式 TWR 生存材料路线仍需后续验收。

M4将KnowledgeState版本升至5；本页样品绑定与samples回执契约保持原样，schema4记录继续读取。
阶段项目的小炉候选只取当前选定任务；尚未进入的阶段不会提前绑定，离开的阶段不接受旧样品回调。

## M6 多份合并记录

小炉sampleTargets与研究页采用同一创建时间+UUID顺序；原空手cycle操作不变，文案增加可区分的记录序号、阶段和任务。仅一个目标仍保持原自动绑定，多个目标保持既有明确选择要求。已完成项目的备用run不提供新任务目标，历史阶段与已提交样品进度保留；遗忘后恢复。merge不将来源队伍的世界小炉或未提交ResearchSample改绑到目标队伍，旧样品需重新制作/绑定。

## 正式土制炉的三配比观察

正式路线见[土制冶炼炉](earthen-smelter.md)。小炉只为自己的配比选择 `frostedresearch:trial_kiln/<variant>` 观察目标：`clay_rich`、`sand_rich` 或 `balanced`；多 run 时仍先空手右键选目标。独立示例和其它消耗提交项目使用 sample 目标 `frostedresearch:trial_kiln`。

烧后物品的 `TrialKilnVariant` 保存配比，`TrialKilnSampleItem` 显示配比提示。`TrialKilnSamples.registerObservationFields` 将配比映射为受控的 `item.trial_kiln_variant` 观察字段，不复制任意物品 NBT。物品数量保持不变，符合条件的观察直接记录到当前 run 的 completed_tasks，不自动学习为永久档案。坏样必须分别观察，不能重复观察一份坏样凑数。检视烧好的炉体时，`KnowledgeService.observeResearchTarget` 读取该座炉的绑定以及 `TrialKilnBlockEntity.firedSample()` 返回的试样，用相同的物品条件验收。该检查排除物品没有的方块状态字段，玩家札记仍记录实际方块及其配比和阶段。`ObservationPresentation.summary` 在环境信息前列出配比与烧后变化。只有收取或拆除才调用 `settle()` 给出物品。
