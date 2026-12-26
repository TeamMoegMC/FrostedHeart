# 研究分支将测量气温的红石方块改名为气温计

- 时间｜2026-12-26 14:11:43 +08:00
- 作者｜OpenAI Codex
- 范围｜FrostedHeart 的 `research-261108` 与 TheWinterRescue 的 `codex/research-261108`

## 改动

`block.frostedheart.temperature_sensor` 的名称改为「气温计」和 “Air Thermometer”。方块物品和菜单标题共用这个翻译键。更新英文注册默认值、模组的蒸汽输热实验提示、整合包研究指引、思索脚本和中英文字幕。保留随身物品 `frostedheart:temperature_probe` 的原名。方块 ID、实验角色 `sensor`、配方、测温和红石逻辑不变。

同步更新[气温计](../docs/climate/world-climate-and-temperature.md)、[蒸汽能量塔](../docs/knowledge/generator-t2.md)、知识系统入口、玩家指南、实验台和实验记录本说明，以及 GameTest 说明和模型脚本注释。

## 验证

- 模组离线运行 `compileJava processResources` 成功。检查合并及输出资源中的中英文方块名、实验角色和提示。日志见 `build/air-thermometer-lang.log`。
- 整合包 `node --check` 通过。两仓变更的 8 份语言 JSON 均可解析，翻译键不变。思索第 3、4 段英文与脚本一致，研究和思索仍引用原方块 ID。
- 未启动游戏或部署到实例。