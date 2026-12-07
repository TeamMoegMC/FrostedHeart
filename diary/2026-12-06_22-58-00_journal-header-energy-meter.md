# 知识札记顶栏个人精力可视化槽位

- 时间｜2026-12-06 22:58:00 -06:00
- 作者｜Antigravity（Gemini 4 Neon），实施与编译验证；位置与需求由项目所有者提出
- 状态｜已实施，未提交
- 范围｜`FrostedHeart` 知识札记客户端顶栏（`com.teammoeg.frostedresearch.knowledge.client`）

## 实现与取舍

- **新增精力槽控件 [`JournalEnergyMeter`](../src/main/java/com/teammoeg/frostedresearch/knowledge/client/ui/JournalEnergyMeter.java)**：
  - 沿用寒冬学者手账视觉语言：`PAGE_CARD` 暖纸牌匾、`JournalDraw.progressBar`（`BAR_TRACK`/`BAR_FILL`）黄铜刻度槽、6×9 像素风格精力图标，并在槽中标出 `PlayerEnergy.NEUTRAL`（`25,000` / `×1.00`）基准刻度线，进度上限对齐 `PlayerEnergy.REWARD_LIMIT`（`90,000`）。
  - 按当前精力与细想消耗动态着装色：达基准及以上为青铜绿，低于基准高于 `10,000` 为琥珀金，低于 `10,000` 或常规状态下不足以支付当前细想消耗时转暗朱红。
  - 实时读取客户端已同步的 `PlayerEnergy.available(player)`，无需新增网络包；随每秒同步和细想/一键完成扣费即时刷新。
  - 悬停 Tooltip 复用 `gui.frostedheart.energy.status` 展示当前精力与事件想法概率倍率，并列出 `25,000` 基准 / `90,000` 奖励上限、当前免精力或常规细想消耗（不足时提示缺口）与恢复方式。
- **顶栏响应式排布（[`KnowledgeLayer.buildHeader`](../src/main/java/com/teammoeg/frostedresearch/knowledge/client/KnowledgeLayer.java)）**：
  - 固定放在「抄录台」左侧（只读札记浏览模式下在「关闭」左侧），高度 `17px`、`y = 2`，与右侧按钮齐平；宽度随窗口在 `112 / 94 / 74 / 54px` 间自适应，窄屏自动切紧凑数字（`25k`）或纯进度槽，窗口过窄时安全收起，保证不与左侧 5 个页签重叠。
- **本地化**：在 `assets/frostedresearch/lang/{zh_cn,en_us}.json` 补充 5 条 `gui.frostedresearch.journal.energy.*` 键。

## 验证

- `./gradlew --offline compileJava --console=plain` 编译通过（`BUILD SUCCESSFUL`），中英文语言文件通过 `json.load` 校验。
- 客户端实机界面外观与悬停提示待游戏内打开绘图台确认。

## 文档

- [知识札记：界面与交互](../docs/knowledge/workbench.md)：补充顶栏精力槽与 `JournalEnergyMeter` 锚点。
- [个人精力与绘图台](../docs/research/player-energy.md)：补充知识札记顶栏查看精力入口与锚点。
