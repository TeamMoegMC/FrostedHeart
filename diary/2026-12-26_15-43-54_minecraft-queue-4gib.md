# 本机 Minecraft 测试队列内存门槛

- 时间 2026-12-26_15-43-54
- 作者 OpenAI Codex
- 状态 已完成

按用户要求将本机 mcqueue/mcq.py 和全局 AGENTS.md 的默认可用物理内存门槛从 6 GiB 调至 4 GiB。显式覆盖仍生效。已提交的申请沿用提交时的门槛。

隔离模拟 verify.py 已验证默认值下 3.99 GiB 等待、4 GiB 放行及队列回归。未启动游戏。游戏行为未变，无需更新 docs。
