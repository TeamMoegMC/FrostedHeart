# 城镇印章合规设置和版本审核

作者 Codex（OpenAI），2026-12-26 21:21:44 本地时间

## 实现与决策

- 世界规则 fhTownSealReview 默认关闭。TeamTownData 保留公开位图和最多一份待审稿，复用最后修改时间作为单调递增的审核版本。送审时替换旧稿，审批前若队伍再次修改，旧版本的通过或驳回均无效。清空立即恢复默认印并撤销待审稿。关闭规则不自动公开已有待审稿。
- 队长或队伍管理员通过 TownSealPacket.Open 请求编辑，服务端通过 Chorda 校验并仅向本人发送 Editor。待审稿不进入普通城镇管理视图、印章广播或图集。服务端按保存时的世界规则处理。FHNetwork 协议段更新为 town-ui-7。
- 扩展 TownSealCommand、TownSealReviewPacket、TownSealReviewScreen。2 级权限人员在开启规则的世界登录时收到数量和 /town seal pending 聊天链接。审核页对照两版，支持通过、驳回和清除。
- 已更新 docs/town/town-model.md 和 docs/town/persistence-and-runtime.md。未修改整合包。

## 验证与剩余工作

- 离线 Forge 服务端三个城镇命名空间 37 项全部通过，见 build/seal-approval-server.log。新增 pendingSealIsPrivateAndVersioned 覆盖私稿不广播、存档与管理视图隔离、替换后旧版本失效、审批、驳回和清空。低权限命令检查覆盖新增指令。
- 旧测试世界的图案已有变化，未修改其图案，世界规则恢复为 false。另建 SealApprovalTest_20261226_2117 实测未开启时保存方框、开启后送审雪花、重进世界点击聊天链接、重新编辑、通过、驳回和清空。确认送审期间保留公开版，通过后发布新稿，驳回后保留公开版，清空立即清除两版。测试结束将规则恢复为 false。见 build/seal-approval-client.log 与 run/agent/screenshots/*-seal-approval.png。
- 双语 61 个相关键和占位符对齐，git diff --check 通过。未实测远程多客户端同时审核和多页列表。
