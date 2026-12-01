# 空投视频复制与调试投放命令

- Author: Codex
- Time: 2026-12-01 UTC
- Status: completed; compile and command GameTest passed

按用户要求先将 run/agent/videos/airdrop-demo-complete-20261201.mp4 复制到工作区 ai_files/ 同名文件，cmp 确认内容一致，并已回复“已复制”。

新增 AirdropCommand，通过现有 fh/frostedheart/twr 命令根注册 debug airdrop，沿用 OP 2 级权限。默认水平方向前方 8 格、上方 24 格投放，支持显式绝对或相对坐标，坐标模式允许控制台执行。每箱面包×8、火把×16、铁锭×12，直接生成现有实体，沿用下降和落地领取逻辑；不改资金、库存和队列。

更新中英反馈文本和 docs/space/airdrops.md。新增 AirdropCommandGameTests，命名空间 frostedheart_airdrop_debug；真实注册命令检查坐标投放、默认玩家位置及三种固定货物。

验证：compileJava compileGameTestJava 通过；隔离 runGameTestServer 报告 All 1 required tests passed。日志 build/airdrop-command-compile.log 与 build/airdrop-command-gametest.log。JSON 与 git diff --check 通过。测试中关闭了此前录制用客户端以释放资源。
