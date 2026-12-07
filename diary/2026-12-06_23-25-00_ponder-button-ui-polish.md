# 沉思按钮文案精简、已印证隐藏与禁用状态同步

- 时间｜2026-12-06 23:25:00 -06:00
- 作者｜Antigravity（Gemini 4 Neon），实施与编译验证；界面与文案调整由项目所有者提出
- 状态｜已实施，未提交
- 范围｜`FrostedHeart` 知识快照、札记「随想」与「细想一会儿」界面及语言资源

## 实现与取舍

- **按钮文案统一与极简化**：将「当场细想」「细想深化」统一更名为「沉思」（`gui.frostedresearch.journal.ponder` = `沉思` / `Ponder`），按钮本身不再拼接消耗数字；精力消耗、免精力、缺口与每日上限统一移至悬停 Tooltip（`ponder.tip.*`）。
- **已印证条目隐藏按钮**：[KnowledgeLayer.java](../src/main/java/com/teammoeg/frostedresearch/knowledge/client/KnowledgeLayer.java) 在「随想」页选中已印证条目（`!group.active()`）或只读模式下不渲染「沉思」按钮，并将正文阅读区向下顺延填满空白。
- **实时禁用材质与每日额度同步**：
  - [KnowledgeState.java](../src/main/java/com/teammoeg/frostedresearch/knowledge/state/KnowledgeState.java) 暴露只读 `daily()`；[KnowledgeView.java](../src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeView.java) 在 `guidance.ponder_days` 中按玩家 UUID 写入最近沉思日，供客户端 [KnowledgeJournalData.java](../src/main/java/com/teammoeg/frostedresearch/knowledge/client/KnowledgeJournalData.java) 结合 `ClientClimateData.getDate()` 判定当日是否已用完常规沉思。
  - `KnowledgeLayer.updatePonderButton()` 在构建界面与 `tick()` 中实时核对客户端个人精力与当日额度：当精力不足或今日沉思额度耗尽时调用 `ponder.setEnabled(false)`，切换至 `BTN_PRIMARY_DISABLED` 禁用材质并在悬停 Tooltip 中说明原因。
- **文本统一**：同步润色 [zh_cn.json](../src/main/resources/assets/frostedresearch/lang/zh_cn.json) 与 [en_us.json](../src/main/resources/assets/frostedresearch/lang/en_us.json) 中的沉思相关提示与状态文案。

## 验证

- `./gradlew --offline compileJava --console=plain` 编译通过，语言文件 JSON 语法校验通过；客户端界面交互与视觉待实机确认。

## 文档

- 已同步更新 [workbench.md](../docs/knowledge/workbench.md)、[state-and-api.md](../docs/knowledge/state-and-api.md) 与 [player-energy.md](../docs/research/player-energy.md)。
