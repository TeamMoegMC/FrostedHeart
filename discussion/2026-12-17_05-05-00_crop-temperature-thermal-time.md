# 作物温度对照与有效积温设计草案

- Time: 2026-12-17 05:05:00 UTC+00:00
- Author: Codex（OpenAI，调查与设计）
- Related: [现行施肥规则](../docs/climate/crop-fertilization.md) · [本轮温度调整](../diary/2026-12-17_05-02-11_crop-traits-and-temperature.md#棉花与作物温度)

**建议先用棉花验证积温。** 玩家在白天供暖数小时，应能保留这段时间获得的发育进度。过冷时暂停，过热时减速，冻害另行判断。下面分别记录现状、农业依据和待验证方案。

## 1　基础温度快照（℃）

游戏三列依次为自然生长、骨粉可用和存活范围。现实两列为 FAO EcoCrop 的 Optimal 和 Absolute，后者描述农业气候适应范围，不能推算一次寒潮持续多久会致死。链接指向所选物种。空缺表示物种不确定、缺可靠同口径资料或没有现实对应。

| 作物 | 方块路径 | 游戏生长 | 游戏骨粉 | 游戏存活极限 | 现实适宜 | 现实极限 |
|---|---|---:|---:|---:|---:|---:|
| [黑麦](https://ecocrop.apps.fao.org/ecocrop/srv/en/dataSheet?id=1929) | `rye_block` | 2～26 | 12～22 | -25～30 | 15～20 | 3～31 |
| [白萝卜（芜菁）](https://ecocrop.apps.fao.org/ecocrop/srv/en/dataSheet?id=3881) | `white_turnip_block` | 2～22 | 12～22 | -10～30 | 10～17 | 7～30 |
| [小麦](https://ecocrop.apps.fao.org/ecocrop/srv/en/dataSheet?id=2114) | `wheat` | 5～30 | 15～24 | -5～35 | 15～23 | 5～27 |
| [甜菜根](https://ecocrop.apps.fao.org/ecocrop/srv/en/dataSheet?id=514) | `beetroots` | 6～26 | 14～22 | -5～30 | 15～25 | 4～35 |
| [马铃薯](https://ecocrop.apps.fao.org/ecocrop/srv/en/dataSheet?id=1971) | `potatoes` | 7～26 | 14～22 | -2～32 | 15～25 | 7～30 |
| [胡萝卜](https://ecocrop.apps.fao.org/ecocrop/srv/en/dataSheet?id=871) | `carrots` | 5～28 | 16～24 | -5～32 | 15～24 | 3～30 |
| [南瓜茎](https://ecocrop.apps.fao.org/ecocrop/srv/en/dataSheet?id=821) | `pumpkin_stem` | 12～30 | 22～26 | 0～35 | 17～30 | 6～40 |
| [南瓜果实](https://ecocrop.apps.fao.org/ecocrop/srv/en/dataSheet?id=821) | `pumpkin` | 12～32 | 18～28 | -40～35 | 17～30 | 6～40 |
| [西瓜茎](https://ecocrop.apps.fao.org/ecocrop/srv/en/dataSheet?id=708) | `melon_stem` | 15～35 | 22～28 | 5～38 | 20～35 | 15～40 |
| [西瓜果实](https://ecocrop.apps.fao.org/ecocrop/srv/en/dataSheet?id=708) | `melon` | 15～35 | 22～30 | -40～38 | 20～35 | 15～40 |
| 橡胶草 R | `rubber_dandelion` | 6～26 | 14～22 | -20～30 | 约20（建植） | — |
| 野生橡胶草 R | `wild_rubber_dandelion` | 6～26 | 14～22 | -40～30 | 约20（建植） | — |
| [亚麻](https://ecocrop.apps.fao.org/ecocrop/srv/en/dataSheet?id=7336) | `flax` | 12～30 | 22～30 | 0～35 | 16～24 | 5～30 |
| [野生亚麻](https://ecocrop.apps.fao.org/ecocrop/srv/en/dataSheet?id=7336) | `wild_flax` | 12～30 | 22～30 | 0～35 | 16～24 | 5～30 |
| 工业大麻 H | `hemp` | 12～30 | 22～30 | 0～35 | 13～25 | — |
| [棉花](https://ecocrop.apps.fao.org/ecocrop/srv/en/dataSheet?id=1160) | `cotton` | 16～34 | 22～30 | 0～40 | 22～36 | 15～42 |
| [竹子](https://ecocrop.apps.fao.org/ecocrop/srv/en/dataSheet?id=493) | `bamboo` | 12～32 | 22～30 | 5～42 | 22～28 | 9～32 |
| [可可豆](https://ecocrop.apps.fao.org/ecocrop/srv/en/dataSheet?id=2074) | `cocoa` | 18～34 | 24～32 | 15～40 | 21～32 | 10～38 |
| [甘蔗](https://ecocrop.apps.fao.org/ecocrop/srv/en/dataSheet?id=1884) | `sugar_cane` | 20～36 | 24～32 | 10～42 | 24～37 | 15～41 |
| [仙人掌](https://ecocrop.apps.fao.org/ecocrop/srv/en/dataSheet?id=8094) | `cactus` | 20～45 | 28～38 | 5～50 | 18～26 | 10～30 |
| [核桃果实](https://ecocrop.apps.fao.org/ecocrop/srv/en/dataSheet?id=2315) | `walnut_fruits` | 14～34 | 24～32 | 5～36 | 15～30 | 7～40 |
| [无花果果实](https://ecocrop.apps.fao.org/ecocrop/srv/en/dataSheet?id=1071) | `fig_fruits` | 16～36 | 26～32 | 5～38 | 16～26 | 4～38 |
| 枸杞果实 | `wolfberry_fruits` | 12～32 | 22～32 | 5～36 | — | — |
| 甜浆果 | `sweet_berry_bush` | 4～24 | 12～20 | -40～30 | — | — |
| 海带 | `kelp` | 5～24 | 12～20 | 0～28 | — | — |
| 红蘑菇 | `red_mushroom` | 2～24 | 10～20 | -50～30 | — | — |
| 棕蘑菇 | `brown_mushroom` | 2～24 | 10～20 | -50～30 | — | — |
| 瓶子草 | `pitcher_crop` | 12～30 | 22～26 | 5～35 | — | — |
| 火把花 | `torchflower_crop` | 16～36 | 22～32 | 5～45 | — | — |
| 发光浆果 | `cave_vines` | 12～30 | 18～26 | -40～35 | — | — |
| 下界疣 | `nether_wart` | 30～50 | 30～50 | 20～60 | — | — |

白萝卜按英文 White Turnip 对应芜菁。南瓜采用 Cucurbita pepo，竹子采用普通竹，仙人掌采用梨果仙人掌，棉花采用陆地棉。野生亚麻借用栽培种数据。果实与茎分列，现实列均指整株。海带应核对水温，蘑菇需要区分菌丝生长和出菇。

- R 参考[俄罗斯橡胶草田间建植研究](https://www.collectionscanada.gc.ca/obj/thesescanada/vol2/OGU/TC-OGU-8847.pdf)，约 20℃ 是幼苗建植观察值。
- H 参考[工业大麻纤维与农业综述](https://bioresources.cnr.ncsu.edu/wp-content/uploads/2025/05/BioRes_20_2_5030_Basak_Review_Industr_Fib_Hemp_Anatomy_Ag_Valoriz_Bioproducts_24229.pdf)，采用营养生长气温。

**如何读表。** 黑麦和胡萝卜现在可以在较低温度下生长，西瓜茎与果实已统一。竹子上限与参考种一致。可可的骨粉区覆盖现实适温的偏暖部分。亚麻、工业大麻和棉花均使用 22～30℃ 的骨粉区，但亚麻的现实适温仅有 22～24℃ 与之重叠。优先单独校准亚麻。仙人掌的 45℃ 上限对所选参考种偏高，先确认原型再调参。

## 2　游戏目前怎样决定生长

快照读取 [生成配方](../src/generated/resources/data/frostedheart/recipes/plant_temperature/) 和[手写棉花配方](../src/main/resources/data/frostedheart/recipes/plant_temperature/cotton.json)。省略字段按 PlantTempData 和 PlantTemperature 补齐，默认生长 0～40、骨粉 10～40、存活 −10～40℃。表中未施肥，未叠加天气。方块有配方不保证它响应骨粉或走同一生长事件。

[WorldTemperature](../src/main/java/com/teammoeg/frostedheart/content/climate/WorldTemperature.java) 先检查露天降雪和暴雪限制，再用作物位置的温度和土壤修正后的配方，依次判定骨粉、生长、存活、死亡状态。禁用死亡的配方可继续存活。

[ClimateCommonEvents](../src/main/java/com/teammoeg/frostedheart/content/climate/event/ClimateCommonEvents.java) 的作物事件还检查天光。一般生长区放行概率为 min(1, 1/growSpeed)，骨粉区为 min(1, 3/growSpeed)。即使没有使用骨粉，温区也影响自然生长。放行后仍有原版判定。仅存活时有 1/3 的事件分支尝试把符合条件的作物重置为默认状态。因此 grow_time_days 是概率参数，不能直接当作保证收获日。

## 3　积温怎样预测发育阶段

### 从温度到度日

[FAO AquaCrop 第 3.3 节](https://www.fao.org/fileadmin/user_upload/faowater/docs/AquaCropV40Chapter3.pdf#page=19) 用热量时间描述发育。选定起算事件（播种、出苗或开花），给定发育基温 Tb 和上限 Tu，累计每天的有效温差，单位为 ℃·日。活动积温会把达标日的整日均温计入，有效积温只计超过基温的部分。例如均温 20℃、基温 10℃，一天分别贡献 20 和 10℃·日。

| 方法 | 每日计算 | 主要影响 |
|---|---|---|
| 日均截断 | Tm=(Tmax+Tmin)/2，GDD=max(0,min(Tm,Tu)−Tb) | 昼夜跨越基温时，冷夜会抵消部分白天热量 |
| 先截断极值 | 分别把高低温限制在 [Tb,Tu]，再求均值减 Tb | 可抑制极热峰值，也会抬高冷夜的估计 |
| 分时积分 | 各时段 max(0,min(T,Tu)−Tb) × 时长占一天的比例，再求和 | 适合温室间歇加热，需知道温度持续时间 |

例取 Tb=10、Tu=30，低温 4℃ 持续 18 小时，高温 28℃ 持续 6 小时。三种算法依次得到 6、9、4.5℃·日。只有分时法用到了供暖时长。不能把用一种算法拟合的成熟阈值原封不动搬到另一种算法里。

线性封顶模型在超过 Tu 后仍按最大速率积累。热害导致发育减慢时，应额外引入下降段。发育基温、最适温、停止发育的高温和组织致死温度各有不同作用。低温下当天贡献通常为零，已经长出的叶片不会因负积温自动消失。

### 棉花的田间实例

[俄克拉何马州立大学推广资料 PSS-3002，表 1](https://extension.okstate.edu/fact-sheets/print-publications/pss/utilizing-heat-units-in-oklahoma-cotton-production-pss-3002.pdf) 使用 DD60，基温 60℉（约 15.56℃）。积温是温差乘时间，华氏度日乘 5/9 即为摄氏度日，换算时不用减 32。

| 起点 → 终点 | DD60（℉·日） | 约合 ℃·日 |
|---|---:|---:|
| 播种 → 出苗 | 50～60 | 28～33 |
| 出苗 → 初蕾 | 425～475 | 236～264 |
| 初蕾 → 初花 | 300～350 | 167～194 |
| 播种 → 初花 | 775～850 | 431～472 |
| 开花 → 对应棉铃吐絮 | 850～950 | 472～528 |
| 播种 → 可采收 | 2200～2600 | 1222～1444 |

前三行是分段估计，第四行是从播种累计的独立经验范围，不能再加一次。第一颗棉铃吐絮后，全田仍需时间达到采收条件。若每天均温 25℃，按简单 DD60 估算，日增约 9.44℃·日，初花约需 46～50 天。这个算例假定温度稳定，不能直接作为游戏天数。

### 哪些因素会使积温预测失准

[APSIM 小麦模型综述](https://docs.apsim.info/model/WheatReview) 讨论春化与光周期的相互作用。冬性麦类若缺少低温经历，持续加热也未必能按期抽穗。短期冻害与春化需分开记录。出苗阶段更应关注土温，之后可采用冠层附近气温。缺水、弱光和养分不足会影响产量，达到发育阈值不能保证高产。果树休眠解除所需的冷量应另算。

校准时固定品种、起算点、测温位置和算法。收集不同播期的逐时温度与实测出苗、开花、采收日期。对候选基温分别计算各阶段热量，选跨播期误差小的一组。留出另一个年份检验预测日期的平均绝对误差。缺少高温样本时应保留上限不确定性。

## 4　游戏方案与验收（未实现）

建议按游戏时间分段累计。每段贡献为 r(T) × 模拟刻数 / 24000。以棉花演示，暂取 16℃ 为零速基点、22～30℃ 为平台、34℃ 为高温零速点。候选曲线取自当前配方，尚未经过田间拟合。

| 温度 T | 每游戏日有效度日 r(T) | 恒温下到 42 度日所需时间 |
|---|---:|---:|
| T≤16 或 T≥34 | 0 | 暂停 |
| 16<T<22 | T−16 | 19℃ 时 14 天 |
| 22≤T≤30 | 6 | 7 天 |
| 30<T<34 | 6×(34−T)/4 | 32℃ 时 14 天 |

42 来自 7 个目标游戏日乘平台速率 6。这里主动选择七天作为设计目标，迁移前应实测旧版收获时间分布。16 和 34℃ 在新曲线上恰好零速，会改变边界手感。若要保留端点生长，应把零速点放在区间外。

- **生长阶段**。以田间累计中点比值估算，初花约占全程 812.5/2400≈34%，映射到约 14.2 游戏度日。棉花有八个年龄、四张贴图，初花可作内部校准节点。不要让首次露白就等同于整株成熟。具体年龄阈值需结合美术验证。
- **肥料与天气**。自然生长改用曲线后移除原三倍放行奖励，避免重复加速。骨粉仍需满足使用温区，成功后把进度同步到新年龄下限。普通低温暂停，取消仅存活时的随机回退。致死、暴雪和天光检查独立处理。
- **存档和成本**。试验只覆盖棉花。按区块保存位置、方块类型和阶段余量，按固定模拟时间采样，供暖切换时分段。卸载期间暂停，重载不按当前温度补算，破坏或换种清除记录。跨阶段保留余量，成熟后封顶。旧存档按已有年龄下限初始化。
- **验证**。25℃ 恒温七天应达到 42；19℃ 与 32℃ 七天都只到 21；每天半日 25℃、半日 12℃ 应在第十四天成熟。将采样间隔减半，比较成熟时间误差。测试骨粉后重载、收割重种、跨区块热源和暴雪，确认无重复计热。分别记录大田的服务器刻耗时与存档增量，再决定是否推广。
