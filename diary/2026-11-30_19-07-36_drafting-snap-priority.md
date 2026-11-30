# 尺规绘图的弱吸附与校验按钮

- Time: 2026-11-30 19:07:36 +08:00
- Author: Codex（OpenAI，开发与验证）
- Status: completed
- Scope: 绘图台尺规绘图与独立 HTML 审阅模板

## Completed

- 无显式标记的目标端点和目标与轴线的交点降为第 4 档。半径为 1.705 GUI px，目标轮廓最近点用相同半径排在最后。基准点和当前提示点沿用原来的规则。
- 「校验」改为深青底浅字的主按钮。HTML 模板同步更新。[作者指南](../docs/knowledge/authoring-guide.md#尺规绘图)记录了吸附顺序。

## Decisions

- 已有笔迹的投影仍在第 3 档。裸轴线的投影排在目标特征之后，避免其较大的 2.17 GUI px 吸附范围覆盖目标与轴线的交点。

## Validation

- Chrome 与 PlayTest 均检查了 1.705 GUI px 两侧、交点优先于轴线投影、基准与提示点强吸附，以及已有笔迹优先。
- 生产 JAR 构建成功，87 项研究定义通过预检。已同步至 PlayTest。在临时测试世界从正式流体运输入口进入，手工绘制四叶泵并通过校验，返回后确认研究任务记账。检查了[实机截图](../build/drafting-snap-qa/primary-check.png)，随后移出了临时世界和测试模组。

## Remaining

- 无。
