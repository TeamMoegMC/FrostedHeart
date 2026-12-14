# 观察的寒潮与暖流改为读预报栏色带，营养食材与普查植物按模组数据划分，放大镜不再被丢出，演算文本改写

- 时间：2026-12-13 14:08:49 -06:00
- 作者：Claude（Opus 5.5）
- 关联：[天气预报研究](../docs/knowledge/weather-forecast.md#寒潮与暖流的判定) · [观察与研究笔记](../docs/knowledge/observations-and-notes.md)

## 变更摘要

1. **暖流观察不生效。** 项目所有者在预报栏的橙色段观察，记录里没有「当时有暖流过境。」，寒潮则正常。
   - 原因是两边判定方式不同。预报栏带滞后：气温达到暖期门槛（默认 4 °C）后变成暖色段，一直保持到气温跌回 0 °C 左右。观察却按当下气温的瞬时等级判定，要 4 °C 以上才算暖流。暖流峰值默认只有 8 °C，暖色段大部分时间低于 4 °C，所以多半记成平常天气。
   - 寒潮也有同样的落差：冷色段保持到 −2 °C 左右，瞬时判定要低于 −8 °C。寒潮通常够冷，所以不明显。
   - 新增 `WorldClimate#forecastBandNow(ChunkPos)`，读该区块预报栏当前格的色带，与发给客户端的预报数据同源，白幕区块读白幕的预报。观察的 `climate_level`、`climate_event` 改用它，显示什么颜色就记成什么。
   - `climate_event_start` 的取法不变。
   - 城镇的「寒潮 N 级」仍按瞬时等级，没有改。
2. **蔬菜观察显示「先留着」。** 项目所有者观察干海带、苹果，来件区显示「先留着，也许日后有用」，无法整理，也就联络不出寒冬膳食。熟鸡肉和面包正常。
   - 原因是 TWR 的四类食材标签是手写清单，漏了 Frosted Heart 膳食数据里算蔬菜的苹果、干海带等，这些观察没有任何研究用得上。
   - 新增 `Scripts/derived_tags.py`，从膳食数据生成 `frostedheart:nutrition/{carbohydrate,protein,vegetable,fat}`：某类营养占膳食值至少四分之一就算这一类。四个标签分别有 24、54、36、15 种食物。
   - TWR 的四类食材标签改为引用它们，测试夹具同步。
   - 新增 `NutritionTagGameTests`，检查标签与已加载的膳食数据一致。
   - `NutritionResearchGameTests` 改用熟鸡肉、面包、干海带联络，并在补上熟猪排后让四类食材证据成立。
3. **植物普查仍显示缺少记录。** 项目所有者在三个群系观察了草、洞穴藤蔓、苔藓块、杜鹃花丛，植物耐寒谱第一步仍显示「缺少记录」，下方每个记录却写「可用 2 份」。
   - 原因有两层。一是 TWR 的 `surveyed_plants` 是手写清单，只有树苗、花、作物等，漏了草、苔藓、洞穴藤蔓，可阶段说明写的是「花草都算」。二是每个记录位的「可用 N 份」各自独立计数，3 个记录位共用同 2 份记录，凑不出 3 份不同的记录。
   - `Scripts/nutrition_tags.py` 扩成 `Scripts/derived_tags.py`，另外生成方块标签 `frostedheart:plant_temperature`：所有有植物温度数据的方块共 90 种，去掉草方块、下界岩、菌岩、缠根泥土与蜗牛方块。
   - TWR 的 `surveyed_plants` 改为引用它，测试夹具同步。新增 `PlantTemperatureTagGameTests`，检查标签与数据一致。
   - `CropTemperatureResearchGameTests` 改用草、苔藓、洞穴藤蔓完成普查，并确认草方块不算植物。
   - 「可用 N 份」的误导留到研究页改版时一并处理。
4. **放大镜被丢出。** 生存模式下，在背包或箱子里用放大镜观察完，点「留下记录」或「舍弃」后，光标上的放大镜被丢了出去。
   - 原因是记录卡片在按下鼠标时关闭，覆盖层只吃掉了那次按下，松开却落到了容器界面上。原版把「光标拿着物品、在界面外松开」当成丢出。创造模式的光标只在客户端，所以不受影响。
   - `InventoryObservationOverlay` 记下卡片吃掉的那次按下，随后同一按键的松开也一并吃掉，界面切换时清空。
5. **演算说明文本。** 「完成一局演算（%s 个数字）」改为「在绘图台完成一局演算，盘上有 %s 张数字牌，要按顺序消掉。」，绘图台进度改为「%s/%s 局 · %s 张数字牌」，英文同步。

## 验证

- `WeatherForecastResearchGameTests.observationsRecordColdWavesAndWarmCurrents` 改为按色带等级检查，并加了一条真实采样：采样结果要等于该区块预报栏当前格的色带。
- `frostedheart_knowledge_views`、`frostedresearch_observation`、`frostedheart_nutrition_config` 三个命名空间共 26 项全部通过。
- `frostedheart_crop_temperature` 里，`PlantTemperatureTagGameTests` 通过。
- 同一命名空间的 `ThermalCropGameTests.wheatSamplesHeatAtTheCrop` 失败：读到的土壤温度是 18 °C 和 26 °C，预期 −10 °C，两次结果不同。把新标签移走后照样失败，今天的改动也都不涉及温度模型，属于原有问题，未处理。
- 演算文本按项目所有者要求未测试。暖色段里的实际观察、蔬菜观察和放大镜修复都没有进游戏复看。放大镜修复只在客户端，GameTest 覆盖不到。
