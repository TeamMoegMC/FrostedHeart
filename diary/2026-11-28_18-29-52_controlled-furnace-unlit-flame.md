# 控温实验炉的灰色火焰标识

- Time: `2026-11-28 18:29:52 +08:00`
- Author: Codex（OpenAI，界面实现与验收）
- Status: completed
- Scope: 控温实验炉的火焰显示。

## Completed

- 燃料格上方始终显示火焰标识。未燃烧时为灰色，燃烧时显示随剩余比例缩短的彩色火焰。更新了[控温实验炉说明](../docs/knowledge/controlled-furnace.md)。

## Validation

- 合并后的 0.7.18 主分支构建通过。将针对测试整合包当前版本构建的 0.7.10 更新到 Research Playtest，实测了灰色火焰、点燃和燃料消耗后的缩减效果。截图记录保存在 `build/furnace-unlit-client/`。

## Remaining

- 无。
