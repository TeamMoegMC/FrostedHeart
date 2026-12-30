# 饮水容器装雪合入研究分支

- 时间｜2026-12-27 15:07 −06:00
- 作者｜Claude（Claude Code）
- 状态｜两个仓库都已在本地合并，未推送
- 范围｜FrostedHeart 的 `master` `2b4250dac` 合入 `e61e79956`，TheWinterRescue 的 `1.20` `777c6f3c` 合入 `f1b955ca`

`WaterCommonEvents` 有一处导入冲突，双方的两行都保留。其余自动合并。

研究分支按配方 ID 授权，没有登记的配方默认开放。整合包新增的营火和烟熏炉烧水配方没有登记，因此普通和高级保温杯不完成研究也能烧水。[饮水日记](2026-12-27_20-31-21_snow-in-drink-containers.md)里「未完成研究时放不上营火」是主分支旧研究的行为。

`frostedheart:drank_cold_water` 只认原水和净水，装雪的容器不能喝，不会触发保温杯构想。[基础隔热容器](../docs/knowledge/thermos.md)的描述仍然成立，没有修改文档。

## 验证

Java 17 离线编译通过。GameTest 分四组运行，全部通过：

- 生存、农业、剧情和站点 222 项，含新增的 `frostedheart_drink_containers` 5 项。
- 研究 148 项。
- 读取合并后整合包数据的研究 36 项。
- 城镇 172 项。

上次在两边都失败的 `actualCampfireAtTwelveDegreesHasRadiationAndNoPhantomBurn` 这次通过，原因没有查。这次改动不涉及热力、气候和远处实验室，对应的测试没有重跑。没有启动客户端。
