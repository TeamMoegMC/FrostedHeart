# 蒸汽能量塔

- 状态　Current，按源码与正式包定义核对
- 核对日期　2026-12-21
- 范围　《冬季救援》二级塔的想法、实验、研究员代做、图纸和旧档
- 实现　[项目 `the_winter_rescue:generator_t2`](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/generator_t2.json)、[FieldMeasurement](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/FieldMeasurement.java)、[SteamHeatTrial](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/SteamHeatTrial.java)、[FoldlineGame](../../src/main/java/com/teammoeg/frostedresearch/knowledge/game/FoldlineGame.java)

## 开题

先检视灶台上正在烧水的汤锅，取得「水的沸腾」。再观察本队正常燃烧的一级塔即可获得想法。也可在绘图台联络这条沸水观察和一级塔建造设计，铸铁锅炉观察可降低难度。开题同时检查一级塔建造、普通耐火砖生产和简易高炉建造成果。蒸汽动力可以并行研究。

开题后「准备换热管」直接提供临时配方，点击进入下一阶段。用四块殷钢板、两块铜板和一根 Create 流体管道制成两只 `frostedresearch:trial_exchanger`。结题或放弃时收回临时配方，实物保留。

## 手动输热实验

进入「蒸汽输热」阶段后，自选场地按下图搭建。每列占一格，整套装置可水平旋转。玩家的位置和场地地板可以自行安排。 [试验换热管的思索](../../../TheWinterRescue/kubejs/client_scripts/src/ponder/frostedheart/generator.js)

| 高度 | 1 | 2 | 3 | 4 | 5 | 6 | 7 |
|---|---|---|---|---|---|---|---|
| 2 | | | | | | | 温度传感器 |
| 1 | 铸铁锅炉 | 近端换热管 | 流体管道 | 流体管道 | 流体管道 | 流体管道 | 远端换热管 |
| 0 | 铸铁燃烧室 | 营火 | | | | | |

对空气右击实验记录本选择蒸汽能量塔研究，再持本右击营火上方的近端换热管。研究系统根据旁边铸铁锅炉的位置确定朝向。给锅炉添水，给燃烧室和营火加燃料，点燃营火。检查四根 Create 流体管道直通。试验中缺件或断管的位置会高亮。温度传感器用 `frostedheart:temperature_sensor`，红石阈值与测温无关。 [实验记录本的操作](workbench.md#实验记录本)

1. 关闭近端阀门。锅炉有蒸汽且营火燃烧时，每 20 游戏刻读取一次传感器的实际气温，取五次平均值作为基准。
2. 收到开阀提示后，空手右击高亮的近端换热管。每次供热从锅炉扣除 10 mB 蒸汽。远端用 `MinecraftGameplayFields.upsertSphere` 在 1.25 格半径内提供 8 °C 局部温升。流动按整条试验管路结算。数值为玩法常量。
3. 记录本与绘图台显示基准气温、当前气温和连续达标次数。连续十次高出基准至少 5 °C 即自动关阀、完成 `steam_heat`。最后一次读取先结算结果，成功后不再扣蒸汽。断管、停火、断汽或区块卸载时停止放热，保留已经取得的基准，恢复后重新累计连续读数。重新登记换热管后重测基准。

## 委托研究员

在 7×7×5 场地的主实验台选择蒸汽输热并授权一名研究员。图中的装置沿实验台近侧横向布置，实验台在第 4 列后面。镇仓备齐尚未摆放的设备、水桶和两处热源所需的燃料。研究员按实验台方框领料搭建、供水、退回空桶、添燃料、点火和操作阀门。玩家接手后自己添料及操作阀门。两种路线共用 `SteamHeatTrial` 的测温判据，测温时装置区块须实际运行。 [主实验台的操作权与交付](experiment-table.md#多设备实验和操作权)

## 图纸与旧档

实验通过后回绘图台，依次完成 `nesting_fill` 和[转镜子](authoring-guide.md#折线图纸校核)的 U 形管图。实心箭头从底部中央向上发射。用至多十面镜子让六段蒸汽管全部受热，再把射线引向顶部中央的空心箭头。重复经过同一段只计一次。右侧分别显示受热段数和出口状态。两项同时满足才能定稿。

同一绘图台可继续上次的十二镜位草稿。旧图纸的镜位数量不符时，未完成的任务从新底稿开始，已完成的任务保留完成状态。使用一键完成时，服务器校验并保存符合条件的布局。

定稿授予二级塔成形、输热管及蒸汽充气机三项权限。对殷钢块思索可查看七层建筑。研究过程不拆一级塔，实际升级仍要重新搭建，原有塔芯可复用。

`LegacyResearchBridge` 按旧 `generator_T2` 的 `5c48befb1df4af1`、`2416a9bba39e4e5e`、`ac97c8c704e24f71` 分别承接搭建与两条配方。0.6 已完成的队伍继承三项成果和下游完成资格，有投入的未完成队伍获得想法。高压蒸汽动力仍另需蒸汽动力。
