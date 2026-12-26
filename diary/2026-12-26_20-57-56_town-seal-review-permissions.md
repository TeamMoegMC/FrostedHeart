# 城镇印章编辑权限与服务器管理

作者 Codex（OpenAI），2026-12-26 20:57:56 本地时间

## 实现与决策

- 复用 TownSealPixels 生成宽 4 格的纯色方框，保留默认镇名印贴图。导入用原图叠在白底上的平均灰度乘 90%，四舍五入并保留最低阈值 1。做旧固定抽 256 格，移除数量输入。
- Chorda AbstractTeam.isOwnerOrAdmin 提供统一权限，FTBTeam 适配器负责职级映射。经营状态响应携带编辑权限，TownSealPacket.saveFrom 按提交时的队伍权限复核。FHNetwork 城镇协议更新为 town-ui-5。
- TeamTownData 只增加最后修改时间 sealModifiedAt，使用服务器 Unix 毫秒值。相同像素不更新、不触发存档变更、不广播。旧档缺时间时仍能在全部自定义印章中查看。每队只保留当前图案。
- 新增 TownSealCommand 复用 /town 权限及 Chorda 队伍记录，按现实小时筛选，支持离线队伍和恢复默认印章。跨队伍查询单独通过 TownSealReviewPacket 向执行者发送当页，TownSealReviewScreen 用 Chorda 绘制印样，清除按钮填入待确认命令，不替换本队视图或纹理槽。
- 已更新 docs/town/town-model.md 和 docs/town/persistence-and-runtime.md。整合包未改动。

## 验证与剩余工作

- JDK 17 离线 runClient 在专用测试世界中验证了 704 格纯色边框、做旧与撤销、测试色条默认阈值 144、旧档时间未知、时间窗口筛选、点击清除和回车确认。重复清除与重进世界保持同一时间戳。测试后恢复原 981 格雪花并逐位核对。最后微调了最近时段标题和悬停范围，未重新截图。
- build/SealChecks.java 检查全部 256 个灰度值、透明、缩放、反相、全部 512 种邻域和边框。两种语言各 43 个印章键及占位符一致。git diff --check 通过。
- 离线 runGameTestServer 运行 frostedheart_town_ui、frostedheart_town_view、frostedheart_persistence，共 36 项全部通过，日志 build/seal-roles.log。新增 onlyChangedSealPixelsUpdateTheTeam 检查离线查询、清除、同图写入和存档往返。sealEditingUsesCurrentTeamRoles 使用 Chorda 双玩家测试队伍验证队长、普通队员、管理员、降职及双端只收到两次实际变更。
- 未在远程 FTB Teams 多人服务器上实测升降职或多页翻页。
