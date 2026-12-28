# 让 agent 操作游戏

- 状态：`Current`。
- 最后核验：2026-12-27，macOS。Windows 和 Linux 的路径已经写进脚本，还没有实测。
- 范围：用命令启动和操作两种测试客户端，也就是完整整合包和只有模组的开发客户端。
- 代码：`Scripts/pack_client.py`、`Scripts/agent_client.py`、`Scripts/pack_client.init.gradle`、`Scripts/dev_client_bridge.init.gradle`，`src/gametest/suites/tools/com/teammoeg/frostedheart/devtools/` 里的 `AgentClientBridge`、`AgentWorldTools`、`HeldKeys`、`RecipeDump`，以及 `src/gametest/agent-bridge/`。

## 用哪一种

| 要检查什么 | 用什么 |
|---|---|
| 配方、任务书、研究数据、文案，或模组在整合包里的表现 | 完整整合包 |
| 只涉及模组代码的界面和玩法 | [开发客户端](chorda-cui-tools.md#1-启动与第一条命令)，启动参数见那一页 |
| 不需要画面的规则 | [GameTest](../src/gametest/README.md) |

两种客户端用同一套命令。

## 完整整合包

需要 Java 17、Python 3.9 以上，以及一个在 Prism 里至少启动过一次的整合包实例。

```bash
python3 Scripts/pack_client.py start
python3 Scripts/agent_client.py --pack --brief "newworld my-test" "state"
python3 Scripts/pack_client.py stop
```

`start` 做四件事：把 Prism 实例复制到当前检出的 `run/pack`，编译当前检出的模组，换上去，启动游戏并等到它能应答。第一次要完整编译，约五六分钟，请把命令的等待时限设够；以后约一分钟。只改了整合包时加 `--no-build`，没有网络时加 `--offline`。模组加载失败时，它会报出原因并关掉游戏。

副本里的模组和实例完全一样，只是冰封之心换成刚编译的包，另外多一个命令接口小模组。Prism 实例只读不写。每个检出有自己的 `run/pack`，互不影响。

- **分支要对得上。** `master` 配整合包的 `1.20`，`research-261108` 配 `codex/research-261108`。脚本默认用实例当前的文件，包括没提交的改动，启动时会打印两边的分支。实例检出的是另一条分支时，加 `--pack 1.20` 这样的分支名，也可以给一个文件夹。
- **选哪个实例。** 默认用最近在 Prism 里启动过的整合包 git 检出。要换就加 `--instance <.minecraft 路径>`，或设环境变量 `TWR_INSTANCE`。
- **一次开一个。** 一个客户端占 6 到 7 GB 内存。`status` 会列出其他测试客户端。那些是别人开的，不要关。
- **存档。** 测试世界在 `run/pack/saves`。项目所有者想自己打开时，用新名字复制到 Prism 实例的 `saves`。
- **窗口。** 游戏静音，窗口在其他窗口后面打开，不抢键盘，也不会移动或抓走用户的鼠标。操作时不需要它在前台。
- **人和 agent 不抢输入。** agent 操作期间，窗口忽略真人的按键和鼠标，免得误碰毁掉测试，忽略了什么会记进日志。最后一条命令过去一分钟后，人可以接手：按 Esc 再回到游戏，鼠标就恢复正常。
- **启动时间。** 用户正在全屏玩别的游戏时，macOS 会给后台程序限速，启动可能从半分钟变成三分钟。这是正常的，等它就行。

### 改了文件以后

整合包的文件改在实例里，或改在 `--pack` 给的文件夹里，然后运行：

```bash
python3 Scripts/pack_client.py sync
```

它把改过的文件复制给正在运行的客户端，并让游戏马上读到：

| 改了什么 | `sync` 做什么 |
|---|---|
| `kubejs/assets` 的文案和贴图 | 重载资源，约 10 秒 |
| `kubejs/data`、`kubejs/server_scripts`、`config/fhresearches`、`config/fhscenario` | 重载数据，约 3 秒，并带回 KubeJS 脚本有没有报错，以及哪份研究定义被拒收（`refused:`）。有一份写错，整套新定义都不生效 |
| `config/ftbquests` | 重载任务书 |
| `kubejs/client_scripts`、`config/fhtips` | 重载客户端脚本或提示 |
| 启动脚本、其他配置 | 告诉你要重启：先 `stop`，再 `start --no-build` |

除了资源，其余几类要在世界里才能重载。不在世界里时，`sync` 会打印进世界后要补的命令。模组代码改了不用 `sync`，直接 `stop` 再 `start`。

## 常用命令

完整列表用 `python3 Scripts/agent_client.py --help` 看。一次可以给多条命令，某条失败就停下。`--brief` 每条命令只打印一行。

| 目的 | 命令 |
|---|---|
| 建世界、进世界 | `newworld <名字> [flat\|normal] [种子]`、`world <名字>`、`disconnect` |
| 看状态 | `state`、`screen`、`screenshot <名字> 1280`、`messages`（聊天栏的内容） |
| 看方块、物品、背包 | `nbt <x> <y> <z>`、`tooltip [物品]`、`command /data get entity @s Inventory` |
| 对准并右键 | `lookat <x> <y> <z>`，再 `key key.mouse.right` |
| 按住不放 | `hold key.forward 40` 走两秒，`hold key.mouse.left 60` 挖三秒，`hold key.keyboard.left.shift on` 一直按到 `off` |
| 操作界面 | `click <x> <y>`、`drag`、`scroll`、`type`，坐标从 `screen` 里取。格子的 `xy` 是左上角，直接点就能点中；带 `inventory` 的是自己的背包 |
| 布置场景 | `batch`，后面每行一条游戏指令，一次执行完 |
| 导出 | `dump recipes`、`dump items` |

`batch` 的写法：

```bash
python3 Scripts/agent_client.py --pack --brief "batch
fill -8 63 -8 8 63 8 minecraft:stone
setblock 0 64 3 create:creative_motor[facing=up]
give @s minecraft:charcoal 8"
```

回复里的 `failed` 列出没成功的行和原因。什么都没改变的指令也算没成功，例如把石头再填成石头。

新世界里有两样东西会挡路：

- 超平坦世界的出生点也会生成建筑。搭场地前先清出一块空地。
- 玩家第一次走动或与世界交互，约三秒后会弹出开场剧情，界面名是 `ChoiceScreen` 或 `ImageScreenDialog`。`master` 上，进新世界后先执行 `frostedheart scenario complete twr:00_prologue` 和 `frostedheart scenario complete twr:02_guide`，就不会弹。`research-261108` 上用 `newworld` 建的世界默认不播剧情，不用执行这两条。要在那里测剧情，先执行 `gamerule fhScenarioAutoStart true`，重新进入世界，再走动。

`dump recipes` 写出 KubeJS 和数据包改完以后真正生效的全部配方，用来核对一样东西能不能做出来。`ingredients` 是原料和数量，用 `|` 隔开的几样可以互相代替。`pattern` 是有序配方从上到下每一行怎么摆，空字符串是空格子；没有 `pattern` 的可以随便摆。`fields` 里有流体、概率、热量和加工时间。KubeJS 自动生成的编号（`kjs/`）每次加载都可能换给别的配方，对比两次导出时请按产物和原料比。不要用 `/kubejs export`，它一次开九千多个线程，会让客户端崩溃。

摆对了却不出产物，多半是还没研究，例如编号带 `research/` 的配方。用指令解锁：`research-261108` 上是 `knowledge grant result <成果编号>`，`master` 上是 `frostedheart research complete <研究名>`。

## 怎样测才可信

- 要验证的那一步用真实操作做：对准、右键、点界面、按键。材料、场地和前置研究可以用指令给。
- 汇报时分清三件事：真实操作过的、用指令代替的、没有测的。用指令摆好机器再测配方，不能写成“从头玩通了”。
- 用指令放的机器没有主人。需要研究权限的机器，先用 `nbt` 查一台自己放的方块，把同样的 `fhowner` 写进去。
- 截图能看出排版，读不出精确数值。数值用 `nbt`、`screen` 或 `tooltip` 取。

## 工作原理

命令接口是游戏里的一个监听器，只在 `-Dfrostedheart.agentBridge=true` 时启用。脚本把命令写进 `<游戏目录>/agent/inbox`，游戏在客户端线程上执行，再把 JSON 结果写进 `outbox`。鼠标和键盘命令直接调用原版处理输入的方法，所以模组收到的事件和真人操作相同。

开发客户端把这个监听器编进模组。完整整合包用正式的模组包，监听器单独打成 `frostedheart-agent-bridge.jar` 放在旁边，正式包一个字节也不改。两边是同一份源码。

`pack_client.py` 按 Prism 下载好的 Minecraft、Forge 和库文件拼出启动命令，以离线名 `Dev` 登录，不经过 Prism，也不读账号。

## 做不到的

- 不会自己寻路、找矿或战斗。走路和挖掘要一步一步给命令。
- 有些界面直接向系统询问鼠标键有没有按下，`hold` 对它们无效，例如用右键按住检视。检视改用 `hold key.frostedresearch.observe 60`。
- `batch`、`nbt`、`reload` 和 `dump recipes` 只能在单人世界里用。
- 完整整合包只支持单个客户端。多人测试用开发客户端，第二个客户端的启动参数目前只在 `research-261108` 上有。
