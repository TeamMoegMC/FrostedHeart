# 熔炉与蒸汽动力燃烧室自身加热

- 时间 `2026-11-29 16:51:16 +08:00`
- 作者 `OpenAI Codex`

## 改动

- 原版熔炉在 `LIT` 时向自身注入 `1,500 W`。蒸汽动力青铜、铸铁和钢燃烧室各在 `LIT` 时向自身注入 `3,000 W`。每格只保留一个材料热端口。设备的静态辐射和热源辐射均为零。
- 复用篝火的状态热源索引和区块发现队列。熔炉和燃烧室从已有方块状态回调登记，自身热源从辐射区段索引中分流。蒸汽动力的锅炉继续由 `BurnerBlockEntity.emitHeat` 接收 HU。
- 更新 [热量生产与热网](../docs/climate/heat-production-and-network.md#furnace-and-steam-powered-burner-self-heating) 和旧玩法对照文档。伴生包无改动。

## 验证

- Java 17 的 Forge `runGameTestServer` 定向执行 `frostedheart_machine_self_heating`、`frostedheart_source_input`、`frostedheart_source_cutoff`，11/11 通过。使用 `FH_CONTINUOUS_AIR_TEST_CLOCK=lockstep`。
- 新用例通过真实燃料与方块实体 tick 验证熔炉和三种燃烧室的状态、额定功率、材料升温和零辐射，并覆盖熔炉熄灭、燃烧室重新发现和拆除。日志 `build/machine-self-heating-and-source-regressions.log`。
- 性能检查限于代码路径。大规模设备负载尚无新测量。
