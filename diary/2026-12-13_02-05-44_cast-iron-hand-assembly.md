# 铸铁装配台与青铜机组手工制造

- 时间｜2026-12-13 02:05:44 +08:00
- 作者｜OpenAI Codex
- 范围｜FrostedHeart 装配台、模型、研究试制和 TheWinterRescue 配方

## 决定

采用中央夹具和八块台板。按动力合成原格号读取配方，逐件保存投入与工具步数，完成时沿用 SteamTrial.crafted。飞轮和引擎分别用青铜锭和铸铁杆起步。只允许青铜两件手拼，保留全部六个动力配方 ID。更新[铸铁装配台](../docs/hand-assembly.md)、系统索引和[蒸汽动力](../docs/knowledge/steam-power.md)。

## 验证与接续

- Java 17 离线生产 jar 成功。首次并行运行客户端和测试服时系统内存不足，关闭客户端后重跑 frostedheart_assembly 和 frostedresearch_steam，6 项全过。测试服用 Create 配方模拟 KubeJS 网格，读取整合包的两张手工工序，检查临时权限、同轮机组标记、错序、保存恢复、拆解和拆台。[日志](../build/assembly-test.log)
- Prism 独立实例 FH-Assembly-QA-1213 使用 Steam-Research-Check 副本、创造模式、指令授予设计，实际右键放台、装配并取走两件设备，背包各核对到一件。飞轮验收后调整了成品比例、图标朝向、照明和核心边框，在更新版上完成引擎。未实测完整生存研究链和六台动力合成生产线。
- 配方静态核对六个布局、两套手工工序材料覆盖和 56/49 次操作量。蒸汽动力研究对话接续检查试制目标、工具获取和任务引导。
