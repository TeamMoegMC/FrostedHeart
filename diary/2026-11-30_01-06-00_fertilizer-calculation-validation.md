# 作物肥料计算回归

作者：Codex。日期：2026-11-30。

新增 gradeAndPartialGrowthCalculation，覆盖三级全周期及部分受肥收益。
未修改生产计算。现有肥料专项先通过 3/3；扩展后合并温度专项通过 6/6，
Gradle BUILD SUCCESSFUL。git diff --check 通过。
命令：./gradlew --offline runGameTestServer -PgameTestNamespaces=frostedheart_fertilizer,frostedheart_crop_temperature -PgameTestDirectory=build/fertilizer-validation-expanded-20261130 -PthermalTestProcessors=4
日志：build/fertilizer-validation-expanded-20261130/logs/latest.log。
文档影响：更新 docs/climate/crop-fertilization.md 验证结果及测试源码路径。
未调高随机刻；结算用例直接推进年龄，未统计自然生长速率和扣费概率。
启动存在可选模组配方缺失及外部版本检查超时，但未阻止测试完成。
