# 分站账户、recipe 补给与空投交付

- Author: Codex
- Time: 2026-12-01 UTC
- Status: completed; compile, wallet verification and 9 Forge GameTests passed

## 最终实现

信用点按“队伍 × 空间站”独立保存，服务端入账/扣款接口必须传站点 ID。旧版共享余额仅迁移到已有的 columbiat，不复制到其他站点。钱包通过 PersistentComponent 监听变更，避免在队伍生命周期暂缓组件替换时发生交易状态分离。

操作菜单默认提供购买补给，以 TabletPage 切换整个内容区并可返回原站点。商品只显示最多四种物品预览、价格、库存与购买按钮，tooltip 列出完整内容，无商品说明副文本。复用 Chorda CUI、CodecRecipeSerializer 与 Minecraft recipe manager；新增 frostedheart:station_supply、三份示例 recipe。礼包按队伍/站点/recipe ID 记录已购数，reload 不清库存。服务端当前配方为成交依据。

用户追加空投交付后，购买从直接塞入背包改为持久化队伍 FIFO。扣款与库存记录后冻结购买时的物品（含 NBT）入队，满背包也可下单。队列跨所有站点统一排期，每次成功派发后冷却 400 tick，保存订单与 ready_at。

AirdropDispatcher 每 20 tick 为在线队伍重试，优先购买者，否则选择在线队友。圆形 3 区块半径（29 个候选）仅接受 FTB Chunks 本队或无主区域，随机落点，检查世界边界与地表。失败保留队首并去重聊天提示；成功通知队员目标区块坐标。

新增 supply_airdrop 实体，地表上方约 48 格投放，0.15 格/tick 缓降。像素木箱、束带、绳索、条纹降落伞为代码原生模型，客户端插值、轻微摆动与落地收伞。箱体/货物保存为实体 NBT。落地左键打破一次性释放物资，空中不能打开；没有额外队伍拾取锁。大物品数量入队时拆分为合法堆栈，避免原版 NBT Count 字节截断。

## 验证

- bash gradlew --offline verifyStationCredits compileGameTestJava -I build/verify-station-credits.init.gradle：通过，主源码与客户端渲染源码均编译；独立钱包检查覆盖分站/分队隔离、旧余额迁移、配方额度变化、持久化监听与 long 边界。
- JAVA_TOOL_OPTIONS='-Xmx3G -XX:+UseG1GC' bash gradlew --offline runGameTestServer -PgameTestNamespaces=frostedheart_station_supplies -PgameTestDirectory=build/station-airdrop-gametest：All 9 required tests passed，BUILD SUCCESSFUL（3m15s）。日志 build/station-airdrops-gametest.log。
- GameTest 覆盖购买/售罄、满背包入队、其他站点余额不可混用、免费礼包限购、队伍组件 NBT 往返、实际 recipe 加载和网络堆栈数量、礼包 NBT 与大堆拆分、区域半径/归属规划、队列顺序/提示去重/冷却保存、真实实体降落及一次性左键领取。
- 初次供应测试在运行中被并发重编译替换类文件中断。之后所有编译先结束，再单独运行最终 GameTest，已通过。首次源码编译的 longRange API 不兼容也已改用当前版本 Codec 写法。
- JSON、实体贴图 PNG 格式和 git diff --check 通过。
- 未实机验收新的购买页/降落伞视觉，未进行多人联机或独立磁盘重启测试；领地测试覆盖规划逻辑，未创建真实敌队声明场景。

## 文档及范围

更新 docs/space/radio-communications.md，新增 supplies.md、airdrops.md，并在空间站 README 链接。读取并搜索伴随整合包 shared/TheWinterRescue（未找到 AGENTS.md 或同名内容），未修改该仓库。保留工作区其他未提交改动。
