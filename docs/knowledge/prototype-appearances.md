# 试验原型的方块、型号与客户端外观

- 状态 `Current`，与已接入的客户端实现对应。
- 最近核对 `2026-12-19`。
- 范围为试验原型的世界方块 ID、型号、物品模型和外观资源。
- 代码入口 [TrialKilnBlock](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/TrialKilnBlock.java)、[PrototypeRenderer](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/PrototypeRenderer.java)、[PrototypeAppearances](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/PrototypeAppearances.java)、[PrototypeMesh](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/PrototypeMesh.java)。

## 世界方块与型号

| 分类 | 世界方块 ID | 当前型号 |
|---|---|---|
| 烧制 | `frostedresearch:firing_prototype` | 三种配比试烧小炉。配比和阶段分别使用 `variant` 和 `phase` 方块状态。 |
| 机械 | `frostedheart:mechanical_prototype` | 风力一、二号。放置物品决定 `VAWTBlockEntity` 的型号。二号用 NBT `prototype: "two"` 保存和同步，一号使用默认值。方块状态保留 `damaged`。 |
| 流体 | `frostedresearch:fluid_prototype` | 鼓风口与试验泵。`pump` 状态选择方块实体种类，`facing` 保存水平朝向。鼓风口试吹时转化为正式砂质鼓风口。 |

三种类别使用各自现有的设备实现。控温实验炉仍是独立实验工位。配方、手册和 JEI 继续通过各原型的物品 ID 引用对应物品。旧原型方块 ID 已从注册表移除，已有摆放实例没有迁移规则。试验泵使用 Create 动力方块实体，保留其基础 tick。鼓风口和独立实验液箱无设备 ticker。

## 世界和物品显示

小炉使用 `RenderShape.MODEL` 和原版多部件[方块状态](../../src/main/resources/assets/frostedresearch/blockstates/firing_prototype.json)。[小炉模型目录](../../src/main/resources/assets/frostedresearch/models/block/trial_kiln/)含按配比和阶段选取的炉体、燃烧时叠加的炉火。三种配比各有独立的烧后模型。资源包可直接覆盖这里的模型。烟雾、火星、掉砂由 `TrialKilnBlock.animateTick` 显示，服务端仅在阶段切换时播发声音和特效。小炉不再使用方块实体渲染器和专用外观缓存。

鼓风口和试验泵各有独立整机外观，共用 `PrototypeRenderer`。显示距离沿用方块实体渲染器规则。首次进入渲染回调时请求当前外观，准备期间显示陶瓦色占位。方块破坏粒子取占位模型的贴图。物品栏、手持与 JEI 沿用 Minecraft 的静态物品模型。五种小炉物品继承 `models/item/trial_kiln_icon.json` 并替换原版材质，鼓风口使用薄环轮廓 `models/item/prototype_tuyere_icon.json`。物品模型的父级和贴图均位于常规资源路径，浏览这些物品没有整机外观请求。试验泵物品使用静态 `models/item/prototype_pump.json`，世界外观读取 `prototypes/appearance/prototype_pump.json`。风力一、二号继续使用共用的 Create 风机资产与动力渲染。

试验泵世界模型的传动侧由 `PrototypeRenderer` 渲染 Create 的 `AllPartialModels.SHAFT_HALF`，朝向取 `PrototypeTuyereBlock.shaft(state)`，转动由 Create 的 `renderRotatingBuffer` 处理。泵身和两端水口由原型外观 JSON 提供。

## 鼓风口和试验泵的资源包

- 外观 ID `frostedresearch:prototype_tuyere` 读取 `assets/frostedresearch/prototypes/appearance/prototype_tuyere.json`。资源包可用相同路径覆盖。当前可用键以 `PrototypeRenderer` 为准。
- 文件使用 Minecraft 方块模型的 `elements`、面 UV、元素旋转和 `textures` 引用。`parent` 解析到 `prototypes/appearance/` 中的另一个模型。这里按静态、不透明或剪切透明的面绘制。使用方块实体所在位置的光照。Forge 自定义加载器、物品变体、透明混合和私有纹理动画暂不支持。
- 普通贴图引用如 `minecraft:block/terracotta` 复用已经在方块图集里的 sprite。专用 PNG 用 `命名空间:prototypes/textures/名称` 引用，放在 `assets/<命名空间>/prototypes/textures/名称.png`。路径在普通 `textures/` 之外。专用贴图按外观装在一张无 mipmap 的小图集，图集宽高各至多 512 像素。

## 鼓风口和试验泵的缓存和成本

客户端按外观 ID 共享几何和贴图。每次只准备一个外观，使用 Minecraft 的后台执行器读取、解析、解码与烘焙。渲染线程在帧开始时接收结果并上传专用贴图，上传后释放解码像素。同一外观的多个实例使用同一份网格。外观仍由每个进入渲染范围的实例提交绘制。

缓存至多保留 32 个外观，约 10 秒未被绘制时回收。满载时优先回收上一帧未使用的外观。仍在绘制的外观占满缓存时，新增外观显示占位。离开世界或资源重载清空缓存，丢弃旧任务的返回结果。打开失败时保留占位，并在该次请求记录原因。
