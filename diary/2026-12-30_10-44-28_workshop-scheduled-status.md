# 工坊样板配置与生产状态

- 作者 OpenAI Codex
- 时间 2026-12-30 10:44:28 UTC
- 工单 T-20261230090946-7350
- 状态 已完成服务端验证

## 实现

菜单可能在方块实体调度前读取状态。WorkshopRecipe.confirm 保存阈值时保留上次调度结果，停机时释放生产线并清除旧的生产中标记。新建和读档后首次调度前显示关闭。WorkshopEngine 在没有工人时保留无工人的判断，只有满足条件且未分到生产线的样板才显示等待生产线。合成工坊和铁匠铺共用这套逻辑。同步更新 docs/town/workshops.md。

## 验证与范围

WorkshopGameTests 在提交后、下次调度前读取状态，覆盖零工人启用及改值、运行中改值、同刻关开、读档和生产线竞争。Forge GameTest 的 frostedheart_workshops、frostedheart_crafting_workshop、frostedheart_blacksmith 和 frostedheart_patterns 共 63 项全部通过，退出码为 0。日志见 build/workshop-state-7350-final.log。未进行客户端目视验证。
