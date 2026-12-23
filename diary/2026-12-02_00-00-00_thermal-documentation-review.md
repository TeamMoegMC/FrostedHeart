# 热模拟文档源码复核

- Author: OpenAI Codex
- Time: 2026-12-02（日期级记录）
- Status: 完成静态核对
- Scope: 气候文档入口、固定温场合同、配置与发布锚点。

修正配置键与 Java 字段混淆，补源码默认值、范围和重启要求；替换已移除的区域发布方法及测试源集类锚点。固定入口、v7 格式、驻留阈值仍相符，保留原描述。历史测量不代表本次运行，未改测试成绩。其余气候玩法文档未作全面逐项复验，不提升其状态。

验证：读取当前 createWorker、publishFixed、FORMAT_VERSION、ThermalRetentionPolicy 和 FHConfig 定义；git diff --check。未运行构建、GameTest 或性能测试。diary/README.md 不存在，参照最近热模拟日记格式。未修改源码、配置或 design/；已有非本任务改动保持原样。

剩余：历史接入文档仍为 Transitional，其他段落按各自核验日期使用。
