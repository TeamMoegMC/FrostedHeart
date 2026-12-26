# 城镇印章消息方向和服务端权限

作者 Codex（OpenAI），2026-12-26 21:03:29 本地时间

## 决策与实现

- 针对玩家跳过编辑器直接提交的场景，保留服务端职级判定。TownSealPacket.saveFrom 核对在线玩家实例，通过 Chorda TeamsAPI 查询当前队伍并判定队长或管理员权限，再用 CTeamDataManager.findByExternalTeamId 查找既有记录。无权提交时没有创建队伍数据或更改印章的操作。
- 复用 CBaseNetwork.registerMessage，增加可声明方向的重载。Forge 在解码前校验。提交包只携带 288 字节位图，拆出的 TownSealPacket.Update 仅负责下发已存位图，管理列表、城镇完整视图、经营状态请求和响应也指定方向。协议升级到 town-ui-6，客户端和服务端需同步更新。
- 更新 docs/town/persistence-and-runtime.md 和 docs/town/town-model.md。未改存档结构及整合包。

## 验证与剩余工作

- JDK 17 离线 runGameTestServer，三个城镇命名空间共 36 项通过。TownViewSyncGameTests 覆盖序列化再解码的提交、普通成员清空、降职后提交和仅广播变化。TeamTownPersistenceGameTests 验证 1 级权限不能执行查询与清除。日志 build/seal-direction.log。
- 离线 runClient 验证反相保存后重开，逐位核对更新，再恢复原图并核对管理列表中的印样。日志 build/seal-direction-client.log。git diff --check 通过。
- 反向消息的拒绝依据 Forge 47.3.0 IndexedMessageCodec 的方向检查和实际注册参数确认。未做远程多人联机测试。
