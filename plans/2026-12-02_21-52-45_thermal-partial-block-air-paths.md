# 非整块方块的换热与通风方案评审

- Time: `2026-12-02 21:52:45 +08:00`
- Authors: `小怪（OpenAI Codex，方案设计与源码核对）`
- Status: `completed`（风道末端已修复，验证边界见结论）
- Scope: 火把、上下半砖、双半砖、楼梯、门与活板门、漏斗，含水状态，出热口和局部取温。
- Related: [热场运行合同](../docs/climate/thermal-runtime-control.md) · [历史架构与精度比较](../docs/climate/thermal-gameplay-representation-exploration.md) · [既有半砖通风测试](../src/gametest/suites/thermal-engine/com/teammoeg/frostedheart/content/climate/thermal/runtime/minecraft/TiledThermalVentilationGameTests.java)

## 原设计与现有实现

2026-09-09 的提交 `f3f6b0e8c` 已记载整格通风率与独立材料储热。[热模拟原设计](../docs/climate/thermal-runtime-architecture-and-optimization.md)。每个方块状态复用现有通风值 `V`（0～100）。`V=0` 封住空气路径，`V=100` 让空气按畅通状态传热，中间值给局部通路增加阻力。本体仍有一份独立的焓和材料导热率，因而暖气可以经过较冷的漏斗，漏斗也能从暖气吸热。空隙按相连空气估温。运行时直接使用已经编译好的通风值和风道。

| 方块 | 当前分类值 |
|---|---|
| 普通火把、墙火把 | 100，沿用空碰撞形状的取值 |
| 漏斗、干燥的单半砖、楼梯 | 75，沿用部分碰撞形状的经验默认，各方向共用 |
| 双半砖、完整实心方块 | 0 |
| 门、活板门、含水方块 | 沿用已有规则，门和活板门按开关取 100 或 0，含水状态取 0。材料和液体照常参与换热 |

`StateStaticThermalResolver.ventilation` 已提供上述分类。`AirRouteCompiler` 已用各通风段的阻力求整条路径的导热率。因此 `V=75` 是一个局部经验参数，整条通道的热流还由端点、长度及温差决定。[分类实现](../src/main/java/com/teammoeg/frostedheart/content/climate/thermal/profile/minecraft/StateStaticThermalResolver.java) · [风道实现](../src/main/java/com/teammoeg/frostedheart/content/climate/thermal/topology/AirRouteCompiler.java)

## 需要验证的实际问题

先用等温、关闭供热的火把，对照空通道测另一侧的空气升温和冰面吸热，分别检查空气到空气、空气到材料两条路径。再用冷火把或冷漏斗测本体吸热。若 `V=100` 仍表现为堵热，定位已有风道的端点解析、相邻材料暴露面和去重，修复漏接的路径。若启用火把供热，沿用 `SOURCE_MATERIAL` 记入本体一次。比较现状和原型时，同时记录稳态 CPU、成排放拆时的拓扑重建耗时、驻留内存及各端热量收支。

## 可接受的几何误差

上下与水平共用一个通风值，所以竖井中的漏斗也会被估作上下透气。原版 1.20.1 五种漏斗朝向的几何核算显示，斗内凹槽只通上方，外侧空间绕到四周和下方。现有整格模型将这两处空隙折算到同一通风值。

相邻的同高半砖和上下错位半砖也会得到相同的空气通路。现有八分体给出的几何参照分别是共用侧面开口 `1/2` 和 `0`。若实测显示错位半砖漏热足以影响房间密封或冰的融化，仅对半砖、楼梯复用已有面掩码修正开口重叠。普通漏斗继续用单值。形状核算供精度对照，参数定标和游戏内成本待原型测量。[半砖形状模板](../src/main/java/com/teammoeg/frostedheart/content/climate/thermal/profile/ResolvedThermalSignature.java)

## 封闭单格通道的实测结果（2026-12-02）

临时 Forge GameTest 在同一坐标依次放置空气、地面火把和石头。以石头围住一格宽通道，顺序为加热空气格、对照格、普通冰。全部从 −5°C 开始，只在第一格空气每模拟秒输入 200 J，推进 180 秒。区域几何和风道由 `ThermalMaterialBehaviorGameTests.Simulation` 编译，使用固定焓求解器读取冰本体的净焓增量。

| 对照格 | 通风值 | 180 秒后冰增加的热量 |
|---|---:|---:|
| 空气 | 100 | 889.5033 J |
| 火把 | 100 | 0.01531 J |
| 石头 | 0 | 32.7363 J |

火把组在该布局的 `activeRouteCount()` 为 0。通道终止于冰面，几何中的另一个空气风道端点缺失。当前材料接触面算法同时把火把与冰的直接接触面积算成 0。已有通风值足以描述火把，这个用例暴露的是可通风材料格与后方受热表面的连接问题。审核范围可以缩到这类风道末端。布局变体和修复后的数值另行验证。测试夹具和原始日志在 `build/torch-ice-ab-check/`。

## 风道端点的因果对照

在 Forge GameTest 中把注热位置向上游移一格，与火把之间固定保留一个空气格。初温 −5°C，连续 180 个模拟秒向上游空气输入 200 W。用普通石壁和六面导热率均设为零的试验石壁各运行四种摆法，记录冰本体的净焓增量。下表是绝热壁工况。

| 中间格 | 冰的位置 | 有效间接换热边 | 冰增加的热量 |
|---|---|---:|---:|
| 空气 | 紧邻 | 0 | 752.224 J |
| 火把 | 紧邻 | 0 | 0 J |
| 空气 | 隔一格空气 | 0 | 478.367 J |
| 火把 | 隔一格空气 | 1 | 626.919 J |

紧贴时火把 `V=100`、`middleRouted=true`，火把从 −5°C 升至 −4.679°C。冰 `iceRouted=false`，共用面的材料接触比例为零。`AirRouteCompiler.Component.advance` 登记空气端口，或继续遍历通风值大于零的相邻材料。它在通风值为零的冰面前结束搜索。`publishRoutes` 只给通路成员登记通风路径，`BrickTopologyCompiler` 的间接空气到材料换热只会加到这些成员中的材料。常规空气格紧贴冰时，求解器通过直接的空气–材料面换热。

增设空气格后，风道有了第二个空气端口，且新增的空气格与冰面直接换热。普通石壁组中紧贴火把的冰也吸收了 0.00727 J，绝热壁使这个余量归零。原始记录在 `build/torch-ice-route-cause/face-isolation.log`，第 936～944 行。该试验覆盖单格通道水平端面。

## 实施结论

已复用原通风率和材料焓，为风道尽头暴露的材料表面编译换热连接。上面的故障核算记录修复前行为。绝热外墙的跨 Section 对照中，火把紧贴冰面在 180 秒内向冰传递 1202.43 J，实心绝热墙为 0 J。[当前行为](../docs/climate/thermal-runtime-control.md)和[开发验证](../diary/2026-12-04_03-25-00_thermal-development-and-validation.md#风道末端换热)分别记录实现合同与实际代价。
