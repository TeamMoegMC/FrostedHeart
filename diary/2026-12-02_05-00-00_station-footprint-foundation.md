# 空间站连续占位基础设施

- Author: Codex
- Time: 2026-12-02 UTC
- Status: 第一小阶段代码完成，验证结果见下文

新增 STORAGE、MEDICAL、RESEARCH 角色，通讯仍归 PORT。Section 默认单槽，布局计算同环连续占位及首尾相邻；SpaceStation 维护占位索引，多槽查询返回同一实例，计数及结算仍按舱体。尚未接入数据包、升级、故障及资源闭环。

同步 docs/space/README.md 的角色、占位语义和未实现边界。仓库 diary/README.md 不存在，沿用最近空间站日记格式。

验证：git diff --check 通过；./gradlew compileJava --offline 通过（1m17s，29 条编译警告）。未运行行为测试，本阶段尚不能声称游戏内验证通过。
