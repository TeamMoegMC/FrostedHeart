# 序章雷达读数改为普通对白

- 作者为 OpenAI Codex
- 时间为 2026-12-22 01:57:58 +08:00
- 状态为已完成，已通过服务端测试

## 整合包

在 `config/fhscenario/prelogue.ks` 和 `config/fhscenario/zh_cn/prelogue.ks` 的 `*demotemperature` 处沿用雷达诊断的普通对白。IIA 和主角通过对话讲解当前气温、游戏天数、未来五天天气和体感温度。移除指示线、四项标注及其独立的点击等待。保留 `*cla` 标签和物资整理流程，在 `water_tutorial` 恢复蓝色半球的水分说明。

## 模组与验证

核对 `FrostedHud.renderForecast`、`renderThirst` 和 `ClientControl.fullScreenDialog`。本次只调整整合包剧情，未改变模组接口或任务机制，无需修改系统文档。

中英文脚本静态检查通过。两个仓库按 CRLF 行尾检查差异通过。独立 Forge GameTest 的 22 项测试全部通过，含中英文完整及跳过路线、领取物资后读档、团队衔接与 FTBQ 查询，见 `build/twr-hud-dialogue-test.log`。未进行客户端画面实测。
