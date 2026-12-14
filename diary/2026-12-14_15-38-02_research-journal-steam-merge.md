# 蒸汽动力接入新版研究页，合并视野与天气预报研究

- 时间｜2026-12-14 15:38:02 +08:00
- 作者｜OpenAI Codex
- 范围｜FrostedHeart 的 `cbf0bd533` 与 `42eae05c5`，TheWinterRescue 的 `73fc2067` 与 `f2646b18`

## 决定与改动

1. 在新版研究页保留汽缸入口、自动随想、已完成的任务和等待研究成果的提示。切换步骤时自动滚动。取得往复运动成果后，列表、页眉和底部按钮都根据同一份阶段状态显示能否继续，避免出现 0/0 项。保留跳过计时实验和汽缸操作两个独立动作。
2. 汤锅通过 `ObservationContributors` 读取现有方块实体，沿用 `context.stew_pot = boiling_water`。取水和倒水的触发条件保持不变。
3. 整合包补齐蒸汽动力的八个图标和可选尺规绘图包的三个图标。七个新项目的旧演算编号 0、1 分别换算为 4、5 张罗马数字牌。流体管道已直接开放，热工诊断改在学会暖区勘测和机械泵设计后出现，学习顺序不限。
4. 更新[绘图台](../docs/knowledge/workbench.md)、[快照](../docs/knowledge/state-and-api.md)、[观察](../docs/knowledge/observations-and-notes.md)、[蒸汽动力](../docs/knowledge/steam-power.md)、四条新研究线、作物测温与 GameTest 文档。

## 验证

- 两批 Forge GameTest 分别通过 154 项和 48 项，包含重复用例。见本地 `build/merge-research-final.log` 和 `build/merge-views-final.log`。两份旧研究目录分别通过 86 和 79 项定义预检。
- 正式包检查纳入初始天气预报、序章雷达、后续随想和所有图标。修正样品测试对旧版号的硬编码，折线测试独立使用内置目录。小麦用例分开核对材料原始读数和供暖后的实际温度，未修改温度算法。
- 首次整合包验证发现额外启用的 `twr_researches:drafting_test` 缺图标会阻止知识数据加载。补齐后在独立超平坦存档实测绘图台按钮、装配、进汽、排汽、拖回活塞和等待成果。授予子研究成果后可继续，演算页显示四张牌，JEI 随阶段显示 0、2、6 条装配配方。截图位于本地 `build/research-merge-qa/`。
- 客户端用测试工具提供开题条件、子研究成果、演算胜局及实验完成记录。机组实际运转和旧奖励由 GameTest 验证，未用生存模式重走整段流程。
