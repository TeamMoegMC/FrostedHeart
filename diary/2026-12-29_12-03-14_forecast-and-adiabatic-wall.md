# 测温提示、剧情按键与绝热测试墙
2026-12-29 12:03 UTC · OpenAI Codex

4A90 测温时暂停动作栏暴风雪提醒，早晚预报不变。214B 新增 frostedheart:adiabatic_wall，沿用满方块材料和逐面导热覆盖。同步 docs/climate/world-climate-and-temperature.md 和 heat-production-and-network.md。3FB2 整合包中英文剧情八处静态按键改为默认 J。

离线 build 和 validateThermalInvariants 通过（23 项）。中文开发客户端 QA3_1229 使用临时测试桥设定下一小时暴风雪，体温计和土壤温度计实测提示淡出后按住时无预警插入，松开恢复。temperature_probe 当前注册为普通 Item，未测该类。剧情 manual 对话显示 J。/give 获取并放置墙，满碰撞、通风和透气率为 0，热容 3900 J/K，与空气和石头六面均 0 W/K。未人工检查创造栏排序。正常退出。
