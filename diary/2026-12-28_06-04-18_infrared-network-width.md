# 红外网络位宽配置

- Time: 2026-12-28 06:04:18 UTC
- Author: OpenAI Codex
- Status: completed
- Scope: 红外方块记录和世界配置

## Completed

新增 Temperature.infraredNetworkBits，可选 4、8、16，默认 16。每片通过 flags 携带位宽，整轮快照固定编码，generation 区分增量基准。解码恢复原有 short 单位，保持客户端渲染和物理模拟不变。更新 docs/climate/infrared-view.md。

## Validation

compileJava、git diff --check 和 frostedheart_infrared_network 的 8 项 Forge GameTest 通过。检查独立测试世界生成的 serverconfig/frostedheart-server.toml，默认值为 16。离线 GameTest 命令单次跳过 ForgeGradle 远端证书预检。

## Remaining

未实测客户端画面、运行时配置切换或真实网络带宽。
