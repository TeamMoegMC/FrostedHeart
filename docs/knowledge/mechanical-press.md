# 机械冷成型与往复运动

- 状态｜已实现
- 核对日期｜2026-12-28（在整合包客户端里照本页走过一遍，包括首试失败、补做「旋转与直线往复运动」再试的那条路。细节按 2026-12-12 的源码核对）
- 范围｜TWR 辊压机的发现、台架实验、往复运动制图、配方与旧档
- 源码锚点｜`KnowledgeBehaviorBridge.attackBlock`、`StageDefinition.ExperimentReview`、`KnowledgeService.settleExperiment`、`ResearchStages.reviewExperiment`、`DraftingSheet`、`LegacyResearchBridge`

## 取得想法

队伍需要先学会齿轮设计 `the_winter_rescue:bronze_cogwheel_design`。在绘图台联络齿轮设计和树桩观察即可得到机械冷成型想法。观察过金属板能降低联络难度。树桩可用放置的方块或对应物品取得观察。[联络定义](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/links/mechanical_press.json)

手持锤（`hammer_dig`），左击装有铁锭的树桩。每锤都可能领悟，整批概率按三锤分摊。标准精力 25,000 时，三锤的基础累计概率为 1%，普通小齿轮、铸铁机壳的观察各加 2 个百分点。没有观察加成时每锤约为 0.334%。实际概率按操作者的[当前精力](../research/player-energy.md)修正。[行为定义](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/ideas/mechanical_press.json)

## 台架实验

1. 在绘图台用辊压机想法和齿轮设计开题。做一次「用完零件的拼图」，确认后推进到首试。
2. 在封闭实验室的实验台周围留出 5×5、高 5 格的场地。在场地里的两张实验桌上分别摆一根传动杆和一个普通齿轮，在实验台启动试验。计时 200 游戏刻，按 20 TPS 为 10 秒。两件试件在结算后留在原桌上。
3. 首试结算时检查本队有效成果。有「曲柄滑块的往复运动」或「机械设计基础」即可直接回绘图台定稿。若都没有，压头会随轴摆动，实验台显示原因，本队得到往复运动想法。原研究显示「等待研究成果」，提示完成「旋转与直线往复运动」研究或取得「机械设计基础」。此时可在同一绘图台另开项目。
4. 取得任一认可的 Finding 后，回辊压机项目推进，重新完成一次独立出题的「用完零件的拼图」，再带同样的两件试件完成复试。最后在绘图台定稿，解锁工作台合成辊压机的配方 `the_winter_rescue:research/mechanical_press`。[项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/mechanical_press.json) · [设计成果](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/results/mechanical_press_design.json)

## 曲柄滑块行程图

「旋转与直线往复运动」可以在辊压机首试失败后开启，也可以先用齿轮设计联络取得想法。队伍在绘图台开题、绘图、定稿，只取得往复运动 Finding `the_winter_rescue:slider_crank`。机械设计基础持有者仍可独立完成这张图。[原理项目](../../../TheWinterRescue/kubejs/data/the_winter_rescue/frostedresearch/knowledge/projects/slider_crank.json)

图中的曲柄长 15 mm，连杆长 37 mm，滑轨沿水平方向。以曲柄轴心为圆心、曲柄销为圆周点画轨迹，连接曲柄与连杆，再求两端位、连出行程。在每个端位各画一条完整的 6 mm 竖线，滑轨穿过其中点。轴心、曲柄销、滑块销、左竖线下端点和右竖线上端点提供强吸附。两条端位线的其余端点遵循普通目标的 1 GUI 像素弱吸附。[正式图纸](../../../TheWinterRescue/kubejs/data/the_winter_rescue/drafting/slider_crank.json) · [浏览器试画](../../plans/2026-12-05_21-37-32_slider-crank-review.html)

## 生产与旧档

正式配方自上而下使用传动杆、铸铁机壳、硬质金属块（例如铸铁块）。给压机接上动力，在工作盆中用 3 个铁锭可压出 2 张铁板。T2 任务书的辊压机物品任务在铸铁锭任务后开放，奖励全队 1 洞察。新研究开题只检查齿轮设计与想法。[机器配方](../../../TheWinterRescue/kubejs/server_scripts/src/recipes/shaped/change.js) · [板材压制](../../../TheWinterRescue/kubejs/server_scripts/src/recipes/metal.js) · [T2 任务](../../../TheWinterRescue/config/ftbquests/quests/chapters/t2.snbt)

0.6 的 `mechanical_press` 完成记录或已取得的效果 `1d1635e0077042fa` 对应辊压机设计，有部分投入时承接辊压机想法。往复运动单独研究。任务书沿用既有领奖状态。[旧档映射](../research/legacy-content-disposition.md)
