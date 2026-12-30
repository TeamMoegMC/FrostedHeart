# 火焰热辐射、光影热力视野与 HUD 重叠

- 时间 2026-12-26 01:04:00 UTC
- 作者 Claude（Claude Code）

**火焰不发热。** `thermal/static_fire_radiators` 在 src/main/resources 手写了一份，数据生成又从 2026-10-09 起产出一份空的，打包时空文件覆盖手写文件，所有普通火焰的辐射都是 0，陶窑上的火也一样。改由 FHRegistrateTags 写入 fire 和 soul_fire，删除手写副本。其余同名文件核对过，没有别的标签丢内容。

普通火焰仍只烤玩家，不加热空气。烧制中的陶窑另加 3,000 W 热源（`BlockStatePhysicalSource.KILN`），加热上方空气和窑体，烧完即停。

**光影包下热力视野空白。** Oculus 用自己的程序画地形，逐面温度捕获不运行，叠加因此直接返回。光影包启用时改走整屏深度重建，并排除手持物的深度。

**剧情文字压住温度球。** 剧情写在聊天栏里。生存模式且聊天栏够宽时整体上移 36 个 GUI 单位，点击判定同步上移。

**Jade 盖住任务按键。** 新增 Jade 插件，信息框与任务卡、按键提示或幕标题相交时移到下方，放不下时移到右侧。Jade 只作编译依赖。

验证（runClient，Oculus 1.7.0、ComplementaryUnbound r5.2.2、Jade 11.12.2，GUI 640 × 360）：

- 普通火焰 2 格外的辐射从 0 变为 9.8 W/m²。
- 陶窑在 5 × 3 × 5 石室里，玩家处空气从 −10.0 升到 −7.8 °C，辐射 29.7 W/m²，体感 −5.6 °C。读数时尚未烧完。
- 热力视野在光影开、关两种情况下都着色，手持物保持原色。
- 聊天链接在新位置能点中，旧位置不触发。Jade 框连续两帧停在任务卡下方。
- TooltipPlacementTest 通过。frostedheart_thermal_behavior 53 项全部通过，其中新增 `plainFireRadiatesFromItsTag`。

未验证：Oculus 1.8.0、BSL 等其他光影包、聊天缩放不为 1 时的位置。
