# 城镇印章边框、图片导入、噪点和正常显示纹理集

作者 Codex（OpenAI），2026-12-26 19:23:32 本地时间

## 实现

- 复用 Chorda `TownSealDialog`、`TextBox` 和现有草稿历史。新建客户端 `TownSealPixels` 承担等比缩放、明暗二值化、无放回抽格和八邻域判断。选择本地图片或输入路径，后台解码，只在应用时替换草稿。加框、导入、噪点均可撤销。
- `TownSealAtlas` 使用 Minecraft `TextureAtlasHolder` 管理默认边框和单个可替换自绘槽位。加框读取默认边框的 alpha。正常显示复用贴图，草稿和实时印样不上传。客户端资源重载后按新精灵重新填充。存档、网络和整合包配置不变。
- 更新 `docs/town/town-model.md` 与 `docs/town/persistence-and-runtime.md`，中英各 31 个印章键对齐。

## 验证与剩余工作

- 使用先前的本地 Jade 依赖、JDK 17 和开发控制桥。修正编译时同名局部变量后，离线 `runClient` 通过。临时 Java 检查 `build/SealChecks.java` 覆盖灰阶、透明、反转、长宽比、全部 512 种九宫格状态、边界和抽样数量上限。
- 实机通过路径导入 PNG。96 × 48 色条在阈值 128 与 129 下分别着墨 288 和 576 格。雪花图案原有 389 格，加框后 1041 格；抽取全部 2304 格后保留 550 格，撤销后逐位还原。单次抽取 256 格保留 980 格。保存并重进世界一致。再加一点后正常退出世界、重进，981 格逐位一致。
- 检查未提交的空草稿与页眉图案相互独立、法令斜印和资源重载。两次均创建 128 × 64 图集，重载后原章正常显示。截图在 `run/agent/screenshots/*-seal-snow-preview.png`、`*-seal-restored-snow.png` 和 `*-seal-atlas-law.png`。`git diff --check` 及双语 JSON 解析通过。
- Windows 原生选图窗口未能由自动化工具定位，未验证原生选择完成后的回传；路径方式全流程实测。未实测 JPEG、BMP、远程多人及帧耗时。
