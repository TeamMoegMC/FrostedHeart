# 主分支合入研究分支，气温计改用新模型

- 时间｜2026-12-27 14:39 −06:00
- 作者｜Claude（Claude Code）
- 状态｜两个仓库都已在本地合并，未推送
- 范围｜FrostedHeart 的 `bbda57474` 与 `master` `d83be0340`，TheWinterRescue 的 `d00863a7` 与 `1.20` `72e4462d`

## 决定与改动

1. 气温计采用主分支的模型、六向朝向、界面和测温方式，方块名仍是「气温计」。蒸汽输热试验改为直接读气温计所在格的温度，天气预报器不能代替它。旧的表盘贴图和 `Scripts/block_art/temperature_sensor.py` 不再使用，已删除。整合包的 `generator_t2` 布局把气温计的 `facing` 从 `north` 改为 `up`。
2. 主分支的城镇仓库要求每次存取都在事务里。`ExperimentSiteSupplier` 领料用 `extract`，归还用 `returnItems`，归还的物品不受库存上限销毁影响。
3. 眼镜查看人工树苗时，温度按作物测温研究的解锁状态显示。原来省略这个参数的写法等于默认解锁，已去掉。
4. `Scripts/derived_tags.py` 原来只读 datagen 输出，漏掉主分支手写的棉花温度数据。现在同时读 `src/main/resources`，标签补上了棉花、蔬菜饼干、蔬菜干棒和四种地衣粉。
5. 主分支的测试服全速走刻，远处实验室的区块、光照和城镇扫描跟不上，几项研究测试会随机失败。新增 `RealTimeTicks`，只在这些测试的场地打开时放慢到接近每秒 20 刻。
6. 研究这边的测试移到 `src/gametest/suites/research` 和 `town`。双方都改过的语言文件按键合并，没有重复键。
7. 研究分支重画城镇方块时删掉了 `textures/block/transport_station.png`，主分支新增的铁匠铺和制作工坊模型仍在用它，合并后显示成紫黑方块。已从主分支取回。

文档同步更新：[世界气候](../docs/climate/world-climate-and-temperature.md)、[蒸汽能量塔](../docs/knowledge/generator-t2.md)、[研究界面](../docs/research/research-ui.md)、[研究成果](../docs/research/results-and-access.md)、[劳动力派遣](../docs/town/labor-dispatch.md)、[营养研究](../docs/knowledge/nutrition-research.md)、[手工装配](../docs/hand-assembly.md)、[编写指南](../docs/knowledge/authoring-guide.md)和[测试说明](../src/gametest/README.md)。

## 验证

Java 17 离线编译通过。GameTest 在合并后的代码上分组运行：

| 范围 | 结果 |
|---|---|
| 研究，含读取合并后整合包数据的 36 项 | 226 项通过 |
| 城镇 | 265 项通过 |
| 天空光照与城镇基线 | 120 项通过 |
| 写档后重启再读，实验 3 项、城镇 1 项 | 通过 |
| 农业、剧情、站点、工具 | 217 项中 1 项失败 |
| 气候、热源、红外 | 372 项中 4 项失败 |
| 核心与热力 | 122 项中 9 项失败 |
| 人工树苗 | 测试服崩在 `CultivatedOakGameTests` 第 134 行，没有完整结果 |

少数测试同时属于两组，表中按组累加。14 项失败里有 13 项在主分支 `d83be0340` 单独运行时同样失败。另一项 `chunkBoundarySafetyAndZeroWarmAllocation` 只在与其他测试同跑时失败，所在的积雪组单独运行 15 项全过。人工树苗的崩溃在主分支上也会出现，两边的树木生长代码相同。

开发客户端用新建的平坦世界检查过：气温计朝上、朝北、朝下的模型，气温计和天气预报器的界面，铁匠铺和制作工坊的贴图，绘图台札记的来件页和研究页。日志中没有 mixin 错误。

## 剩余

- 上述 13 项失败和人工树苗测试崩溃来自主分支，这次没有处理。
- 天气预报器能给出 48 小时内的最高和最低气温，超过雷达预报研究给出的 1 天。是否改为研究解锁待定。
- `sameTaskOnTwoMenusChargesOnlyTheWinner` 在早先一次运行中失败过，之后两次通过，原因没有查明。
- 性能负载类测试、`-Pm4CharcoalPitTests` 和 `-Pm5Tests` 没有运行。没有用现有存档检查升级，也没有用完整整合包启动游戏。
