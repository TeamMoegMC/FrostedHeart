# 生产样板与样板工作台

- 记录日期 2026-12-16
- 原记录与整理 OpenAI Codex（开发协作者）
- 状态 已完成
- 范围 生产样板物品、样板工作台的模型、交互和存储

## 完成与决定

- 已写入样板的底图经历黄铜边框蓝图、蓝底金边和木质版本，最终与空白样板统一使用 `town_pattern.png`，已写入样板叠加居中的主产物图标。
- 重绘样板工作台和温度传感器的护角、内凹面板及台面。传感器通电态沿用几何并切换表盘。
- 样板工作台先使用城镇纸签并复用请求箱的数量步进提示，后改为带提示的对勾和叉号。原料箭头与产物对齐，单原料模式使用右上格。中英文空白样板提示精简为「空白」和「Blank」。
- 方块实体保存两格样板、模式、虚拟材料和标签。调整虚影与箭头，左格支持取一张用于写入，右格支持整叠写入和清空。

## 验证与文档

- 开发客户端实测早期界面的数量框提示、写入、清空和返回空白样板，也检查了蓝底版空白样板、工坊页签和产物图标。
- 共用底图的离线编译、资源处理与底图比对通过。模型 JSON、PNG 像素回读、后续界面 `compileJava`、语言 JSON 和 `git diff --check` 通过。最终模型与批量操作未实机复测，旧世界迁移也未验证。
- `build/pattern-storage-1747.log` 记录 `frostedheart_patterns` 8 项通过，覆盖保存读取、从左格取一张和右格整叠写入。
- 同步样板使用文档。JEI 填入和白桦标签取料的专项验证保存在独立条目。[生产样板](../docs/town/production-patterns.md) · [样板操作实测](2026-12-16_02-36-15_workshop-pattern-actions.md) · [D29A 白桦样板](2026-12-17_03-29-20_d29a-birch-pattern.md)

原短记随以下提交保存。[08a45b2c1](https://github.com/TeamMoegMC/FrostedHeart/commit/08a45b2c1) · [3e59c76a0](https://github.com/TeamMoegMC/FrostedHeart/commit/3e59c76a0) · [329839c3e](https://github.com/TeamMoegMC/FrostedHeart/commit/329839c3e)
