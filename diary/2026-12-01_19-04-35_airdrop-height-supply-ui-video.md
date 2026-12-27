# 空投高空起点与购买界面录像

- Author: Codex
- Time: 2026-12-01 UTC
- Status: completed; height GameTest passed; purchase UI captured in game

## 改动

AirdropDispatcher.releaseHeight 统一使用世界建筑高度上限 +32 格（主世界 Y=352），替换地表上方48格及建筑上限内截断。默认 /fh debug airdrop 复用该高度，仍在玩家水平方向前方8格；显式坐标保持原语义。领地范围、冷却和0.15格/tick下降速度不变。docs/space/airdrops.md 同步更新。

## 验证

runGameTestServer -PgameTestNamespaces=frostedheart_airdrop_debug -PgameTestDirectory=build/airdrop-height-gametest 包含编译并通过，All 1 required tests passed（3m26s）。验证默认箱体实际位于建筑上限+32，并可从上限以上继续下降；指定坐标和固定物资检查仍通过。日志 build/airdrop-height-gametest.log。

随后启动最新真实客户端，进入独立测试世界 AirdropVideo_20261201，通过无线电物品进入平板，点击购买补给。实机确认3份配方商品、图标、价格、库存及完整tooltip正常；测试账户余额0，购买按钮正确禁用，本次未录制成功成交。

录制20秒1280×720 H.264 MP4（480编码帧），包含从空间站进入补给页、查看三份礼包tooltip并返回。视频库先检查已有测试视频解码，通过后使用现有 ffmpeg，没有下载工具。输出 run/agent/videos/station-supplies-ui-20261201.mp4，并复制到工作区 ai_files/ 同名文件，SHA256一致。ffprobe及完整解码检查通过，已抽帧确认真实商品界面。操作日志 build/supply-ui-video-actions.jsonlog。

最终 git diff --check 通过。未修改购买页布局、配方或其他系统。
