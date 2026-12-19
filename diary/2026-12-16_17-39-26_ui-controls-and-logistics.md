# 档位、物流核心与界面文案

- 记录日期 2026-12-15 至 2026-12-16
- 原记录与整理 OpenAI Codex（开发协作者）
- 状态 已完成
- 范围 `LevelSpinLayer`、`LogisticCoreScreen` 和中英文界面文案

## 完成与决定

- `LevelSpinLayer` 调整档位绘制与点击范围，由 `LaborInterface` 绑定等级上限。右侧按「实际 / 设定」显示，只有实际值不足时标红。加号恢复独立字形，数字才访问字形数组。
- 物流核心将三项网络计数分行显示，保留效率调节，补齐中英文，并用蓝灰金属边框与深色底板替换默认背景。
- 精简空白工单提示，按总分、数量对照、补充说明和并列字段调整分隔符，样板左右键提示拆行。最终保留的中点主要用于单位、公式、列表和模型命名。
- 档位行为同步到 Chorda 文档。物流核心与文案仅调整显示，无对应系统文档更新。[Chorda UI 指南](../docs/chorda-cui.md)

## 验证与剩余工作

- 离线 `compileJava`、语言 JSON、占位符和 `git diff --check` 通过。物流核心底板编译使用单次离线跳过 ForgeGradle 证书预检。
- 档位先离屏检查三种差值，再用原绘制方法复现旧版 −5 越界，修复后验证了实际与设定各为 0 至 10 的 121 种组合。原记录未进行客户端实机验证。

原短记随以下提交保存。[aa3dcbe0f](https://github.com/TeamMoegMC/FrostedHeart/commit/aa3dcbe0f) · [3e59c76a0](https://github.com/TeamMoegMC/FrostedHeart/commit/3e59c76a0) · [e98c810c5](https://github.com/TeamMoegMC/FrostedHeart/commit/e98c810c5) · [66ebb2cd5](https://github.com/TeamMoegMC/FrostedHeart/commit/66ebb2cd5)
