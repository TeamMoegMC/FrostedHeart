# 流体运输想法支持向世界和设备倒水

- 时间｜2026-12-14_14-13-04 +08:00
- 作者｜OpenAI Codex
- 范围｜行为触发、流体运输想法和中英文任务提示

## 改动

原有取水事件保留。KnowledgeBehaviorBridge 用通用 water_poured 代替锅炉专用事件，沿用物品使用和方块交互两条入口。保留基础概率和齿轮设计加成。更新[流体运输](../docs/knowledge/fluid-transport.md)、[蒸汽动力](../docs/knowledge/steam-power.md)及知识目录。

## 验证

[生产构建及 29 项 Forge GameTest](../build/water-pour.log)通过。服务端验证普通桶、陶桶取水和倒水，生存与创造模式向炼药锅和青铜锅炉加水，以及空桶、岩浆和手持水桶打开工作台的反例。核对正式包 JSON 仅变更第二个触发事件及中英文任务说明。未逐个验证其他模组容器或启动客户端。
