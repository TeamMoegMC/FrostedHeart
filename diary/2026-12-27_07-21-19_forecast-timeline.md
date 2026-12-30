# 天气预报器共用时间轴

作者 OpenAI Codex，2026-12-27，master。

TemperatureSensorScreen 用一条 0～48 小时时间轴替代两组按钮。拖动预览区间，松开通过 TemperatureSensorMenu 发送单个端点的绝对小时。更新 docs/climate/world-climate-and-temperature.md 和中英文标签。

离线 compileJava 成功。git diff --check、中英文 JSON 解析、49 个刻度映射和 60025 组区间公式模拟通过。未在图形客户端实测新版拖动。
