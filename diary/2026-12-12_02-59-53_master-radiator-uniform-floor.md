# 蒸汽加热器球形温度下限与暖炉地板测量

- 时间 2026-12-12 02:59:53 +08:00。作者 小怪（OpenAI Codex）。
- 蒸汽加热器在 `master` 的 `f3c647949` 基础上恢复球形供暖。一级物理功率 16,000 W，半径 8 格。各供热等级的球内温度下限统一为当地自然温度加 15°C，包含边界。升档扩展半径。依据 `RadiatorState.updateGameplayField` 和 `MinecraftPhysicalSourceProfile.RADIATOR`，详见[供热系统](../docs/climate/heat-production-and-network.md)。
- 16 项定向 Forge 测试通过。实际二阶塔供热时测得 16,000 W 和一个加热器热场，断管且底座缓存耗尽后两者均为零。1.25 级为 20,000 W，半径 10 格，升温仍为 15°C。测试覆盖边界、卸载和破坏。
- 暖炉独立 GameTest 在 −10°C、石质密闭小室、一块煤和畅通出风口下同时测炉体、地板和出风口空气。点火 120.9 秒测得 16.99°C、−7.59°C、36.08°C。当前固体换热倍率 `10/1.4` 的炉体与地板温差为 24.58°C，测试进程里将倍率设为 1 后同刻为 29.50°C。单场景结果不能解释尚未取得存档的玩家个案。
- 构建命令 `gradlew reobfJar`。改动前后日志、两组暖炉测量、补丁和玩家复测 JAR 在 `D:/Frosted-Heart/build/master-radiator-15c-20261212/`。
