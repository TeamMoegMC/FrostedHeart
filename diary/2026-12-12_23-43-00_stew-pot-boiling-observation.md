# 汤锅烧水观察

- 时间｜2026-12-12 23:43:00 +08:00
- 作者｜OpenAI Codex
- 范围｜FrostedHeart 方块观察、记录摘要与研究笔记

## 修改

观察完成时，ObservationSampling.sampleBlockEntity 读取汤锅工作状态、工序和流体。仅正在烧水时增加 context.stew_pot = boiling_water，不复制方块实体 NBT。观察摘要与绘图台共享中英文描述。已更新 docs/knowledge/observations-and-notes.md，包含可直接使用的联络输入。未修改研究项目或整合包。

## 验证

- Java 17 执行 runGameTestServer -PgameTestNamespaces=frostedresearch_observation -PgameTestDirectory=build/pot-observation-test，4 项通过。首轮发现槽位必须声明 observation_type，已补 block 并重跑。
- 在真实汤锅方块实体上设置工序、工作状态和流体，检查烧水、普通锅、停火、做汤、牛奶及空锅。笔记经物品 NBT 往返后仍匹配研究条件和联络槽位。
- 开发包 Caupona 0.4.14 与 Gradle 0.4.13 的 StewPotBlockEntity 及五个内部类字节一致。核对两种语言的构建资源及摘要调用路径。

## 后续

未启动客户端验证实际炉火、观察按键及笔记界面。蒸汽动力项目另行设计。
