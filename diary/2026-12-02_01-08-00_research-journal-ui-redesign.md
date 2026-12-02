# 知识札记、新版研究、实验台与观察界面视觉重设计

- 作者｜Antigravity
- 时间｜2026-12-02 01:08:00 -06:00
- 状态｜已完成主重绘、首轮 22 张实机截图审查及二次精修编译（二次精修复拍待宿主机显示器唤醒后按需补拍）
- 基线｜FrostedHeart `58594621f`（分支 `research-261108`；未改动整合包仓库，未触碰既有的 `Scripts/block_art/` 与
  `content/town/block/` 变更）

## 设计方向与范围

经用户确认，本轮采用方向 A **「寒冬学者精装手账 / 活页工程档案夹」** 视觉语言，覆盖整套新版知识与研究系统界面，不改动即将废弃的旧研究档案（保留
`ResearchProjectFrame` 既有静态方法以兼容旧页）及绘图台小游戏：

1. **知识札记全套**（`KnowledgeLayer`、`KnowledgeLayout`、`JournalList`、`JournalText`、`ResearchTaskList`
   ）：来件、档案（含底部镶嵌橡木桌面推演条）、随想、研究总览、双页研究档案夹与抄录台。
2. **脉络关系图**（`KnowledgeGraphViewport`、`KnowledgeNodeSheet`、`JournalRelation`
   ）：普鲁士蓝工程制图网格底板、全缩放清晰可读卡片与紧凑铭牌、悬停因果链高亮与皮面浮纸详情。
3. **实验台**（`ExperimentTableScreen`）：与手账统一的双页实验室记录簿、黄铜标本框材料清单、状态印章与警告确认态按钮。
4. **观察交互界面**（`ObservationProgressScreen`、`ObservationRecordScreen`、`InventoryObservationOverlay`）：黄铜 L
   形取景框、皮面观察进度卡片与单页标本观察记录卡。

## 主要实现

- **像素贴图生成器与图集**
    - 新增纯标准库（无 Pillow 依赖）确定性脚本 [
      `Scripts/gen_journal_ui_textures.py`](../Scripts/gen_journal_ui_textures.py)，生成 17 张像素贴图至
      `src/main/resources/assets/frostedresearch/textures/gui/journal/`（皮面黄铜包角封面 `cover.png`、棉麻暖纸 `page.png`
      、纸页卡片/凹槽、线装书脊 `spine.png`、普鲁士蓝网格 `blueprint.png`、橡木推演条 `desk_strip.png`、四态顶部丝带书签
      `tab_top.png`、三套三态按钮、双框印章 `stamp_rect.png`、进度条 `bar.png`、黄铜标本框 `slot.png`、四色图钉 `pins.png`、16
      枚 16×16 专属像素徽章 `emblems.png` 与 8 枚 12×12 工具微图标 `mini_icons.png`）。
    - 新增 [`JournalIcons`](../src/main/java/com/teammoeg/frostedresearch/knowledge/client/ui/JournalIcons.java) 与 [
      `JournalDraw`](../src/main/java/com/teammoeg/frostedresearch/knowledge/client/ui/JournalDraw.java)，重写 [
      `KnowledgeUiTheme`](../src/main/java/com/teammoeg/frostedresearch/knowledge/client/ui/KnowledgeUiTheme.java) 与 [
      `JournalButton`](../src/main/java/com/teammoeg/frostedresearch/knowledge/client/ui/JournalButton.java)（支持
      `PRIMARY` / `PAPER` / `DANGER` / `LEDGER_TAB` / `SUB_TAB` / `CARD` 六种质感样式、图标、彩色书签丝带、计数角标与翻页/点击音效）。
- **知识札记与双页研究档案夹**
    - 重写 [`KnowledgeLayout`](../src/main/java/com/teammoeg/frostedresearch/knowledge/client/KnowledgeLayout.java)、[
      `JournalList`](../src/main/java/com/teammoeg/frostedresearch/knowledge/client/ui/JournalList.java)、[
      `JournalText`](../src/main/java/com/teammoeg/frostedresearch/knowledge/client/ui/JournalText.java) 与 [
      `KnowledgeLayer`](../src/main/java/com/teammoeg/frostedresearch/knowledge/client/KnowledgeLayer.java)
      ，新增可点击阶段任务卡片控件 [
      `ResearchTaskList`](../src/main/java/com/teammoeg/frostedresearch/knowledge/client/ui/ResearchTaskList.java)。
    - 摊开双页手账具象化中央线装书脊、顶部凸出丝带书签、空页图钉容量卡、档案页底部 `I`–`V` 凹刻橡木推演条；研究详情彻底摆脱旧版
      `TechIcons.DIALOG` 拉伸横线，重构为「左页项目封面/图钉阶段卡/成果芯片/推进操作 +
      右页三书签工作纸/可点击任务卡」；抄录台统一装入皮面黄铜封面与两张图钉卡片，消除原先的提示文字重叠。
    - 完整保留 `M3ClientValidation` 反射契约（`openResearch`、`researchState`、`focusedProject`、`reading` 及直接子
      `JournalButton` 标题与 `action`）以及 `DrawDeskContainer` 槽位绝对坐标。
- **脉络蓝图与节点浮纸**
    - 重写 [
      `KnowledgeGraphViewport`](../src/main/java/com/teammoeg/frostedresearch/knowledge/client/ui/KnowledgeGraphViewport.java)、[
      `KnowledgeNodeSheet`](../src/main/java/com/teammoeg/frostedresearch/knowledge/client/ui/KnowledgeNodeSheet.java)
      与 [`JournalRelation`](../src/main/java/com/teammoeg/frostedresearch/knowledge/client/ui/JournalRelation.java)。
    - 普鲁士蓝网格底板配左下分类图例与右下缩放指示；首屏打开若全图缩放过小则以 68%
      可读卡片比例聚焦主干，点击「全图」仍可缩览全局，低倍率下按行列间距自动约束尺寸防止卡片重叠，悬停时高亮直接因果上下游连线与节点。
- **实验台与观察界面**
    - 重写 [
      `ExperimentTableScreen`](../src/main/java/com/teammoeg/frostedresearch/knowledge/client/experiment/ExperimentTableScreen.java)
      ，保留 `ListView` 的 `ROW = 30` / `BUTTON = 13` 几何与 `Scripts/experiment_table_validation.py` 全部钩子及 JEI
      物品查配方/用途交互。
    - 重写 [
      `ObservationProgressScreen`](../src/main/java/com/teammoeg/frostedresearch/knowledge/client/observation/ObservationProgressScreen.java)、[
      `ObservationRecordScreen`](../src/main/java/com/teammoeg/frostedresearch/knowledge/client/observation/ObservationRecordScreen.java)
      与 [
      `InventoryObservationOverlay`](../src/main/java/com/teammoeg/frostedresearch/knowledge/client/observation/InventoryObservationOverlay.java)
      ，保留 `ObservationClientValidation` 契约。

## 验证与精修

- **编译验证**：`./gradlew --offline compileJava compileGameTestJava` 在首轮与二次精修后均 `BUILD SUCCESSFUL`。
- **首轮实机视觉验收（Agent Bridge）**：
    - 在可复用测试存档 `run/saves/research-ui-audit`（已安装 `docs/knowledge/example-datapack`
      、绘图台、实验台、实验桌与多项研究/想法/来件数据）捕获并逐张审查 22 张截图（`run/agent/screenshots/*r2-01*` 至
      `*r2-22*`），覆盖研究总览、双页研究档案夹三分页（含折线图纸 3 项可点击任务卡）、来件/筛选、档案空页容量卡、底部橡木推演条、
      `细想一会儿`、脉络蓝图全图与 95% 放大悬停高亮、`KnowledgeNodeSheet` 浮纸、随想、抄录台、实验台（含选用、滚动实验桌列表及
      `guiScale 3` / `5` 对比），并在退出前恢复 `guiScale 5`。
- **基于首轮实机截图完成的 6 项二次精修**：
    1. 发现 `-3.5°` 旋转导致 Unifont 中文位图笔画发生 1px 阶梯撕裂，将 `JournalDraw.stamp` 改为水平 1:1 渲染（高 16px 匹配
       `stamp_rect.png` 原生高度）并优化 `stamp_rect.png` 双框干墨质感，彻底消除文字锯齿与横穿伪影。
    2. 调整 `LEDGER_TAB` 选中态高度与位置，使其紧贴皮革封面顶边而不割断封面明线缝合，并放宽宽屏顶栏书签宽度使全部 5
       枚书签（含带计数角标的「来件」「研究」）均展示专属图标。
    3. 改进 `KnowledgeGraphViewport` 初始取景为 68% 可读卡片视角，并将低倍率 `screenRect`
       尺寸严格限制在节点行列间距内避免「全图」模式下卡片互相遮挡，同时垂直居中完整卡片内的标题与状态字样。
    4. 为研究总览右侧补充当前阶段任务清单摘要，将研究档案左页的阶段图钉卡片改为按实际内容自适应高度。
    5. 修复 `ExperimentTableScreen` 右页顶部黄铜分割线在 `guiScale 3` 下因多减一次 `x`
       偏移而截断的问题，并将顶栏台面状态改为紧凑胶囊徽章，消除与详情印章的视觉双印章堆叠。
    6. 放大 `ObservationProgressScreen` 观察进度卡片的皮面黄铜边框边距，使黄铜包角完整露出。
- **剩余验证事项**：二次精修后准备重拍实机截图时，因宿主机显示器息屏触发 Forge `fmlearlydisplay` 报错
  `Can't find a primary monitor`，未完成二次精修后的复拍及主动长按观察弹窗截图；后续在亮屏环境下可直接运行 `runClient`（沿用
  `research-ui-audit` 存档）快速复核。

## 文档影响

- 更新 [`docs/knowledge/workbench.md`](../docs/knowledge/workbench.md)（同步新视觉体系、17 张像素贴图资产与
  `Scripts/gen_journal_ui_textures.py`、普鲁士蓝脉络图、双页研究档案夹与 `ResearchTaskList`、观察与抄录台表现）。
- 更新 [`docs/knowledge/experiment-table.md`](../docs/knowledge/experiment-table.md)
  （同步实验室记录簿双页外观、黄铜标本框、状态胶囊/印章分工与暗红确认按钮说明）。
