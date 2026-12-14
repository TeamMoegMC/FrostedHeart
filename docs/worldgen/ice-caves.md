# 冰霜洞穴：第二版当前实现

- Status: `Partial`（初始裂纹和岩壁薄冰柱已核对源码与整合包配置，普通世界观感和频率待试玩。其余内容保留各轮验证记录）
- Last verified: `2026-12-12`（初始裂纹与岩壁薄冰柱）
- Scope: `the_winter_rescue:ice_caves` 的覆冰、地下冰湖、大型冰体、岩壁薄冰柱、薄冰陷阱、晶体、功能冰锥及既有温泉接口
- Code anchors: [`FHFeatures`](../../src/main/java/com/teammoeg/frostedheart/content/world/FHFeatures.java)、`IceCaveSurfaceFeature.place`、`IceCaveIceBlobFeature.place`、`IceCaveLargeIceFeature.place`、`IceCaveSpikeFeature.place`、`IceCaveTrapFeature.tryPlace`、`IceCaveDecorationFeature.place`、`IceCaveSmallCrystalFeature.place` / `tryPlace`、`IceCaveSpringFeature.place`、`IcicleFeature.placeCaveIcicle`、`IceCaveTerrain`、`IceCaveIceBody`
- Data anchors: TWR [`worldgen/biome/ice_caves.json`](../../../TheWinterRescue/kubejs/data/the_winter_rescue/worldgen/biome/ice_caves.json)、[`worldgen/placed_feature/cave/`](../../../TheWinterRescue/kubejs/data/the_winter_rescue/worldgen/placed_feature/cave/)

本文描述当前工作区的第二版及后续修订实现，参数为源码默认值或当前 TWR 数据值，不代表最终视觉验收结果。本轮大小晶体、团块荧石和矿量调整见[当前实施计划](../../plans/2026-10-22_19-38-29_ice-caves-crystals-and-ore-revision.md)，原景观目标及尚未验收的比例见[第二版方案](../../plans/2026-10-22_01-04-46_ice-caves-landscape-revision.md)。[首版实现详解与实测对照](ice-caves-implementation-review.md)保留为历史快照，其中的小冰斑、单格水坑、旧生成顺序和旧参数不能作为当前说明。

## 地形基础、阶段与入口

洞穴主体仍由 TWR 既有噪声地形、含水层、`minecraft:cave` / `minecraft:canyon` 雕刻器和三维群系选择产生。FH feature 装饰已有地形，不替换整套洞穴生成器。仅新生成区块参与，旧区块不会自动重新覆冰。

TWR `ice_caves.json` 的 `features` 按原版 `GenerationStep.Decoration` 执行。相关列表索引从 `0` 起算：

| 索引 / 阶段 | 当前顺序与职责 |
|---|---|
| `4 / UNDERGROUND_STRUCTURES` | `the_winter_rescue:cave/ice_cave_spring`，先放既有温泉 |
| `6 / UNDERGROUND_ORES` | 冰洞专属矿物、普通岩石与原版矿物；全局 biome modifier 还可加入通用矿物 |
| `7 / UNDERGROUND_DECORATION` | `minecraft:ore_infested` |
| `8 / FLUID_SPRINGS` | 原版普通水、熔岩泉 |
| `9 / VEGETAL_DECORATION` | `minecraft:glow_lichen` → `ice_cave_thin_ice_column` → `ice_cave_surface` → `ice_cave_ice_blob` → `ice_cave_large_ice` → `ice_cave_spike` → `ice_cave_trap` → `ice_cave_decoration` → `ice_cave_small_crystal` |

因此先保留温泉和矿体，再处理整体覆冰、宏观冰体、陷阱，最后放晶体及下垂冰锥。下表注册 ID 均以 `frostedheart:` 为前缀，placed feature 以 `the_winter_rescue:cave/` 为前缀，同名 JSON 内嵌 configured feature。大型冰体使用 `LargeDripstoneConfiguration.CODEC`，其余景观 feature 使用 `NoneFeatureConfiguration.CODEC`。

| ID / placed feature 文件 | 每区块配置尝试 | 起点 Y，单位为方块坐标 |
|---|---:|---|
| `ice_cave_thin_ice_column` / `ice_cave_thin_ice_column.json` | `6` | 均匀 `-48..60`，另有 `in_square`、`biome` |
| `ice_cave_surface` / `ice_cave_surface.json` | `placement: []`，整区块扫描一次 | 不以单一起点 Y 决定覆冰范围 |
| `ice_cave_ice_blob` / `ice_cave_ice_blob.json` | `12` | 均匀 `-48..60`，含两端；另有 `in_square`、`biome` |
| `ice_cave_large_ice` / `ice_cave_large_ice.json` | `10` | 同上 |
| `ice_cave_spike` / `ice_cave_spike.json` | `1`，再通过 `chance: 2` 筛选 | 同上；期望 `0.5` 次候选，不等于每两区块生成一根 |
| `ice_cave_trap` / `ice_cave_trap.json` | `12` | 同上；完整坑体预检后仍可能无成功结果 |
| `ice_cave_decoration` / `ice_cave_decoration.json` | `placement: []`，整区块扫描一次 | 同覆冰扫描窗口 |
| `ice_cave_small_crystal` / `ice_cave_small_crystal.json` | 整数均匀 `104..157` 个候选，含两端 | 均匀 `above_bottom: 0` 到 `absolute: 256`，含两端；另有表面以下过滤，完整 placement 见后文 |
| `ice_cave_spring` / `ice_cave_spring.json` | `4`，每次通过 `chance: 2` 筛选 | 均匀 `-40..0`；期望 `2` 次候选，保留首版配置 |

`placement: []` 是有意安排：surface / decoration 在被区块群系集合调用后，自行逐格检查三维 `ice_caves`，不会因随机起点群系不匹配而跳过整块深层洞穴。候选型 feature 的成功率仍取决于地形、宿主、实际群系边界、已有装饰及完整体积检查。

## 连续覆冰、高墙与地下湖

[`IceCaveSurfaceFeature`](../../src/main/java/com/teammoeg/frostedheart/content/world/features/IceCaveSurfaceFeature.java) 扫描当前区块完整 `16×16` 列，包括边缘。Y 下限为 `max(IceCaveTerrain.MIN_Y, minBuildHeight+1)`，上限逐列取 `min(IceCaveTerrain.MAX_Y, WORLD_SURFACE_WG-6)`。[`IceCaveTerrain`](../../src/main/java/com/teammoeg/frostedheart/content/world/features/IceCaveTerrain.java) 当前常量为 `MIN_Y=-63`、`MAX_Y=128`，它们是源码边界，不是 TWR 可调字段。

覆盖使用绝对坐标与世界种子的 `SimplexNoise`：`C(x,y,z)=noise(0.075x,0.075y,0.075z)`，种子为 `level.getSeed() ^ 0x1ceca7eL`。`x,y,z` 是方块坐标，噪声值无单位。普通表面当前仅处理 `C<=0.42` 的候选，已由首轮的 `0.35` 调整；这是连续掩码，不是逐格 `80%` 抛硬币，更不是覆盖率已达 `80%` 的证据。验收需分别统计原可见洞底、高墙和洞顶，矿石表面也计入分母。第二层冰壳仍为 `C<-0.35`；湖面材质后来独立校准为下表的 `L<=0.45`。

- `IceCaveTerrain.stone` 接受 `#minecraft:base_stone_overworld`、`#minecraft:stone_ore_replaceables`、`#minecraft:deepslate_ore_replaceables`、方解石、泥土、砂砾和黏土，明确排除 `#forge:ores`。
- 岩格任意六面邻接空气即可直接替换为冰，所以高墙不依赖地面或洞顶高度扫描；普通道路空气不被该分支填满。
- `C<-0.35` 时额外替换相邻自然岩格，形成第二层冰壳；额外层仍限制在本区块、本群系。先收集改动再统一写入，避免本次写入递归改变本次表面判断。第二层在区块边可有厚度差，首层不主动空出边缘。
- 矿石原位保留，在其空气侧包冰。候选反方向必须再有连续 `3` 格空气，即原通道方向至少 `4` 格自由空间；相对两面同时包冰后仍保留 `2` 格。更窄通道允许保留露矿。
- 普通覆冰和包矿避开温泉流体的 `3×3×3` 邻域，保留已有干岸；温泉流体不进入普通水面结冰分支。

表面条带在普通覆冰候选收集后，由 `applyBands` 单独处理。材质噪声种子仍为 `level.getSeed() ^ 0x57a1beL`，先以区域掩码 `noise(0.008x+417,0.008z-831)>=0.25` 降低出现区域数量，再取 `M(x,z)=noise(0.018x,0.018z)`。三个不重叠区间分别为：`0.35<M<0.55` 浮冰、`-0.65<M<-0.50` 蓝冰、`-0.15<M<0.05` 的 `frostedheart:thin_ice`。薄冰新增档与已有两档共用区域掩码、空间尺度和以下连通分组规则；普通冰仍是其他区域的默认材质。同一 `x,z` 沿高度一致，偏纵向。

仅对本次真正暴露的表层候选按同材质六邻接分组，至少 `4` 格才着色，否则保留普通冰；埋藏第二层不计数。连续大墙可形成几十、上百格的条带，尺寸取决于真实表面及覆盖掩码，不承诺每段都达上百格。分组局限本区块，因此跨边界小于四格的尾段会回退，不能把噪声跨区块连续等同于最终条带绝无断点；后续冰体、陷阱和晶体也可能局部改变条带。该规则不套用团状冰的 `50%` 材质概率。

地下湖识别“当前格是 `minecraft:water`、正上方为空气”的表面。在扫描窗口和目标群系内，所有这种水面均覆冰，不受 `C` 掩码影响，不修改下层水。湖面噪声 `L(x,z)=noise(0.16x,0.16z)`，种子为 `level.getSeed() ^ 0x1a4e1ceL`：

| `L` 范围 | 水面替换方块 |
|---|---|
| `L<=0.45` | `frostedheart:thin_ice` |
| `0.45<L<=0.62` | `minecraft:ice` |
| `L>0.62` | `minecraft:packed_ice` |

这是连续片区初始参数，目标为约 `80%` 薄冰、`20%` 稳定冰；阈值不是已测比例，也不保证每湖都有完整安全路线。宏观冰体不接受薄冰或流体占位，完整候选碰到它们会放弃；稳定冰可以作支撑或变成另一稳定冰，不能据此挖穿湖面。

### 薄冰的初始裂纹

生成的完整薄冰复用 `ThinIceBlock.CRACK`。初始带裂纹的概率为 `60%`，裂纹 `1`、`2`、`3` 各占 `20%`，完整 `0` 占 `40%`。同一陷阱盖、同一岩壁柱各抽一次，全体共享。湖面与表面条带按世界种子和水平 `64×64` 格区域取裂纹等级。两区等级相同可以连成一片，等级不同时交界留一格普通冰，因此跨区块相连的表面薄冰初始等级一致。之后各格按既有薄冰行为受踩踏、冲击和温度影响。代码入口为 [IceCaveThinIce](../../src/main/java/com/teammoeg/frostedheart/content/world/features/IceCaveThinIce.java)。

### 岩壁薄冰柱

[`IceCaveThinIceColumnFeature`](../../src/main/java/com/teammoeg/frostedheart/content/world/features/IceCaveThinIceColumnFeature.java) 从洞内空气沿水平方向在最多六格内找岩壁，生成高度均匀 `4..16` 格、圆形截面直径均匀 `4..8` 格的竖柱。柱体在矿物之后、覆冰之前放置。它只替换柱形范围内合格的天然岩石，保留原洞内空气和矿格，依岩壁实际形状露出；至少四层须有朝洞内暴露的柱面才放置。柱材使用完整薄冰，露出的可踩部位会像其他薄冰一样因踩踏或落地冲击继续开裂。

## 壁内团状冰、大型冰柱与小型实体冰刺

[`IceCaveIceBody`](../../src/main/java/com/teammoeg/frostedheart/content/world/features/IceCaveIceBody.java) 为三类主体收集完整体积并预检，通过后统一写入。自然石质宿主、方解石、普通冰、浮冰、蓝冰、`frostedheart:firm_ice` 和少量雪块可作基底；结构方块、晶体与流体不作为可覆盖材料。large / blob 允许矿物作为原位夹杂；小冰刺现在也保留根部与最下两层中的矿格，不再因遇矿就整体放弃。

### 壁内团状冰

[`IceCaveIceBlobFeature`](../../src/main/java/com/teammoeg/frostedheart/content/world/features/IceCaveIceBlobFeature.java) 要求起点为空气，按随机起始方向依次检查四个水平轴，每轴最多 `6` 格寻找岩壁。直径均匀取 `5..10` 格，球心向岩内移 `max(1,diameter/4)` 格。只有部分球体进入原空气、且嵌入格数不少于外露格数时才放置。它不是直接使用原版向下找地面的 `block_blob`，也不是用矿脉近似圆团。

每团统一选材：普通冰 `50%`、浮冰 `25%`、蓝冰 `12.5%`、FH 坚冰 `12.5%`。这是当前实现权重，同团不逐格随机拼色。矿格原地保留并计入嵌入支撑，允许局部矿斑，不为隐藏矿物删除资源。

团块完整放置成功后，目标是每团保底一处内部 `frostedheart:glowstone_crystal`。荧石晶体的注册亮度为 **12**（`FHBlocks.GLOWSTONE_CRYSTAL`，2026-10-22 从7调整为12）。源码先记录实际球体体积；仅六个相邻格都属于该球体的非矿冰格可作内部候选，遍历从随机格起循环进行。优先调用 `IceCaveDecorationFeature.placeCrystalPocket`：候选六面须仍为实体冰，荧石支撑也须属于该团几何内部，支撑和大晶簇均在允许写入的冰洞格内，并避开温泉干岸。一次成功便结束团内检查；全部口袋失败时，将一格合格内部冰直接换成整块荧石，无需挖晶簇口袋。

团内旧 `1/180` 逐格抽取已移除；这个专属步骤每团最多新增一块荧石，后置通用 `1/360` 机会另行保留。它不建立持久计数器，也不因缺少荧石位置而撤销本可生成的团块。极端情况下若所有几何内部格均是原位保留矿石，则没有可替换的内部冰格，该成功团块可没有荧石；不能删矿或拒绝这类团块来抬高比例。至少 `50%` 的目标须以全部成功团块为分母核验，不能仅统计抽中或有合格位置的团块。本轮测试包含无矿、混矿、全矿岩壁、最小与最大直径及跨区块起点，结果待集中验证。提前形成的晶体仍受后续冰体保护规则约束。

### 大型冰笋、冰钟乳与部分连接柱

[`IceCaveLargeIceFeature`](../../src/main/java/com/teammoeg/frostedheart/content/world/features/IceCaveLargeIceFeature.java) 保留原版 `LargeDripstoneFeature` 的半径随洞高约束、中心至边缘曲线、逐列 `20%` 高度扰动、向地形内部收根、失败时半径减半及可选风偏。材质改为普通冰，适配干洞宿主、保矿和完整体积预检。不强制补齐上下两端，允许独立冰笋、独立冰钟乳和连接柱。

起点须为空气，沿同列分别找洞底、洞顶。两端间至少 `12` 格净空，洞底附近另需 `5×5` 范围上方连续 `5` 层空气；普通 `IceCaveSpace.isWide` 不能替代此门槛。收根最多检查 `10` 层，完整基底盘检查替代原版少量圆周采样。柱列出岩后遇到对侧自然岩体或矿体即停止，埋入根部的矿格保留。搜索硬上限 `48`，半径硬上限 `6`，当前配置更小。

当前 TWR `ice_cave_large_ice.json` 使用原版 `LargeDripstoneConfiguration` 字段：

| 字段 | 当前数据值 |
|---|---|
| `floor_to_ceiling_search_range` | `40` 格，分别向上、向下 |
| `column_radius` | 整数均匀 `3..5`，含两端 |
| `height_scale` | 浮点均匀 `[0.6,1.1)` |
| `max_column_radius_to_cave_height_ratio` | `0.25` |
| `stalactite_bluntness` / `stalagmite_bluntness` | 各自浮点均匀 `[0.7,1.5)` |
| `wind_speed` | `0.0`，当前无风偏 |
| `min_radius_for_wind` / `min_bluntness_for_wind` | `6` / `0.9` |

`height_scale`、`bluntness`、半径/洞高比均为无单位原版塑形参数，不直接指定柱高。浮点 uniform 格式为 `{ "type":"minecraft:uniform", "value":{ "min_inclusive":..., "max_exclusive":... } }`；整数 uniform 使用 `max_inclusive`。

### 小型完整方块冰刺

[`IceCaveSpikeFeature`](../../src/main/java/com/teammoeg/frostedheart/content/world/features/IceCaveSpikeFeature.java) 保留原版 `IceSpikeFeature` 的向上收尖、截面边缘取舍、局部下部镜像与根形，输出浮冰。地下适配把主体高度缩至 `3..6` 格、半径 `1..2` 格，取消起点抬升和罕见高塔，把 `Y>50` 根须循环换成洞底下 `1..3` 格短根。底部最多点缀四格雪块。

起点列及四个水平偏移 `2` 格的邻列，各自上下 `24` 格内找有两格空气且支撑有效的洞底，最多成功放一根；在洞底空气格上一格检查 `IceCaveSpace.isWide`，避免一格地面凸起直接否决整个宽厅。最下两层可与自然岩体相接，矿格原位保留；短根可跨过最上面一格空气落入真实地基，但不接受水、结构或更深悬空。上部仍检查真实空位，避免穿过低顶。尺寸和 `1 × 1/2` 次候选均未增加，本轮提高的是地形适配及选址成功率，不把稀疏目标改为密集冰刺。

## 薄冰陷阱

[`IceCaveTrapFeature`](../../src/main/java/com/teammoeg/frostedheart/content/world/features/IceCaveTrapFeature.java) 在候选起点上下最多 `16` 格找宽厅洞底。`IceCaveSpace.isWide` 要求原点上方连续五格空气，四个水平方向至少三个方向在四格距离内均有两格空气；它描述已存在的空间，不判断洞穴来自噪声还是雕刻器。

`tryPlace` 均匀选深度 `3..12`，等概率选足迹 `dx²+dz²<=2` 或 `<=5`，横向枚举 `[-2,2]`。坑盖位于原洞底表层，深度从盖下第一格算起，坑底下方仍保留支撑。

放置前检查完整坑盖、空腔及外部支撑：每列上方两格为空气；改动体积为自然地基、实体冰或 `forge:ores` 矿格，实际三维群系为 `ice_caves`、当前 worldgen 邻域可写，且避开温泉和干岸；每层水平四侧及下方无流体并有坚固承托面。下层洞穴、水、结构或薄冰会使候选整体放弃，不留半座坑。空腔范围内的矿格随岩体一同挖除，外部侧壁和坑底矿格保留；这与覆冰和大型冰体的保矿路径不同，避免在富矿岩体中几乎无法形成完整陷阱。

几何检查成功后抽一次 `random.nextInt(5)==0`，以 `20%` 概率把整座空腔填普通源水，另 `80%` 填空气。坑口统一盖 `frostedheart:thin_ice`，整座盖共享一次初始裂纹抽样。后续候选绕开已生成的薄冰和空腔。

薄冰继续使用既有机械和热相变行为，没有新破碎机制。断裂、邻水转水及运行时冻融以[气候系统入口](../climate/README.md)和 `ThinIceBlock` 为准；初始干湿比例不保证运行中永远不变。

## 后置晶体与功能冰锥

[`IceCaveDecorationFeature`](../../src/main/java/com/teammoeg/frostedheart/content/world/features/IceCaveDecorationFeature.java) 在冰体和陷阱之后，按与 surface 相同的窗口扫描：

1. **内部口袋**：通用实体冰格 `1/360` 候选，须六面均为实体冰且避开温泉。相邻冰格换 `frostedheart:glowstone_crystal` 作完整方块支撑，本格留出占位再放 `frostedheart:large_ice_crystal`；检查 `canSurvive`，失败恢复原冰和支撑。晶簇与完整冰不占同一格，薄冰不作为厚实体冰被挖口袋。团状冰自身的保底步骤见上节。
2. **外露镶嵌**：空气格 `1/360` 候选，须宽敞并避开温泉。相邻支撑格及其后方均为实体冰；支撑换荧石晶体，空气格放朝外大晶簇。支撑和晶簇写入限制在本区块、目标群系。减少一般冰壁散布，把荧石更偏向团状冰；内部口袋的透视效果仍受冰材质和客户端表现影响。温泉生成器近处及入口的既有提示位置同样全部改用大晶体，选址和频率保留。
3. **功能冰锥**：尚为空气且上方为实体冰/自然岩体时，冰下候选概率 `0.42`，岩下 `0.09`。调用 `IcicleFeature.placeCaveIcicle`，向下生成已有 `frostedheart:icicle` 链。

[`IcicleFeature.placeCaveIcicle`](../../src/main/java/com/teammoeg/frostedheart/content/world/features/IcicleFeature.java) 使用世界生成专用间距：只排除四个水平邻格在 `dy=-1..1` 内的已有冰锥，不调用运行时 `IcicleBlock.hasNearbyRoot` 的 `5×5×3` 根部排斥。原 `IcicleFeature.place` 和运行时生长继续用原规则，未修改增长、断裂、伤害等属性。

链长按 `round(2 + Gaussian × 3.75)` 抽取并夹到 `1..IcicleBlock.MAX_NATURAL_LENGTH`；当前上限 `8` 格。遇到非空气、建筑高度边界或实际三维群系边界即停止，使用原根/中段/尾/尖形态，不替换薄冰湖面、坑盖或水。

### 独立小晶体与大小外观

[`IceCaveSmallCrystalFeature`](../../src/main/java/com/teammoeg/frostedheart/content/world/features/IceCaveSmallCrystalFeature.java) 在上述装饰之后独立生成小晶体 `frostedheart:ice_crystal`。候选必须为空气；先尝试当前位置，再随机排列六个方向，每个方向沿空气最多搜索 `20` 格，遇到实体、建筑高度边界或不可读区块即停止该方向。每个可写候选格逐格检查实际三维 `ice_caves`，随机检查六向天然支撑面，以 `AmethystClusterBlock.canSurvive` 确认朝向，成功放一块即结束本候选。允许天然岩石、土质宿主、实体冰、薄冰、矿格和雪块等现有自然基底；包含地面、墙面及洞顶，不要求宽厅或厚冰，也不排除温泉附近。支撑保持原状，不转换成荧石；已有流体和实体不会被小晶体替换。

TWR [`ice_cave_small_crystal.json`](../../../TheWinterRescue/kubejs/data/the_winter_rescue/worldgen/placed_feature/cave/ice_cave_small_crystal.json) 复用本地原版 `minecraft:glow_lichen` 的完整候选布置：

```json
{
  "feature": { "type": "frostedheart:ice_cave_small_crystal", "config": {} },
  "placement": [
    { "type": "minecraft:count", "count": { "type": "minecraft:uniform", "value": { "min_inclusive": 104, "max_inclusive": 157 } } },
    { "type": "minecraft:height_range", "height": { "type": "minecraft:uniform", "min_inclusive": { "above_bottom": 0 }, "max_inclusive": { "absolute": 256 } } },
    { "type": "minecraft:in_square" },
    { "type": "minecraft:surface_relative_threshold_filter", "heightmap": "OCEAN_FLOOR_WG", "max_inclusive": -13 },
    { "type": "minecraft:biome" }
  ]
}
```

`count` 是每区块尝试数，整数端点均包含；高度从世界最低建筑层到 `Y=256` 均匀取值，随后仅保留 `OCEAN_FLOOR_WG` 表面下至少 `13` 格的候选，最后执行群系过滤。它独立于 surface / decoration 的 `-63..128` 扫描窗口。原版地衣的局部搜索同为 `20`，其 `chance_of_spreading=0.5` 与禁用地面属于原版 configured feature；本小晶体每候选最多一块、六面均可，不复制地衣扩散。候选数相同不保证两者的实际成功数或视觉密度相同。

[`FHBlocks.ICE_CRYSTAL`](../../src/main/java/com/teammoeg/frostedheart/bootstrap/common/FHBlocks.java) 的碰撞高度为 `7/16` 格、亮度为 `1`；`FHBlocks.LARGE_ICE_CRYSTAL` / `frostedheart:large_ice_crystal` 碰撞高 `14/16` 格、亮度为 `3`。两者继续使用紫水晶簇式六向附着与含水状态，不增加运行时生长。

当前美术按用户更正为**独立小纹理、偏白配色、20%透明**：两张PNG都是16×16，小图 `small_ice_crystal.png` 独立逐像素绘制三尖短簇，非透明高度7像素；大图 `ice_crystal.png` 保留原版15像素高轮廓，五种蓝色重配为偏白冷灰。原版轮廓来自官方 Java `26.4-snapshot-5`，当前PNG已重配色，不再是原文件。可见像素统一 `alpha=204/255=0.8`，空白为0；RGB从最暗 `(190,201,209)` 到最亮 `(252,253,254)`，没有额外顶点alpha乘数。

模型仍是十字交叉结构，两者都用1.20.1原版cross坐标、相同像素映射（纵向每像素1模型单位，横向每像素0.9单位），所以小晶体由自身短轮廓表现尺寸，**不再缩小整张大图或整个模型**。当前可见高度为小7/16、大15/16格，碰撞高度沿用上述7/16、14/16。模型用 `minecraft:translucent`，按各自非透明轮廓裁剪且在交线处分半，四朝向分别保留UV，减少空白面写深度及中心重合排序问题；单个可见像素20%透明，多个有色半透明面重叠时仍按引擎规则叠加。

[`Scripts/ice_crystal_assets.py`](../../Scripts/ice_crystal_assets.py) 保存两张像素稿、五色调色板与离线模型生成逻辑，使用Pillow运行，可重建PNG及模型并逐朝向验证可见像素/UV覆盖。大小模型分别60/40个单向面，没有运行期额外渲染器。实际纹理与模型分别见 [`ice_crystal.png`](../../src/main/resources/assets/frostedheart/textures/block/ice_crystal.png)、[`small_ice_crystal.png`](../../src/main/resources/assets/frostedheart/textures/block/small_ice_crystal.png)、[`large_ice_crystal.json`](../../src/main/resources/assets/frostedheart/models/block/large_ice_crystal.json)、[`ice_crystal.json`](../../src/main/resources/assets/frostedheart/models/block/ice_crystal.json)。


## 区块、群系及运行开销边界

surface / decoration 的主体写入留在当前区块，逐目标格检查三维 `the_winter_rescue:ice_caves`。表面噪声用绝对坐标和世界种子，不把候选夹到区块中心；覆盖掩码和色带跨边保持同一取样。一次覆冰先读原地形再写，但相邻区块先生成的宏观装饰仍可能影响后续候选成功率。

blob / large / spike 允许正常装饰邻区写入。`IceCaveIceBody.add` 相对原始候选硬限制水平各轴 `±15`、垂直 `±96`，检查 `hasChunk`、建筑高度、`ensureCanWrite` 和每格实际群系。温泉邻岸检查再读一格，因此最大读取边界为水平 `±16`、垂直 `±97`。原位保留的矿格不属写入目标；完整候选遇不可覆盖方块则不写入。

trap 按正常邻区规则跨边，足迹半宽最多 `2` 格、侧壁多读 `1` 格，不夹中心。坑深最多 `12`，坑底支撑再下探 `1`，洞底搜索上下各 `16`；逐改动格检查群系、可写性和完整支撑。

small crystal 使用候选原点加六条最多 `20` 格的空气搜索线，而非完整区块扫描；每个搜索格再读取相邻一格支撑，故最远局部读取为原点单轴 `21` 格。`IceCaveSmallCrystalFeature.canSearch` 在 `WorldGenRegion` 中按 FEATURES 阶段中心区块及紧邻一圈（3×3 区块）提前结束越界搜索，避免把正常候选失败送进会打印诊断的 `ensureCanWrite`。该范围以生成区域中心为准，不以随机候选点为中心；邻区合法位置仍可生成，支撑可以位于外侧的可读格。`hasChunk`、建筑高度、最终 `ensureCanWrite` 和实际三维冰洞群系检查继续保留。该 feature 没有运行时循环或持久状态；最坏候选搜索点数为 `1+6×20=121`，不是方块读取次数或实测耗时。

完整 `-63..128` 窗口每个扫描 feature 最多有 `16×16×192=49,152` 个主循环位置，surface / decoration 各一遍，另有表面邻格、晶体和冰锥局部检查。这是循环位置上限，不是方块读取次数或已测耗时。surface 暂存实际改动，三类冰体暂存完整候选并对温泉邻岸读坐标去重；没有无限找洞或主动请求远处区块生成。

大片冰仍进入既有 FH 相变系统；本次未为维持初始比例改变温度或薄冰机制。`biome_temperature/ice_caves.json` 继续是加法 `-5 °C` 修正，不是固定洞温。

## 温泉与矿物状态

温泉选址、池体逻辑和配置保留首版。[`IceCaveSpringFeature`](../../src/main/java/com/teammoeg/frostedheart/content/world/features/IceCaveSpringFeature.java) 在 `Y<=0` 检查九个附近洞底候选，中心夹在本区块局部坐标 `5..10`；校平一格起伏，凹入生成半径平方 `<=4` 的 `13` 格温泉源并保留干岸。池底期望 `75%` 热液岩、`25%` 方解石，仅为材质；近处和入口的短距离晶体提示已全部改用大晶体，不保证长路线。热传输以流体和气候实现为准，温泉不提高整个群系温度。用户于 2026-10-22 确认自然温泉及实际回暖试玩没有问题，按用户反馈接受当前实现；不增加逐格群系边界检查。温泉定位命令及任务调度已按用户要求移除。

**下表是本轮当前参数，软锰矿已按相同三种子样本校准至银矿附近，结果见文末。** TWR `worldgen/placed_feature/cave/` 的 `count` 是每区块候选次数，`size` 是原版 `OreConfiguration.size`，不是实际产量或矿脉直径；通用矿物和热液晶洞仍须计入最终对照。

| 文件 / 矿种 | `count × size` | `discard_chance_on_air_exposure` |
|---|---:|---:|
| `ice_pyrite_ore.json` / 黄铁矿 | `13 × 30`（恢复首版） | `0` |
| `ice_zinc_ore.json` / 锌 | `10 × 18` | `0` |
| `ice_lead_ore.json` / 铅 | `14 × 18` | `0` |
| `ice_silver_ore.json` / 银 | `10 × 16` | `0` |
| `ice_pyrolusite_ore.json` / 冰洞软锰矿 | `19 × 21` | `0` |
| `ice_pyrolusite_ore_generic.json` / 通用档配对软锰矿 | `12 × 6` | `0` |

黄铁矿按本轮授权从 `10×24` 恢复首版 `13×30`，锌、铅、银的次数与 size 保持上表值；此前已撤销的新增空气暴露丢弃继续为 `0`。矿物先于冰壳生成，因此覆冰不会补回先前已舍弃的矿格。软锰矿保留较小的单脉 `size=21` / `6`，次数由前一轮 `13` / `8` 升至 `19` / `12`，已完成本轮固定群系条件采样校准；附近宽厅 `1/2`、其他 `1/4` 仍仅是 [`CavePyrolusiteFeature.place`](../../src/main/java/com/teammoeg/frostedheart/content/world/features/CavePyrolusiteFeature.java) 的尝试门控。`count×size` 只描述配置预算，不能推出实际总量与黄铁矿恰为 `1/2`、`1/4` 或旧总量某一固定比例。本轮合计软锰矿 8,602 块、银矿 8,374 块，相差约 2.7%；逐种子差异与统计边界见文末。

历史统计口径见[矿物生成量对比](../worldgen-mineral-generation-estimate.md)和首版快照。旧 `build/ice-cave-natural-samples-initial.json` / `build/ice-cave-natural-samples-tuned.json` 是首版固定群系条件采样；其资产准备未完整带入 TWR KubeJS 群系标签，也遗漏了部分投影后成员为空但仍应保留的 `replace:true` 标签覆盖。因此旧矿数保留为当时环境的历史结果，不能作为严格忠实于完整整合包的热液对照，更不能证明第二版矿量、覆盖或自然频率达标。

当前 [`ice_cave_sample_assets.py`](../../Scripts/ice_cave_sample_assets.py) 已为新工具补齐这些准备规则：正常预设保留真实群系标签脚本，固定群系采样把脚本中的字面量标签追加投影到选中群系，且保留空 `replace:true` 覆盖语义；同时按实际 pack 引用和配置准备资源。具体采样范围与适配仍应查看当轮生成的清单，工具准备修复不追溯改变旧结果。

## 2026-10-22 性能与代码整理

- `IceCaveSurfaceFeature.applyBands` 按区块内 256 列惰性缓存材质；同一列的高墙只计算一次二维噪声，含默认普通冰结果。连通分组和写入顺序不变。
- `CavePyrolusiteFeature.passesAttempt` 用一次 `nextInt(4)`：0 直接通过，1 才查询宽厅，2/3 直接拒绝。仅约 25% 候选需要原空间探测；对于当前原版 Legacy/Xoroshiro 及 Worldgen 包装随机源，保持旧宽厅 `nextInt(2)==0`、窄道 `nextInt(4)==0` 的决定和后续随机状态。这是探测次数减少，不是生成耗时实测。
- 团状冰以相同球体公式判断内部邻格，省去重复的 `volume` 集合；保留完整放置预检、矿物排除与荧石候选顺序。`IceCaveIceBody.isIce` 复用统一冰材质判断。
- 温泉定位命令、全服搜索状态、tick 调度、区块票据和相关测试已删除。温泉本体、频率、换热参数不变。
- 模型裁剪/拆面与两阶段地形扫描保留。离线模型脚本直接序列化模型数据，避免重复写死字段；生成的模型与纹理不变。
- 采样脚本合并标签投影和重复文件读取，不引入新的 JS 解释器。使用两个验证 init 脚本时，Gradle 在运行结束后自动调用已有 `cleanup`；手工 `prepare` 的场景仍可手工 `cleanup`。固定群系采样和正常客户端仍共享现有资源准备流程。

## 历史：第二版初次部署基线（2026-10-22 13:52）

以下保留此前部署时的源码、参数与验证结果。其“最终”指该历史部署批次，不代表本文上半部的本轮薄冰条带、大小晶体、团块保底或矿量修订已经验证。

最终源码运行 `Scripts/ice_cave_sample_validation.init.gradle`，启用 `frostedheart_ice_cave,frostedheart_ice_cave_body,frostedheart_thin_ice,frostedheart_ice_cave_sample`，**22 项 GameTest 全通过**。其中合成地形验证包含覆冰、整湖封顶、3～12 格完整干湿陷阱、开挖矿格而保留外部矿格、冰体与群系/区块边界、晶体支撑，以及既有薄冰行为。日志位于 `build/ice-caves-v2-deployment-final-tests.log`。

验证脚本在 Java 启动前、Gradle 资源处理完成后准备真实整合包资源，避免空 GameTest 群系模板覆盖采样数据。第一次部署复测发生了该覆盖，**该轮自然采样已废弃**；以下仅使用修正后全新世界结果。固定群系环境保留实际矿物宿主 block tags、投影后的 KubeJS 群系标签和空 `replace:true` 覆盖。完成后运行 `python Scripts/ice_cave_sample_assets.py cleanup` 恢复临时资源。

### 初次部署参数的条件采样

种子 `111 / 222 / 333`，每群系每种子 `16` 个内部区块、额外 `20` 个边界区块；双方统计同体积、同高度并包含全局矿物及热液晶洞。[原始统计](validation/ice-caves-v2-2026-10-22/conditional-final.json)与[逐种子矿量对照](validation/ice-caves-v2-2026-10-22/ore-comparison.json)已保存，不依赖 build 目录。

| 矿物 | 冰洞总块数 | 热液总块数 | 比值 |
|---|---:|---:|---:|
| pyrite | 23811 | 38231 | 0.623 |
| zinc | 14675 | 10786 | 1.361 |
| lead | 15011 | 12191 | 1.231 |
| silver | 8724 | 12319 | 0.708 |

四种有热液对照的矿物在每个种子中均低于两倍；软锰矿没有热液对应物，单独记录为 `6056` 块。这是固定群系条件比较，不代表正常世界的群系出现频率。

按 CARVERS 原可见面加权，最终覆冰比例为：洞底 `77.70%`、岩壁 `80.46%`、高墙 `80.52%`、洞顶 `79.52%`。普通水面 `101` 格，覆盖 `101` 格，其中薄冰 `76` 格。陷阱检测到 `1` 组盖层，完整观察且符合深度、全腔一致条件的干坑 `0` 组、水坑 `1` 组。样本很少时不能据此验收 20% 自然水坑频率；未检出也不等于几何测试通过了自然频率验收。

### 已有正常预设截图

此前真实 TWR normal 预设三个种子的截图与统计已完成，原洞底/岩壁/高墙/洞顶合计覆盖分别为 `82.05% / 79.55% / 79.52% / 78.51%`。图中可见连续高墙覆冰、下垂冰锥与湖面冰盖。[原始记录](validation/ice-caves-v2-2026-10-22/normal-preset-before-final-trap-lake-tuning.json)保留截图坐标。

**这些截图使用最终陷阱与湖比例修正前的参数**：湖噪声阈值仍为 `0.35`，陷阱候选为 `3`，尚未允许挖除坑内矿格；该轮验证环境还缺少随后补齐的部分静态矿物宿主标签。它们证明第二版主体景观已有实际画面，不能冒充本次部署最终参数的完整视觉验收。最终参数的正常世界观感由 Prism 新世界/新生成区块继续确认。本次部署收尾不继续调参。

![第二版高墙与洞顶覆冰，seed 222，较早参数](images/ice-caves-v2-2026-10-22/seed-222-hall.png)

![薄冰覆盖地下水面，seed 111，较早湖比例](images/ice-caves-v2-2026-10-22/seed-111-lake.png)

![冰体附近的晶体，seed 111](images/ice-caves-v2-2026-10-22/seed-111-ice_crystal.png)

### 尚待实际体验

Prism 部署用于用户观察第二版，不等于所有景观和玩法均已验收。正常世界最终湖面材质比例、陷阱出现频率与自然干湿比例、大型冰体/小冰刺的观感、长期冻融，以及温泉自然频率和实际回暖仍应分别验证。旧区块不会自动重新铺冰或重新布矿。温泉参数和既有薄冰运行时行为未因本次世界生成修订而调整。

## 历史：前一轮试玩反馈修订验证（2026-10-22 下午）

当时用户要求取消新增矿物暴露舍弃、增加团状冰内晶体并减少外部散布、检查小冰刺、扩大并减少冰条带，以及加入实际温泉定位。本节保留当时参数的结果，不包含本轮新增薄冰条带、大小晶体分工、团块荧石保底或恢复后的黄铁矿及暂定软锰矿次数；不能作为本轮通过验证的证据。

- `build/ice-caves-feedback-tests.log`：**28/28 GameTest 通过**。新增测试覆盖团块自身晶体、矿质起伏地面的矮冰刺、条带最小连通数量和百格连片，以及温泉定位。保留了冰体/群系边界、湖盖、完整干湿坑和薄冰行为检查。
- [三种子同体积最终矿量](validation/ice-caves-feedback-2026-10-22/ore-comparison.json)：冰洞/热液合计比值为黄铁矿 `0.635`、锌 `1.351`、铅 `1.240`、银 `0.703`；每个种子中四矿均低于两倍。取消舍弃不等于所有实际矿量必然单调上升，因为原版放置过程的随机消耗与相邻矿脉相互影响。次数/size 没有随本轮改动补调。[原始采样](validation/ice-caves-feedback-2026-10-22/conditional-final.json)。
- [正常预设 seed 111](validation/ice-caves-feedback-2026-10-22/normal-seed-111.json)使用完整本轮源码、资源和 TWR 参数，真实客户端成功截图并正常退出；日志 `build/ice-caves-feedback-client.log`。187 格普通水面全部封冰，薄冰 `79.14%`、稳定冰 `20.86%`；原洞底/岩壁/高墙/洞顶覆盖为 `83.21% / 79.12% / 77.15% / 73.98%`，单个洞厅不保证四项均精确为 80%。观察到两个深 5 格的完整陷阱，一干一湿，不能用两个样本推导自然 20% 频率。采样内两组晶体均在内部，未露空气。
- 条带用真实生成器在 48 种合成地形种子上验证连通块至少四格，且出现百格连片；正常世界截图可见较大连片色带。该测试不保证后续晶体或陷阱修改后绝不会切碎条带。
- 小冰刺仍高 3～6 格、候选次数不变，40 种随机种子验证能落在带一格起伏与矿根的洞底，并保矿、拒绝水根。未对正常世界每区块的成功冰刺数建立独立统计，不能把合成测试成功当作自然出现频率已验收。
- 冰锥模型由“讨论冰锥设计”对话修复，本轮真实画面检查未见用户截图中的明显黑三角，但尚未返回原存档两处坐标逐角度比对；详细几何验证与局限见[冰锥说明](../climate/icicle.md)。

![本轮正常世界洞厅及连片色带](images/ice-caves-feedback-2026-10-22/seed-111-hall_alternate.png)

![本轮冰锥与覆冰接触区域](images/ice-caves-feedback-2026-10-22/seed-111-hall.png)

当时提供过 `/fh locate hot_spring` 调试命令；2026-10-22 后续按用户要求删除，当前版本不再注册该命令。历史测试数字保留为当时结果。


## 历史：2026-10-22 20:03，薄冰条带、大小冰晶与矿量校准

本节对应20:03部署参数及当时的立体晶柱模型；后续十字模型更正见文末。完整首轮32项GameTest中31项通过，唯一失败为测试种子未覆盖团块最大尺寸；连续种子0..23只抽到5/7/9直径。改用明确覆盖5..10的固定24种子集后，相关5项全部通过，其余27项不受测试输入修订影响。合计32项已获通过结果，未将两次运行冒充单次全绿。日志为 `build/ice-caves-crystal-tests.log`、`build/ice-caves-crystal-body-tests.log`。

团块受控测试共288个成功候选，252个有内部荧石，比例 **87.5%**；包含普通、50%棋盘矿和全矿岩壁以及正负区块边缘，直径覆盖5/6/7/8/9/10。不删除失败荧石位置对应的成功冰体、不排除全矿团块。此比例是受控夹具结果，不是正常世界分布估计；普通和混矿样本逐团至少一块荧石。模型内容测试另验证真实物品六向放置、亮度1/3、支撑、水浸和两尺寸精准采集掉落。

[本轮条件采样原始数据](validation/ice-caves-crystals-2026-10-22/conditional-final.json)采用种子111/222/333、每群系每种子16个内部区块和20个边界区块，含全局矿脉及热液晶洞。[逐种子及合计对照](validation/ice-caves-crystals-2026-10-22/ore-comparison.json)：

| 矿物 | 冰洞合计方块 | 热液合计方块 |
|---|---:|---:|
| 黄铁矿 | 51,067 | 38,231 |
| 锌 | 14,248 | 10,786 |
| 铅 | 14,669 | 12,191 |
| 银 | 8,374 | 12,319 |
| 软锰矿 | 8,602 | 0 |

软锰矿/银合计为1.027，相差约2.7%；逐种子分别为2595/2550、2764/3024、3243/2800。目标是同等体积下储量接近，不要求每个种子或矿脉相同。黄铁矿完整参数与首版提交43073952的JSON语义一致；锌/铅/银配置逐文件未改，但最终块数可因先生成的黄铁矿/软锰矿占用宿主及后续特征改变而波动。固定群系样本不代表正常世界群系出现频率或玩家开采收益。


本轮正常预设 seed111 已在真实客户端完成截图并正常退出，日志 `build/ice-caves-crystals-client.log`，构建5分48秒。自然样本中小冰晶58枚、大冰晶6枚、荧石晶体6块；小冰晶58枚都邻接空气，大冰晶2枚邻接空气，符合分散小晶体与内部/镶嵌大晶体的不同路径。此为单片正常世界冰洞样本，不是全世界密度承诺。[原始统计及观察坐标](validation/ice-caves-crystals-2026-10-22/normal-seed-111.json)。

![当前自然洞厅：薄冰条带与散布小晶体](images/ice-caves-crystals-2026-10-22/seed-111-hall.png)

![当前洞厅的另一视角：大小晶体与覆冰](images/ice-caves-crystals-2026-10-22/seed-111-hall_alternate.png)

另在独立验证世界的Y=180搭建了模型对照台，**在自然统计完成后**才放置，不计入上述自然数据。下图从左到右为原版紫水晶簇、大冰晶、小冰晶；冰色分面几何和大小可明确辨认。模型参考晶簇外形，未直接复用紫色像素材质。观察使用夜视，不能用画面明暗比较亮度1/3；实际注册光照值已由GameTest验证。

![晶体模型对照，人工夹具，非自然生成](images/ice-caves-crystals-2026-10-22/seed-111-crystal_model_fixture.png)

生成修改仅作用于新地形，旧区块中的旧小晶体不会自动升级为大晶体；新资源会更新已有小晶体的外观。长期薄冰冻融、全世界含荧石团块比例及视觉平衡仍属试玩验收，未用本次夜视静止捕获代替。


## 历史：2026-10-22 22:20，官方冰晶纹理与十字模型

本节保留22:20部署时使用原始蓝色PNG和cutout的结果，后续淡色及透明度修订见当前行为段和文末。用户明确更正外观为紫水晶簇式十字交叉模型。当时从[Mojang官方版本清单](https://piston-meta.mojang.com/mc/game/version_manifest_v2.json)取得当时最新 `26.4-snapshot-5`（2026-10-20发布，[官方更新记录](https://www.minecraft.net/en-us/article/minecraft-26-4-snapshot-5)），下载清单指向的官方客户端JAR，原样提取 `assets/minecraft/textures/block/ice_crystal.png`。纹理由Mojang提供，[来源及适配记录](validation/ice-crystal-cross-2026-10-22/source-and-model.json)。它是16×16、仅alpha0/255的镂空纹理，PNG未重画、改色或缩放。

两种模型都改为两片双面十字交叉面，使用 `minecraft:cutout` 和完整0..16 UV。采用1.20.1原版cross几何以匹配本项目资源格式，在贴靠支撑面的原点缩放；原纹理顶部一行透明，15个可见像素分别映射为7/16与14/16格。注册ID、亮度1/3、附着/水浸、碰撞、物品、掉落和所有生成规则均沿用20:03版本；旧区块已有冰晶也会使用新外观。

真实客户端正常预设seed111与模型对照台已完成截图，正常退出，`build/ice-crystal-cross-client.log`成功7分10秒。检查自然洞厅和模型对照，没有新冰晶模型/纹理缺失；十字轮廓及大小差异可见。日志仍含上轮已存在的小冰晶远区块候选写入范围诊断（旧日志225条、本轮247条，实际生成邻域不同），不把这些旧诊断宣称为本轮模型回归或完全无错误。资源改动没有重新运行矿量和方块逻辑测试。

下图从左到右为原版紫水晶簇、大冰晶、小冰晶；对照台是自然统计之后搭建的人工夹具，使用夜视，亮度值仍以注册及既有测试为准。

![官方冰晶纹理十字模型对照](images/ice-crystal-cross-2026-10-22/seed-111-crystal_model_fixture.png)

![自然冰洞中的交叉晶体](images/ice-crystal-cross-2026-10-22/seed-111-hall_alternate.png)


## 2026-10-22 22时后续：独立小像素稿、白冰配色与20%透明

用户明确允许Minecraft像素图逐像素绘制。本轮使用 [像素稿脚本](../../Scripts/ice_crystal_assets.py) 重画小晶簇，并统一淡化两者色调。大图122个可见像素，小图39个，分别可见高15/7像素；相同texel世界比例，独立小图不是大图缩放。五色RGB为 `(190,201,209)`、`(210,219,224)`、`(229,234,238)`、`(242,245,247)`、`(252,253,254)`，全部可见像素Alpha=204（80%不透明），空白Alpha=0。[实测纹理和模型记录](validation/ice-crystal-pale-2026-10-22/texture-and-model.json)。

为了使20%透明在不同渲染路径中都来自同一个值，alpha直接写入PNG，不叠加模型顶点alpha。两模型按透明轮廓裁剪并在交线处分半，独立复核每图1024个纹素—朝向中心样本：可见纹素精确覆盖一次、透明纹素零覆盖，四向UV正确。参考此前冰锥模型修复的几何规则，未增加全局着色器或运行期渲染逻辑。

真实客户端正常预设seed111已完成并正常退出，`build/ice-crystal-pale-client.log`成功5分18秒。查看自然洞厅及对照台，色调接近周围白冰，小图三尖短簇与大图密集长簇可区分；所观察冰面交叠处未见原先的明显黑三角，但不宣称解决引擎所有透明排序问题。没有修改亮度1/3、碰撞、附着或生成规则，没有重跑无关矿量/方块逻辑测试。

下图按相同像素比例显示两张纹理（左大右小）；棋盘仅为预览背景，不写入游戏贴图。

![原生像素比例的独立大小纹理](images/ice-crystal-pale-2026-10-22/pixel-comparison.png)

客户端对照从左到右为原版紫水晶簇、大冰晶、小冰晶，夜视人工夹具不计入自然生成统计。

![淡色半透明大小冰晶](images/ice-crystal-pale-2026-10-22/seed-111-crystal_model_fixture.png)

![淡色晶体在自然洞厅中](images/ice-crystal-pale-2026-10-22/seed-111-hall_alternate.png)
