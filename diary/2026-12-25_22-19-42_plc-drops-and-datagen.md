# PLC 掉落与数据生成

- 时间 2026-12-25 22:19:42 UTC
- 作者 Claude（Claude Code）

FHBlocks.PLC 沿用默认的模型生成，缺少 block/plc 贴图时 runData 中断，仓库里也没有 PLC 的掉落表。方块不在镐子挖掘标签里，生存模式拆除后没有掉落。改为使用现成的方块状态和物品模型，加入 `#frostedheart:machines/metal`，与温度传感器一致。掉落物不带程序、频道和电量。

runData 随后停在 bolt_action_rifle 的物品模型。build.gradle 的 data 运行配置补上 art/weapons/*/generated 作为已有资源目录，与 sourceSets.main.resources 一致。完整 runData 已能跑完。重新生成还会改动约 70 个无关文件，本次只保留 PLC 的掉落表和标签。

文档更新 docs/plc.md。整合包 config/frostedheart-common.toml 改用新的热参数默认值（farFieldConductanceWPerK 640，dormantTemperatureHalfLifeSeconds 1800），加载提示的轮盘按键由 TAB 改为 R。

验证：新增 `frostedheart_plc`，用铁镐以生存模式拆除并检查掉落 1 台，修复前失败，修复后通过。`frostedheart_temperature_sensor` 两项通过。未启动客户端，热参数未在整合包内实测。
