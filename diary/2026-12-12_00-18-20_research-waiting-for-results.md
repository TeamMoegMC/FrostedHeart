# 研究页提示等待其它研究成果

- 时间｜2026-12-12 00:18:20 +08:00
- 作者｜OpenAI Codex
- 范围｜FrostedHeart 研究札记和 TheWinterRescue 简易高炉、机械冷成型技术

## 实现

- 高炉的碎炉线索入档后，研究详情显示「等待研究成果」，提示完成「普通耐火砖」。成果入档后恢复同一条研究记录的耐火样机试烧任务。
- 机械冷成型首试后的原理阶段复用同一提示，列出「旋转与直线往复运动」和「机械设计基础」两条路线。满足其一后提示进入下一阶段。
- `KnowledgeView` 根据实验设备的知识限制或阶段的 `experiment_review` 生成 `stage.waiting_for`。研究页从该字段显示提示并省去等待期间的任务计数。等待状态由当前档案和研究进度计算，无需修改存档格式。

## 文档和验证

- 更新[简易高炉](../docs/knowledge/blast-furnace.md)、[机械冷成型](../docs/knowledge/mechanical-press.md)和[绘图台操作](../docs/knowledge/workbench.md)。
- 在高炉实验台用例和阶段复审用例中加入研究快照断言。分别核对初次试验可用、等待时列出的研究或成果、学习成果后解除等待。
- Java 17 编译和 41 项 Forge GameTest 通过，包含 TheWinterRescue 正式知识目录校验。客户端界面仍待打开确认。
