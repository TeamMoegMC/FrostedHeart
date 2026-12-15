# 编写一条 Scenario 剧情

将 [radio.json](examples/radio.json) 放到服务器的 `config/fhscenario/objectives/example/radio.json`，将 [radio.ks](examples/radio.ks) 放到 `config/fhscenario/radio.ks`。执行 `/reload`，在测试存档按 **O** 打开日志。约一秒后出现「雪中电台」，选中后可追踪。再过五秒阅读来电，翻页后等待两秒并交互一次，阅读回信后即可归档。日志最多同时追踪三条，HUD 显示当前待办。

客户端就绪后自动检查全部定义。入口是阶段表，登录不执行 init.ks。数据包也可使用 `data/example/scenario/objectives/radio.json`。同 ID 的脚本目录定义优先，直接放在 objectives 根目录的文件默认属于 frostedheart。示例没有随模组自动启用。

## 从条件进入脚本

- `visible_when` 首次满足后显示，省略即直接显示。可用 `{"type":"flag","name":"radio"}` 等待另一段脚本执行 `@flag name=radio`。
- `initial` 指向起始阶段。每阶段的 `triggers` 至少有一项，阶段内 id 唯一。写内联 `condition` 或用 `trigger` 引用已登记的资源 ID。条件组合见[使用指南](user-guide.md)。重载时保留阶段名、条目 ID 和累计条件顺序，以便沿用存档进度。
- 默认显示 name，可用 `visible: false` 隐藏分支。progress 支持 {seconds}、{ticks}、{distance} 以及组合条件的 {count}、{required}。
- 同时命中时按 priority 从大到小选一项，同分按书写顺序。执行 script 期间暂停本阶段计时和判断。可以省略 script 直接转移。多个定义各自推进，前台脚本排队执行。
- `mode` 默认 branch，省略 next 时完成。event 默认返回当前阶段，保留其余命中和进度。默认只处理一次，once 设为 false 可重复，持续成立的条件会再次触发。
- 变量默认属于当前定义，跨阶段保留。用 `global.lastFrequency` 访问此玩家的共享变量。脚本正常结束或执行 `@objectiveReturn` 时按 next 转移。

| next | 在脚本中覆盖 | 效果 |
|---|---|---|
| 阶段名 | `@objectiveGoto stage=reply` | 进入指定阶段 |
| $resume | `@objectiveResume` | 返回当前阶段 |
| $reset | `@objectiveReset` | 清空本阶段进度并重新计时 |
| $complete | `@objectiveComplete` | 完成 |
| $fail | `@objectiveFail` | 失败 |

旧的章节启动、脚本直接登记等待和手动启动任务指令已移除。将起始对白放在初始阶段的脚本中，将后续等待条件放入下一阶段的触发表。

## 日志提示和图标

按 O 查看已解锁的条目。左栏选中条目，右栏滚动查看提示、当前阶段和全部公开条件。点击右下方按钮追踪或取消追踪。已归档的记录可从右上角查看。

定义顶层的 `hint` 是初始提示。当前剧情的脚本用 `@objectiveHint text="前往营地寻找电台"` 替换提示，使用 `@objectiveHint text=""` 清空。修改只影响当前玩家的这一条剧情，跨阶段和重新登录后保留。

定义、触发条目和条件都可以填写物品 ID 作为 `icon`，例如 `minecraft:compass`。条目图标优先于条件图标，缺省时按条件类型选择。组合条件会逐层显示子项，可用 `display` 给子项自定义说明。外层条目使用 `name`。隐藏分支不会下发到客户端。
