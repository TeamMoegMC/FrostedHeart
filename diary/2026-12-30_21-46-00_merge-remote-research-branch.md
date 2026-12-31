# 合并远端研究分支：工作盆加热试验、测温设备拆分，JEI 配方版式接到新写法上

- 时间｜2026-12-30 21:46:00 −06:00
- 作者｜Claude（Claude Code）
- 状态｜完成
- 范围｜`research-261108` 本地 16 个提交与远端 4 个提交（7d1a65cd4、0490fa164、da6f6501d、a38114741）的合并

## 合进来的内容

工作盆的营火与烈焰人燃烧室试验、JEI 按研究进度显示加热条件、风机停转原因与破损裂纹、实验台先列出就绪的实验、铸铁装配台的台面拼接、气温计与六向温度传感器拆成两种方块。各自的日记随提交一起进来。

## 冲突怎么解决

- **JEI。** 远端改成在查询时过滤锁着的配方，不再逐条隐藏，也就删掉了按编号记下全部配方的索引。札记画配方版式要靠这个索引找到锁着的配方，所以留下它，改成第一次画版式时才建，JEI 重启时清掉（`JEICompat.layout`）。锁配方全部用远端的做法。
- **语言文件。** 两边的键都留下，试转风机的几句用本地改过的说法。
- **文档。** 两边的内容都写进去，核对日期分开注明。
- **触发的名字。** 远端新加的 `frostedresearch:basin_needs_heat` 没有名字，编辑模式里会显示编号，补成「从不够热的工作盆里取回原料」。

## 没有定下来的

旧研究 `heating_basin` 有两个新项目来接替：本地的「受热混合」和远端的「加热处理」。两个都在时，旧存档的进度哪边都不承接，所以整合包里只能留一个，见[两版接替](../docs/research/legacy-content-disposition.md#加热工作盆的两版接替)。这个仓库里两边的代码和测试都留着。整合包仓库还没有合并远端的 3 个提交。

## 验证

- **编译：** 主代码和测试代码都通过。
- **自动测试：** `frostedresearch_basin` 用远端的整合包数据，2 项通过。`frostedresearch_journal`、`frostedresearch_electron_content`、`frostedresearch_steam`、`frostedresearch_pump`、`frostedheart_temperature_sensor` 用本地的整合包数据，37 项通过。`frostedresearch_basin` 要读「加热处理」的定义，整合包合并之前用本地数据跑不过。
- **客户端里真的看过的，用完整整合包（本地数据）：**
  - 札记里齿轮、烈焰人燃烧室和还没学会的重型工程块三项设计都画出配方，没学会的那项在编辑模式里看。
  - 在 JEI 里查重型工程块：平时写「还没学会的配方」，开编辑模式给出配方，关掉恢复。
  - 新存档里查高耐火砖：没学会燃烧室时不写加热，开编辑模式写出加热。
- **没有看的：** 远端 4 个提交自己的内容（工作盆试验的现场操作、风机裂纹、温度传感器、装配台台面）没有在客户端里重看，以它们各自的日记为准。

## 文档

合并了 [workbench](../docs/knowledge/workbench.md)、[知识系统目录](../docs/knowledge/README.md)、[实验台](../docs/knowledge/experiment-table.md)、[蒸汽能量塔](../docs/knowledge/generator-t2.md)、[风力利用](../docs/knowledge/wind-utilize.md)、[研究集成](../docs/research/gameplay-and-integrations.md)、[旧研究衔接](../docs/research/legacy-content-disposition.md)，并在[受热混合](../docs/knowledge/heated-mixing.md)和[加热处理](../docs/knowledge/heating-basin.md)里互相注明。
