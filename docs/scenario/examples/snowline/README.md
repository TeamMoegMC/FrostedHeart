# 雪线电台

适用于 FrostedHeart 的 feature/scenario-objectives 分支（9601849d9 或后续版本）。解压后把 config 合并到游戏实例或服务端根目录，确认存在 config/fhscenario/snowline.ks。进入测试存档执行 `/reload`，按 J 打开日志。无需安装额外数据包。

## 约一分钟走完

1. **风雪里的呼号**。等三秒，读完来电，翻页后右键方块回电。建议用空手右键普通石头。世界交互是通用事件，不限定某个设备。
2. **沿线巡查的解锁条件**。回电是必做项。等五秒、距离初始位置超过三格、交互一次，累计三选二。后面三项从定义开始检查时就累计，所以回电后可能立即解锁。
3. **沿线巡查的阶段条件**。等两秒是必做项。守听六秒、离开阶段起点超过五格、再次交互，累计三选二。最简单的做法是右键方块再等六秒。进入下一阶段后先停两秒观察提示变化，再从新起点走出八格。距离指直线距离。
4. **灯火回声**。交互或移动超过六格触发不同结局，同时满足时交互优先。全屏对白期间会冻结玩家，正常翻页读完即可结束。

## 改写入口

- `objectives/snowline/01_signal.json` 展示阶段跳转。对照 snowline.ks 的 *listen 和 *reply，查看局部变量如何传给 global。
- `02_patrol.json` 展示 visible_when、组合条件、阶段中途事件和提示更新。*walk 展示过程脚本。
- `03_light.json` 展示互斥分支和 priority。*stay 和 *go 分别写入结局变量。
- `player_triggers/snowline/contact.json` 是可复用条件。引用它只判断交互，脚本入口由阶段指定。

管理员可用 `/frostedheart scenario debug true` 开启调试，按 J 后点显示全部。直接完成会真实推进存档，建议按顺序测试。用 `/frostedheart scenario debug false` 关闭。重载不会清空已完成记录，体验另一结局可换测试存档。此包无需改动原任务系统。
