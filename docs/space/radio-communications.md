# 无线电通讯平板

- Status: Current
- Last verified: 2026-12-02
- Scope: 独立 CUI 空间站目录、队伍分站账户及补给购买；尚未实现电报收发或解锁条件。
- Code anchors: `RadioTelegraphItem`, `RadioTabletScreen`, `TabletPage`, `StationContact`, `StationCommunicationsPage`

使用 `frostedheart:radio_telegraph` 打开非物品栏平板。左侧列表及左右按钮共享选择状态，右侧显示信息。初始目录只包含设定中已有的哥伦比亚特，不伪造额外空间站。中间以宽幅空间站侧视图为主体，地球圆弧与星空铺满屏幕内区并延伸至内边缘，左右信息以半透明悬浮面板叠加；空间站中心位置保持不变，贴图缩至 264×132 GUI 像素（约为原尺寸的 85%），以 6 秒周期、上下各 3 GUI 像素缓慢浮动。动画仅影响空间站贴图，不移动面板和按钮。背景与空间站使用独立贴图，不显示“空间站侧视”标题。

`RadioTabletScreen` 只负责外壳，`showPage(TabletPage)` 可替换页面；页面通过 `createContent` 创建 CUI 子树。`StationContact` 不依赖客户端 UI，目录通过构造参数传入，后续可由同步数据替代初始目录。当前 reachable 仅为目录字段，不表示真实网络连接。

验证：编译 Java；游戏内获取物品后使用，检查列表、前后切换与关闭。多条目和空目录可通过页面构造参数验证。

信息面板右下角为操作菜单。`StationCommunicationsPage(contacts, actions)` 接收 `StationAction`（标题、可用条件、执行回调），每页两项，超过两项可翻页。默认提供“购买补给”，点击后以补给页替换整个屏幕内容，可返回原空间站；普通物资购买后加入队伍空投队列，预制件和人口进入队伍共享仓库；切换空间站时操作菜单返回第一页，点击时再次检查可用条件。实际电报收发仍未接入。

## 队伍信用点

`FHSpecialDataTypes.STATION_CREDITS` 复用 Chorda 队伍组件存档。每个队伍在每个空间站拥有独立的 long 整数余额，默认 0；站点 A 的钱不能用于站点 B。换队使用新队伍的账户，不转移个人余额。

存档组件键为 `station_credits`，新结构为 `stations.<station>.balance` 和 `stations.<station>.purchases.<recipe ID>`。旧版顶层 `balance` 仅迁移到 `columbiat`，不复制到其他站点；已有新结构的账户优先。

`StationCreditService.deposit/withdraw(ServerPlayer, String station, long amount)` 在服务端主线程执行。非正金额、余额不足或溢出不改变余额；实际变更调用已有 `PersistentComponent` 监听器标记保存，并向在线队友同步。面板每 20 tick 更新当前队伍数据；无队伍或等待同步时显示破折号。

补给配方、购买及验证入口见 [空间站补给](supplies.md)。

## 信用点管理指令

OP 2 级权限，支持 `fh`、`frostedheart`、`twr` 三个命令根；站点 ID 有补全。金额使用 long 整数。

- `/fh station credits set columbiat 1000`：设置自己当前队伍在哥伦比亚特的余额。
- `/fh station credits add columbiat 200`：向该账户增加 200。
- `/fh station credits set columbiat 1000 玩家名`：设置指定在线玩家所属队伍的余额，控制台也可执行。
- `/fh station credits add columbiat 200 玩家名`：给指定在线玩家所属队伍增加信用点。

`set` 允许 0，`add` 必须为正数。不存在的站点、余额溢出或队伍尚未就绪不会修改资金。只修改所选站点余额，保留礼包已购记录与其他站点余额，沿用队伍持久化并立即同步给在线队友。

## 玩家的空间站

左侧底部“我的空间站”独立于 NPC 联系人目录。哥伦比亚特仅用于通讯、补给和站点账户；不能对它建造或改名；平面图入口显示“平面图：没有权限”且不可点击。玩家从共享仓库消耗空间站预制件创建自己的队伍空间站，可输入中文名称并随时改名。选中自己的站后进入规划页，使用底部仓库与项目页完成部署及扩环。详见[经营、自建与逐圈解锁](station-management.md)。
