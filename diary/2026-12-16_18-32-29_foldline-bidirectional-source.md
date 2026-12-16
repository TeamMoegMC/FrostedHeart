# 双向射线源与居中的蒸汽管

- 时间｜2026-12-16 18:32:29 +08:00
- 作者｜OpenAI Codex
- 范围｜FrostedHeart 转镜子题库、判定、绘图台和双语说明

## 改动

`FoldlineGame.Source` 支持从同一个格子沿相反方向发射。二级塔图纸用一个双头箭头表示塔芯，移除两组字母、分路计数和单独选线。两臂移到格心，绘制与受热判定使用相同的管段格子。普通图纸保留字母入口、出口与单线查看。更新[编写指南](../docs/knowledge/authoring-guide.md)及[蒸汽能量塔](../docs/knowledge/generator-t2.md)。

## 验证

对照上一版本，6,561 种镜片布局的受热管段逐一相同。四面镜子以内可照满六段的布局仍有 6 种。三项 Forge GameTest 通过，含 3,072 个普通图纸种子、双向源和绘图台续画。日志见 `build/tower-foldline-review/bidirectional.log`。

在独立整合包客户端的新世界中核对底稿、转镜、6/6 续画、定稿权限和普通图纸。截图见同目录的 `dual.png`、`dual-resumed.png`、`dual-classic.png`。测试工具给出开题前置、实验记录和拼图胜局。未进入玩家存档。
