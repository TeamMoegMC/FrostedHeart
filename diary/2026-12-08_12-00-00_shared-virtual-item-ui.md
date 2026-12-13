# 公共虚拟物品 UI 绘制 — T-20261124073308-38B4

- 作者：OpenAI Codex
- 日期：2026-12-08 UTC
- 完成范围：新增 Chorda client.ui.VirtualItemRenderer，首批仅接入 VirtualItemGridElement、ResearchProjectWorkspace.drawMaterials 和 AbstractFilterGhostSlot；ItemSlot 未改。
- 职责：共享 16×16 图标与非数量装饰、独立数量的普通阴影、16 像素宽度适配、右下对齐及调用方指定相对 Z。拆分图标和数量绘制，数量方法不 flush，由调用方控制提交；不引入槽位状态或业务交互。
- 单位：新增 CFormatHelper.toCompactItemCount(long)，TownFormat.compact 委托它，保持负数为 0、整数 k/M 向下取整规则。原有一位小数格式不改。研究材料及筛选槽仍显示完整数字。
- 仓库：保持现有数量位置、Z+200、缓存标签与一次文字提交，普通阴影不使用整圈描边。
- 研究：材料标签缓存为 FormattedCharSequence，去掉 countXOffset；先图标后数量，数量 Z+200，修复被模型遮挡的绘制路径。
- 筛选槽：图标不再绘制 ItemStack 自身数量，避免与独立值重叠；数量 1 仍隐藏，保留 right=x+18、Z+350 与滚轮/点击，长数字使用公共宽度适配规则。
- 文档影响：更新 docs/chorda-cui.md、docs/research/research-ui.md、docs/town/town-model.md。
- 验证：bash gradlew --offline compileJava --console=plain，退出码 0，BUILD SUCCESSFUL in 35s，29 条警告；日志 build/warehouse-count-T-20261124073308-38B4/compile-shared-ui.log。git diff --check 通过。编译之后仅补充文件头注释、文档与记录，未改变执行代码。
- 限制：本次按要求完成编译验证，未重新启动客户端；此前截图不作为本次抽取后的客户端验证证据。
