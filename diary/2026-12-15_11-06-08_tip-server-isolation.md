# Tip 双端隔离

- 新增 chorda.text.ClickAction 承载点击数据及原有 Codec，客户端 ClickActions 保留执行与编辑器。
- ServerTipHelper 接管 JSON、NBT 解析和随机 ID。服务端命令和请求包不再加载 TipHelper，指定 ID 复制仅在客户端检查 TipManager。修正请求包未写入 NBT。
- 离线 compileJava 及专用服 runGameTestServer 均退出 0。临时 TipProbe 验证点击动作解析、两种复制、错误回退、默认动作和双向包缓冲区往返，1/1 通过。日志在 build/tip-test.log。未测客户端界面。
- 文档未涉及此内部接口，提示数据格式不变。
