# 精简灵感详情文案

- 作者：OpenAI Codex
- 日期：2026-12-07
- 状态：文案调整完成。

按用户要求，灵感说明改为“每种灵感最多保留一份。消耗品。”，移除取消归还和成功/失败消耗的界面解释。正常状态改为“灵感”，移除“可用于联络”；同步英文翻译。不可用状态提示与实际消耗/归还逻辑不变。

文件：src/main/resources/assets/frostedresearch/lang/zh_cn.json、en_us.json，以及docs/knowledge/inspiration.md。
验证：Python解析两份JSON并检查目标键值；git diff --check。纯翻译文案调整，本轮不重跑编译、GameTest或截图。
