# 无线电电报仪与通讯平板

- Author: Codex
- Time: 2026-12-01 UTC
- Status: completed; compile verified

## 实现

新增 radio_telegraph 物品，复用 Chorda CUIScreenWrapper、PrimaryLayer、UILayer 与 TextButton 打开非物品栏界面。平板外壳、TabletPage、目录数据和空间站页面分离。列表、轨道标记及左右按钮共享选中状态，空目录有提示。加入地球、空间站和物品贴图、中英文本地化。

初始目录仅包含设定已有的哥伦比亚特；没有编造额外空间站。可通过构造参数传入多个站点。没有实现电报发送、服务端同步、解锁规则及经营模拟集成。

## 验证

JSON 解析与 git diff --check 通过。首轮编译发现刷新调用错误，已修正。`bash gradlew compileJava --offline` 重编译通过（29 条现有警告）。未进行游戏内视觉与交互验证。

## 文档

新增 docs/space/radio-communications.md；空间站 README 加入链接。保留现有其他未提交改动。
