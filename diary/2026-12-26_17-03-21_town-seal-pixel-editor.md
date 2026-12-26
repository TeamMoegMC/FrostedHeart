# 城镇印章单色像素编辑器

作者 Codex（OpenAI），2026-12-26 17:03:21 本地时间

## 实现

- 从镇长印章页眉的方印进入 Chorda `TownSealDialog`。独立弹窗保存本地草稿、笔画历史和预览，复用布告板主题和 `HitArea`。单个画布处理 48 × 48 像素及拖动插值。按行合并连续着墨区间绘制，页眉与已签法令继续共用 `BoardDraw.seal`。
- `TeamTownData` 在磁盘和管理视图共用可选 `seal`，空图恢复默认镇名印。独立的双向 `TownSealPacket` 只在保存改动时传 288 字节位图，按发送者队伍存储和回传。协议段更新到 `town-ui-4`。
- 更新中英语言、`docs/town/town-model.md` 和 `docs/town/persistence-and-runtime.md`。本分支缺少 `diary/README.md`，沿用近期城镇印章记录格式。

## 验证与剩余工作

- JDK 17 离线 `runClient` 两次 BUILD SUCCESSFUL。Windows 本机连接使用 `jdk.net.unixdomain.tmpdir` 指向项目 build。Gradle 缓存缺 Jade 11.12.2 的 Modrinth 元数据，通过 build 下临时 init 脚本引用整合包已有的同版本 JAR。未改整合包或项目构建配置。
- 开发控制桥，新世界 `InkSealCheck_20261226_1657`，GUI 缩放 2。验证完整对角线（0 到 2303 共 48 个像素）、右键拖擦、撤销、重做、外边界、Esc、取消、清空保存和默认印。山峰图案保存后检查大小页眉及现行法令。退出整个进程后重启进入该世界，对比两次编辑器草稿，840 个置位位置完全一致。调整遮罩偏移后检查原尺寸及两种页眉预览。截图在 `run/agent/screenshots/*-seal-restored.png`、`*-seal-law.png`。
- 双语 JSON 解析和 11 个键对齐、`git diff --check` 通过。未实测远程多客户端同时编辑。
