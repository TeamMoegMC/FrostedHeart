# 现场登记动力泵与温度传感器，突出一号风机试转结果

- 时间｜2026-12-24 15:41:57 +08:00
- 作者｜OpenAI Codex，开发与验证
- 状态｜已完成
- 范围｜FrostedHeart 现场测量、记录本、风机与模型，TheWinterRescue 研究、任务、提示和思索

## 完成与决策

- `FieldMeasurement` 依次登记供水容器、动力泵和接收容器。停泵仍更新存量，只有登记泵实际转动时才累计本刻两端同步增减的较小值。保留玩家自由布管和研究员原有工作流程，不追踪管网。
- 蒸汽输热要求先登记近端换热管，再按项目布局登记远端温度传感器。两处齐全后由 `SteamHeatTrial` 读取实际气温。记录本、快捷栏和两段思索同步说明顺序。持本显示设备轮廓和名称。
- 试转前的说明只讲安装和观察。原型机首次带动传动杆时，`VawtTrials.showFailure` 播放一次原版破坏声并产生碎屑，通知附近研究队员。用原有材质和 `damaged=true` 模型表现支架弯折、帆布撕裂。故障结论留到试转完成后显示。

## 验证

- Java 17 离线构建。第一轮 Forge GameTest 的 `frostedresearch_pump`、`frostedresearch_steam`、`frostedresearch_circuits`、`frostedresearch_prepare` 共 41 项通过。第二轮 `frostedheart_vawt` 和 `frostedresearch_pump` 共 9 项通过，含 5 项泵送复测。风机用例监听 `PlayLevelSoundEvent.AtPosition`，断裂声在空转及补记研究时均不触发。第二轮首次启动在生成城镇配置时遇到并发写入，复用首轮正常生成的服务端配置后通过。
- 独立 Prism 客户端用临时测试工具在新世界验证装配、实际泵送一桶、输热、风机故障及两次锤击后恢复。检查两段思索的登记动作。发现设备标签与轮廓重叠，调整高度后复查。用最后一版在测试镇副本验证入档、手册及试验阶段，登记传感器后五次测温、开阀、消耗 100 mB 蒸汽并自动关阀。日志与截图位于本地 `build/notebook-devices/`。测试工具未装入玩家实例。
- 两仓 `git diff --check` 通过。整合包校验修改的 JSON、双语键、试转前文案与思索脚本，两个脚本均通过 `node --check`。同步研究测试实例的模组和 11 份整合包文件，英文思索保留其余本地内容。另装独立测试存档，原存档未改动。

## 文档与边界

已更新[记录本](../docs/knowledge/workbench.md#实验记录本)、[流体运输](../docs/knowledge/fluid-transport.md)、[蒸汽能量塔](../docs/knowledge/generator-t2.md)、[风力利用](../docs/knowledge/wind-utilize.md)、[原型模型](../docs/knowledge/prototype-appearances.md)、研究入口、定义、设计清单和 [GameTest 说明](../src/gametest/README.md)。验证了服务端音效事件和客户端声音字幕，未主观试听音量，未进行双客户端联机验证。
