# 实验桌：材料与产物搬到世界里，标签显示具体物品

- 时间：2026-12-01 17:00:00 -0600
- 作者：Claude（Anthropic Opus 5.5），实现与实机测试；需求与取舍由项目所有者在对话中确定
- 状态：已完成，未提交
- 范围：FrostedHeart `research-261108`（实验桌、实验台接入、标签显示、实验台界面与世界内反馈）；整合包（手炉、保温杯、传动机械补场地，五项实验的说明文字）
- 方案：[实验桌：材料与产物搬到世界里，标签显示具体物品](../plans/2026-12-01_14-39-07_experiment-bench.md)

## 完成

- **标签显示具体物品**（[
  `TagMembers`](../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/TagMembers.java)）：
    - 物品、方块、生物、群系标签与工具类型都能列出成员，标签重新加载时清缓存。
    - 服务端写出的文字用标签译名，没有时写成员名或「铜板等 3 种」，只有空标签才显示 `#id`。
    - 界面、提示面板和桌上标签里的名字与图标每秒轮换，悬停列出全部，点图标查 JEI。
- **实验桌方块** `frostedresearch:experiment_bench`：
    - 放整组、补满、潜行放一个、空手取回，拒绝换物，拆掉掉落。
    - 锁记着实验台、本次实验编号和用途，以实验台是否仍持有为准，三处核对。
    - 台面渲染，四种音效，合成配方，雪层与 Create 不可移动标签。
- **桌数与分配**（[
  `ExperimentBenches`](../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentBenches.java)）：
    - 只看定义算出要摆几张，标签一组上限不同时给范围。
    - 分配是确定的：物品 → 标签 → 工具；能正好凑够就用最少的桌子正好凑够，凑不出再挑能整桌用完的最满的一张、多出最少的一张；产物先放空出的桌子，再放空桌。
    - 运行中核对持有的桌子，缺了能换就整体换过去，不能就暂停。
- **数据**：
    - `result` 可以写一组；材料、产物各至多 16 项，桌子至多 32 张。
    - 场地方块不能要求实验桌，也不计实验桌。
    - 有材料或产物却没写场地时补默认 5×5×5 并记警告。
- **实验台**：
    - 没有物品格；开始时锁桌，完成时才用掉材料、放产物；停止、改选、研究结束、拆台都不用掉任何东西。
    - 实验空间互斥：已开始的实验占着它的方框，不分队伍。
    - 旧存档的格子物品收进「待取回」，下次本队玩家使用时交还一次。
    - 网络协议 `experiment-bench-1`。
- **客户端**：
    - 界面去掉左侧面板，宽 320–560，GUI 缩放 5 也是宽布局。
    - 新增实验桌一组，带图标的行高 18。
    - 预览按用途给每张桌子描框，准星对着的桌子（12 格内）写一行用途，重叠的进行中方框画成紫色。
    - 提示面板加实验桌一组和颜色说明；实验台上方写明缺材料还是缺空桌；札记列出实验桌需要。
- **整合包**：手炉两种配方、保温杯、传动机械补上 5×5×5 场地；流体运输、探矿、手炉、保温杯、传动机械的说明改成摆实验桌。
- **测试**：
    - GameTest `ExperimentBenchGameTests`（6 项）。
    - m5 的 `ExperimentBenchRunGameTests`（6 项），并改写 `MergedRunDeviceGameTests` 的 4 项实验台测试。
    - 实机脚本改为在世界里摆实验桌，新增 6 个情形；AgentBridge 的 `lookat` 加 `exact`，用来对准桌子的台面。

## 外观重做

所有者觉得实验台和实验桌的外观太草率，要求重做模型和贴图。

- **实验台**：改成朝向放置者的橡木实验桌。
  - 石板台面，四角包铜，前沿有铜铭牌。
  - 一侧是带铜拉手的三层抽屉柜，另一侧是放书的搁板。
  - 台面上有铁架台夹着的圆底烧瓶、酒精灯、试管架和摊开的笔记本。
  - 方块加了 `facing`；不再是整块，加了 `noOcclusion`；上方状态行抬到 1.8 格。
- **实验桌**：瓷砖台面镶在橡木围边里、四角包铁，四条腿带铁脚，下面一层搁板；碰撞箱随新外形。
- **生成器**：贴图和模型都由 [`Scripts/experiment_table_art/`](../Scripts/experiment_table_art/build.py)
  生成，附离线预览。从仓库重新生成的结果与模组里的文件逐字节相同。
- 进游戏看新外观还没做：当时所有者自己的开发客户端开着，按规矩没有再开第二个。

## 实机测试

AgentBridge 开发客户端，[`Scripts/experiment_table_validation.py`](../Scripts/experiment_table_validation.py) 配合测试数据包，
`--twr` 带上整合包数据。截图和 `result-bench*.json` 在 `build/experiment-table-validation/`。

- **第一轮**（`run/saves/exp-table-live-1201-1647`）：setup、`no_site`、`base_site`、`enclosed_room`、`open_air`、`animals`
  全部通过；`returns` 测到停止为止也都通过，之后客户端被关掉，按所有者的意思停下。
- **第二轮**（同一存档续跑，标签 `bench2`）：`refund`、`twr_prospecting`、`benches_preview`、`benches_split`、`benches_tag`、
  `benches_products`、`overlap`、`legacy`、`preview_end`、`english`、`sounds`、`breakage`、`twr_later_stages`、`not_owned`、
  `crewed` 全部通过。
    - `returns` 没跑成：上一轮第二次开始的实验在重开的存档里跑完了，研究已结束，属于存档状态。
    - `compact` 失败：GUI 缩放 5 现在本来就是宽布局，属于脚本问题。
- **第三、四轮**（新存档 `bench3`、`bench4`）：`returns` 8 项、`enclosed_room` 6 项、`compact` 1 项、`benches_preview` 8 项全部通过。

看到的：

- **界面**：左侧面板没了，实验桌一组带图标；标签材料的名字和图标每秒轮换（绯红木板 → 竹板，书与笔 → 书），悬停列出 12 种木板和「……还有
  1 种」；产物不够放时写「还差 1 张空桌」。
- **世界里**：
    - 东西真的放在桌上、完成时才消失，产物落在空出的和空着的桌上；锁定的桌子取不走、放不进。
    - 潜行右键只放一个；拆台只掉实验台本身。
    - 重叠时一边写「实验空间被占用：与 600, 64, 0 的实验重叠」，对方的方框是紫色。
    - 旧格子物品打开实验台时还给玩家，只还一次。
    - 英文界面、整合包的探矿与流体运输都正常。

当场修掉的问题：

- **桌上标签叠成一片**：桌子挨着摆时，每张桌子上方都写一行，近处字很大，互相盖住。改为只写准星对着的那张，并在提示面板里加颜色说明。
- **远处看不到标签**：准星的原版判定只有约 5 格，站远看整个方框时没有目标。预览自己每 tick 向前取 12 格。
- **脚本**：
    - 折叠布局改用 GUI 缩放 6 检查。
    - `compact` 依赖 `enclosed_room` 的实验台。
    - 检查详情里的实验桌状态写进 `result.json` 时改用 `repr`。
    - AgentBridge 的 `lookat` 加 `exact`，对准桌子的台面，不从桌腿之间穿过去。

## 验证

- `./gradlew compileJava compileGametestJava`，以及 `-Pm5Tests` 的 `compileM5IntegrationJava`：通过。
- `runGameTestServer -PgameTestNamespaces=frostedresearch,frostedheart_institute,frostedheart_town_ui`：只有
  `instituteviewhaswholenumbersandprioritizednotes` 和 `townwordsexistinbothlanguages` 两项失败，这两项在干净的 HEAD
  上同样失败，与本轮无关。
- `runGameTestServer -Pm5Tests -PgameTestNamespaces=frostedresearch_m6,frostedresearch_m6_devices`：17/17 通过。

## 未做

- 自动化（漏斗、Create）放取实验桌：按所有者的决定，这轮不做。
- 两队实验空间互斥只在 GameTest 里测了；专用服务器测试按所有者的意思到此为止。
