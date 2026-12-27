# Windows 开发客户端加载世界时的本机连接错误

作者 Codex

## 现象与处理

21:19 和 21:22 两次客户端 Load world 崩溃都发生在 ServerConnectionListener.startMemoryChannel。Netty 创建 Selector 时，JDK 17.0.12 的 UnixDomainSockets.connect0 抛出 Invalid argument: connect。首次崩溃发生在白桦站数据写入前。

build.gradle 的 minecraft.runs.client 在 Windows 下将 jdk.net.unixdomain.tmpdir 指向 buildDir。仅影响开发启动配置及其继承者。未修改玩家存档、系统临时目录或游戏逻辑。未变更玩家系统行为，docs/ 无需更新。

## 验证与剩余工作

同一 JDK 单独调用 Selector.open() 在默认临时目录复现，改为项目 build 目录成功。通过临时 Gradle 任务读取客户端属性，用该值重新调用成功。未启动游戏或打开玩家存档，实际进入世界尚待确认。
