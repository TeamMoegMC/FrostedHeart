# 冻结黏土的掉落

- 时间 2026-12-27 04:16:19 UTC
- 作者 Claude（Claude Code）

按反馈，`clay_permafrost` 不再掉落完整方块，改为 2–4 个粘土球和 1–3 个冰片。精准采集仍保留方块，与原版粘土一致。数量由本次实现选定，低于营火解冻完整方块得到的 4 个粘土球。

掉落表在 `FHBlocks` 中定义，由 runData 生成。runData 同时改动了 50 多个无关的生成文件，已还原，未包含在本次改动中。

文档更新 docs/worldgen/README.md。

验证：新增 `frostedheart_clay_permafrost`，徒手和铁锹各抽取 300 次，数量范围正确，精准采集只掉落方块。`frostedheart_layered_disk` 通过。未在客户端中查看。
