# 九张铸铁装配台拼合与台面材质

- 时间｜2026-12-13 21:31:41 +08:00
- 作者｜OpenAI Codex
- 范围｜FrostedHeart 方块、材质、工作台状态和 TheWinterRescue 制作数量

## 操作与表现

一次合成给九张独立台，原材料总量不变。AssemblyTableBlock 使用 slot=9 表示独立台。最后一块放好时只检查包含它的九种 3×3 范围，忽略已拼合的邻台。去掉朝向、正面标记和凸起夹具。台面共用一张原绘铸铁纹理，保留四根直脚和中央平面标记。拆一块时其余八块原地拆分，工作材料或成品由中心返还一次。

## 验证与协作

- [生产构建和两项 Forge 测试](../build/assembly-surface/recheck.log)通过。覆盖九个最后放置位置、相邻台独立拆装和手拼流程。
- 临时 Prism 实例 FH-Assembly-Surface-20261213 使用存档副本。创造模式逐块放置，核对[第八张](../build/assembly-surface/eight.png)和[第九张](../build/assembly-surface/nine.png)。试放青铜轮毂后破坏一角，首次发现客户端仍绘制轮毂。AssemblyTableEntity.setBlockState 在同方块拆分时移除旧客户端实体，重测[返还材料](../build/assembly-surface/removed-final.png)和[补回再开工](../build/assembly-surface/rejoined.png)通过。未跑完整生存采料流程。
- 与蒸汽动力对话共同完成。该对话维护[玩法文档](../docs/hand-assembly.md)、装配路线、渲染器和测试，AssemblyTableEntity 连同选材修改在本次提交中保留。整合包 table.json 提交 5d121513。已向正式 Research Playtest 同步最终生产 JAR 与九件配方。
