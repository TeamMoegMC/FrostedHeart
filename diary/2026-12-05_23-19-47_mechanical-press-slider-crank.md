# 机械冷成型与独立的往复运动研究

- 作者｜Codex（OpenAI，开发与验收）
- 时间｜2026-12-05 23:19:47 +08:00
- 状态｜已实施并部署到研究试玩实例
- 整合包｜TheWinterRescue `028b33ad9`

## 实现

辊压机直接承接齿轮设计。树桩把铁锭锤成铁板时发出一次发现信号，也可通过树桩观察与齿轮设计联络。首试在实验结算时认可当时已掌握的往复运动或机械设计基础。两者皆无时，实验台说明压头的问题，队伍获得原理想法，原轮次等候队伍补足知识。之后用另一局随机拼图和第二次实验验证修正。绘图台定稿才取得正式配方。生产试件留在实验桌，研究阶段无需制作辊压机。

独立原理研究只发 Finding，可先通过齿轮设计联络。最终审阅版的 6 个图元、5 个基准点、画幅与提示已接入正式图纸。尺寸栏以紧凑符号表示曲柄、连杆、待求行程和端位线长，项目页提供完整尺寸。图纸目标弱吸附随 `4ba85693d` 改为 1 GUI 像素。

更新[机械冷成型](../docs/knowledge/mechanical-press.md)、[阶段分支](../docs/knowledge/stages-and-airflow.md)、[实验台反馈](../docs/knowledge/experiment-table.md)、[知识目录](../docs/knowledge/README.md)与[旧档映射](../docs/research/legacy-content-disposition.md)。[实施计划](../plans/2026-12-05_21-37-32_mechanical-press-slider-crank.md)已收尾。

## 验证

- Forge 旧目录预检通过 79 项。阶段测试在实际 Forge 服务器跑完 18 项，涵盖试验结算瞬间持有任一或两种成果、失败后另队取得成果、存读档、重复提交、复拼与复试。[GameTest 日志](../build/mechanical-press-stage-gametest.log)
- 正式整合包的隔离测试世界中预置齿轮设计、实验室和材料。石锤前两击无发现信号，打成铁板后产生一次信号。用树桩物品观察与齿轮设计联络取得想法，核对了原理的提前联络入口。
- 客户端通过绘图台、实验台的正常界面操作：首局排样、首试、失败提示、另开原理项目、用圆规与线段逐笔绘制六个图元、校验并定稿，再回原项目完成另一局排样和复试。两局使用各自生成的盘面。实际实验计时各 200 游戏刻，试件都留在桌上。定稿前制造权尚未授予。[失败后的研究页](../build/mechanical-press-client/press-first-trial.png) · [图纸通过界面](../build/mechanical-press-client/slider-crank-passed.png)
- 定稿后，正式工作台配方接受传动轴、铸铁机壳和铸铁块。测试使用实际 RecipeManager 配方与工作台矩阵取得辊压机，再在世界里放置机器、动力源和工作盆。工作盆实得 2 张铁板，投入 3 个铁锭。第一次测试错用普通铁块，改用配方标签中的铸铁块后通过。[实机记录](../build/mechanical-press-client/progress.txt) · [结论](../build/mechanical-press-client/result.txt)
- 使用正式映射构造 0.6 的完成、仅已领效果、部分投入、无进度四种旧队伍记录，重复协调两次，检查设计和想法归属，新原理单独获得。覆盖记录映射，未加载玩家个人旧世界。
- 正式玩法实例 `The-Winter-Rescue-Research-Playtest-20261112` 已同步生产 JAR 和 12 个整合包文件的任务改动。核对两种语言各 32 个文案键，正式实例只安装生产模组。
