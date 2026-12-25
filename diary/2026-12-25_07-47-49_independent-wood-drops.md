# 废木材堆独立掉落
- 2026-12-25_07-47-49 UTC · OpenAI Codex
- FHBlocks.SCRAP_WOOD_PILE 改为 50% 掉 1–4 份锯末，独立 30% 掉 1 块橡木木板。删除旧首份替换子表 gameplay/scrap_wood。
- 离线 processResources compileJava、构建输出掉落池检查和 git diff --check 通过，未进游戏。现有系统文档未涉及该概率，无需更新。
