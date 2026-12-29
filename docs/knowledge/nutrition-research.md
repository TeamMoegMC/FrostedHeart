# 食物营养研究

- 状态 `Current`
- 核对日期 `2026-12-28`（按 TWR 数据与 `NutritionResearchGameTests`、`ObservationFieldGameTests` 核对，并在整合包客户端里从检视食物做到研究完成，检视营养不良的住宅也得到了想法）
- 范围为 TWR 的「寒冬膳食」研究：两种开题方式、四类食材证据、炖煮实验与必需的居民试吃。
- 源码锚点为 `KnowledgeViews#isFoodNutritionUnlocked`、`TownBuildingObservationFields`、`FoodNutritionStats` 与 `HouseViewPresenter`。

Finding `the_winter_rescue:winter_nutrition` 给视野 `frostedheart:food_nutrition`，研究页的成果卡片上显示面包（成果定义的 `icon`）。没掌握时：

- 食物提示框只显示营养多少的等级，不显示精确百分比，并写「各样养分到底有多少，还没研究过。」
- 住宅界面不显示四项营养条、缺口诊断和推荐菜单，餐食页写「研究过寒冬膳食，才看得出大家缺哪样、该配什么菜。」
- 镇长印章的居民卡片不显示营养条。
- 各看板只说「营养不良」，不点明缺哪种营养。

## 开题

两条路都能拿到想法「吃饱了，还是没劲」：

- **绘图台联络。** 一条蛋白类、一条主食类、一条蔬菜类物品观察（标签 `the_winter_rescue:research/{protein,staple,vegetable}_foods`）。油脂类观察是可选的辅助知识。
- **观察本队营养不良的住宅。** 观察自己队伍的住宅核心方块，且住户里至少一人有营养通道低于严重储备（`context.town_owner eq own`、`field.town_malnourished gte 1`），必定（`chance` 1）得到想法。字段由 `TownBuildingObservationFields` 采样，见[观察字段贡献者](observations-and-notes.md#观察字段贡献者)。这两个营养字段不在记录窗口显示，不会提前泄露营养数值。

## 项目

1. **证据「四类食材」。** 蛋白、主食、蔬菜、油脂和炖汤（`the_winter_rescue:research/stews`）各一条物品观察。
2. **实验「炖煮配比」。** 5×5×5 封闭场地，不低于 5°C，场内有一口炖锅（`the_winter_rescue:research/cooking_pots`，即 Caupona 的炖锅），6000 tick。完成时消耗蛋白、主食、蔬菜各 2 份和油脂 1 份。
3. **演算 2 局，每局 5 张罗马数字牌 与居民试吃。** 演算要求必需的居民协作：2 人 × 2 天，学历 1。每个满工日从仓库取蛋白、主食、蔬菜各 2 份和油脂 1 份。试吃与当天饭食抢同一批库存，备料时要多留一份。研究页上的「每天取用」按类写名字（「蛋白类食物 ×2」），图标轮换这一类里的食物；类名是整合包语言文件里标签的译名（`tag.item.the_winter_rescue.research.protein_foods` 等）。

四类食材按 Frosted Heart 的膳食数据划分。某类营养占一种食物膳食值至少四分之一，它就算这一类：
- 苹果、干海带都算蔬菜。
- 烤马铃薯既算主食也算蔬菜。
- 熟猪排既算蛋白也算油脂。

模组提供 `frostedheart:nutrition/{carbohydrate,protein,vegetable,fat}` 四个物品标签，TWR 的 `research/{staple,protein,vegetable,fat}_foods` 分别引用它们。观察、炖煮实验的材料和居民试吃取料用的是同一套标签。

- **重新生成：** 膳食数据（`src/generated/resources` 与 `src/main/resources` 下的 `data/frostedheart/recipes/diet_value`）改了以后，运行 `python3 Scripts/derived_tags.py` 重新生成标签。
- **一致性检查：** `NutritionTagGameTests`（命名空间 `frostedheart_nutrition_config`）检查标签与已加载的膳食数据是否一致。

炖汤仍用 TWR 的 `research/stews` 标签。早先的四类标签是手写清单，漏了苹果、干海带等，这些观察在来件区显示「先留着」、无法整理，2026-12-13 改为按膳食数据划分。

参见[想法](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/ideas/winter_nutrition.json)、[联络](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/links/winter_nutrition.json)与[项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/winter_nutrition.json)。`src/gametest/resources/twr-nutrition-fixtures` 是这些定义的逐字副本，标签副本在 `src/gametest/resources/data/the_winter_rescue/tags/`。GameTest 覆盖以下几点：
- 熟鸡肉、面包、干海带能整理入档并联络出想法。
- 缺油脂时证据不成立，补上熟猪排后成立。

炖锅实验和试吃取料要在整合包里实机检查。
