# 城镇仓储、库存规则与事务

- 记录日期 2026-12-17 至 2026-12-18
- 原记录与整理 OpenAI Codex（开发协作者）
- 状态 已完成
- 范围 `TeamTownResourceHolder`、城镇需求、物品上限、生产交付和旧库存读取

## 仓储读写与事务

- 首版按首次写入保留原值，使工坊扣料与入库一起结算。`Transaction.extract` 返回具体资源键和实扣量，调用方根据业务决定提交部分扣除或整笔回滚。随后将资源动作、同步、容量、界面和测试迁入统一访问路径。
- 移除旧资源管理器及动作分派框架。仓库写入立即生效且要求活动事务，`Transaction` 实现 `AutoCloseable` 并要求显式提交，其余关闭路径逆序撤销。库存、容量、上限和生产缓冲通过监听器恢复。独立监听器在最外层提交回调全部成功后发布库存净变化，净零变化不发送通知。
- 在父事务上调用 `openChild` 显式开启子事务。子事务提交时移交监听器，回滚时按逆序撤销。仓库每次只允许一个根事务，独占延续到回调与通知结束，容量重算一次写入汇总值。
- 加入 `50182cba6` 以前分表库存的读取和容量恢复。另有后续提交按资源键合并回滚记录。[af4a3fab5](https://github.com/TeamMoegMC/FrostedHeart/commit/af4a3fab5)

## 上限、需求和交付

- 初版城镇管理可按物品 ID 设置仓储上限，超出部分可拒收或销毁。旧档默认无限，初版设置保留已有库存。`Transaction.configureLimit` 使规则与库存、容量一起回滚，`ReadView.itemLimits` 返回不可变快照。同一时期也调整了 Shift 取货。后续提交增加了开启销毁时清理既有超额库存，并在取消上限时关闭销毁。[713c71904](https://github.com/TeamMoegMC/FrostedHeart/commit/713c71904) · [d49df677f](https://github.com/TeamMoegMC/FrostedHeart/commit/d49df677f)
- `TownDemand` 由库存折算食物与煤类燃料。`/towndemand` 保存城镇的有序白名单。供餐优先按玩家顺序，其次按食物等级和营养，铁匠铺预检与扣料共用排序。等级资源扣除限定在允许等级范围，模拟器保留自己的数量策略。
- 工坊去掉容量试算与模拟交换。研究所直接按实扣量领取材料，缺料时整批回滚。采矿和狩猎保留拒收产物、暂停生产并显示堵塞，回滚恢复待交付清单。仓库主动销毁计为已交付。

## 验证与文档

- 工坊事务从 14 项增至 15 项，覆盖部分入库失败、容量恢复、部分提交、缺料整笔回滚和虚拟资源恢复。需求排序阶段通过工坊 17 项和铁匠铺 8 项，统一访问阶段四套通过 39 项。手工构造旧 NBT 的工坊与持久化测试通过 29 项，含回滚、提交和二次读档。
- 上限首版三个套件 29 项通过，Shift 调整后 `compileGameTestJava` 通过。规则纳入事务后首次运行缺少编译类，重构建后三套 30 项通过。
- 六套 GameTest 在移除旧动作框架后通过 54 项，逆序撤销后通过 55 项。产出缓冲相关三套通过 48 项，直接交易后六套通过 57 项。监听器、独立通知、显式子事务及根事务互斥各轮依次通过 59、60、62、63 项，覆盖净零变化、三层嵌套、回调异常、线程归属和跨仓库隔离。这些数字来自不同阶段的运行。
- 原记录没有真实旧玩家存档、图形客户端、多人交互和独立长期模拟的验证。现行规则与存档入口见系统文档。[城镇仓储](../docs/town/town-model.md) · [城镇持久化](../docs/town/persistence-and-runtime.md)

原短记随以下提交保存。[912a6b10e](https://github.com/TeamMoegMC/FrostedHeart/commit/912a6b10e) · [4015831f1](https://github.com/TeamMoegMC/FrostedHeart/commit/4015831f1) · [005d2af07](https://github.com/TeamMoegMC/FrostedHeart/commit/005d2af07) · [a0cb0c2eb](https://github.com/TeamMoegMC/FrostedHeart/commit/a0cb0c2eb) · [6485ddee4](https://github.com/TeamMoegMC/FrostedHeart/commit/6485ddee4) · [3f7a7e1bc](https://github.com/TeamMoegMC/FrostedHeart/commit/3f7a7e1bc) · [b1d13b1e0](https://github.com/TeamMoegMC/FrostedHeart/commit/b1d13b1e0) · [ed7973671](https://github.com/TeamMoegMC/FrostedHeart/commit/ed7973671)
