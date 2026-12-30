# 试烧小炉与试制风机的模型

- 状态　Current，按注册代码和模型资源核对
- 核对日期　2026-12-30
- 范围　试烧小炉与试制风机的世界方块、物品模型和资源包路径
- 代码入口　[FRContents](../../src/main/java/com/teammoeg/frostedresearch/FRContents.java)、[TrialKilnBlock](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/TrialKilnBlock.java)、[FHBlocks](../../src/main/java/com/teammoeg/frostedheart/bootstrap/common/FHBlocks.java)、[VawtTrials](../../src/main/java/com/teammoeg/frostedheart/content/utility/vawt/VawtTrials.java)

## 试烧小炉

三种配比共用世界方块 `frostedresearch:firing_prototype`，用 `variant` 和 `phase` 选择普通 Minecraft 方块模型。未烧和刚点火的炉体共用五块长方体构成的底和壁。高温阶段用炉火和炉壁变化区分配比，烧后分别呈现黏土炉的裂缝、沙质炉的局部坍塌和均衡炉的完整炉壁。烧制期间，`TrialKilnBlock.animateTick` 在客户端显示烟和火星，沙质炉进到高温阶段还会掉砂。 [试烧与检视](trial-kilns-and-samples.md)

资源包可覆盖 `assets/frostedresearch/blockstates/firing_prototype.json` 和 `assets/frostedresearch/models/block/trial_kiln/` 下的炉体及炉火模型。三种未烧炉与两种烧后试样的物品模型使用 `assets/frostedresearch/models/item/trial_kiln_icon.json` 及各自材质。 [小炉方块状态](../../src/main/resources/assets/frostedresearch/blockstates/firing_prototype.json) · [小炉模型](../../src/main/resources/assets/frostedresearch/models/block/trial_kiln/)

## 试制风机

一号机使用 `frostedheart:mechanical_prototype` 和 `damaged` 方块状态，完好与损坏时共用布质风机模型。完成原位改进后，世界方块变为 `frostedheart:fabric_vawt`。已有机械设计基础的队伍可直接试制布质风机。两者都沿用 `VAWTBlockEntity` 与风机的 Create 传动渲染。 [试制与改进流程](wind-utilize.md)

[VAWTRenderer](../../src/main/java/com/teammoeg/frostedheart/content/utility/vawt/VAWTRenderer.java) 在 `VAWTBlockEntity.brokenPrototype()` 成立时，用 `SheetedDecalTextureGenerator` 把原版 `ModelBakery.DESTROY_TYPES[6]` 投射到同一风轮模型上。Create 继续负责风轮朝向，Flywheel 启用时仅对损坏的一号机额外绘制裂纹。裂纹由方块状态决定，不占用挖掘进度，也不增加存档字段。

旧的独立原型渲染器及其 `prototypes/appearance/` 资源已移除。研究中实际送风用正式鼓风口，泵送用正式动力泵和兼容容器。 [冶铁炉](iron-bloomery.md) · [流体运输](fluid-transport.md)
