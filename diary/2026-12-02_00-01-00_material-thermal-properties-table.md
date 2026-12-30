# 材料热物性文档补全

- Author: OpenAI Codex
- Time: 2026-12-02（日期级核验，文件时间前缀仅用于排序）
- Status: 完成
- Scope: 当前材料表与历史文档误导表述。

在 world-climate-and-temperature 中补九类默认导纳、枚举热容基数与六面/体积换算、分类顺序和木材标签、液体/含水例外、配方覆盖与整条定义选择规则。历史 architecture 文档改为链接完整表并明确过渡性历史地位。未改代码或设计；不修改已有非本任务改动。diary/README.md 不存在，沿用最近相关日记格式。

验证：逐项读取 MinecraftThermalProfiles、MinecraftMaterialLawCompiler、StateTransitionData 与相关 GameTest 源码；执行 git diff --check。完整九类数值暂无对应完整自动测试，现有作物/植物与配方覆盖测试仅提供部分断言；本次未运行构建或 GameTest。文档影响即上述两篇，无运行行为变化。剩余：完整分类数值的自动化覆盖仍未补齐（本任务仅文档）。
