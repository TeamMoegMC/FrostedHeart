# StrataDrill 与 FerriteCore 模型烘焙兼容修复

- 作者：Codex
- 时间：2026-11-30T13:46:37.383526+00:00
- 问题：用户日志 https://mclo.gs/bwG7dNV 中，FerriteCore 6.0.1 在 SimpleBakedModel 构造注入时修改 StrataDrillModels 传入的不可变 NO_CULLED_FACES，抛出 UnsupportedOperationException。
- 基线：查询远端后先快进至 master 8f0337bf1；修复随上游迁移到 content/handheld/stratadrill/client/StrataDrillModels.java，未覆盖上游修改。
- 修复：withQuads 每次传入 new EnumMap<>(NO_CULLED_FACES)，每个模型独享可写 Map；不可变模板和六个方向的空列表仍共享。几何、贴图与顶点缓存不变。
- 验证：旧基线的离线 compileJava 成功；更新至最新 master 后，含 FerriteCore 6.0.1 的真实 runClient 重新编译并正常退出，BUILD SUCCESSFUL，退出码 0（2m48s）。
- 真实客户端探针：确认 FerriteCore 已加载，SimpleBakedModel 的 minimizeFaceLists 注入已应用；直接给官方 minimizeCulled 传入旧不可变模板能复现 UnsupportedOperationException；首次加载的钻机 Generation 非空；资源重载成功后 Generation 非空且已替换。
- 环境：Minecraft 1.20.1 / Forge 47.3.0 / FerriteCore 6.0.1。没有重建用户原 NeoForge 47.1.106 的整个整合包，结论限于同一 Map 冲突及上述开发客户端环境。
- 证据：build/ferrite-validation/client.log、run/agent/ferrite-model-validation.txt；临时依赖、映射 init 脚本和探针均在忽略的 build/ferrite-validation 下，不加入生产依赖。
- 文档：更新 docs/stratadrill.md 的资源与渲染兼容性说明。
- 补丁检查：git diff --check 通过。客户端已正常退出。
