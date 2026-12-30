# 建筑结构材料与容器清单

- 状态　模板静态清单，2026-12-26 生成。
- 范围　共 49 份结构 NBT，其中 FH 发布模板 13 份、generated 参考模板 4 份、整合包模板 32 份。排除 Ponder 和多方块模板。
- 代码锚点　[清单生成脚本](../../Scripts/structure_material_inventory.py) 的 `category` 和 `contents`，以及 [FHBlocks](../../src/main/java/com/teammoeg/frostedheart/bootstrap/common/FHBlocks.java) 的 `BUILDING_BLOCKS` 注册段。
- 重新生成　在 FH 根目录运行 `python Scripts/structure_material_inventory.py --pack "<含 kubejs 的整合包根目录>"`。

## 如何读表

**★可能异常** 的方块排在每张表的前面，供复核可回收资源和建筑收益。星号按方块 ID 和注册分组筛选，未计算价格、实际掉落或生成概率。矿石、金属、宝石及未能归入普通类别的方块都会标星。普通冰雪、植物、木材、石质构件、FH 专用建筑块和拼图辅助方块单独分类。

数量按方块位置统计，双层台阶占一格。空气和 `structure_void` 省略。同一份模板的多套调色板（palette）分别列出，每次放置只使用其中一套。参考模板、旧版模板和整合包覆盖文件单列，收录的模板中也有未接入自然生成的建筑。

名称优先使用整合包 KubeJS 覆盖，其次使用项目资源、已安装模组与本地依赖。中文语言文件仍用英文的条目保留原文，补充的旧版方块名称标为“参考译名”。

容器与物品部分按坐标或 NBT 路径列出原始记录。`minecraft:air` 和数量为零的条目表示空位。装饰方块保存的材料也在其中，例如 `create:copycat_panel` 的 `Item`。战利品表只列 `LootTable` ID。

## FH 发布模板 · frostedheart/structures/relic/burned_house1.nbt

源文件 `src/main/resources/data/frostedheart/structures/relic/burned_house1.nbt`，尺寸 `[8, 7, 9]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `frostedheart:heat_pipe` | 输热管 | 6 | ★可能异常 |
| `frostedheart:wooden_box` | 废弃的木制板条箱 | 1 | 专用建筑块 |
| `minecraft:cobblestone` | 圆石 | 7 | 石质/矿物建筑块 |
| `minecraft:cracked_stone_bricks` | 裂纹石砖 | 9 | 石质/矿物建筑块 |
| `minecraft:infested_stone_bricks` | 虫蚀石砖 | 14 | 石质/矿物建筑块 |
| `minecraft:jigsaw` | 拼图方块 | 4 | 结构辅助方块 |
| `minecraft:mossy_stone_bricks` | 苔石砖 | 10 | 石质/矿物建筑块 |
| `minecraft:snow` | 雪 | 58 | 普通冰雪 |
| `minecraft:stone_bricks` | 石砖 | 31 | 石质/矿物建筑块 |
| `rankine:charred_fence` | 炭化木栅栏（参考译名） | 2 | 普通木材/木制构件 |
| `rankine:charred_log` | 炭化原木（参考译名） | 11 | 普通木材/木制构件 |
| `rankine:charred_planks` | 炭化木板（参考译名） | 36 | 普通木材/木制构件 |
| `rankine:charred_pressure_plate` | 炭化木压力板（参考译名） | 1 | 普通木材/木制构件 |
| `rankine:charred_slab` | 炭化木台阶（参考译名） | 2 | 普通木材/木制构件 |
| `rankine:charred_stairs` | 炭化木楼梯（参考译名） | 34 | 普通木材/木制构件 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## FH 发布模板 · frostedheart/structures/relic/burned_house2.nbt

源文件 `src/main/resources/data/frostedheart/structures/relic/burned_house2.nbt`，尺寸 `[8, 7, 9]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `frostedheart:heat_pipe` | 输热管 | 6 | ★可能异常 |
| `frostedheart:wooden_box` | 废弃的木制板条箱 | 2 | 专用建筑块 |
| `minecraft:cobblestone` | 圆石 | 10 | 石质/矿物建筑块 |
| `minecraft:cracked_stone_bricks` | 裂纹石砖 | 6 | 石质/矿物建筑块 |
| `minecraft:infested_stone_bricks` | 虫蚀石砖 | 9 | 石质/矿物建筑块 |
| `minecraft:jigsaw` | 拼图方块 | 4 | 结构辅助方块 |
| `minecraft:mossy_stone_bricks` | 苔石砖 | 9 | 石质/矿物建筑块 |
| `minecraft:snow` | 雪 | 67 | 普通冰雪 |
| `minecraft:stone_bricks` | 石砖 | 38 | 石质/矿物建筑块 |
| `rankine:charred_log` | 炭化原木（参考译名） | 8 | 普通木材/木制构件 |
| `rankine:charred_planks` | 炭化木板（参考译名） | 32 | 普通木材/木制构件 |
| `rankine:charred_stairs` | 炭化木楼梯（参考译名） | 18 | 普通木材/木制构件 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## FH 发布模板 · frostedheart/structures/relic/burned_house_corner1.nbt

源文件 `src/main/resources/data/frostedheart/structures/relic/burned_house_corner1.nbt`，尺寸 `[8, 7, 9]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `minecraft:cobblestone` | 圆石 | 4 | 石质/矿物建筑块 |
| `minecraft:cracked_stone_bricks` | 裂纹石砖 | 1 | 石质/矿物建筑块 |
| `minecraft:infested_stone_bricks` | 虫蚀石砖 | 2 | 石质/矿物建筑块 |
| `minecraft:jigsaw` | 拼图方块 | 1 | 结构辅助方块 |
| `minecraft:mossy_stone_bricks` | 苔石砖 | 1 | 石质/矿物建筑块 |
| `minecraft:snow` | 雪 | 12 | 普通冰雪 |
| `minecraft:stone_bricks` | 石砖 | 3 | 石质/矿物建筑块 |
| `rankine:charred_stairs` | 炭化木楼梯（参考译名） | 4 | 普通木材/木制构件 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## FH 发布模板 · frostedheart/structures/relic/burned_house_corner2.nbt

源文件 `src/main/resources/data/frostedheart/structures/relic/burned_house_corner2.nbt`，尺寸 `[8, 7, 9]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `frostedheart:heat_pipe` | 输热管 | 11 | ★可能异常 |
| `frostedheart:wooden_box` | 废弃的木制板条箱 | 1 | 专用建筑块 |
| `minecraft:cobblestone` | 圆石 | 5 | 石质/矿物建筑块 |
| `minecraft:cracked_stone_bricks` | 裂纹石砖 | 10 | 石质/矿物建筑块 |
| `minecraft:infested_stone_bricks` | 虫蚀石砖 | 12 | 石质/矿物建筑块 |
| `minecraft:jigsaw` | 拼图方块 | 4 | 结构辅助方块 |
| `minecraft:mossy_stone_bricks` | 苔石砖 | 9 | 石质/矿物建筑块 |
| `minecraft:snow` | 雪 | 48 | 普通冰雪 |
| `minecraft:stone_bricks` | 石砖 | 28 | 石质/矿物建筑块 |
| `rankine:charred_fence` | 炭化木栅栏（参考译名） | 2 | 普通木材/木制构件 |
| `rankine:charred_log` | 炭化原木（参考译名） | 6 | 普通木材/木制构件 |
| `rankine:charred_planks` | 炭化木板（参考译名） | 30 | 普通木材/木制构件 |
| `rankine:charred_pressure_plate` | 炭化木压力板（参考译名） | 1 | 普通木材/木制构件 |
| `rankine:charred_slab` | 炭化木台阶（参考译名） | 2 | 普通木材/木制构件 |
| `rankine:charred_stairs` | 炭化木楼梯（参考译名） | 29 | 普通木材/木制构件 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## FH 发布模板 · frostedheart/structures/relic/burned_research.nbt

源文件 `src/main/resources/data/frostedheart/structures/relic/burned_research.nbt`，尺寸 `[8, 11, 8]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `frostedheart:heat_pipe` | 输热管 | 9 | ★可能异常 |
| `frostedheart:package_block` | 废弃包裹 | 2 | 专用建筑块 |
| `frostedheart:wooden_box` | 废弃的木制板条箱 | 2 | 专用建筑块 |
| `minecraft:blackstone` | 黑石 | 19 | 石质/矿物建筑块 |
| `minecraft:cobblestone` | 圆石 | 6 | 石质/矿物建筑块 |
| `minecraft:cracked_stone_bricks` | 裂纹石砖 | 14 | 石质/矿物建筑块 |
| `minecraft:jigsaw` | 拼图方块 | 1 | 结构辅助方块 |
| `minecraft:mossy_stone_bricks` | 苔石砖 | 6 | 石质/矿物建筑块 |
| `minecraft:snow` | 雪 | 86 | 普通冰雪 |
| `minecraft:stone_bricks` | 石砖 | 38 | 石质/矿物建筑块 |
| `rankine:charred_log` | 炭化原木（参考译名） | 33 | 普通木材/木制构件 |
| `rankine:charred_planks` | 炭化木板（参考译名） | 38 | 普通木材/木制构件 |
| `rankine:charred_stairs` | 炭化木楼梯（参考译名） | 18 | 普通木材/木制构件 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## FH 发布模板 · frostedheart/structures/relic/burned_stable.nbt

源文件 `src/main/resources/data/frostedheart/structures/relic/burned_stable.nbt`，尺寸 `[8, 5, 8]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `rankine:loam` | 壤土（参考译名） | 8 | ★可能异常 |
| `minecraft:cobblestone` | 圆石 | 6 | 石质/矿物建筑块 |
| `minecraft:cracked_stone_bricks` | 裂纹石砖 | 9 | 石质/矿物建筑块 |
| `minecraft:ice` | 冰 | 3 | 普通冰雪 |
| `minecraft:jigsaw` | 拼图方块 | 4 | 结构辅助方块 |
| `minecraft:mossy_stone_bricks` | 苔石砖 | 12 | 石质/矿物建筑块 |
| `minecraft:packed_ice` | 浮冰 | 12 | 普通冰雪 |
| `minecraft:snow` | 雪 | 39 | 普通冰雪 |
| `minecraft:snow_block` | 雪块 | 5 | 普通冰雪 |
| `minecraft:stone_bricks` | 石砖 | 28 | 石质/矿物建筑块 |
| `rankine:charred_fence` | 炭化木栅栏（参考译名） | 22 | 普通木材/木制构件 |
| `rankine:charred_slab` | 炭化木台阶（参考译名） | 12 | 普通木材/木制构件 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## FH 发布模板 · frostedheart/structures/relic/burned_warehouse.nbt

源文件 `src/main/resources/data/frostedheart/structures/relic/burned_warehouse.nbt`，尺寸 `[7, 7, 11]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `frostedheart:package_block` | 废弃包裹 | 4 | 专用建筑块 |
| `frostedheart:wooden_box` | 废弃的木制板条箱 | 4 | 专用建筑块 |
| `minecraft:cobblestone` | 圆石 | 13 | 石质/矿物建筑块 |
| `minecraft:jigsaw` | 拼图方块 | 1 | 结构辅助方块 |
| `minecraft:mossy_cobblestone` | 苔石 | 13 | 石质/矿物建筑块 |
| `minecraft:snow` | 雪 | 69 | 普通冰雪 |
| `minecraft:stone` | 石头 | 51 | 石质/矿物建筑块 |
| `rankine:charred_log` | 炭化原木（参考译名） | 14 | 普通木材/木制构件 |
| `rankine:charred_planks` | 炭化木板（参考译名） | 11 | 普通木材/木制构件 |
| `rankine:charred_slab` | 炭化木台阶（参考译名） | 63 | 普通木材/木制构件 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## FH 发布模板 · frostedheart/structures/relic/destroyed_generator.nbt

源文件 `src/main/resources/data/frostedheart/structures/relic/destroyed_generator.nbt`，尺寸 `[8, 17, 11]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `create:fluid_pipe` | 流体管道 | 6 | ★可能异常 |
| `create:fluid_tank` | 流体储罐 | 20 | ★可能异常 |
| `create:hand_crank` | 手摇曲柄 | 1 | ★可能异常 |
| `create:mechanical_pump` | 动力泵 | 1 | ★可能异常 |
| `frostedheart:heat_pipe` | 输热管 | 13 | ★可能异常 |
| `immersiveengineering:metal_ladder_none` | 金属梯子 | 1 | ★可能异常 |
| `immersiveengineering:metal_ladder_steel` | 安全梯 | 5 | ★可能异常 |
| `immersiveengineering:sheetmetal_steel` | 钢板金属 | 2 | ★可能异常 |
| `immersiveengineering:stairs_steel_scaffolding_grate_top` | 格栅钢脚手架楼梯 | 2 | ★可能异常 |
| `immersiveengineering:steel_fence` | 钢栅栏 | 17 | ★可能异常 |
| `immersiveengineering:steel_post` | 钢杆 | 16 | ★可能异常 |
| `rankine:bronze_bars` | 青铜栏杆（参考译名） | 12 | ★可能异常 |
| `rankine:bronze_sheetmetal` | 青铜钣金块（参考译名） | 2 | ★可能异常 |
| `rankine:bronze_sheetmetal_slab` | 青铜钣金台阶（参考译名） | 3 | ★可能异常 |
| `rankine:bronze_trapdoor` | 青铜活板门（参考译名） | 5 | ★可能异常 |
| `rankine:steel_trapdoor` | 钢活板门（参考译名） | 7 | ★可能异常 |
| `frostedheart:broken_plate` | 破损的能量塔壁板 | 16 | 专用建筑块 |
| `frostedheart:makeshift_generator_broken` | 破损的能量塔核心 | 1 | 专用建筑块 |
| `minecraft:cobblestone` | 圆石 | 9 | 石质/矿物建筑块 |
| `minecraft:cracked_stone_bricks` | 裂纹石砖 | 14 | 石质/矿物建筑块 |
| `minecraft:infested_cobblestone` | 虫蚀圆石 | 4 | 石质/矿物建筑块 |
| `minecraft:infested_stone_bricks` | 虫蚀石砖 | 8 | 石质/矿物建筑块 |
| `minecraft:jigsaw` | 拼图方块 | 3 | 结构辅助方块 |
| `minecraft:mossy_cobblestone` | 苔石 | 1 | 石质/矿物建筑块 |
| `minecraft:mossy_stone_bricks` | 苔石砖 | 10 | 石质/矿物建筑块 |
| `minecraft:packed_ice` | 浮冰 | 1 | 普通冰雪 |
| `minecraft:snow` | 雪 | 48 | 普通冰雪 |
| `minecraft:snow_block` | 雪块 | 3 | 普通冰雪 |
| `minecraft:stone_brick_slab` | 石砖台阶 | 1 | 石质/矿物建筑块 |
| `minecraft:stone_brick_stairs` | 石砖楼梯 | 2 | 石质/矿物建筑块 |
| `minecraft:stone_bricks` | 石砖 | 33 | 石质/矿物建筑块 |
| `rankine:charred_fence` | 炭化木栅栏（参考译名） | 5 | 普通木材/木制构件 |
| `rankine:refractory_bricks_wall` | 耐火砖墙（参考译名） | 2 | 石质/矿物建筑块 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## FH 发布模板 · frostedheart/structures/relic/observatory.nbt

源文件 `src/main/resources/data/frostedheart/structures/relic/observatory.nbt`，尺寸 `[13, 15, 13]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `minecraft:black_stained_glass` | 黑色染色玻璃 | 10 | ★可能异常 |
| `create:cut_calcite_bricks` | 切制方解石砖块 | 170 | 石质/矿物建筑块 |
| `create:polished_cut_calcite` | 磨制切制方解石 | 416 | 石质/矿物建筑块 |
| `create:polished_cut_calcite_slab` | 磨制切制方解石台阶 | 11 | 石质/矿物建筑块 |
| `create:polished_cut_calcite_stairs` | 磨制切制方解石楼梯 | 3 | 石质/矿物建筑块 |
| `frostedheart:wooden_box` | 废弃的木制板条箱 | 13 | 专用建筑块 |
| `minecraft:polished_diorite` | 磨制闪长岩 | 32 | 石质/矿物建筑块 |
| `minecraft:spruce_fence` | 云杉木栅栏 | 1 | 普通木材/木制构件 |
| `minecraft:spruce_pressure_plate` | 云杉木压力板 | 1 | 普通木材/木制构件 |
| `minecraft:spruce_slab` | 云杉木台阶 | 2 | 普通木材/木制构件 |
| `minecraft:spruce_stairs` | 云杉木楼梯 | 2 | 普通木材/木制构件 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## FH 发布模板 · frostedheart/structures/relic/observatory_legacy.nbt

源文件 `src/main/resources/data/frostedheart/structures/relic/observatory_legacy.nbt`，尺寸 `[13, 15, 13]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `rankine:cvd_glass` | 化学气相沉积玻璃（参考译名） | 1 | ★可能异常 |
| `create:cut_calcite_bricks` | 切制方解石砖块 | 132 | 石质/矿物建筑块 |
| `create:cut_calcite_bricks_slab` | 切制方解石砖台阶（参考译名） | 2 | 石质/矿物建筑块 |
| `create:cut_calcite_bricks_stairs` | 切制方解石砖楼梯（参考译名） | 48 | 石质/矿物建筑块 |
| `create:polished_cut_calcite` | 磨制切制方解石 | 417 | 石质/矿物建筑块 |
| `create:polished_cut_calcite_slab` | 磨制切制方解石台阶 | 13 | 石质/矿物建筑块 |
| `create:polished_cut_calcite_stair` | 磨制切制方解石楼梯（参考译名） | 3 | 石质/矿物建筑块 |
| `create:polished_cut_calcite_stairs` | 磨制切制方解石楼梯 | 3 | 石质/矿物建筑块 |
| `minecraft:polished_diorite` | 磨制闪长岩 | 32 | 石质/矿物建筑块 |
| `minecraft:redstone_wall_torch` | 墙上的红石火把 | 1 | 石质/矿物建筑块 |
| `minecraft:spruce_fence` | 云杉木栅栏 | 1 | 普通木材/木制构件 |
| `minecraft:spruce_pressure_plate` | 云杉木压力板 | 1 | 普通木材/木制构件 |
| `minecraft:spruce_slab` | 云杉木台阶 | 2 | 普通木材/木制构件 |
| `minecraft:spruce_stairs` | 云杉木楼梯 | 2 | 普通木材/木制构件 |
| `stone_age:stone_chest` | 石箱 | 1 | 石质/矿物建筑块 |

### 容器与物品

- stone_age:stone_chest @ [10, 8, 7]：LootTable `the_winter_rescue:chests/observatory`

## FH 发布模板 · frostedheart/structures/relic/spacecraft.nbt

源文件 `src/main/resources/data/frostedheart/structures/relic/spacecraft.nbt`，尺寸 `[22, 7, 15]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `minecraft:black_stained_glass` | 黑色染色玻璃 | 9 | ★可能异常 |
| `minecraft:black_stained_glass_pane` | 黑色染色玻璃板 | 6 | ★可能异常 |
| `minecraft:gray_stained_glass` | 灰色染色玻璃 | 3 | ★可能异常 |
| `create:polished_cut_calcite` | 磨制切制方解石 | 66 | 石质/矿物建筑块 |
| `create:polished_cut_calcite_slab` | 磨制切制方解石台阶 | 174 | 石质/矿物建筑块 |
| `create:polished_cut_calcite_stairs` | 磨制切制方解石楼梯 | 71 | 石质/矿物建筑块 |
| `minecraft:polished_deepslate` | 磨制深板岩 | 71 | 石质/矿物建筑块 |
| `minecraft:polished_deepslate_slab` | 磨制深板岩台阶 | 122 | 石质/矿物建筑块 |
| `minecraft:polished_deepslate_stairs` | 磨制深板岩楼梯 | 22 | 石质/矿物建筑块 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## FH 发布模板 · frostedheart/structures/relic/spacecraft_legacy.nbt

源文件 `src/main/resources/data/frostedheart/structures/relic/spacecraft_legacy.nbt`，尺寸 `[22, 7, 15]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `chisel:laboratory/directionleft` | 实验室方块·向左标识（参考译名） | 1 | ★可能异常 |
| `chisel:laboratory/directionright` | 实验室方块·向右标识（参考译名） | 1 | ★可能异常 |
| `chisel:laboratory/infocon` | 实验室方块·信息面板（参考译名） | 2 | ★可能异常 |
| `chisel:laboratory/wallvents` | 实验室方块·墙面通风口（参考译名） | 1 | ★可能异常 |
| `engineersdecor:iron_bulb_light` | 铁制灯泡灯（参考译名） | 3 | ★可能异常 |
| `minecraft:black_stained_glass` | 黑色染色玻璃 | 9 | ★可能异常 |
| `minecraft:black_stained_glass_pane` | 黑色染色玻璃板 | 6 | ★可能异常 |
| `minecraft:gray_stained_glass` | 灰色染色玻璃 | 3 | ★可能异常 |
| `create:polished_cut_calcite` | 磨制切制方解石 | 73 | 石质/矿物建筑块 |
| `create:polished_cut_calcite_slab` | 磨制切制方解石台阶 | 176 | 石质/矿物建筑块 |
| `create:polished_cut_calcite_stairs` | 磨制切制方解石楼梯 | 71 | 石质/矿物建筑块 |
| `minecraft:polished_deepslate` | 磨制深板岩 | 74 | 石质/矿物建筑块 |
| `minecraft:polished_deepslate_slab` | 磨制深板岩台阶 | 123 | 石质/矿物建筑块 |
| `minecraft:polished_deepslate_stairs` | 磨制深板岩楼梯 | 22 | 石质/矿物建筑块 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## FH 发布模板 · frostedheart/structures/relic/wireless_power_relay_station.nbt

源文件 `src/main/resources/data/frostedheart/structures/relic/wireless_power_relay_station.nbt`，尺寸 `[22, 43, 28]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `caupona:iron_frying_pan` | 铁制煎锅 | 1 | ★可能异常 |
| `comforts:hammock_orange` | 橙色吊床布 | 2 | ★可能异常 |
| `comforts:rope_and_nail` | 绳与钉 | 2 | ★可能异常 |
| `create:clipboard` | 剪贴板 | 1 | ★可能异常 |
| `create:copycat_panel` | 伪装板 | 43 | ★可能异常 |
| `create:cut_veridium` | 切制辉绿岩 | 8 | ★可能异常 |
| `create:industrial_iron_block` | 工业铁块 | 8 | ★可能异常 |
| `create:metal_girder` | 金属梁 | 116 | ★可能异常 |
| `create:ornate_iron_window` | 华丽铁窗户 | 12 | ★可能异常 |
| `create:polished_cut_veridium` | 磨制切制辉绿岩 | 34 | ★可能异常 |
| `frostedheart:copper_sludge` | 铜泥浆 | 7 | ★可能异常 |
| `frostedheart:heavily_rusted_sheetmetal` | 严重锈蚀金属板 | 73 | ★可能异常 |
| `frostedheart:iron_sludge` | 铁泥浆 | 21 | ★可能异常 |
| `frostedheart:relic_chest` | 遗迹箱 | 1 | ★可能异常 |
| `frostedheart:rusted_sheetmetal` | 锈蚀金属板 | 87 | ★可能异常 |
| `handcrafted:kitchen_hood_pipe` | 油烟机管道 | 2 | ★可能异常 |
| `immersiveengineering:capacitor_hv` | 高压蓄电池 | 2 | ★可能异常 |
| `immersiveengineering:coil_hv` | 高压线圈 | 4 | ★可能异常 |
| `immersiveengineering:coil_lv` | 铜线圈 | 8 | ★可能异常 |
| `immersiveengineering:concrete_leaded` | 镀铅混凝土 | 11 | ★可能异常 |
| `immersiveengineering:connector_hv` | 高压接线器 | 1 | ★可能异常 |
| `immersiveengineering:current_transformer` | 电流互感器 | 2 | ★可能异常 |
| `immersiveengineering:electromagnet` | 电磁铁 | 1 | ★可能异常 |
| `immersiveengineering:generator` | 发电机方块 | 1 | ★可能异常 |
| `immersiveengineering:light_engineering` | 轻型工程块 | 4 | ★可能异常 |
| `immersiveengineering:radiator` | 散热器方块 | 2 | ★可能异常 |
| `immersiveengineering:rs_engineering` | 红石工程块 | 1 | ★可能异常 |
| `immersiveengineering:slab_sheetmetal_colored_brown` | 棕色板金属台阶 | 20 | ★可能异常 |
| `immersiveengineering:slab_sheetmetal_steel` | 钢板金属台阶 | 273 | ★可能异常 |
| `immersiveengineering:stairs_steel_scaffolding_grate_top` | 格栅钢脚手架楼梯 | 43 | ★可能异常 |
| `immersiveengineering:steel_fence` | 钢栅栏 | 10 | ★可能异常 |
| `immersiveengineering:steel_post` | 钢杆 | 4 | ★可能异常 |
| `immersiveengineering:steel_slope` | 钢结构臂 | 50 | ★可能异常 |
| `immersiveengineering:steel_wallmount` | 钢壁挂支架 | 4 | ★可能异常 |
| `immersiveengineering:transformer_hv` | 高压变压器 | 3 | ★可能异常 |
| `minecraft:barrel` | 木桶 | 2 | ★可能异常 |
| `minecraft:iron_door` | 铁门 | 2 | ★可能异常 |
| `minecraft:lantern` | 灯笼 | 1 | ★可能异常 |
| `minecraft:lightning_rod` | 避雷针 | 1 | ★可能异常 |
| `minecraft:skeleton_skull` | 骷髅头颅 | 1 | ★可能异常 |
| `minecraft:smoker` | 烟熏炉 | 1 | ★可能异常 |
| `supplementaries:wind_vane` | 风向标 | 1 | ★可能异常 |
| `create:andesite_bars` | 安山栏杆 | 40 | 石质/矿物建筑块 |
| `create:cut_andesite` | 切制安山岩 | 249 | 石质/矿物建筑块 |
| `create:small_andesite_brick_wall` | 安山岩小砖块墙 | 6 | 石质/矿物建筑块 |
| `create:small_andesite_bricks` | 安山岩小砖块 | 9 | 石质/矿物建筑块 |
| `frostedheart:bone_block` | 骨堆 | 1 | 专用建筑块 |
| `frostedheart:chassis` | 机箱 | 18 | 专用建筑块 |
| `frostedheart:package_block` | 废弃包裹 | 3 | 专用建筑块 |
| `frostedheart:ruined_machine_buttons` | Ruined Machine Buttons | 1 | 专用建筑块 |
| `frostedheart:ruined_machine_general` | Ruined Machine General | 2 | 专用建筑块 |
| `frostedheart:ruined_machine_general_screen` | Ruined Machine General Screen | 2 | 专用建筑块 |
| `frostedheart:ruined_machine_general_screen_cracked` | Ruined Machine General Screen Cracked | 3 | 专用建筑块 |
| `frostedheart:ruined_machine_screen` | Ruined Machine Screen | 1 | 专用建筑块 |
| `frostedheart:ruined_machine_switch` | Ruined Machine Switch | 1 | 专用建筑块 |
| `frostedheart:wooden_box` | 废弃的木制板条箱 | 14 | 专用建筑块 |
| `immersiveengineering:concrete` | 混凝土 | 26 | 石质/矿物建筑块 |
| `immersiveengineering:concrete_tile` | 混凝土瓦 | 18 | 石质/矿物建筑块 |
| `immersiveengineering:connector_redstone` | 红石接线器 | 1 | 石质/矿物建筑块 |
| `immersiveengineering:redstone_breaker` | 红石控制断路刀闸 | 1 | 石质/矿物建筑块 |
| `immersiveengineering:stairs_concrete` | 混凝土楼梯 | 12 | 石质/矿物建筑块 |
| `immersiveengineering:stairs_concrete_tile` | 混凝土瓦楼梯 | 6 | 石质/矿物建筑块 |
| `immersiveengineering:treated_wood_packaged` | 防腐木板 | 48 | 普通木材/木制构件 |
| `minecraft:andesite` | 安山岩 | 588 | 石质/矿物建筑块 |
| `minecraft:grindstone` | 砂轮 | 1 | 石质/矿物建筑块 |
| `minecraft:polished_andesite` | 磨制安山岩 | 208 | 石质/矿物建筑块 |
| `minecraft:polished_andesite_slab` | 磨制安山岩台阶 | 2 | 石质/矿物建筑块 |
| `minecraft:polished_andesite_stairs` | 磨制安山岩楼梯 | 14 | 石质/矿物建筑块 |
| `minecraft:snow` | 雪 | 100 | 普通冰雪 |

### 方块（palette 2）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `caupona:iron_frying_pan` | 铁制煎锅 | 1 | ★可能异常 |
| `comforts:hammock_orange` | 橙色吊床布 | 2 | ★可能异常 |
| `comforts:rope_and_nail` | 绳与钉 | 2 | ★可能异常 |
| `create:clipboard` | 剪贴板 | 1 | ★可能异常 |
| `create:copycat_panel` | 伪装板 | 43 | ★可能异常 |
| `create:cut_veridium` | 切制辉绿岩 | 8 | ★可能异常 |
| `create:industrial_iron_block` | 工业铁块 | 8 | ★可能异常 |
| `create:metal_girder` | 金属梁 | 116 | ★可能异常 |
| `create:ornate_iron_window` | 华丽铁窗户 | 12 | ★可能异常 |
| `create:polished_cut_veridium` | 磨制切制辉绿岩 | 34 | ★可能异常 |
| `frostedheart:copper_sludge` | 铜泥浆 | 7 | ★可能异常 |
| `frostedheart:heavily_rusted_sheetmetal` | 严重锈蚀金属板 | 87 | ★可能异常 |
| `frostedheart:iron_sludge` | 铁泥浆 | 21 | ★可能异常 |
| `frostedheart:relic_chest` | 遗迹箱 | 1 | ★可能异常 |
| `frostedheart:rusted_sheetmetal` | 锈蚀金属板 | 73 | ★可能异常 |
| `handcrafted:kitchen_hood_pipe` | 油烟机管道 | 2 | ★可能异常 |
| `immersiveengineering:capacitor_hv` | 高压蓄电池 | 2 | ★可能异常 |
| `immersiveengineering:coil_hv` | 高压线圈 | 4 | ★可能异常 |
| `immersiveengineering:coil_lv` | 铜线圈 | 8 | ★可能异常 |
| `immersiveengineering:concrete_leaded` | 镀铅混凝土 | 11 | ★可能异常 |
| `immersiveengineering:connector_hv` | 高压接线器 | 1 | ★可能异常 |
| `immersiveengineering:current_transformer` | 电流互感器 | 2 | ★可能异常 |
| `immersiveengineering:electromagnet` | 电磁铁 | 1 | ★可能异常 |
| `immersiveengineering:generator` | 发电机方块 | 1 | ★可能异常 |
| `immersiveengineering:light_engineering` | 轻型工程块 | 4 | ★可能异常 |
| `immersiveengineering:radiator` | 散热器方块 | 2 | ★可能异常 |
| `immersiveengineering:rs_engineering` | 红石工程块 | 1 | ★可能异常 |
| `immersiveengineering:slab_sheetmetal_colored_brown` | 棕色板金属台阶 | 20 | ★可能异常 |
| `immersiveengineering:slab_sheetmetal_steel` | 钢板金属台阶 | 273 | ★可能异常 |
| `immersiveengineering:stairs_steel_scaffolding_grate_top` | 格栅钢脚手架楼梯 | 43 | ★可能异常 |
| `immersiveengineering:steel_fence` | 钢栅栏 | 10 | ★可能异常 |
| `immersiveengineering:steel_post` | 钢杆 | 4 | ★可能异常 |
| `immersiveengineering:steel_slope` | 钢结构臂 | 50 | ★可能异常 |
| `immersiveengineering:steel_wallmount` | 钢壁挂支架 | 4 | ★可能异常 |
| `immersiveengineering:transformer_hv` | 高压变压器 | 3 | ★可能异常 |
| `minecraft:barrel` | 木桶 | 2 | ★可能异常 |
| `minecraft:iron_door` | 铁门 | 2 | ★可能异常 |
| `minecraft:lantern` | 灯笼 | 1 | ★可能异常 |
| `minecraft:lightning_rod` | 避雷针 | 1 | ★可能异常 |
| `minecraft:skeleton_skull` | 骷髅头颅 | 1 | ★可能异常 |
| `minecraft:smoker` | 烟熏炉 | 1 | ★可能异常 |
| `supplementaries:wind_vane` | 风向标 | 1 | ★可能异常 |
| `create:andesite_bars` | 安山栏杆 | 40 | 石质/矿物建筑块 |
| `create:cut_andesite` | 切制安山岩 | 249 | 石质/矿物建筑块 |
| `create:small_andesite_brick_wall` | 安山岩小砖块墙 | 6 | 石质/矿物建筑块 |
| `create:small_andesite_bricks` | 安山岩小砖块 | 9 | 石质/矿物建筑块 |
| `frostedheart:bone_block` | 骨堆 | 1 | 专用建筑块 |
| `frostedheart:chassis` | 机箱 | 18 | 专用建筑块 |
| `frostedheart:package_block` | 废弃包裹 | 3 | 专用建筑块 |
| `frostedheart:ruined_machine_buttons` | Ruined Machine Buttons | 1 | 专用建筑块 |
| `frostedheart:ruined_machine_general` | Ruined Machine General | 2 | 专用建筑块 |
| `frostedheart:ruined_machine_general_screen` | Ruined Machine General Screen | 2 | 专用建筑块 |
| `frostedheart:ruined_machine_general_screen_cracked` | Ruined Machine General Screen Cracked | 3 | 专用建筑块 |
| `frostedheart:ruined_machine_screen` | Ruined Machine Screen | 1 | 专用建筑块 |
| `frostedheart:ruined_machine_switch` | Ruined Machine Switch | 1 | 专用建筑块 |
| `frostedheart:wooden_box` | 废弃的木制板条箱 | 14 | 专用建筑块 |
| `immersiveengineering:concrete` | 混凝土 | 26 | 石质/矿物建筑块 |
| `immersiveengineering:concrete_tile` | 混凝土瓦 | 18 | 石质/矿物建筑块 |
| `immersiveengineering:connector_redstone` | 红石接线器 | 1 | 石质/矿物建筑块 |
| `immersiveengineering:redstone_breaker` | 红石控制断路刀闸 | 1 | 石质/矿物建筑块 |
| `immersiveengineering:stairs_concrete` | 混凝土楼梯 | 12 | 石质/矿物建筑块 |
| `immersiveengineering:stairs_concrete_tile` | 混凝土瓦楼梯 | 6 | 石质/矿物建筑块 |
| `immersiveengineering:treated_wood_packaged` | 防腐木板 | 48 | 普通木材/木制构件 |
| `minecraft:andesite` | 安山岩 | 588 | 石质/矿物建筑块 |
| `minecraft:grindstone` | 砂轮 | 1 | 石质/矿物建筑块 |
| `minecraft:polished_andesite` | 磨制安山岩 | 208 | 石质/矿物建筑块 |
| `minecraft:polished_andesite_slab` | 磨制安山岩台阶 | 2 | 石质/矿物建筑块 |
| `minecraft:polished_andesite_stairs` | 磨制安山岩楼梯 | 14 | 石质/矿物建筑块 |
| `minecraft:snow` | 雪 | 100 | 普通冰雪 |

### 容器与物品

- minecraft:barrel @ [10, 8, 15]：模板未存物品或 LootTable。
- minecraft:barrel @ [10, 8, 16]：模板未存物品或 LootTable。
- frostedheart:relic_chest @ [12, 8, 5]：模板未存物品或 LootTable。
- create:clipboard @ [15, 8, 6]/Item：`create:clipboard` × 1；NBT `{"Count": 1, "id": "create:clipboard"}`
- minecraft:smoker @ [17, 8, 14]：模板未存物品或 LootTable。
- create:copycat_panel @ [7, 9, 20]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- caupona:iron_frying_pan @ [17, 9, 14]/sout：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- create:copycat_panel @ [20, 9, 20]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [7, 10, 19]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [20, 10, 19]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [6, 11, 12]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [6, 11, 13]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [6, 11, 14]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [6, 11, 15]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [6, 11, 16]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [6, 11, 17]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [6, 11, 18]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [7, 11, 4]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [7, 11, 5]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [7, 11, 6]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [7, 11, 7]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [7, 11, 8]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [7, 11, 9]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [7, 11, 10]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [7, 11, 11]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [8, 11, 3]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [9, 11, 2]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [10, 11, 1]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [11, 11, 0]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [12, 11, 0]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [13, 11, 0]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [14, 11, 0]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [15, 11, 0]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [16, 11, 0]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [17, 11, 1]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [18, 11, 2]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [19, 11, 3]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [20, 11, 4]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [20, 11, 6]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [20, 11, 7]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [20, 11, 10]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [20, 11, 11]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [21, 11, 12]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [21, 11, 13]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [21, 11, 14]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [21, 11, 15]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [21, 11, 16]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [21, 11, 17]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`
- create:copycat_panel @ [21, 11, 18]/Item：`create:andesite_bars` × 1；NBT `{"Count": 1, "id": "create:andesite_bars"}`

## FH generated 参考模板 · minecraft/structures/town/house.nbt

源文件 `generated/minecraft/structures/town/house.nbt`，尺寸 `[6, 5, 5]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `frostedheart:house` | 城镇住宅 | 1 | ★可能异常 |
| `minecraft:white_bed` | 白色床 | 2 | ★可能异常 |
| `minecraft:oak_door` | 橡木门 | 2 | 普通木材/木制构件 |
| `minecraft:stone_bricks` | 石砖 | 111 | 石质/矿物建筑块 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## FH generated 参考模板 · minecraft/structures/town/hunting_base.nbt

源文件 `generated/minecraft/structures/town/hunting_base.nbt`，尺寸 `[5, 4, 5]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `frostedheart:hunting_base` | 猎人之家 | 1 | ★可能异常 |
| `minecraft:oak_door` | 橡木门 | 2 | 普通木材/木制构件 |
| `minecraft:stone_bricks` | 石砖 | 79 | 石质/矿物建筑块 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## FH generated 参考模板 · minecraft/structures/town/mine_base.nbt

源文件 `generated/minecraft/structures/town/mine_base.nbt`，尺寸 `[5, 4, 5]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `frostedheart:mine_base` | 矿工之家 | 1 | ★可能异常 |
| `minecraft:oak_door` | 橡木门 | 2 | 普通木材/木制构件 |
| `minecraft:stone_bricks` | 石砖 | 79 | 石质/矿物建筑块 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## FH generated 参考模板 · minecraft/structures/town/warehouse.nbt

源文件 `generated/minecraft/structures/town/warehouse.nbt`，尺寸 `[5, 4, 5]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `frostedheart:warehouse` | 仓库 | 1 | ★可能异常 |
| `minecraft:oak_door` | 橡木门 | 2 | 普通木材/木制构件 |
| `minecraft:stone_bricks` | 石砖 | 79 | 石质/矿物建筑块 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## 整合包模板 · minecraft/structures/igloo/bottom.nbt

源文件 `kubejs/data/minecraft/structures/igloo/bottom.nbt`，尺寸 `[7, 6, 9]`，实体数 2。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `minecraft:cauldron` | 炼药锅 | 1 | ★可能异常 |
| `minecraft:chest` | 箱子 | 1 | ★可能异常 |
| `minecraft:cobweb` | 蜘蛛网 | 1 | ★可能异常 |
| `minecraft:iron_bars` | 铁栏杆 | 4 | ★可能异常 |
| `minecraft:ladder` | 梯子 | 4 | ★可能异常 |
| `minecraft:red_carpet` | 红色地毯 | 2 | ★可能异常 |
| `minecraft:structure_block` | 结构方块 | 1 | ★可能异常 |
| `minecraft:wall_torch` | 墙上的火把 | 3 | ★可能异常 |
| `minecraft:chiseled_stone_bricks` | 雕纹石砖 | 7 | 石质/矿物建筑块 |
| `minecraft:cracked_stone_bricks` | 裂纹石砖 | 8 | 石质/矿物建筑块 |
| `minecraft:infested_chiseled_stone_bricks` | 虫蚀雕纹石砖 | 2 | 石质/矿物建筑块 |
| `minecraft:infested_mossy_stone_bricks` | 虫蚀苔石砖 | 1 | 石质/矿物建筑块 |
| `minecraft:infested_stone_bricks` | 虫蚀石砖 | 6 | 石质/矿物建筑块 |
| `minecraft:mossy_stone_bricks` | 苔石砖 | 17 | 石质/矿物建筑块 |
| `minecraft:oak_wall_sign` | 墙上的橡木告示牌 | 1 | 普通木材/木制构件 |
| `minecraft:polished_andesite` | 磨制安山岩 | 1 | 石质/矿物建筑块 |
| `minecraft:potted_cactus` | 仙人掌盆栽 | 1 | 普通植物 |
| `minecraft:spruce_slab` | 云杉木台阶 | 1 | 普通木材/木制构件 |
| `minecraft:spruce_stairs` | 云杉木楼梯 | 2 | 普通木材/木制构件 |
| `minecraft:stone` | 石头 | 11 | 石质/矿物建筑块 |
| `minecraft:stone_bricks` | 石砖 | 104 | 石质/矿物建筑块 |

### 容器与物品

- minecraft:chest @ [1, 1, 6]：模板未存物品或 LootTable。
- minecraft:air @ [5, 2, 6]/Items/0：`minecraft:splash_potion` × 1；NBT `{"Count": 1, "Slot": 1, "id": "minecraft:splash_potion", "tag": {"Potion": "minecraft:weakness"}}`
- 实体/0/nbt/Offers/Recipes/0/buy：`minecraft:rotten_flesh` × 36；NBT `{"Count": 36, "id": "minecraft:rotten_flesh"}`
- 实体/0/nbt/Offers/Recipes/0/sell：`minecraft:emerald` × 1；NBT `{"Count": 1, "id": "minecraft:emerald"}`
- 实体/0/nbt/Offers/Recipes/1/buy：`minecraft:gold_ingot` × 9；NBT `{"Count": 9, "id": "minecraft:gold_ingot"}`
- 实体/0/nbt/Offers/Recipes/1/sell：`minecraft:emerald` × 1；NBT `{"Count": 1, "id": "minecraft:emerald"}`

## 整合包模板 · minecraft/structures/igloo/top.nbt

源文件 `kubejs/data/minecraft/structures/igloo/top.nbt`，尺寸 `[7, 5, 8]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `minecraft:light_gray_carpet` | 淡灰色地毯 | 3 | ★可能异常 |
| `minecraft:red_bed` | 红色床 | 2 | ★可能异常 |
| `minecraft:white_carpet` | 白色地毯 | 9 | ★可能异常 |
| `minecraft:ice` | 冰 | 2 | 普通冰雪 |
| `minecraft:oak_trapdoor` | 橡木活板门 | 1 | 普通木材/木制构件 |
| `minecraft:redstone_torch` | 红石火把 | 1 | 石质/矿物建筑块 |
| `minecraft:snow_block` | 雪块 | 94 | 普通冰雪 |

### 容器与物品

- minecraft:air @ [1, 1, 3]：模板未存物品或 LootTable。

## 整合包模板 · minecraft/structures/pillager_outpost/feature_tent1.nbt

源文件 `kubejs/data/minecraft/structures/pillager_outpost/feature_tent1.nbt`，尺寸 `[6, 4, 7]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `minecraft:white_wool` | 白色羊毛 | 20 | ★可能异常 |
| `minecraft:dark_oak_fence` | 深色橡木栅栏 | 10 | 普通木材/木制构件 |
| `minecraft:jigsaw` | 拼图方块 | 4 | 结构辅助方块 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## 整合包模板 · the_winter_rescue/structures/lighthouse/lighthouse_abd_l.nbt

源文件 `kubejs/data/the_winter_rescue/structures/lighthouse/lighthouse_abd_l.nbt`，尺寸 `[21, 28, 21]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `frostedheart:heavily_rusted_sheetmetal` | 严重锈蚀金属板 | 224 | ★可能异常 |
| `frostedheart:rusted_sheetmetal` | 锈蚀金属板 | 203 | ★可能异常 |
| `immersiveengineering:slab_sheetmetal_colored_black` | 黑色板金属台阶 | 74 | ★可能异常 |
| `immersiveengineering:slab_sheetmetal_colored_brown` | 棕色板金属台阶 | 20 | ★可能异常 |
| `minecraft:barrel` | 木桶 | 1 | ★可能异常 |
| `minecraft:bookshelf` | 书架 | 4 | ★可能异常 |
| `minecraft:chest` | 箱子 | 6 | ★可能异常 |
| `minecraft:cobweb` | 蜘蛛网 | 27 | ★可能异常 |
| `minecraft:lever` | 拉杆 | 1 | ★可能异常 |
| `minecraft:white_bed` | 白色床 | 10 | ★可能异常 |
| `supplementaries:blackboard` | 黑板 | 13 | ★可能异常 |
| `supplementaries:globe` | 地球仪 | 1 | ★可能异常 |
| `create:cut_granite_brick_stairs` | 切制花岗岩砖块楼梯 | 4 | 石质/矿物建筑块 |
| `create:polished_cut_dripstone` | 磨制切制滴水石块 | 51 | 石质/矿物建筑块 |
| `create:polished_cut_granite` | 磨制切制花岗岩 | 289 | 石质/矿物建筑块 |
| `frostedheart:package_block` | 废弃包裹 | 9 | 专用建筑块 |
| `frostedheart:small_garage` | 小型杂物堆 | 10 | 专用建筑块 |
| `frostedheart:wooden_box` | 废弃的木制板条箱 | 8 | 专用建筑块 |
| `minecraft:flower_pot` | 花盆 | 1 | 普通植物 |
| `minecraft:quartz_bricks` | 石英砖 | 1377 | 石质/矿物建筑块 |
| `minecraft:quartz_slab` | 石英台阶 | 1 | 石质/矿物建筑块 |
| `minecraft:quartz_stairs` | 石英楼梯 | 43 | 石质/矿物建筑块 |
| `minecraft:smooth_quartz` | 平滑石英块 | 92 | 石质/矿物建筑块 |
| `minecraft:snow` | 雪 | 284 | 普通冰雪 |
| `minecraft:spruce_fence` | 云杉木栅栏 | 1 | 普通木材/木制构件 |
| `minecraft:spruce_pressure_plate` | 云杉木压力板 | 1 | 普通木材/木制构件 |
| `supplementaries:flower_box` | 花箱 | 5 | 普通植物 |

### 方块（palette 2）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `frostedheart:heavily_rusted_sheetmetal` | 严重锈蚀金属板 | 203 | ★可能异常 |
| `frostedheart:rusted_sheetmetal` | 锈蚀金属板 | 224 | ★可能异常 |
| `immersiveengineering:slab_sheetmetal_colored_black` | 黑色板金属台阶 | 74 | ★可能异常 |
| `immersiveengineering:slab_sheetmetal_colored_brown` | 棕色板金属台阶 | 20 | ★可能异常 |
| `minecraft:barrel` | 木桶 | 1 | ★可能异常 |
| `minecraft:bookshelf` | 书架 | 4 | ★可能异常 |
| `minecraft:chest` | 箱子 | 6 | ★可能异常 |
| `minecraft:cobweb` | 蜘蛛网 | 27 | ★可能异常 |
| `minecraft:lever` | 拉杆 | 1 | ★可能异常 |
| `minecraft:white_bed` | 白色床 | 10 | ★可能异常 |
| `supplementaries:blackboard` | 黑板 | 13 | ★可能异常 |
| `supplementaries:globe` | 地球仪 | 1 | ★可能异常 |
| `create:cut_granite_brick_stairs` | 切制花岗岩砖块楼梯 | 4 | 石质/矿物建筑块 |
| `create:polished_cut_dripstone` | 磨制切制滴水石块 | 51 | 石质/矿物建筑块 |
| `create:polished_cut_granite` | 磨制切制花岗岩 | 289 | 石质/矿物建筑块 |
| `frostedheart:package_block` | 废弃包裹 | 9 | 专用建筑块 |
| `frostedheart:small_garage` | 小型杂物堆 | 10 | 专用建筑块 |
| `frostedheart:wooden_box` | 废弃的木制板条箱 | 8 | 专用建筑块 |
| `minecraft:flower_pot` | 花盆 | 1 | 普通植物 |
| `minecraft:quartz_bricks` | 石英砖 | 1377 | 石质/矿物建筑块 |
| `minecraft:quartz_slab` | 石英台阶 | 1 | 石质/矿物建筑块 |
| `minecraft:quartz_stairs` | 石英楼梯 | 43 | 石质/矿物建筑块 |
| `minecraft:smooth_quartz` | 平滑石英块 | 92 | 石质/矿物建筑块 |
| `minecraft:snow` | 雪 | 284 | 普通冰雪 |
| `minecraft:spruce_fence` | 云杉木栅栏 | 1 | 普通木材/木制构件 |
| `minecraft:spruce_pressure_plate` | 云杉木压力板 | 1 | 普通木材/木制构件 |
| `supplementaries:flower_box` | 花箱 | 5 | 普通植物 |

### 容器与物品

- supplementaries:flower_box @ [3, 1, 7]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 1, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [3, 1, 7]/Items/1：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 2, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [3, 1, 9]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [3, 1, 9]/Items/1：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 1, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [3, 1, 10]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [3, 1, 10]/Items/1：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 2, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 12]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 12]/Items/1：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 1, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 12]/Items/2：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 2, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 13]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 13]/Items/1：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 1, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 13]/Items/2：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 2, "id": "minecraft:red_mushroom"}`
- minecraft:barrel @ [7, 5, 3]：LootTable `the_winter_rescue:chests/lighthouse`
- minecraft:chest @ [13, 9, 3]：LootTable `the_winter_rescue:chests/lighthouse`
- minecraft:chest @ [13, 13, 17]：LootTable `the_winter_rescue:chests/lighthouse`
- minecraft:chest @ [14, 13, 9]：LootTable `the_winter_rescue:chests/lighthouse`
- minecraft:chest @ [14, 13, 10]：LootTable `the_winter_rescue:chests/misc_snow`
- minecraft:chest @ [13, 17, 17]：LootTable `the_winter_rescue:chests/lighthouse`
- minecraft:chest @ [16, 22, 14]：LootTable `the_winter_rescue:chests/lighthouse`

## 整合包模板 · the_winter_rescue/structures/lighthouse/lighthouse_abd_m.nbt

源文件 `kubejs/data/the_winter_rescue/structures/lighthouse/lighthouse_abd_m.nbt`，尺寸 `[21, 17, 21]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `frostedheart:heavily_rusted_sheetmetal` | 严重锈蚀金属板 | 111 | ★可能异常 |
| `frostedheart:rusted_sheetmetal` | 锈蚀金属板 | 135 | ★可能异常 |
| `immersiveengineering:slab_sheetmetal_colored_black` | 黑色板金属台阶 | 64 | ★可能异常 |
| `immersiveengineering:slab_sheetmetal_colored_brown` | 棕色板金属台阶 | 22 | ★可能异常 |
| `minecraft:barrel` | 木桶 | 1 | ★可能异常 |
| `minecraft:chest` | 箱子 | 1 | ★可能异常 |
| `minecraft:cobweb` | 蜘蛛网 | 15 | ★可能异常 |
| `supplementaries:blackboard` | 黑板 | 5 | ★可能异常 |
| `create:cut_granite_brick_stairs` | 切制花岗岩砖块楼梯 | 2 | 石质/矿物建筑块 |
| `create:polished_cut_dripstone` | 磨制切制滴水石块 | 30 | 石质/矿物建筑块 |
| `create:polished_cut_granite` | 磨制切制花岗岩 | 137 | 石质/矿物建筑块 |
| `frostedheart:package_block` | 废弃包裹 | 5 | 专用建筑块 |
| `frostedheart:small_garage` | 小型杂物堆 | 5 | 专用建筑块 |
| `frostedheart:wooden_box` | 废弃的木制板条箱 | 9 | 专用建筑块 |
| `minecraft:quartz_bricks` | 石英砖 | 609 | 石质/矿物建筑块 |
| `minecraft:quartz_slab` | 石英台阶 | 1 | 石质/矿物建筑块 |
| `minecraft:quartz_stairs` | 石英楼梯 | 18 | 石质/矿物建筑块 |
| `minecraft:smooth_quartz` | 平滑石英块 | 72 | 石质/矿物建筑块 |
| `minecraft:snow` | 雪 | 272 | 普通冰雪 |
| `supplementaries:flower_box` | 花箱 | 4 | 普通植物 |

### 方块（palette 2）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `frostedheart:heavily_rusted_sheetmetal` | 严重锈蚀金属板 | 135 | ★可能异常 |
| `frostedheart:rusted_sheetmetal` | 锈蚀金属板 | 111 | ★可能异常 |
| `immersiveengineering:slab_sheetmetal_colored_black` | 黑色板金属台阶 | 64 | ★可能异常 |
| `immersiveengineering:slab_sheetmetal_colored_brown` | 棕色板金属台阶 | 22 | ★可能异常 |
| `minecraft:barrel` | 木桶 | 1 | ★可能异常 |
| `minecraft:chest` | 箱子 | 1 | ★可能异常 |
| `minecraft:cobweb` | 蜘蛛网 | 15 | ★可能异常 |
| `supplementaries:blackboard` | 黑板 | 5 | ★可能异常 |
| `create:cut_granite_brick_stairs` | 切制花岗岩砖块楼梯 | 2 | 石质/矿物建筑块 |
| `create:polished_cut_dripstone` | 磨制切制滴水石块 | 30 | 石质/矿物建筑块 |
| `create:polished_cut_granite` | 磨制切制花岗岩 | 137 | 石质/矿物建筑块 |
| `frostedheart:package_block` | 废弃包裹 | 5 | 专用建筑块 |
| `frostedheart:small_garage` | 小型杂物堆 | 5 | 专用建筑块 |
| `frostedheart:wooden_box` | 废弃的木制板条箱 | 9 | 专用建筑块 |
| `minecraft:quartz_bricks` | 石英砖 | 609 | 石质/矿物建筑块 |
| `minecraft:quartz_slab` | 石英台阶 | 1 | 石质/矿物建筑块 |
| `minecraft:quartz_stairs` | 石英楼梯 | 18 | 石质/矿物建筑块 |
| `minecraft:smooth_quartz` | 平滑石英块 | 72 | 石质/矿物建筑块 |
| `minecraft:snow` | 雪 | 272 | 普通冰雪 |
| `supplementaries:flower_box` | 花箱 | 4 | 普通植物 |

### 容器与物品

- supplementaries:flower_box @ [3, 1, 8]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [3, 1, 8]/Items/1：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 2, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [3, 1, 9]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [3, 1, 9]/Items/1：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 1, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [3, 1, 10]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [3, 1, 10]/Items/1：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 2, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 10]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 10]/Items/1：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 1, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 10]/Items/2：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 2, "id": "minecraft:red_mushroom"}`
- minecraft:barrel @ [7, 5, 3]：LootTable `the_winter_rescue:chests/lighthouse`
- minecraft:chest @ [13, 9, 3]：LootTable `the_winter_rescue:chests/lighthouse`

## 整合包模板 · the_winter_rescue/structures/lighthouse/lighthouse_l.nbt

源文件 `kubejs/data/the_winter_rescue/structures/lighthouse/lighthouse_l.nbt`，尺寸 `[21, 39, 21]`，实体数 9。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `frostedheart:incubator` | 培养箱 | 2 | ★可能异常 |
| `frostedheart:whale_block` | 鲸鱼肉 | 11 | ★可能异常 |
| `immersiveengineering:sheetmetal_colored_black` | 黑色板金属 | 860 | ★可能异常 |
| `immersiveengineering:slab_sheetmetal_colored_black` | 黑色板金属台阶 | 152 | ★可能异常 |
| `minecraft:barrel` | 木桶 | 3 | ★可能异常 |
| `minecraft:bookshelf` | 书架 | 18 | ★可能异常 |
| `minecraft:chest` | 箱子 | 13 | ★可能异常 |
| `minecraft:crafting_table` | 工作台 | 2 | ★可能异常 |
| `minecraft:glass` | 玻璃 | 12 | ★可能异常 |
| `minecraft:jukebox` | 唱片机 | 2 | ★可能异常 |
| `minecraft:ladder` | 梯子 | 8 | ★可能异常 |
| `minecraft:lantern` | 灯笼 | 62 | ★可能异常 |
| `minecraft:lever` | 拉杆 | 8 | ★可能异常 |
| `minecraft:sea_lantern` | 海晶灯 | 1 | ★可能异常 |
| `minecraft:tinted_glass` | 遮光玻璃 | 41 | ★可能异常 |
| `minecraft:torch` | 火把 | 12 | ★可能异常 |
| `minecraft:wall_torch` | 墙上的火把 | 24 | ★可能异常 |
| `minecraft:white_bed` | 白色床 | 20 | ★可能异常 |
| `snowyspirit:snow_globe` | 雪景球（参考译名） | 3 | ★可能异常 |
| `supplementaries:blackboard` | 黑板 | 15 | ★可能异常 |
| `supplementaries:clock_block` | 时钟方块 | 1 | ★可能异常 |
| `supplementaries:globe` | 地球仪 | 3 | ★可能异常 |
| `supplementaries:globe_sepia` | 墨绘地球仪 | 1 | ★可能异常 |
| `supplementaries:goblet` | 酒杯 | 1 | ★可能异常 |
| `supplementaries:hourglass` | 沙漏 | 2 | ★可能异常 |
| `supplementaries:pedestal` | 展示台 | 3 | ★可能异常 |
| `supplementaries:urn` | 瓮 | 2 | ★可能异常 |
| `tetra:rack` | 工具架 | 1 | ★可能异常 |
| `charcoal_pit:log_pile` | 原木堆 | 2 | 普通木材/木制构件 |
| `create:cut_granite_brick_stairs` | 切制花岗岩砖块楼梯 | 11 | 石质/矿物建筑块 |
| `create:polished_cut_granite` | 磨制切制花岗岩 | 453 | 石质/矿物建筑块 |
| `frostedheart:package_block` | 废弃包裹 | 14 | 专用建筑块 |
| `frostedheart:small_garage` | 小型杂物堆 | 11 | 专用建筑块 |
| `frostedheart:wooden_box` | 废弃的木制板条箱 | 7 | 专用建筑块 |
| `minecraft:quartz_bricks` | 石英砖 | 1989 | 石质/矿物建筑块 |
| `minecraft:quartz_slab` | 石英台阶 | 1 | 石质/矿物建筑块 |
| `minecraft:quartz_stairs` | 石英楼梯 | 70 | 石质/矿物建筑块 |
| `minecraft:snow` | 雪 | 132 | 普通冰雪 |
| `minecraft:spruce_door` | 云杉木门 | 8 | 普通木材/木制构件 |
| `minecraft:spruce_fence` | 云杉木栅栏 | 3 | 普通木材/木制构件 |
| `minecraft:spruce_pressure_plate` | 云杉木压力板 | 3 | 普通木材/木制构件 |
| `minecraft:spruce_wall_sign` | 墙上的云杉木告示牌 | 15 | 普通木材/木制构件 |
| `minecraft:stonecutter` | 切石机 | 1 | 石质/矿物建筑块 |
| `supplementaries:flower_box` | 花箱 | 14 | 普通植物 |

### 容器与物品

- supplementaries:flower_box @ [3, 1, 7]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 1, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [3, 1, 7]/Items/1：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 2, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [3, 1, 8]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [3, 1, 8]/Items/1：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 2, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [3, 1, 9]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [3, 1, 9]/Items/1：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 1, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [3, 1, 10]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [3, 1, 10]/Items/1：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 2, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [3, 1, 11]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 1, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [3, 1, 12]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [3, 1, 12]/Items/1：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 1, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [3, 1, 12]/Items/2：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 2, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [3, 1, 13]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [3, 1, 13]/Items/1：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 1, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [3, 1, 13]/Items/2：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 2, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 7]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 7]/Items/1：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 1, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 7]/Items/2：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 2, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 8]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 8]/Items/1：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 1, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 8]/Items/2：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 2, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 9]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 9]/Items/1：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 1, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 9]/Items/2：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 2, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 10]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 10]/Items/1：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 1, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 10]/Items/2：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 2, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 11]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 11]/Items/1：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 1, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 11]/Items/2：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 2, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 12]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 12]/Items/1：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 1, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 12]/Items/2：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 2, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 13]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 13]/Items/1：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 1, "id": "minecraft:red_mushroom"}`
- supplementaries:flower_box @ [17, 1, 13]/Items/2：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 2, "id": "minecraft:red_mushroom"}`
- minecraft:barrel @ [7, 5, 3]：模板未存物品或 LootTable。
- minecraft:barrel @ [8, 5, 3]：模板未存物品或 LootTable。
- minecraft:barrel @ [9, 5, 3]：模板未存物品或 LootTable。
- minecraft:chest @ [7, 9, 3]：模板未存物品或 LootTable。
- supplementaries:pedestal @ [7, 9, 17]/Items/0：`minecraft:spyglass` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:spyglass"}`
- minecraft:chest @ [8, 9, 3]：模板未存物品或 LootTable。
- frostedheart:incubator @ [9, 9, 3]/out：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- tetra:rack @ [10, 9, 4]/inv/Items/0：`minecraft:lantern` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:lantern"}`
- tetra:rack @ [10, 9, 4]/inv/Items/1：`minecraft:iron_axe` × 1；NBT `{"Count": 1, "Slot": 1, "id": "minecraft:iron_axe", "tag": {"Damage": 0}}`
- frostedheart:incubator @ [11, 9, 3]/out：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- minecraft:chest @ [12, 9, 3]：模板未存物品或 LootTable。
- minecraft:chest @ [13, 9, 3]：模板未存物品或 LootTable。
- supplementaries:pedestal @ [7, 13, 3]/Items/0：`minecraft:spyglass` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:spyglass"}`
- supplementaries:pedestal @ [7, 13, 17]/Items/0：`minecraft:spyglass` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:spyglass"}`
- minecraft:chest @ [12, 13, 17]：模板未存物品或 LootTable。
- minecraft:chest @ [13, 13, 17]：模板未存物品或 LootTable。
- minecraft:chest @ [14, 13, 9]：模板未存物品或 LootTable。
- minecraft:chest @ [14, 13, 10]：模板未存物品或 LootTable。
- supplementaries:urn @ [13, 17, 3]：模板未存物品或 LootTable。
- minecraft:chest @ [13, 17, 17]：模板未存物品或 LootTable。
- supplementaries:urn @ [14, 17, 4]：模板未存物品或 LootTable。
- minecraft:chest @ [14, 17, 16]：模板未存物品或 LootTable。
- minecraft:chest @ [16, 17, 5]：模板未存物品或 LootTable。
- supplementaries:hourglass @ [4, 18, 14]/Items/0：`minecraft:sand` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:sand"}`
- supplementaries:goblet @ [7, 18, 3]/FluidHolder：`moonlight:empty` × 0；NBT `{"count": 0, "id": "moonlight:empty"}`
- supplementaries:hourglass @ [5, 22, 16]：模板未存物品或 LootTable。
- minecraft:chest @ [15, 22, 4]：模板未存物品或 LootTable。
- minecraft:chest @ [16, 22, 14]：模板未存物品或 LootTable。
- 实体/0/nbt/ArmorItems/2：`minecraft:iron_chestplate` × 1；NBT `{"Count": 1, "id": "minecraft:iron_chestplate", "tag": {"Damage": 0}}`
- 实体/2/nbt/ArmorItems/3：`minecraft:iron_helmet` × 1；NBT `{"Count": 1, "id": "minecraft:iron_helmet", "tag": {"Damage": 0}}`
- 实体/3/nbt/ArmorItems/2：`minecraft:leather_chestplate` × 1；NBT `{"Count": 1, "id": "minecraft:leather_chestplate", "tag": {"Damage": 0}}`
- 实体/4/nbt/ArmorItems/3：`minecraft:iron_helmet` × 1；NBT `{"Count": 1, "id": "minecraft:iron_helmet", "tag": {"Damage": 0}}`
- 实体/5/nbt/ArmorItems/1：`minecraft:iron_leggings` × 1；NBT `{"Count": 1, "id": "minecraft:iron_leggings", "tag": {"Damage": 0}}`
- 实体/5/nbt/ArmorItems/3：`minecraft:iron_helmet` × 1；NBT `{"Count": 1, "id": "minecraft:iron_helmet", "tag": {"Damage": 0}}`
- 实体/6/nbt/ArmorItems/1：`minecraft:iron_leggings` × 1；NBT `{"Count": 1, "id": "minecraft:iron_leggings", "tag": {"Damage": 0}}`

## 整合包模板 · the_winter_rescue/structures/snow_rooms/snow_room_1.nbt

源文件 `kubejs/data/the_winter_rescue/structures/snow_rooms/snow_room_1.nbt`，尺寸 `[8, 5, 8]`，实体数 1。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `comforts:sleeping_bag_white` | 白色睡袋 | 2 | ★可能异常 |
| `minecraft:barrel` | 木桶 | 1 | ★可能异常 |
| `minecraft:wall_torch` | 墙上的火把 | 2 | ★可能异常 |
| `stone_age:drying_rack` | 干燥架 | 2 | ★可能异常 |
| `frostedheart:package_block` | 废弃包裹 | 1 | 专用建筑块 |
| `frostedheart:wooden_box` | 废弃的木制板条箱 | 2 | 专用建筑块 |
| `minecraft:snow` | 雪 | 48 | 普通冰雪 |
| `minecraft:snow_block` | 雪块 | 80 | 普通冰雪 |
| `minecraft:spruce_door` | 云杉木门 | 2 | 普通木材/木制构件 |
| `minecraft:spruce_leaves` | 云杉树叶 | 19 | 普通植物 |
| `supplementaries:flower_box` | 花箱 | 1 | 普通植物 |

### 容器与物品

- stone_age:drying_rack @ [2, 1, 3]/inv/Items/0：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [2, 1, 3]/inv/Items/1：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [2, 1, 3]/inv/Items/2：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [2, 1, 3]/inv/Items/3：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [2, 1, 3]/inv/Items/4：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [2, 1, 3]/inv/Items/5：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [2, 1, 3]/inv/Items/6：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [2, 1, 3]/inv/Items/7：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [2, 1, 3]/items3/item：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [2, 1, 3]/items2/item：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [2, 1, 3]/items1/item：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [2, 1, 3]/items0/item：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [2, 1, 4]/inv/Items/0：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [2, 1, 4]/inv/Items/1：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [2, 1, 4]/inv/Items/2：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [2, 1, 4]/inv/Items/3：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [2, 1, 4]/inv/Items/4：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [2, 1, 4]/inv/Items/5：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [2, 1, 4]/inv/Items/6：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [2, 1, 4]/inv/Items/7：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [2, 1, 4]/items3/item：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [2, 1, 4]/items2/item：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [2, 1, 4]/items1/item：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [2, 1, 4]/items0/item：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- minecraft:barrel @ [5, 1, 2]：LootTable `the_winter_rescue:chests/wood`
- supplementaries:flower_box @ [5, 2, 2]/Items/0：`minecraft:brown_mushroom` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:brown_mushroom"}`
- supplementaries:flower_box @ [5, 2, 2]/Items/1：`minecraft:brown_mushroom` × 1；NBT `{"Count": 1, "Slot": 1, "id": "minecraft:brown_mushroom"}`
- supplementaries:flower_box @ [5, 2, 2]/Items/2：`minecraft:brown_mushroom` × 1；NBT `{"Count": 1, "Slot": 2, "id": "minecraft:brown_mushroom"}`
- 实体/0/nbt/ArmorItems/2：`minecraft:leather_chestplate` × 1；NBT `{"Count": 1, "id": "minecraft:leather_chestplate", "tag": {"Damage": 0}}`

## 整合包模板 · the_winter_rescue/structures/snow_rooms/snow_room_2.nbt

源文件 `kubejs/data/the_winter_rescue/structures/snow_rooms/snow_room_2.nbt`，尺寸 `[9, 5, 9]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `comforts:sleeping_bag_white` | 白色睡袋 | 4 | ★可能异常 |
| `minecraft:chest` | 箱子 | 2 | ★可能异常 |
| `minecraft:crafting_table` | 工作台 | 1 | ★可能异常 |
| `minecraft:lantern` | 灯笼 | 1 | ★可能异常 |
| `minecraft:wall_torch` | 墙上的火把 | 1 | ★可能异常 |
| `stone_age:drying_rack` | 干燥架 | 1 | ★可能异常 |
| `tetra:rack` | 工具架 | 1 | ★可能异常 |
| `charcoal_pit:log_pile` | 原木堆 | 2 | 普通木材/木制构件 |
| `frostedheart:package_block` | 废弃包裹 | 2 | 专用建筑块 |
| `frostedheart:wooden_box` | 废弃的木制板条箱 | 1 | 专用建筑块 |
| `minecraft:grindstone` | 砂轮 | 1 | 石质/矿物建筑块 |
| `minecraft:snow` | 雪 | 25 | 普通冰雪 |
| `minecraft:snow_block` | 雪块 | 129 | 普通冰雪 |
| `minecraft:spruce_door` | 云杉木门 | 2 | 普通木材/木制构件 |

### 容器与物品

- minecraft:chest @ [2, 1, 3]：LootTable `the_winter_rescue:chests/wood`
- minecraft:chest @ [2, 1, 4]：LootTable `the_winter_rescue:chests/misc_snow`
- tetra:rack @ [5, 1, 3]/inv/Items/0：`minecraft:wooden_sword` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:wooden_sword", "tag": {"Damage": 0}}`
- tetra:rack @ [5, 1, 3]/inv/Items/1：`minecraft:wooden_shovel` × 1；NBT `{"Count": 1, "Slot": 1, "id": "minecraft:wooden_shovel", "tag": {"Damage": 0}}`
- stone_age:drying_rack @ [6, 1, 3]/inv/Items/0：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [6, 1, 3]/inv/Items/1：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [6, 1, 3]/inv/Items/2：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [6, 1, 3]/inv/Items/3：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [6, 1, 3]/inv/Items/4：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [6, 1, 3]/inv/Items/5：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [6, 1, 3]/inv/Items/6：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [6, 1, 3]/inv/Items/7：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [6, 1, 3]/items3/item：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [6, 1, 3]/items2/item：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [6, 1, 3]/items1/item：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [6, 1, 3]/items0/item：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`

## 整合包模板 · the_winter_rescue/structures/snow_rooms/snow_room_3.nbt

源文件 `kubejs/data/the_winter_rescue/structures/snow_rooms/snow_room_3.nbt`，尺寸 `[7, 6, 8]`，实体数 2。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `comforts:sleeping_bag_white` | 白色睡袋 | 4 | ★可能异常 |
| `minecraft:barrel` | 木桶 | 1 | ★可能异常 |
| `minecraft:crafting_table` | 工作台 | 1 | ★可能异常 |
| `minecraft:lantern` | 灯笼 | 2 | ★可能异常 |
| `minecraft:wall_torch` | 墙上的火把 | 1 | ★可能异常 |
| `tetra:rack` | 工具架 | 1 | ★可能异常 |
| `charcoal_pit:log_pile` | 原木堆 | 3 | 普通木材/木制构件 |
| `frostedheart:small_garage` | 小型杂物堆 | 1 | 专用建筑块 |
| `minecraft:snow` | 雪 | 25 | 普通冰雪 |
| `minecraft:snow_block` | 雪块 | 133 | 普通冰雪 |
| `minecraft:spruce_door` | 云杉木门 | 2 | 普通木材/木制构件 |
| `minecraft:stonecutter` | 切石机 | 1 | 石质/矿物建筑块 |

### 容器与物品

- tetra:rack @ [2, 1, 5]/inv/Items/0：`minecraft:crossbow` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:crossbow", "tag": {"Damage": 0}}`
- tetra:rack @ [2, 1, 5]/inv/Items/1：`minecraft:iron_shovel` × 1；NBT `{"Count": 1, "Slot": 1, "id": "minecraft:iron_shovel", "tag": {"Damage": 0}}`
- minecraft:barrel @ [1, 2, 3]：LootTable `the_winter_rescue:chests/wood`
- 实体/0/nbt/ArmorItems/1：`minecraft:chainmail_leggings` × 1；NBT `{"Count": 1, "id": "minecraft:chainmail_leggings", "tag": {"Damage": 0}}`
- 实体/0/nbt/ArmorItems/2：`minecraft:leather_chestplate` × 1；NBT `{"Count": 1, "id": "minecraft:leather_chestplate", "tag": {"Damage": 0}}`
- 实体/1/nbt/ArmorItems/0：`minecraft:iron_boots` × 1；NBT `{"Count": 1, "id": "minecraft:iron_boots", "tag": {"Damage": 0}}`
- 实体/1/nbt/ArmorItems/2：`minecraft:leather_chestplate` × 1；NBT `{"Count": 1, "id": "minecraft:leather_chestplate", "tag": {"Damage": 0}}`
- 实体/1/nbt/ArmorItems/3：`minecraft:leather_helmet` × 1；NBT `{"Count": 1, "id": "minecraft:leather_helmet", "tag": {"Damage": 0}}`

## 整合包模板 · the_winter_rescue/structures/stone/stone_abd_s_1.nbt

源文件 `kubejs/data/the_winter_rescue/structures/stone/stone_abd_s_1.nbt`，尺寸 `[12, 7, 12]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `minecraft:barrel` | 木桶 | 1 | ★可能异常 |
| `minecraft:bookshelf` | 书架 | 1 | ★可能异常 |
| `minecraft:chiseled_bookshelf` | 雕纹书架 | 3 | ★可能异常 |
| `minecraft:cobweb` | 蜘蛛网 | 4 | ★可能异常 |
| `minecraft:white_bed` | 白色床 | 2 | ★可能异常 |
| `frostedheart:package_block` | 废弃包裹 | 2 | 专用建筑块 |
| `frostedheart:wooden_box` | 废弃的木制板条箱 | 1 | 专用建筑块 |
| `minecraft:cobblestone` | 圆石 | 10 | 石质/矿物建筑块 |
| `minecraft:cobblestone_stairs` | 圆石楼梯 | 10 | 石质/矿物建筑块 |
| `minecraft:cracked_stone_bricks` | 裂纹石砖 | 25 | 石质/矿物建筑块 |
| `minecraft:mossy_cobblestone` | 苔石 | 4 | 石质/矿物建筑块 |
| `minecraft:mossy_stone_brick_stairs` | 苔石砖楼梯 | 15 | 石质/矿物建筑块 |
| `minecraft:mossy_stone_bricks` | 苔石砖 | 24 | 石质/矿物建筑块 |
| `minecraft:snow` | 雪 | 63 | 普通冰雪 |
| `minecraft:spruce_door` | 云杉木门 | 2 | 普通木材/木制构件 |
| `minecraft:spruce_fence` | 云杉木栅栏 | 45 | 普通木材/木制构件 |
| `minecraft:spruce_pressure_plate` | 云杉木压力板 | 4 | 普通木材/木制构件 |
| `minecraft:spruce_stairs` | 云杉木楼梯 | 2 | 普通木材/木制构件 |
| `minecraft:stone_brick_stairs` | 石砖楼梯 | 54 | 石质/矿物建筑块 |
| `minecraft:stone_bricks` | 石砖 | 223 | 石质/矿物建筑块 |

### 容器与物品

- minecraft:barrel @ [9, 1, 2]：LootTable `the_winter_rescue:chests/wood`
- minecraft:chiseled_bookshelf @ [9, 1, 3]：模板未存物品或 LootTable。
- minecraft:chiseled_bookshelf @ [9, 1, 8]：模板未存物品或 LootTable。
- minecraft:chiseled_bookshelf @ [9, 2, 8]：模板未存物品或 LootTable。

## 整合包模板 · the_winter_rescue/structures/whale/whale_l.nbt

源文件 `kubejs/data/the_winter_rescue/structures/whale/whale_l.nbt`，尺寸 `[20, 13, 23]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `frostedheart:whale_belly_block` | 鲸鱼腹 | 120 | ★可能异常 |
| `frostedheart:whale_block` | 鲸鱼肉 | 462 | ★可能异常 |
| `minecraft:bone_block` | 骨块 | 21 | ★可能异常 |
| `minecraft:packed_ice` | 浮冰 | 369 | 普通冰雪 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## 整合包模板 · the_winter_rescue/structures/whale/whale_m.nbt

源文件 `kubejs/data/the_winter_rescue/structures/whale/whale_m.nbt`，尺寸 `[11, 8, 16]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `frostedheart:whale_belly_block` | 鲸鱼腹 | 97 | ★可能异常 |
| `frostedheart:whale_block` | 鲸鱼肉 | 154 | ★可能异常 |
| `minecraft:packed_ice` | 浮冰 | 149 | 普通冰雪 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## 整合包模板 · the_winter_rescue/structures/whale/whale_m_new.nbt

源文件 `kubejs/data/the_winter_rescue/structures/whale/whale_m_new.nbt`，尺寸 `[23, 11, 42]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `frostedheart:whale_belly_block` | 鲸鱼腹 | 384 | ★可能异常 |
| `frostedheart:whale_block` | 鲸鱼肉 | 654 | ★可能异常 |
| `minecraft:bone_block` | 骨块 | 310 | ★可能异常 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## 整合包模板 · the_winter_rescue/structures/whale/whale_m_new_thin_ice.nbt

源文件 `kubejs/data/the_winter_rescue/structures/whale/whale_m_new_thin_ice.nbt`，尺寸 `[23, 11, 42]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `frostedheart:whale_belly_block` | 鲸鱼腹 | 384 | ★可能异常 |
| `frostedheart:whale_block` | 鲸鱼肉 | 652 | ★可能异常 |
| `minecraft:bone_block` | 骨块 | 310 | ★可能异常 |
| `frostedheart:layered_thin_ice` | 薄冰 | 257 | 普通冰雪 |
| `frostedheart:thin_ice` | 薄冰块 | 418 | 普通冰雪 |
| `minecraft:ice` | 冰 | 3 | 普通冰雪 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## 整合包模板 · the_winter_rescue/structures/whale/whale_m_new_thin_ice_mild_broken.nbt

源文件 `kubejs/data/the_winter_rescue/structures/whale/whale_m_new_thin_ice_mild_broken.nbt`，尺寸 `[23, 11, 42]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `frostedheart:whale_belly_block` | 鲸鱼腹 | 321 | ★可能异常 |
| `frostedheart:whale_block` | 鲸鱼肉 | 489 | ★可能异常 |
| `minecraft:bone_block` | 骨块 | 289 | ★可能异常 |
| `frostedheart:layered_thin_ice` | 薄冰 | 240 | 普通冰雪 |
| `frostedheart:thin_ice` | 薄冰块 | 316 | 普通冰雪 |
| `minecraft:ice` | 冰 | 9 | 普通冰雪 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## 整合包模板 · the_winter_rescue/structures/whale/whale_xxl.nbt

源文件 `kubejs/data/the_winter_rescue/structures/whale/whale_xxl.nbt`，尺寸 `[42, 17, 46]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `frostedheart:whale_belly_block` | 鲸鱼腹 | 868 | ★可能异常 |
| `frostedheart:whale_block` | 鲸鱼肉 | 3059 | ★可能异常 |
| `minecraft:bone_block` | 骨块 | 303 | ★可能异常 |
| `minecraft:packed_ice` | 浮冰 | 892 | 普通冰雪 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## 整合包模板 · the_winter_rescue/structures/whale/whalebone_m.nbt

源文件 `kubejs/data/the_winter_rescue/structures/whale/whalebone_m.nbt`，尺寸 `[23, 11, 42]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `minecraft:bone_block` | 骨块 | 303 | ★可能异常 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## 整合包模板 · the_winter_rescue/structures/whale/whalebone_m_new.nbt

源文件 `kubejs/data/the_winter_rescue/structures/whale/whalebone_m_new.nbt`，尺寸 `[23, 11, 42]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `minecraft:bone_block` | 骨块 | 347 | ★可能异常 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## 整合包模板 · the_winter_rescue/structures/whale/whalebone_m_new_thin_ice.nbt

源文件 `kubejs/data/the_winter_rescue/structures/whale/whalebone_m_new_thin_ice.nbt`，尺寸 `[23, 11, 42]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `minecraft:bone_block` | 骨块 | 345 | ★可能异常 |
| `frostedheart:layered_thin_ice` | 薄冰 | 207 | 普通冰雪 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## 整合包模板 · the_winter_rescue/structures/whale/whalebone_m_new_thin_ice_icicles.nbt

源文件 `kubejs/data/the_winter_rescue/structures/whale/whalebone_m_new_thin_ice_icicles.nbt`，尺寸 `[23, 11, 42]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `minecraft:bone_block` | 骨块 | 345 | ★可能异常 |
| `frostedheart:layered_thin_ice` | 薄冰 | 206 | 普通冰雪 |
| `frostedheart:thin_ice` | 薄冰块 | 84 | 普通冰雪 |
| `minecraft:ice` | 冰 | 2 | 普通冰雪 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## 整合包模板 · the_winter_rescue/structures/whale/whalebone_m_new_thin_ice_icicles_mild_broken.nbt

源文件 `kubejs/data/the_winter_rescue/structures/whale/whalebone_m_new_thin_ice_icicles_mild_broken.nbt`，尺寸 `[23, 11, 42]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `minecraft:bone_block` | 骨块 | 269 | ★可能异常 |
| `frostedheart:layered_thin_ice` | 薄冰 | 183 | 普通冰雪 |
| `frostedheart:thin_ice` | 薄冰块 | 55 | 普通冰雪 |
| `minecraft:ice` | 冰 | 3 | 普通冰雪 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## 整合包模板 · the_winter_rescue/structures/whale/whalebone_m_new_thin_ice_icicles_severely_broken.nbt

源文件 `kubejs/data/the_winter_rescue/structures/whale/whalebone_m_new_thin_ice_icicles_severely_broken.nbt`，尺寸 `[23, 11, 42]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `minecraft:bone_block` | 骨块 | 97 | ★可能异常 |
| `frostedheart:layered_thin_ice` | 薄冰 | 44 | 普通冰雪 |
| `frostedheart:thin_ice` | 薄冰块 | 4 | 普通冰雪 |
| `minecraft:ice` | 冰 | 1 | 普通冰雪 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## 整合包模板 · the_winter_rescue/structures/whale/whalebone_m_new_thin_ice_icicles_well_broken.nbt

源文件 `kubejs/data/the_winter_rescue/structures/whale/whalebone_m_new_thin_ice_icicles_well_broken.nbt`，尺寸 `[23, 11, 42]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `minecraft:bone_block` | 骨块 | 204 | ★可能异常 |
| `frostedheart:layered_thin_ice` | 薄冰 | 117 | 普通冰雪 |
| `frostedheart:thin_ice` | 薄冰块 | 40 | 普通冰雪 |
| `minecraft:ice` | 冰 | 1 | 普通冰雪 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## 整合包模板 · the_winter_rescue/structures/wood/wood_abd_s_1.nbt

源文件 `kubejs/data/the_winter_rescue/structures/wood/wood_abd_s_1.nbt`，尺寸 `[13, 12, 17]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `minecraft:campfire` | 营火 | 1 | ★可能异常 |
| `minecraft:cobweb` | 蜘蛛网 | 2 | ★可能异常 |
| `minecraft:podzol` | 灰化土 | 2 | ★可能异常 |
| `frostedheart:blood_block` | 血 | 1 | 专用建筑块 |
| `frostedheart:bone_block` | 骨堆 | 1 | 专用建筑块 |
| `frostedheart:odd_mark` | 可疑的痕迹 | 1 | 专用建筑块 |
| `frostedheart:pebble_block` | 鹅卵石 | 5 | 专用建筑块 |
| `minecraft:brick_stairs` | 红砖楼梯 | 3 | 石质/矿物建筑块 |
| `minecraft:cobblestone` | 圆石 | 6 | 石质/矿物建筑块 |
| `minecraft:cobblestone_wall` | 圆石墙 | 2 | 石质/矿物建筑块 |
| `minecraft:cracked_stone_bricks` | 裂纹石砖 | 1 | 石质/矿物建筑块 |
| `minecraft:dark_oak_fence` | 深色橡木栅栏 | 3 | 普通木材/木制构件 |
| `minecraft:dark_oak_planks` | 深色橡木木板 | 49 | 普通木材/木制构件 |
| `minecraft:dark_oak_slab` | 深色橡木台阶 | 28 | 普通木材/木制构件 |
| `minecraft:dark_oak_stairs` | 深色橡木楼梯 | 40 | 普通木材/木制构件 |
| `minecraft:infested_stone_bricks` | 虫蚀石砖 | 3 | 石质/矿物建筑块 |
| `minecraft:mossy_cobblestone` | 苔石 | 2 | 石质/矿物建筑块 |
| `minecraft:mossy_cobblestone_slab` | 苔石台阶 | 2 | 石质/矿物建筑块 |
| `minecraft:mossy_stone_bricks` | 苔石砖 | 2 | 石质/矿物建筑块 |
| `minecraft:oak_trapdoor` | 橡木活板门 | 2 | 普通木材/木制构件 |
| `minecraft:snow` | 雪 | 73 | 普通冰雪 |
| `minecraft:spruce_door` | 云杉木门 | 2 | 普通木材/木制构件 |
| `minecraft:spruce_fence` | 云杉木栅栏 | 48 | 普通木材/木制构件 |
| `minecraft:spruce_leaves` | 云杉树叶 | 17 | 普通植物 |
| `minecraft:spruce_log` | 云杉原木 | 54 | 普通木材/木制构件 |
| `minecraft:spruce_planks` | 云杉木板 | 107 | 普通木材/木制构件 |
| `minecraft:spruce_slab` | 云杉木台阶 | 45 | 普通木材/木制构件 |
| `minecraft:spruce_stairs` | 云杉木楼梯 | 25 | 普通木材/木制构件 |
| `minecraft:spruce_trapdoor` | 云杉木活板门 | 14 | 普通木材/木制构件 |
| `minecraft:spruce_wood` | 云杉木 | 8 | 普通木材/木制构件 |
| `minecraft:stone_brick_slab` | 石砖台阶 | 12 | 石质/矿物建筑块 |
| `minecraft:stone_brick_stairs` | 石砖楼梯 | 10 | 石质/矿物建筑块 |
| `minecraft:stone_brick_wall` | 石砖墙 | 15 | 石质/矿物建筑块 |
| `minecraft:stone_bricks` | 石砖 | 11 | 石质/矿物建筑块 |
| `minecraft:stripped_spruce_log` | 去皮云杉原木 | 64 | 普通木材/木制构件 |
| `minecraft:stripped_spruce_wood` | 去皮云杉木 | 14 | 普通木材/木制构件 |

### 容器与物品

- minecraft:campfire @ [4, 1, 4]：模板未存物品或 LootTable。

## 整合包模板 · the_winter_rescue/structures/wood/wood_abd_s_2.nbt

源文件 `kubejs/data/the_winter_rescue/structures/wood/wood_abd_s_2.nbt`，尺寸 `[20, 8, 13]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `minecraft:cobweb` | 蜘蛛网 | 2 | ★可能异常 |
| `minecraft:dirt` | 泥土 | 107 | ★可能异常 |
| `frostedheart:blood_block` | 血 | 2 | 专用建筑块 |
| `frostedheart:bone_block` | 骨堆 | 2 | 专用建筑块 |
| `frostedheart:pebble_block` | 鹅卵石 | 6 | 专用建筑块 |
| `frostedheart:small_garage` | 小型杂物堆 | 3 | 专用建筑块 |
| `frostedheart:wooden_box` | 废弃的木制板条箱 | 1 | 专用建筑块 |
| `minecraft:grindstone` | 砂轮 | 1 | 石质/矿物建筑块 |
| `minecraft:snow` | 雪 | 132 | 普通冰雪 |
| `minecraft:spruce_fence` | 云杉木栅栏 | 5 | 普通木材/木制构件 |
| `minecraft:spruce_leaves` | 云杉树叶 | 122 | 普通植物 |
| `minecraft:spruce_log` | 云杉原木 | 28 | 普通木材/木制构件 |
| `minecraft:spruce_planks` | 云杉木板 | 50 | 普通木材/木制构件 |
| `minecraft:spruce_slab` | 云杉木台阶 | 6 | 普通木材/木制构件 |
| `minecraft:spruce_stairs` | 云杉木楼梯 | 2 | 普通木材/木制构件 |
| `minecraft:spruce_wood` | 云杉木 | 44 | 普通木材/木制构件 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## 整合包模板 · the_winter_rescue/structures/wood/wood_abd_s_3.nbt

源文件 `kubejs/data/the_winter_rescue/structures/wood/wood_abd_s_3.nbt`，尺寸 `[10, 5, 9]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `minecraft:cobweb` | 蜘蛛网 | 1 | ★可能异常 |
| `frostedheart:blood_block` | 血 | 1 | 专用建筑块 |
| `frostedheart:bone_block` | 骨堆 | 1 | 专用建筑块 |
| `frostedheart:odd_mark` | 可疑的痕迹 | 2 | 专用建筑块 |
| `frostedheart:package_block` | 废弃包裹 | 1 | 专用建筑块 |
| `frostedheart:pebble_block` | 鹅卵石 | 4 | 专用建筑块 |
| `frostedheart:wooden_box` | 废弃的木制板条箱 | 1 | 专用建筑块 |
| `minecraft:flower_pot` | 花盆 | 1 | 普通植物 |
| `minecraft:potted_red_mushroom` | 红色蘑菇盆栽 | 1 | 普通植物 |
| `minecraft:snow` | 雪 | 57 | 普通冰雪 |
| `minecraft:spruce_leaves` | 云杉树叶 | 13 | 普通植物 |
| `minecraft:spruce_log` | 云杉原木 | 5 | 普通木材/木制构件 |
| `minecraft:spruce_planks` | 云杉木板 | 52 | 普通木材/木制构件 |
| `minecraft:spruce_stairs` | 云杉木楼梯 | 1 | 普通木材/木制构件 |
| `minecraft:spruce_wood` | 云杉木 | 12 | 普通木材/木制构件 |
| `minecraft:stripped_spruce_log` | 去皮云杉原木 | 25 | 普通木材/木制构件 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## 整合包模板 · the_winter_rescue/structures/wood/wood_abd_s_4.nbt

源文件 `kubejs/data/the_winter_rescue/structures/wood/wood_abd_s_4.nbt`，尺寸 `[7, 2, 7]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `minecraft:campfire` | 营火 | 1 | ★可能异常 |
| `minecraft:coarse_dirt` | 砂土 | 11 | ★可能异常 |
| `minecraft:podzol` | 灰化土 | 2 | ★可能异常 |
| `minecraft:rooted_dirt` | 缠根泥土 | 5 | ★可能异常 |
| `frostedheart:package_block` | 废弃包裹 | 2 | 专用建筑块 |
| `frostedheart:pebble_block` | 鹅卵石 | 6 | 专用建筑块 |
| `frostedheart:wooden_box` | 废弃的木制板条箱 | 1 | 专用建筑块 |
| `minecraft:cobblestone` | 圆石 | 23 | 石质/矿物建筑块 |
| `minecraft:cobblestone_slab` | 圆石台阶 | 6 | 石质/矿物建筑块 |
| `minecraft:snow` | 雪 | 11 | 普通冰雪 |
| `minecraft:spruce_log` | 云杉原木 | 8 | 普通木材/木制构件 |

### 容器与物品

- minecraft:campfire @ [3, 0, 3]：模板未存物品或 LootTable。

## 整合包模板 · the_winter_rescue/structures/wood/wood_abd_s_5.nbt

源文件 `kubejs/data/the_winter_rescue/structures/wood/wood_abd_s_5.nbt`，尺寸 `[15, 6, 15]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `minecraft:cobweb` | 蜘蛛网 | 5 | ★可能异常 |
| `frostedheart:package_block` | 废弃包裹 | 3 | 专用建筑块 |
| `frostedheart:wooden_box` | 废弃的木制板条箱 | 2 | 专用建筑块 |
| `minecraft:cobblestone` | 圆石 | 7 | 石质/矿物建筑块 |
| `minecraft:snow` | 雪 | 47 | 普通冰雪 |
| `minecraft:snow_block` | 雪块 | 50 | 普通冰雪 |
| `minecraft:spruce_fence` | 云杉木栅栏 | 20 | 普通木材/木制构件 |
| `minecraft:spruce_log` | 云杉原木 | 44 | 普通木材/木制构件 |
| `minecraft:spruce_planks` | 云杉木板 | 36 | 普通木材/木制构件 |
| `minecraft:spruce_slab` | 云杉木台阶 | 6 | 普通木材/木制构件 |
| `minecraft:spruce_stairs` | 云杉木楼梯 | 2 | 普通木材/木制构件 |

### 容器与物品

模板未存容器物品、实体物品或 LootTable。

## 整合包模板 · the_winter_rescue/structures/wood/wood_m_1.nbt

源文件 `kubejs/data/the_winter_rescue/structures/wood/wood_m_1.nbt`，尺寸 `[19, 15, 30]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `caupona:mud_counter_with_dolium` | 嵌陶缸的夯土干砌石台面 | 1 | ★可能异常 |
| `caupona:mud_kitchen_stove` | 夯土干砌石灶台 | 1 | ★可能异常 |
| `minecraft:barrel` | 木桶 | 3 | ★可能异常 |
| `minecraft:bookshelf` | 书架 | 3 | ★可能异常 |
| `minecraft:campfire` | 营火 | 2 | ★可能异常 |
| `minecraft:chest` | 箱子 | 2 | ★可能异常 |
| `minecraft:chipped_anvil` | 开裂的铁砧 | 1 | ★可能异常 |
| `minecraft:crafting_table` | 工作台 | 1 | ★可能异常 |
| `minecraft:ladder` | 梯子 | 4 | ★可能异常 |
| `minecraft:lantern` | 灯笼 | 10 | ★可能异常 |
| `minecraft:red_carpet` | 红色地毯 | 12 | ★可能异常 |
| `minecraft:torch` | 火把 | 6 | ★可能异常 |
| `minecraft:wall_torch` | 墙上的火把 | 2 | ★可能异常 |
| `minecraft:white_bed` | 白色床 | 10 | ★可能异常 |
| `stone_age:drying_rack` | 干燥架 | 1 | ★可能异常 |
| `stone_age:tanning_rack` | 刮皮架 | 1 | ★可能异常 |
| `supplementaries:pedestal` | 展示台 | 6 | ★可能异常 |
| `tetra:rack` | 工具架 | 1 | ★可能异常 |
| `charcoal_pit:log_pile` | 原木堆 | 2 | 普通木材/木制构件 |
| `minecraft:brick_stairs` | 红砖楼梯 | 4 | 石质/矿物建筑块 |
| `minecraft:brick_wall` | 红砖墙 | 2 | 石质/矿物建筑块 |
| `minecraft:bricks` | 红砖块 | 10 | 石质/矿物建筑块 |
| `minecraft:cobblestone` | 圆石 | 52 | 石质/矿物建筑块 |
| `minecraft:cobblestone_wall` | 圆石墙 | 18 | 石质/矿物建筑块 |
| `minecraft:dark_oak_slab` | 深色橡木台阶 | 204 | 普通木材/木制构件 |
| `minecraft:dark_oak_stairs` | 深色橡木楼梯 | 199 | 普通木材/木制构件 |
| `minecraft:oak_fence` | 橡木栅栏 | 5 | 普通木材/木制构件 |
| `minecraft:oak_fence_gate` | 橡木栅栏门 | 10 | 普通木材/木制构件 |
| `minecraft:oak_trapdoor` | 橡木活板门 | 23 | 普通木材/木制构件 |
| `minecraft:polished_andesite_stairs` | 磨制安山岩楼梯 | 40 | 石质/矿物建筑块 |
| `minecraft:potted_allium` | 绒球葱盆栽 | 1 | 普通植物 |
| `minecraft:potted_oxeye_daisy` | 滨菊盆栽 | 1 | 普通植物 |
| `minecraft:potted_spruce_sapling` | 云杉树苗盆栽 | 1 | 普通植物 |
| `minecraft:snow` | 雪 | 32 | 普通冰雪 |
| `minecraft:spruce_door` | 云杉木门 | 4 | 普通木材/木制构件 |
| `minecraft:spruce_fence` | 云杉木栅栏 | 89 | 普通木材/木制构件 |
| `minecraft:spruce_leaves` | 云杉树叶 | 15 | 普通植物 |
| `minecraft:spruce_log` | 云杉原木 | 165 | 普通木材/木制构件 |
| `minecraft:spruce_planks` | 云杉木板 | 216 | 普通木材/木制构件 |
| `minecraft:spruce_pressure_plate` | 云杉木压力板 | 3 | 普通木材/木制构件 |
| `minecraft:spruce_slab` | 云杉木台阶 | 88 | 普通木材/木制构件 |
| `minecraft:spruce_stairs` | 云杉木楼梯 | 81 | 普通木材/木制构件 |
| `minecraft:spruce_trapdoor` | 云杉木活板门 | 126 | 普通木材/木制构件 |
| `minecraft:spruce_wood` | 云杉木 | 30 | 普通木材/木制构件 |
| `minecraft:stone_brick_wall` | 石砖墙 | 115 | 石质/矿物建筑块 |
| `minecraft:stone_bricks` | 石砖 | 235 | 石质/矿物建筑块 |

### 容器与物品

- minecraft:chest @ [4, 5, 13]：LootTable `the_winter_rescue:chests/wood`
- minecraft:chest @ [4, 5, 14]：LootTable `the_winter_rescue:chests/misc_sonw`
- caupona:mud_kitchen_stove @ [4, 5, 15]/fuel：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [5, 5, 12]/inv/Items/0：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [5, 5, 12]/inv/Items/1：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [5, 5, 12]/inv/Items/2：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [5, 5, 12]/inv/Items/3：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [5, 5, 12]/inv/Items/4：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [5, 5, 12]/inv/Items/5：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [5, 5, 12]/inv/Items/6：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [5, 5, 12]/inv/Items/7：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [5, 5, 12]/items3/item：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [5, 5, 12]/items2/item：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [5, 5, 12]/items1/item：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [5, 5, 12]/items0/item：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:tanning_rack @ [6, 5, 12]/inv/Items/0：`stone_age:raw_hide` × 1；NBT `{"Count": 1, "id": "stone_age:raw_hide"}`
- stone_age:tanning_rack @ [6, 5, 12]/inv/Items/1：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- supplementaries:pedestal @ [8, 5, 23]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:red_mushroom"}`
- supplementaries:pedestal @ [8, 5, 24]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:red_mushroom"}`
- supplementaries:pedestal @ [8, 5, 25]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:red_mushroom"}`
- supplementaries:pedestal @ [10, 5, 23]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:red_mushroom"}`
- supplementaries:pedestal @ [10, 5, 24]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:red_mushroom"}`
- supplementaries:pedestal @ [10, 5, 25]/Items/0：`minecraft:red_mushroom` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:red_mushroom"}`
- minecraft:campfire @ [15, 5, 15]：模板未存物品或 LootTable。
- caupona:mud_counter_with_dolium @ [4, 6, 15]/inner：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- tetra:rack @ [8, 6, 12]/inv/Items/0：`minecraft:bow` × 1；NBT `{"Count": 1, "Slot": 0, "id": "minecraft:bow", "tag": {"Damage": 0}}`
- tetra:rack @ [8, 6, 12]/inv/Items/1：`minecraft:iron_axe` × 1；NBT `{"Count": 1, "Slot": 1, "id": "minecraft:iron_axe", "tag": {"Damage": 0}}`
- minecraft:barrel @ [5, 9, 20]：LootTable `the_winter_rescue:chests/wood`
- minecraft:barrel @ [6, 9, 13]：LootTable `the_winter_rescue:chests/wood`
- minecraft:barrel @ [8, 9, 13]：LootTable `the_winter_rescue:chests/wood`
- minecraft:campfire @ [15, 14, 15]：模板未存物品或 LootTable。

## 整合包模板 · the_winter_rescue/structures/wood/wood_m_2.nbt

源文件 `kubejs/data/the_winter_rescue/structures/wood/wood_m_2.nbt`，尺寸 `[14, 14, 17]`，实体数 2。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `comforts:sleeping_bag_white` | 白色睡袋 | 4 | ★可能异常 |
| `minecraft:barrel` | 木桶 | 4 | ★可能异常 |
| `minecraft:campfire` | 营火 | 2 | ★可能异常 |
| `minecraft:lantern` | 灯笼 | 7 | ★可能异常 |
| `minecraft:podzol` | 灰化土 | 3 | ★可能异常 |
| `charcoal_pit:log_pile` | 原木堆 | 2 | 普通木材/木制构件 |
| `frostedheart:package_block` | 废弃包裹 | 3 | 专用建筑块 |
| `frostedheart:small_garage` | 小型杂物堆 | 7 | 专用建筑块 |
| `frostedheart:wooden_box` | 废弃的木制板条箱 | 1 | 专用建筑块 |
| `minecraft:brick_stairs` | 红砖楼梯 | 4 | 石质/矿物建筑块 |
| `minecraft:cobblestone` | 圆石 | 9 | 石质/矿物建筑块 |
| `minecraft:cobblestone_stairs` | 圆石楼梯 | 3 | 石质/矿物建筑块 |
| `minecraft:cobblestone_wall` | 圆石墙 | 2 | 石质/矿物建筑块 |
| `minecraft:dark_oak_fence` | 深色橡木栅栏 | 6 | 普通木材/木制构件 |
| `minecraft:dark_oak_fence_gate` | 深色橡木栅栏门 | 16 | 普通木材/木制构件 |
| `minecraft:dark_oak_planks` | 深色橡木木板 | 101 | 普通木材/木制构件 |
| `minecraft:dark_oak_slab` | 深色橡木台阶 | 63 | 普通木材/木制构件 |
| `minecraft:dark_oak_stairs` | 深色橡木楼梯 | 92 | 普通木材/木制构件 |
| `minecraft:infested_stone_bricks` | 虫蚀石砖 | 10 | 石质/矿物建筑块 |
| `minecraft:mossy_cobblestone` | 苔石 | 3 | 石质/矿物建筑块 |
| `minecraft:mossy_stone_brick_wall` | 苔石砖墙 | 3 | 石质/矿物建筑块 |
| `minecraft:oak_slab` | 橡木台阶 | 50 | 普通木材/木制构件 |
| `minecraft:oak_stairs` | 橡木楼梯 | 13 | 普通木材/木制构件 |
| `minecraft:oak_trapdoor` | 橡木活板门 | 22 | 普通木材/木制构件 |
| `minecraft:potted_red_mushroom` | 红色蘑菇盆栽 | 3 | 普通植物 |
| `minecraft:red_mushroom` | 红色蘑菇 | 3 | 普通植物 |
| `minecraft:snow` | 雪 | 2 | 普通冰雪 |
| `minecraft:spruce_door` | 云杉木门 | 4 | 普通木材/木制构件 |
| `minecraft:spruce_fence` | 云杉木栅栏 | 64 | 普通木材/木制构件 |
| `minecraft:spruce_fence_gate` | 云杉木栅栏门 | 2 | 普通木材/木制构件 |
| `minecraft:spruce_leaves` | 云杉树叶 | 10 | 普通植物 |
| `minecraft:spruce_log` | 云杉原木 | 66 | 普通木材/木制构件 |
| `minecraft:spruce_planks` | 云杉木板 | 170 | 普通木材/木制构件 |
| `minecraft:spruce_slab` | 云杉木台阶 | 25 | 普通木材/木制构件 |
| `minecraft:spruce_stairs` | 云杉木楼梯 | 36 | 普通木材/木制构件 |
| `minecraft:spruce_trapdoor` | 云杉木活板门 | 50 | 普通木材/木制构件 |
| `minecraft:spruce_wood` | 云杉木 | 9 | 普通木材/木制构件 |
| `minecraft:stone_brick_slab` | 石砖台阶 | 17 | 石质/矿物建筑块 |
| `minecraft:stone_brick_stairs` | 石砖楼梯 | 26 | 石质/矿物建筑块 |
| `minecraft:stone_brick_wall` | 石砖墙 | 48 | 石质/矿物建筑块 |
| `minecraft:stone_bricks` | 石砖 | 17 | 石质/矿物建筑块 |
| `minecraft:stripped_spruce_log` | 去皮云杉原木 | 33 | 普通木材/木制构件 |
| `minecraft:stripped_spruce_wood` | 去皮云杉木 | 24 | 普通木材/木制构件 |

### 容器与物品

- minecraft:campfire @ [4, 1, 13]：模板未存物品或 LootTable。
- minecraft:barrel @ [8, 4, 4]：LootTable `the_winter_rescue:chests/wood`
- minecraft:barrel @ [9, 4, 4]：LootTable `the_winter_rescue:chests/wood`
- minecraft:barrel @ [9, 5, 9]：LootTable `the_winter_rescue:chests/wood`
- minecraft:barrel @ [9, 5, 10]：LootTable `the_winter_rescue:chests/wood`
- minecraft:campfire @ [4, 13, 13]：模板未存物品或 LootTable。
- 实体/0/nbt/ArmorItems/1：`minecraft:leather_leggings` × 1；NBT `{"Count": 1, "id": "minecraft:leather_leggings", "tag": {"Damage": 0}}`
- 实体/0/nbt/ArmorItems/2：`minecraft:leather_chestplate` × 1；NBT `{"Count": 1, "id": "minecraft:leather_chestplate", "tag": {"Damage": 0}}`
- 实体/1/nbt/ArmorItems/1：`minecraft:leather_leggings` × 1；NBT `{"Count": 1, "id": "minecraft:leather_leggings", "tag": {"Damage": 0}}`

## 整合包模板 · the_winter_rescue/structures/wood/wood_s_1.nbt

源文件 `kubejs/data/the_winter_rescue/structures/wood/wood_s_1.nbt`，尺寸 `[20, 8, 12]`，实体数 2。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `comforts:sleeping_bag_white` | 白色睡袋 | 4 | ★可能异常 |
| `minecraft:barrel` | 木桶 | 1 | ★可能异常 |
| `minecraft:dirt` | 泥土 | 107 | ★可能异常 |
| `minecraft:wall_torch` | 墙上的火把 | 3 | ★可能异常 |
| `stone_age:drying_rack` | 干燥架 | 2 | ★可能异常 |
| `frostedheart:package_block` | 废弃包裹 | 1 | 专用建筑块 |
| `frostedheart:small_garage` | 小型杂物堆 | 2 | 专用建筑块 |
| `frostedheart:wooden_box` | 废弃的木制板条箱 | 2 | 专用建筑块 |
| `minecraft:grindstone` | 砂轮 | 1 | 石质/矿物建筑块 |
| `minecraft:potted_red_mushroom` | 红色蘑菇盆栽 | 3 | 普通植物 |
| `minecraft:snow` | 雪 | 124 | 普通冰雪 |
| `minecraft:spruce_door` | 云杉木门 | 2 | 普通木材/木制构件 |
| `minecraft:spruce_leaves` | 云杉树叶 | 100 | 普通植物 |
| `minecraft:spruce_log` | 云杉原木 | 28 | 普通木材/木制构件 |
| `minecraft:spruce_planks` | 云杉木板 | 113 | 普通木材/木制构件 |
| `minecraft:spruce_stairs` | 云杉木楼梯 | 2 | 普通木材/木制构件 |
| `minecraft:spruce_wood` | 云杉木 | 49 | 普通木材/木制构件 |
| `minecraft:stonecutter` | 切石机 | 1 | 石质/矿物建筑块 |

### 容器与物品

- stone_age:drying_rack @ [10, 1, 10]/inv/Items/0：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [10, 1, 10]/inv/Items/1：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [10, 1, 10]/inv/Items/2：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [10, 1, 10]/inv/Items/3：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [10, 1, 10]/inv/Items/4：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [10, 1, 10]/inv/Items/5：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [10, 1, 10]/inv/Items/6：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [10, 1, 10]/inv/Items/7：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [10, 1, 10]/items3/item：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [10, 1, 10]/items2/item：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [10, 1, 10]/items1/item：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [10, 1, 10]/items0/item：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [11, 1, 10]/inv/Items/0：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [11, 1, 10]/inv/Items/1：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [11, 1, 10]/inv/Items/2：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [11, 1, 10]/inv/Items/3：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [11, 1, 10]/inv/Items/4：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [11, 1, 10]/inv/Items/5：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [11, 1, 10]/inv/Items/6：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [11, 1, 10]/inv/Items/7：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [11, 1, 10]/items3/item：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [11, 1, 10]/items2/item：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [11, 1, 10]/items1/item：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- stone_age:drying_rack @ [11, 1, 10]/items0/item：`minecraft:air` × 1；NBT `{"Count": 1, "id": "minecraft:air"}`
- minecraft:barrel @ [12, 1, 10]：LootTable `the_winter_rescue:chests/wood`
- 实体/0/nbt/ArmorItems/2：`minecraft:iron_chestplate` × 1；NBT `{"Count": 1, "id": "minecraft:iron_chestplate", "tag": {"Damage": 0}}`
- 实体/1/nbt/ArmorItems/2：`minecraft:iron_chestplate` × 1；NBT `{"Count": 1, "id": "minecraft:iron_chestplate", "tag": {"Damage": 0}}`

## 整合包模板 · the_winter_rescue/structures/wood/wood_s_2.nbt

源文件 `kubejs/data/the_winter_rescue/structures/wood/wood_s_2.nbt`，尺寸 `[10, 5, 9]`，实体数 0。

### 方块（palette 1）

| 方块 ID | 本地化名字 | 数量 | 标记 |
|---|---|---:|---|
| `comforts:sleeping_bag_white` | 白色睡袋 | 2 | ★可能异常 |
| `minecraft:barrel` | 木桶 | 1 | ★可能异常 |
| `minecraft:lantern` | 灯笼 | 1 | ★可能异常 |
| `frostedheart:small_garage` | 小型杂物堆 | 2 | 专用建筑块 |
| `frostedheart:wooden_box` | 废弃的木制板条箱 | 2 | 专用建筑块 |
| `minecraft:potted_red_mushroom` | 红色蘑菇盆栽 | 5 | 普通植物 |
| `minecraft:snow` | 雪 | 48 | 普通冰雪 |
| `minecraft:spruce_door` | 云杉木门 | 4 | 普通木材/木制构件 |
| `minecraft:spruce_leaves` | 云杉树叶 | 16 | 普通植物 |
| `minecraft:spruce_log` | 云杉原木 | 6 | 普通木材/木制构件 |
| `minecraft:spruce_planks` | 云杉木板 | 92 | 普通木材/木制构件 |
| `minecraft:spruce_stairs` | 云杉木楼梯 | 2 | 普通木材/木制构件 |
| `minecraft:spruce_wood` | 云杉木 | 20 | 普通木材/木制构件 |

### 容器与物品

- minecraft:barrel @ [7, 1, 6]：LootTable `the_winter_rescue:chests/wood`
