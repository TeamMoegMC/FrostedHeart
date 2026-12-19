# 移植 Windows 开发客户端的 Selector 修复

- 时间 `2026-12-16 09:53:47 +08:00`
- 作者 OpenAI Codex，开发协作者
- 状态 已完成
- 范围 [`build.gradle`](../build.gradle) 的 `minecraft.runs.client`

## 完成与决定

- 将 `feature/scenario-objectives` 上 `3894a803f` 的 Gradle 改动移植到 `master`。Windows 开发客户端将 `jdk.net.unixdomain.tmpdir` 设为 `buildDir.absolutePath`，供 JDK 17 创建 Selector 时使用。
- 改动属于开发启动配置，玩家系统文档无需更新。

## 验证

- `git diff --check` 通过，`build.gradle` 与来源分支逐行一致。
- 使用 JDK 17.0.12 和 `-Djdk.net.unixdomain.tmpdir=<项目 build 目录>` 成功打开 Selector。
- 以同一目录作为 Gradle 进程的临时 socket 目录运行离线 `help`，通过临时 init script 断言 `runClient` 配置中的属性也指向该目录。

## 剩余验证

- 未启动游戏进入世界。
