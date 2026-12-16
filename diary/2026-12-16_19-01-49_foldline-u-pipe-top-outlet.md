# 蒸汽能量塔 U 形管全亮与顶部出口

- 时间｜2026-12-16 19:01:49 +08:00
- 作者｜OpenAI Codex
- 范围｜FrostedHeart 转镜子、绘图台与 TheWinterRescue 蒸汽能量塔研究文案

## 决定与改动

采用第四版 HTML 的 U 形管、十二个镜位和十面镜片上限。单束射线从底部中央向上发出。服务端沿用原有出口和管段判定，定稿要求全部六段受热且接通顶部中央出口。右侧分别显示两项进度。旧镜位数量不匹配的草稿改用新底稿，完成记录保留。该关一键完成时校验并保存满足要求的布局。

更新[编写指南](../docs/knowledge/authoring-guide.md)、[蒸汽能量塔](../docs/knowledge/generator-t2.md)和[个人精力](../docs/research/player-energy.md)。双仓已更新中英文说明。

## 验证

13 项 Forge GameTest 通过。逐一检查 531,441 种布局，十面镜子内有 16 种解。日志见 `build/tower-foldline-review/u-pipe.log`。

独立整合包客户端中，全亮却错过出口、只接通出口两种情况均未获准定稿。手动完成后重开仍保留 6/6 与正确出口。复原并从未全亮布局使用一键完成，验证合格布局和结题权限。截图在 `build/tower-foldline-review/u-*.png`。开题前置、实验记录和普通拼图胜局由测试工具提供。未进入玩家现有存档。
