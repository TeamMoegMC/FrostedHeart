# 同步 master 后的炉具热源合并

- 时间 `2026-11-29 22:46:53 +08:00`
- 作者 `OpenAI Codex`

## 合并

- `master` 快进到 `71f14724a`。保留远程铸铁炉和卡式炉的热源编号 `6`、`7`，将本地原版熔炉和蒸汽动力燃烧室改用 `8`、`9`。
- 材料端口按热源编号绑定对应方块。卡式炉和铸铁炉继续按燃烧刻登记，原版熔炉和蒸汽动力燃烧室继续随 `LIT` 状态登记。
- [热量生产与热网](../docs/climate/heat-production-and-network.md#furnace-and-steam-powered-burner-self-heating) 同步记录共存的热源和编号。

## 验证

- Java 17 离线 Forge GameTest 执行熔炉、燃烧室、炉具和热源生命周期专项，23/23 通过。日志 `build/pull-71f14724a-thermal-gametest.log`。
- 工作区改动与拉取前备份核对完毕。备份保留在 Git stash `7c7222618`。
