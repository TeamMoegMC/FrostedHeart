# Frosted Heart System Documentation

This directory explains implemented, player-facing game systems. Source, configuration, datapacks, and companion-pack data remain authoritative.

| System                        | Start here                                               | Status       |
|-------------------------------|----------------------------------------------------------|--------------|
| Town management               | [town/README.md](town/README.md)                         | Transitional |
| Curiosity encounter           | [boss/README.md](boss/README.md)                         | Transitional |
| Nutrition                     | [nutrition/README.md](nutrition/README.md)               | Current      |
| 铸铁装配台                     | [hand-assembly.md](hand-assembly.md)                   | Current      |
| Frosted Research              | [research/README.md](research/README.md)                 | Current      |
| Knowledge and staged research | [knowledge/README.md](knowledge/README.md)               | Current      |
| Climate and temperature       | [climate/README.md](climate/README.md)                   | Transitional      |
| Space station                 | [space/README.md](space/README.md)                       | Current      |
| Natural deposit generation    | [world-generation.md](world-generation.md)              | Current      |
| Scenario 剧情系统           | [scenario/README.md](scenario/README.md)                 | Partial      |
| Scenario font rendering       | [scenario-font-rendering.md](scenario-font-rendering.md) | Current      |
| Ice cave world generation     | [worldgen/README.md](worldgen/README.md)                   | Partial      |
| S04 StrataDrill                | [stratadrill.md](stratadrill.md)                          | Partial      |
| Bolt-action rifle              | [firearm-greybox.md](firearm-greybox.md)                  | Partial      |

`Current` means verified against implementation. `Partial` omits known areas. `Transitional` mixes verified material with legacy, experimental, or proposed content. [`deprecated/`](deprecated/) is historical only.

As of 2026-10-19, JUnit source files and their Gradle dependency have been removed at the user's request. Earlier references to unit-test paths or historical pass counts do not describe a runnable suite. Current verification uses the real Forge GameTest server and, where applicable, client gameplay and separate-process restart checks.

Reusable tests and fixtures live in [src/gametest/](../src/gametest/README.md), including `ResearchGameTests`; ordinary production JARs exclude them. Generated run directories, logs and profiling recordings stay outside Git.

## Library Guides

- [Chorda UI (CUI) 指南](chorda-cui.md): element tree, lifecycle, layout, input, themes, screen adapters, widgets, content panels, pan/zoom viewport, and editors.
- [让 agent 操作游戏](agent-client.md)：用命令启动和操作完整整合包或开发客户端。
- [CUI 选择器与客户端调试工具](chorda-cui-tools.md)：启动、七条 CUI 命令、反射字段读写、动态子元素增删及完整示例。

Read the system README, then follow its document and code anchors. When behavior, formulas, persistence, networking, configuration, data formats, commands, or cross-system contracts change, update the owning document and record the impact in [`diary/`](../diary/).

Repository-wide authority and writing rules live in [`AGENTS.md`](../AGENTS.md). Creative intent is under read-only [`design/`](../design/); intended work belongs in [`plans/`](../plans/), and open ideas in [`discussion/`](../discussion/).
