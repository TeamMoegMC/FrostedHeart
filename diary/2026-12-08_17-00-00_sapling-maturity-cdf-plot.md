# 树苗线性 hazard 累计成熟概率图

- 作者：Codex
- 日期：2026-12-08
- 输出：docs/climate/validation/sapling-linear-maturity-cdf.png（2100×1490），包含归一化进度和实际有效生长刻数两幅阶梯图，四档速度各一条。
- 复现：python3 Scripts/plot_sapling_maturity_cdf.py；直接提取当前生产 Java 方法计算离散累计概率，以系统 librsvg/Cairo 渲染，不需要下载 Python 包。
- 口径：仅概率成熟判定，不含产量、气候或空间限制额外等待。高级与终极在进度轴重合。
- 验证：四档累计概率单调、总概率及归一化期望 1 检查通过；PNG 尺寸和 CRC 检查通过，已目视确认中文、图例与坐标显示。未改动游戏逻辑，现有系统说明无需修改。
