# 知识系统

这里说明观察、想法、成果组成的队伍知识系统，以及绘图台中的记录、学习、联络、传播和分阶段研究。

当前行为以 [`knowledge/` 源码](../../src/main/java/com/teammoeg/frostedresearch/knowledge/)
和生效的数据包为准。人类设计意图见只读的 [`design/knowledge_research.md`](../../design/knowledge_research.md)
；旧研究项目与小游戏仍由 [`docs/research/`](../research/README.md) 说明。

阅读顺序：

第一次游玩可从[开始研究](player-guide.md)入门。设计新项目先看[研究项目设计清单](project-design.md)，再按[研究内容简报模板](content-template.md)记录细节。

1. [状态、API 与生命周期](state-and-api.md)：档案、来件、事件、休眠、历史、权限与系统边界。
2. [定义与联络规则](definitions.md)：数据包格式、有类型的条件、匹配和观察用途扩展。
3. [观察与研究笔记](observations-and-notes.md)：主动采样、实物检索、记录身份和笔记传播。
4. [绘图台操作](workbench.md)：界面入口、筛选、联络、图谱、录入录出与研究页。
   [实验台、实验桌与实验空间](experiment-table.md)：实验台界面、实验桌、场地方框与逐项检查、构建模式、运行与消耗、实验空间互斥、研究所的实验操作岗位。
5. [小炉与实物提交](trial-kilns-and-samples.md)：三配比试烧、当前 run 样品及绘图台消耗提交。
   [试烧小炉与试制风机的模型](prototype-appearances.md)说明方块状态、物品模型和资源包路径。
6. [游戏内检查路线](playthrough.md)：示例包的研究闭环、分支/回环和成果效果。
7. [土制冶炼炉正式路线](earthen-smelter.md)：整合包中的发现、材料准备、试烧与正式解锁。
8. [阶段与风道](stages-and-airflow.md)：阶段选择、可选任务、临时配方与绘图台风道规划。
9. [冶铁炉正式路线](iron-bloomery.md)：材料观察、风道规划、定稿解锁与实际送风。
10. [编写研究内容](authoring-guide.md)：可复制的项目、知识入口、自定义事件及最小验证步骤。
11. [控温实验炉](controlled-furnace.md)：温度、倒计时、样品格与停炉结算。
12. [普通耐火砖正式路线](refractory-brick.md)：原料、参考知识、试烧与批量生产。
13. [探矿镐的使用方法](prospecting.md)说明观察、实验台、探测权限与旧档承接。
14. [阴燃利用](hand-warmer.md)说明寒冷观察、试制铜制手炉、配方权限与旧档承接。
15. [基础隔热容器](thermos.md)说明构想、实验台试制、配方权限与二级研究衔接。
16. [传动机械](transmission-machinery.md)说明冶铁炉成果接续、排样、用料试装与三项设计。
17. [能量核心再利用](generator-t1.md)说明铜锭触发、核心修补和一级能量塔权限。
18. [机械风箱](mechanical-bellows.md)说明手动送风领悟、零件排样和实验室检查。
19. [流体运输](fluid-transport.md)说明取水、倒水、动力泵装配、转速与两端水量检测和研究员代做。
20. [焦炉](coke-oven.md)说明炭堆触发、双样品试烧和焦炉成形权限。
21. [材料混合](material-mixing.md)说明齿轮设计接续、实验台装配和动力搅拌器权限。
22. [简单机械](simple-machines.md)说明动力石磨、动力锯、鼓风机和四叶转子设计。
23. [机械冷成型与往复运动](mechanical-press.md)说明树桩发现、台架试验和曲柄滑块行程图。
24. [天气预报研究](weather-forecast.md)说明出生自带的一天预报、寒潮与暖流观察、三天与五天预报和老存档补发。
25. [作物温度研究](crop-temperature-research.md)说明田间作物与全部植物两档温区、暖房和温室实验，以及土壤温度计的门控与旧档承接。
26. [食物营养研究](nutrition-research.md)说明联络或观察营养不良住宅开题、四类食材、炖煮实验和居民试吃。
27. [红外半径研究](infrared-research.md)说明 16/32/64 格三档、能量塔与住宅观察字段和逐档加重的实验与协作。
28. [简易高炉](blast-furnace.md)说明出炉触发、砂质样机碎裂、耐火样机试烧和 27 块高炉砖接续。
29. [蒸汽动力](steam-power.md)说明汽缸装配、曲柄滑块、青铜机组运转和旧实物奖励。
30. [蒸汽能量塔](generator-t2.md)说明登记换热管和气温计、关阀与开阀测温、研究员代做、U 形管图，以及在一级塔上直接升级。
31. [玫瑰石英与电子管](electron-tube.md)说明三道红石试验、研究员布线、机械手与动力臂和[动力合成器](electron-tube.md#动力合成器)。三类现场实验的登记方法见[实验记录本](workbench.md#实验记录本)。
32. [风力利用](wind-utilize.md)说明三叶风轮图纸、原地改进、直制布质风机与实际带轴验收。
33. [受热混合](heated-mixing.md)说明烈焰人燃烧室的试制、氧化镁粉的来路和搭二级塔的高耐火砖用量。
34. [粉碎轮、发电与炼钢](power-and-steel.md)说明第一对粉碎轮、引擎带发电机的接法和发电量、坩埚的供电与炉温。
35. [电路、电解与工程块](circuits-and-electrolysis.md)说明电路底板和伺服器控制器的流水线、电解槽的供电要求、工程块的装配和炼铝路线。
36. [精密构件与蒸汽加热器](precision-and-steam-heating.md)说明实验室里的第一个精密构件、研究期间借用的加热器、通汽前后的判定和二级塔要几台锅炉。

打开绘图台默认进入知识札记，有进行中的研究时进入「研究」栏。在研究列表里选中一项研究，右页就是它的成果、概述、前置和步骤。按已配置的观察键（默认 N）检视世界目标、无目标时的手持物品或容器中的悬停物品。放大镜也可长按右键观察，物品检视时间减半；具体规则见[观察与研究笔记](observations-and-notes.md)。数据包作者可从 [示例数据包](example-datapack/)
开始；该示例不随模组自动加载。修改实现时运行本轮知识测试，更新对应文档并追加 [`diary/`](../../diary/README.md) 记录。

[灵感](inspiration.md)说明玩家主动联络的单份中间材料、消耗、持有与数据包格式；它与永久Idea是两种机制。
