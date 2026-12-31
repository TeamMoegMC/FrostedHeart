# 示例包的游戏内检查路线

- Status: `Current`
- Last verified: `2026-11-13`（已取得想法不再显示为联络候选；客户端画面与完整路线仍待综合验收）
- Scope: 开发测试用知识联络、研究页上的项目执行与完成、实验台、图谱分支/回环与成果效果
- Code anchors: [`example-datapack`](example-datapack/README.md)、[
  `KnowledgeCommands`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeCommands.java)、[
  `KnowledgeService`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeService.java)、[
  `KnowledgeGraphModel`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/KnowledgeGraphModel.java)

本轮已同步更新 `run/saves/knowledge-test/datapacks/example-datapack` 与 `run/saves/knowledge-test-world/datapacks/knowledge-example`。重启更新后的开发客户端进入该世界；其他世界需要自行安装此示例包。它不是正式进度内容。

## 起点

在抄录台检视纸和木棍，或在背包中分别悬停它们并长按观察键（默认 N，3 秒），保留记录。把两份观察记入档案，然后联络，得到「纸页与木棍」想法。也可以长按观察键记录放置的橡木原木，再与纸的物品观察联络。

放大镜和新增入口的检查方法（2026-11-09）：

1. `/give @s frostedresearch:magnifying_glass`；普通合成也可用玻璃板、铜锭、木棍各一件无序合成。
2. 对着空中手持纸，长按 N；主手为空时改检视副手。将纸扔到地上，移到不会自动拾取的位置，对准掉落物长按 N，记录应为纸的物品观察。
3. 主手拿放大镜、副手放纸，对空中长按右键；应在 1.5 秒后出现纸的记录。对准方块仍需 3 秒；对箱子、实体使用放大镜，含 Shift＋右键，都应进入观察。
4. 背包或箱子里悬停纸，长按 N。再让光标拿着放大镜，在纸上长按右键；应在 1.5 秒后出现记录，容器和光标物品保持原状。
5. 在完成前松键、移开背包悬停位置、更换目标物品或关闭容器，应取消；持续长按不应重复生成记录。确认或舍弃预览后，背包仍应保持打开。

这些是手动验收步骤；自动测试与实际执行情况见本轮开发记录。记录能否学习仍取决于生效数据包中的观察用途和差异规则。

「脉络」现在会在「纸页与木棍」下面挂出已经公开的「材料比较」；没做完时线细而淡，成果只有轮廓。点它的名字打开研究页，点「开始研究」。它有两项需求：

1. **观察一段原木**：长按观察键记录任意原木方块（`#minecraft:logs`）并收入来件。若走的是橡木原木路线，档案里已有这份记录。点「整理证据」。
2. **演算**：在绘图台放入研究用纸（`minecraft:paper` 或石头压力板）和笔（炭笔即可，难度 0），点「开始演算」，在游戏区赢一局。
   开启作弊时可以直接点棋盘中心的最终论文格子完成这一局。

两项都标为 ● 后点「完成研究」，得到 `material_finding`（材料札记）与 `oak_button_design`（木制按钮）。脉络里它的蓝线变粗变亮，名字后面打勾，两项成果画成纸卡片。
管理员仍可用下面的开发指令跳过需求：

```text
/knowledge research complete knowledge_example:material_record
```

## 分支与汇合

下表省略 `knowledge_example:` 前缀。每次先在档案中选择输入进行联络，得到想法，再完成对应项目。三个项目带需求，在研究页完成：

- `basic_switch`：两局难度 1 的演算，需要羽毛笔与墨水，以及 `minecraft:paper`。
- `pressure_control`：在木板小屋里做一次受压试验。合成实验台（玻璃瓶在上，工作台居中，木板在两侧和下方两角），放在一间木板围成的小屋里：
  屋内空气 4–256 格，屋子至少用到 8 块木板，实验台处不高于 40°C。开始研究后在屋里摆 2 张实验桌，分别放 4 块任意木板和 1 块石头（
  `minecraft:stone`，不是圆石），打开实验台「选用这项实验」，
  全部打 ✓ 后「开始实验」，20 秒后计入。拆掉一块墙或屋顶会让实验暂停，补上后继续。之前已经完成过这个项目时，先忘记它的一项成果，
  例如 `/knowledge forget result knowledge_example:pressure_plate_design`，研究页就能再次开始。
- `lattice`：在两种不同生物群系各观察一段原木，「整理证据」会自动挑出两处不同群系的记录。
- `kiln`：「整理烧窑记录」只靠城镇研究所完成：每天 2 名中等教育及以上的研究员，共 2 天，每投入满 2 人的一天从仓库取用 2 张纸和 1 块木炭。
  需要一座可工作的研究所（见 [town-model.md §24](../town/town-model.md)）、至少两名合格研究员，以及仓库里的纸和木炭；研究页显示「协作 x/2 天」与上次清晨结算的投入。

`basic_switch` 的演算与 `pressure_control` 的受压试验也可以交给研究所代劳（可选协作）：前者每份 1 名初等教育及以上研究员 1 天、取用 2 张纸，抵一局演算；
后者每份 2 名研究员 1 天、取用 4 块木板，抵一次实验。没有研究所时照常自己完成。

其余项目没有需求，研究页显示暂无可做步骤，用完整项目 ID 执行完成指令。

| 联络输入                                     | 想法                  | 完成项目               | 获得成果                                             |
|------------------------------------------|---------------------|--------------------|--------------------------------------------------|
| `material_finding` + `oak_button_design` | `mechanisms` 停留的信号  | `basic_switch`     | `lever_design`、`lever_procedure`                 |
| 同一组合，选择另一个候选                             | `pressure` 脚下的回应    | `pressure_control` | `pressure_plate_design`、`pressure_finding`       |
| `material_finding` + 煤的物品观察              | `ignition` 留住火种     | `fire_control`     | `campfire_design`、`heat_finding`                 |
| `pressure_finding` + `material_finding`  | `shelter` 交错的支撑     | `lattice`          | `ladder_design`、`climbing_finding`               |
| `lever_procedure` + `pressure_finding`   | `signals` 把回应传远     | `signal_paths`     | `repeater_design`、`signal_finding`               |
| `heat_finding` + `material_finding`      | `heat_work` 火中的变化   | `kiln`             | `charcoal_design`、`metallurgy_finding`           |
| `signal_finding` + `metallurgy_finding`  | `automation` 会回应的炉火 | `furnace_control`  | `furnace_procedure`、`blast_furnace_construction` |
| `signal_finding` + `lever_design`        | `feedback` 回应的回声    | `feedback_study`   | `feedback_finding`                               |

例如，掌握「停留的信号」后：

```text
/knowledge research complete knowledge_example:basic_switch
```

指令需要权限等级 2，且队伍已经掌握可以启动该项目的想法。省略想法参数时，按 ID
顺序选择一个当前有效、声明该项目的想法；可用第二个参数显式指定来源。它不授予缺失的想法。成果仍检查正常学习条件，不能学习时保留在来件。

## 回环

继续联络以下组合：

- `metallurgy_finding` + `climbing_finding` → 已有的 `materials`。
- `feedback_finding` + `lever_procedure` → 已有的 `mechanisms`。

这些已知输出不再显示在玩家联络候选中，来件中已有的输出也隐藏。既有实际推导路径和回指连线仍保留；内部直接结算指定规则仍可记录另一条路径，并避免重复获得或自动学习已有想法。重复同一规则保留首次绑定。自动行为触发同样跳过档案/来件已有的想法。图中使用回指连线表达已记录路径，不执行力导向迭代。

滚轮以鼠标所在位置缩放；拖动画布平移；「全图」重新适配。点击知识、项目或联络连接点，打开第二张浮纸；关闭后保留相机与当前页面。

## 成果效果

| 成果                           | 可检查的实际目标                                               |
|------------------------------|--------------------------------------------------------|
| `oak_button_design`          | 配方 `minecraft:oak_button`                              |
| `lever_design`               | 配方 `minecraft:lever`                                   |
| `pressure_plate_design`      | 配方 `minecraft:oak_pressure_plate`                      |
| `campfire_design`            | 配方 `minecraft:campfire`                                |
| `ladder_design`              | 配方 `minecraft:ladder`                                  |
| `repeater_design`            | 配方 `minecraft:repeater`                                |
| `charcoal_design`            | 熔炼配方 `minecraft:charcoal`                              |
| `lever_procedure`            | 方块 `minecraft:lever` 的操作                               |
| `furnace_procedure`          | 方块 `minecraft:furnace` 的操作                             |
| `blast_furnace_construction` | IE `immersiveengineering:multiblocks/blast_furnace` 成型 |

这些目标从示例包加载时就成为受管理目标。比较完成研究前后效果时使用同一队伍。忘记某项成果可通过已有
`/knowledge forget result <成果ID>` 检查其权限撤销；已完成研究历史不会因此消失。
