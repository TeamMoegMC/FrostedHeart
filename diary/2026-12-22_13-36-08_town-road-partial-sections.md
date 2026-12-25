# 城镇旧路分段复查

- 2026-12-22 13:36 UTC，OpenAI Codex
- 范围为 TownConnectivity.intact、TownConnectivityGameTests 和 docs/town/building-data.md。
- 旧路区分可站立、已阻断和数据缺失。缺少头部、支撑或台阶净空快照时保留不确定步骤，继续检查其他路段。新路线搜索规则不变。
- 独立运行 rememberedRoutesHoldOnlyWhereTerrainIsUnknown 的六项断言全部通过。GameTest 服务器在启动时找不到 AITownManager，未执行完整套件。仍需验证实际卸载时序和玩家存档中的断连原因。
