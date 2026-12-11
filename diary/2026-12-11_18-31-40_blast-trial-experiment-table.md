# 简易高炉接入实验台和研究所

- 时间｜2026-12-11 18:31:40 +08:00
- 作者｜OpenAI Codex
- 范围｜FrostedHeart 高炉样机和实验台，TheWinterRescue 简易高炉项目及中英文提示

## 实现

- `BlastTrialBlock` 的手动试烧和 `RigStep.BlastTrial` 共用同一炉规则。燃料按 IE 的高炉燃烧时长换算，需合计 1,200 游戏刻。砂炉烧 300 刻后退铁并碎裂，耐火炉烧 900 刻后产出一锭铸铁和一份矿渣。
- 玩家可在实验台手动开工或授权研究员。研究员复用已放好的样机或从镇仓领成品，缺铁或缺燃料时暂停。点火前重新判断样机材料，已点燃的炉保持原批次。转交操作权时保留实物及累计试烧时间。
- 托管批次在研究员上工期间可在区块卸载时推进。炉体和产物等场地进入实体活动范围后交付。碎炉留下供玩家检查，耐火炉成功记录本队本轮的试烧任务。

## 验证与文档

- Java 17 编译、生产 JAR 重映射成功。Forge 的 `frostedresearch_blast_table`、`frostedresearch_guidance` 和 `frostedresearch_m2` 共 23 项通过。高炉用例覆盖镇仓领料、碎炉与退铁、重新授权、接手交还、区块卸载后完成和回场只交付一锭铸铁。引导用例读取了 TheWinterRescue 正式知识目录。[日志](../build/blast-table-final.log)
- 更新[简易高炉](../docs/knowledge/blast-furnace.md)和[实验台](../docs/knowledge/experiment-table.md)，补上授权操作、固定试烧规则及工序字段。客户端视觉和完整生存路线仍待实玩。
