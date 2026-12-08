# 铁匠铺：熔炉、高炉与岗位线程

- Author: Codex
- Time: 2026-12-02 UTC
- Status: completed; compile and 30 Forge GameTests passed

## 实现

新增 BlacksmithBlock/BlacksmithBlockEntity/BlacksmithBuilding，核心 ID frostedheart:blacksmith，建筑类型 blacksmith，复用 AbstractWorkshopBlockEntity、WorkshopMenu/WorkshopScreen、仓库供料、样板、阈值和进度。核心获取方式沿用合成工坊：创造栏或 /give，未增加获取配方。

有效带门封闭房间扫描普通熔炉和高炉数量，每台机器1岗位，合格在岗居民每人1线程。全部配方共用居民线程；熔炉样板的线程总和不超过熔炉数，高炉样板总和不超过高炉数，机器容量不能跨类型借用。扫描机器拆除后立即限制岗位和容量，沿用既有房间刷新和道路资格。未引入额外燃料、温度或时间系数，生产周期沿用工坊默认20工作量。

WorkshopEngine 保留原调用签名并新增类型容量回调，批量轮转均分有限线程，固定槽位顺序分配余数；原始无限类型容量仍得到原来的商/余数结果。AbstractWorkshopBlockEntity 新增受保护类型容量钩子；现有合成工坊行为不变。

接入方块/实体、城镇类型与管理 Codec、管理卡片、城镇及工具标签，提供方块/物品模型、掉落与中英文文本。所有炉数和岗位信息随已有建筑存档保存，样板和进度仍在 Workshop NBT。

## 验证

- bash gradlew --offline compileJava compileGameTestJava：成功，1m24s。
- JAVA_TOOL_OPTIONS='-Xmx3G -XX:+UseG1GC' bash gradlew --offline runGameTestServer -PgameTestNamespaces=frostedheart_blacksmith,frostedheart_crafting_workshop,frostedheart_workshops,frostedheart_patterns -PgameTestDirectory=build/blacksmith-gametest：All 30 required tests passed，成功，3m5s。
- BlacksmithGameTests 的8项覆盖两种机器扫描/拆除、原生岗位分配、真实子类混合冶炼生产和道路停止、高炉不能供给普通熔炼、拒绝/注入合成样板、同类多样板限额公平分配、建筑/管理 Codec 和卡片、拆除返还。另22项既有工坊/样板回归通过。
- 资源 JSON 和 git diff --check 通过。未另行启动客户端进行铁匠铺界面实机检查；界面复用现有工坊。

## 文档与范围

更新 docs/town/workshops.md、docs/town/README.md。检查模组与 shared/TheWinterRescue：无同名 blacksmith 注册，伴随仓库未发现 AGENTS.md，未修改伴随仓库。保留此前未提交的工坊/样板改动，没有删除其他文件或自动提交推送。
