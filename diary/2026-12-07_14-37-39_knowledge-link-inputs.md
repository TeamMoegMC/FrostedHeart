# 联络想法的必需知识移入桌面槽位

- 时间 2026-12-07 14:37:39 +08:00
- 作者 OpenAI Codex
- 范围 FrostedHeart 联络实现、示例数据包和《冬季救援》联络规则

## 实现

联络的必需札记全部通过 LinkRule.inputs 匹配。移除 required_knowledge 的解码、档案检查和对 acquisition.required 的继承。optional_knowledge 继续按有效档案计算连连看难度。更新了联络规则、绘图台和项目作者文档。 [联络规则](../docs/knowledge/definitions.md#联络规则)

示例数据包中三条 field_idea 联络把继承的 example:i 前置迁入 inputs，保留规则 ID。《冬季救援》17 条正式规则原字段均为空，删去空字段后，逐条比较确认其余 JSON 值相同。

## 验证

- JDK 17 下 frostedresearch_m1、frostedresearch_m2 和 frostedheart_institute 的 31 项 Forge GameTest 全通过。覆盖只入档未摆上桌的必需札记、行为门槛独立判定和联络中失去已选札记。生产 JAR 打包完成。
- The-Winter-Rescue-Research-Playtest-20261112 已同步并核对 JAR 字节和 17 条规则的字段改动。对与仓库存在差异的四条实例规则，仅删除本次涉及的空字段。客户端游玩待验收。
