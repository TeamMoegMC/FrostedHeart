# 风力利用的机械设计路线

- Time: 2026-12-01 11:34:50 +08:00
- Author: Codex（OpenAI，实施与验证）
- Status: completed
- Scope: 风力利用阶段分支、原型机二号直制、临时配方。

## Completed

- 进入装配阶段时，已入档的「机械设计基础」将装配拼图的配方奖励改为二号机直制，材料为四份麻布、一个防腐木栅栏和一根传动杆。随后直达「二号机试转」，仍须驱动竖直传动杆并检视试转产物。
- 更新 [风力利用](../docs/knowledge/wind-utilize.md)、[定义](../docs/knowledge/definitions.md) 和 [阶段规则](../docs/knowledge/stages-and-airflow.md)。

## Decisions

- 后续阶段读取已保存的装配变体，配方与试转路线因此在一轮研究内一致。已有装配记录沿用原选择。
- 二号机使用独立的工作台摆法，与同材料的一号机配方区分。现场试转复用既有二号机实现。

## Validation

- Java 17 生产 JAR 构建成功。Forge GameTest 16 项通过，覆盖阶段分支、临时授权、现有一号和二号原型试转。
- 正式整合包的研究定义通过生产编解码器及定义验证。配方和中英文说明通过文件检查，80 项旧研究预检通过。

## Remaining

- 本轮未在正式客户端手玩完整生存流程。
