# 城镇建筑人员照片墙分页

- 时间 `2026-11-29 19:31:16 +08:00`
- 作者 `OpenAI Codex`

## 改动

- `BoardWidgets.workers` 根据照片墙的行列数和现有 `selectedPerson` UUID 定位当前页，只构建该页的照片与人事卡。页脚复用 `HitArea` 和布告板标签，上一页和下一页选择目标页首人。刷新或缩放后跟随选中人员，人员离开名单时回到第一页。
- 同名照片按当前页的可见人员区分。补了中英文箭头提示，并在 [城镇模型](../docs/town/town-model.md) 记录住宅、工作建筑和研究所共用的分页行为。

## 验证

- Java 17 下 `gradlew.bat --offline compileJava compileGameTestJava` 通过，中英文语言 JSON 均可解析。
- Forge 客户端使用共用照片墙和 30 人测试名单。验证窄界面全部 8 页，末页只显示第 29、30 人，首末边界和双向翻页正常。验证选人后重建、尺寸变化、选中人员移除以及单页和空列表。日志 `build/town-photo-pages-probe/widget-30.log`，结果 `build/town-photo-pages-probe/widget-result.txt`。
- 集成住宅夹具在打开菜单阶段未进入分页断言。首轮客户端未收到住宅方块实体时创建了空菜单，等待方块实体的重试超时。此次客户端通过范围为共享组件。
