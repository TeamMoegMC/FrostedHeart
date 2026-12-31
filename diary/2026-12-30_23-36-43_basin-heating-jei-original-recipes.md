# 工作盆配方的 JEI 热量提示与外部隐藏

- 时间｜2026-12-30 23:36:43 +08:00
- 作者｜OpenAI Codex
- 范围｜FrostedHeart 研究权限与 JEI 客户端展示

## 完成与决策

- 移除客户端无热配方副本。保留原版配方对象、ID、检索索引和书签。Create 的类别在绘制时读取当前研究权限，普通加热的未知条件留空。已有燃烧室槽由 JEI slotted widget 控制绘制和命中，定稿及撤权均可更新同一布局。服务端仍使用无热探针模拟原料匹配。
- 通过 JEI 的可见配方流叠加团队锁。权限变化使可见类别缓存失效。首次安装过滤延后到 JEI runtime 注册回调结束，让 KubeJS 能按原 ID 设置自己的隐藏规则。外部显式隐藏普通加热配方时，客户端日志记录配方、类别和调用方。
- 两个 Create 绘制 Mixin 分别接入通用热量栏和具体机器动画。JEI 查询 Mixin 单独处理团队锁及隐藏来源。三个入口都限定在安装 JEI 的客户端。升级 Create 或 JEI 时应复核这些方法与类别缓存。
- 更新 [加热处理](../docs/knowledge/heating-basin.md)、[研究成果与权限](../docs/research/results-and-access.md) 和 [研究集成](../docs/research/gameplay-and-integrations.md)。整合包配方与玩家存档均未修改。

## 验证

- 在本机测试队列运行独立 Forge 客户端。对搅拌和盆内压制的同一布局，依次注入未研究、临时、永久、撤权和再次永久的权限快照，逐次断言实际绘制的热量文字和燃烧室鼠标命中。常温和超高温配方保留各自的原提示。检查原 ID 的 R/U、JEI 配方书签序列化与还原、流体量，以及受研究管理的普通合成配方。
- 用隔离客户端的 KubeJS 脚本在 `JEIEvents.removeRecipes` 隐藏 `heat_test:resin`。定稿与重复同步之后仍然隐藏，调用方确实记录为 `RemoveJEIRecipesEvent.afterPosted`。相同状态重复隐藏只记一次，显式恢复后再次隐藏能记录新的调用方。整类配方受研究锁时，从普通类别查询消失，`includeHidden()` 仍能查到，解除后普通查询恢复。见 [客户端断言](../build/heating-basin-hint/client/basin-status.txt) 和 [实际调用方日志](../build/heating-basin-hint/client-verified.log)。
- 独立服务端不加载 JEI。`frostedresearch_basin` 的两项 GameTest 全部通过，覆盖真实搅拌机换热源加工、试制权限与旧研究奖励。整合包旧研究目录预检通过 79 项。见 `build/heating-basin-hint/server-final.log`。

## 验证边界

- 客户端使用测试配方和人工安装的团队快照。书签验证使用 JEI 自身的序列化器。未走完整整合包的双人定稿流程，也未迁移早期开发版生成的 `frostedresearch:basin_preview/...` 书签。
