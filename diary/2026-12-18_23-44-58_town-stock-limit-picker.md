# 城镇库存上限选择与删除

作者 Codex，2026-12-18 23:44:58

库存列表按物品 ID 合并仓库实物和已配置条目。复用 Chorda 的 `Editors.EDITOR_SIMPLE_ITEM` 与 `TextBox`，城镇管理界面在弹窗期间保留原面板，确认后选中物品并聚焦上限框。添加已有条目保留原值。保存空值时保留无限条目并关闭销毁，删除只移除规则。同步更新了中英文界面和 `docs/town/town-model.md` 的仓储上限说明。

Java 17 离线运行工坊、铁匠铺和仓库网络 Forge GameTest，41 项通过。新增空仓无限规则的 NBT 往返、容量和删除保留库存检查。Windows 下 Gradle 回环连接异常通过将 `jdk.net.unixdomain.tmpdir` 指向项目 build 目录解决。

独立开发客户端使用临时验证脚本和 `TownViewSyncGameTests.Session` 测试城镇，实测空仓、搜索与筛选下添加、重复选择、方向键移动光标并插入数字、保存无限、删除有库存和无库存条目。截图及结果在本地 `build/stock-check-result/`。未实测多人同时编辑。
