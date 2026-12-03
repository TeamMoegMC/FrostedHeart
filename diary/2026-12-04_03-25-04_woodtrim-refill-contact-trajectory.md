# WoodTrim 接弹接触与轨迹修正

- 作者　小怪（Codex）
- 日期　2026-12-04（上海）
- 范围　Blockbench `animation.review_loaded_refill` 的视觉预览。现行游戏行为见 `docs/firearm-greybox.md`。

前版 `FH-WoodTrim-Refill-Catch.bbmodel` 的整弹道具在擦到掌缘后马上向下插进手块，停留姿势约有 0.78 个模型单位的顶点埋入。第一人称看上去像被往下吸走。本轮用 Blockbench MCP 改 `fh_grip_support` 和 `refill_cartridge`。掌缘先贴近来向，整弹碰到表面后仍短暂向上延续，再沿掌缘减速。补接右手接走道具时的过渡，使新轨迹接回原片段。

用 Blockbench 的场景变换在 0.610–0.830 秒按 0.001 秒间隔抽样整弹网格顶点与左手方块。首次接触约在 0.635 秒，最大埋入约 0.026 个模型单位。第一人称和高斜视均检查了接触阶段。原生 GIF 为 1200×720、135 帧、2.70 秒，逐帧解码通过。导出后核对网格、贴图、层级与其他动画相同。本次验收范围为 Blockbench 编辑器预览。

产物位于 `D:/Frosted-Heart-artifacts/woodtrim-reload-restored/`，包括 `FH-WoodTrim-Refill-Contact.bbmodel`、第一人称 GIF 和高斜视逐帧图。候选 SHA256 为 `41e06485e217e0cdadad45b1039adc85587691d24b940c7f2fcd305f9f9340d5`。恢复时可打开前版 `FH-WoodTrim-Refill-Catch.bbmodel`，其 SHA256 为 `a3bec4fdbfcd3856c0cf4f3f5ee8e3fef10c2ef5e4e6c2eb6a2d1874a32b881b`。
