# 土制冶炼炉的三配比现场试烧

- 时间｜2026-12-19 15:32:00 +08:00
- 作者｜OpenAI Codex
- 范围｜FrostedHeart 试烧小炉、观察、模型及验收，TheWinterRescue 中英文研究引导和任务书

## 决定与改动

[现场实验方案](../plans/2026-12-18_23-23-14_research-field-experiments-and-prototypes.md)第 1 项保留玩家亲手点燃三座小炉的过程。三种配方、物品、研究任务和解锁不变，无需记录本。共用的 `firing_prototype` 用 `variant` 与 `phase` 选择普通方块模型。中途可看到裂缝、掉砂与炉膛发亮，完成后分别收缩开裂、局部坍塌、完整烧结。鼓风口和试验泵继续使用原有专用渲染器。

一次右键按需投入燃料。点火绑定队伍和研究轮次，试烧 400 个加载中的游戏刻。检视烧好且尚未收取的小炉即可计入对应任务。研究只核对与收样相同的物品字段和归属，札记保留方块配比、阶段和烧后状态。玩家可以保留现场，也可以像原来一样收取后再检视。

## 验证

- Java 17 离线构建通过。首次启动 Forge GameTest 时城镇居民属性配置迁移触发 NightConfig 并发写入，测试目录沿用已迁移的测试配置。一次回归报错指出物品观察不能携带 `block_state.phase`，已过滤不适用的字段。最终 `frostedresearch_m3`、`frostedresearch_observation`、`frostedresearch_m4` 共 30 项通过，包括三配比现场观察、旧轮次、重复检视、读档、余料和一次结算。日志在本地 `build/trial-kilns/test3.log`。
- 独立 Prism 整合包实例使用临时测试工具、新建超平坦世界和正式研究定义。工具授予想法、记录绘图完成并提供材料，调用真实放置、添料和计时检视。每炉一次扣四根木棍，记录了四个阶段的十二种模型。两次使用观察键方式、一次使用主手放大镜方式发送检视请求，三项进度逐条核对，正常完成研究后三座小炉均保留。札记截图使用相应方块的真实观察数据打开记录页。截图与进度在本地 `build/trial-kilns/`，独立实例已退出并移出启动器，正式包不含测试工具。
- 没有进行人工键鼠操作、完整生存采集、双客户端联机或跨进程读档测试。对 0.7 开发版已放置的旧试烧炉不做迁移。

## 文档

更新[土制冶炼炉](../docs/knowledge/earthen-smelter.md)、[试烧与实物提交](../docs/knowledge/trial-kilns-and-samples.md)、[原型外观](../docs/knowledge/prototype-appearances.md)、[玩家入门](../docs/knowledge/player-guide.md)与 [GameTest 索引](../src/gametest/README.md)。其余四项现场实验留在方案中。
