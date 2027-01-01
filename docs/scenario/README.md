# Scenario 剧情系统

[Scenario Cookbook · 剧情任务创作手册](cookbook.md) 从三条关联任务讲到团队投票和 FTB Quests，后半部收录 KS 语法、指令集和参数表。

这里介绍游戏中的剧情文本、选择链接、画面与脚本；不包含 Scripts/town_scenarios 的城镇模拟输入。

以当前源码和实际加载的配置为准。[NPC 演出与生物图层](npc-performance.md) 提供经过开发客户端验证的任务、脚本和预览指令。[NPC 动作包与编辑器](npc-actions.md)介绍如何制作、安装并调用单人和双人动作。

- 玩家可阅读[使用指南](user-guide.md)，剧情作者可查阅[阶段表与现成示例](stages.md)。
- 程序开发者：阅读[开发指南](developer-guide.md)。
- 字体实现：[字体渲染说明](../scenario-font-rendering.md)。

最小用法是将手册第一章的 JSON 与 KS 放到指定位置，执行 `/reload` 后按 **J** 查看任务。
