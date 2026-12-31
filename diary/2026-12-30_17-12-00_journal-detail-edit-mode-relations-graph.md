# 知识札记：成果详情页、编辑模式、脉络图重做

- 时间｜2026-12-30 17:12:00 −06:00
- 作者｜Claude（Claude Code）
- 状态｜完成
- 范围｜`frostedresearch` 知识札记的详情页、编辑模式和脉络图，`frostedheart` 里视野与数值的名字

按项目所有者批准的[方案](../plans/2026-12-30_14-52-52_journal-detail-edit-mode-relations-graph.md)做。原来看不到全部定义，成果页只有一段正文，脉络图把档案里每一条都当节点，东西一多就看不出想法从哪来、通向哪。

## 详情页

- 三处「展开记录详情」都删了，观察的细节和来源直接接在正文后面。由行为得到的想法补了来源说明。
- 成果按类型画出它解锁的内容：配方照 JEI 的版式，多方块画摆好和成型两个样子并列出材料，视野、工具动作、可用方块和数值一行一条。没有给单个成果写文字，名字都取自已有的翻译；视野新增 6 条。
- 札记右页、脉络图卡片和来件共用 `KnowledgeDetailPage`。视野和数值的名字由 FH 在启动时登记到 `KnowledgeEffectTexts`，没登记的显示编号。

## 编辑模式

- `/knowledge edit [on|off] [玩家]`，权限等级 2，只能看不能改。开关存在玩家身上，每次发数据都再查一次权限，登录时没有权限就清掉。
- 打开后，档案、研究和脉络列出数据包里的全部定义，没解锁的变灰。想法的详情页多出联络、研究项目、触发三段，概率和加成只在有内容时写。
- 联络材料的名字读 `LinkRule.Slot` 的 `title`，没写就按随想提示的句式生成。

## 脉络图

- 想法是中心。研究是从想法往下挂的蓝边，分出成果；联络是黄铜色实线，触发是紫色虚线，都从左往右接到下一个想法。没给已学会的想法当过来源的观察不出现，没学会的想法也不出现。
- `KnowledgeGraphModel` 从札记数据生成方块和线，`KnowledgeGraphLayout` 只管排布，不含 Minecraft 类型。旧档案页的排布引擎绑定旧研究数据，方块大小固定，也不给线让路，所以没有复用。
- 存档只记「由行为触发」，没记是哪一条。`IdeaOriginView` 拿想法的定义对照队伍现有的知识推出来，存档格式不变。
- 鼠标停在一处，它的全部上下游亮起。点想法、成果、观察弹出详情页，点研究的名字转到研究页。

## 没有动的

- 整合包没有改。「这头摇，那头转」（`transmission_machinery`）仍是唯一没有来源的想法，要不要补触发由项目所有者定。
- `design/knowledge_research.md` 仍写着研究项目是图里的节点，这个目录只有项目所有者能改。

## 验证

自动测试，全部通过：

- 新增 `frostedresearch_journal` 7 项：编辑模式的权限、内容和只发给本人，五种成果编码后原样解回，脉络图该画和不该画的内容，整包数据排布不重叠、不穿过方块、结果稳定。
- 研究、整合包内容、城镇、离线推进四组回归共 599 项。
- `frostedresearch_rig_load` 这项可选的性能测量没过，换回改动前的代码同样不过，与这次无关，没有修。

完整整合包客户端里看过中文和英文、最小和最大界面缩放：

- **真的操作出来的：** 观察石磨并收进来件，在桌面联络出想法，用按钮开始和放弃研究，把成果誊写成笔记、读回来件再记入档案，脉络图的悬停、点开、搜索、缩放和旧记录。
- **用指令准备的：** 做到一半的存档里，大部分研究和想法是用指令完成或给的；遗忘想法和成果也用指令。
- **没看的：** 两个真实客户端同队联机，只有自动测试模拟过。卡片左上角的种类颜色是最后改的，只编译过。

## 文档

更新了 [workbench](../docs/knowledge/workbench.md)（详情页、脉络、编辑模式三节）、[state-and-api](../docs/knowledge/state-and-api.md)、[definitions](../docs/knowledge/definitions.md)、[authoring-guide](../docs/knowledge/authoring-guide.md)、[playthrough](../docs/knowledge/playthrough.md)、[observations-and-notes](../docs/knowledge/observations-and-notes.md)、[results-and-access](../docs/research/results-and-access.md)、[chorda-cui](../docs/chorda-cui.md) 和 [GameTest 说明](../src/gametest/README.md)。`docs/research/research-ui.md` 写的是旧研究界面，不用改。
