# Town System Documentation

Town management covers residents, housing, work, production, storage, nutrition, heating, daily settlement, citizen presence, and the Mayor's Seal.

| Document | Scope | Status |
|---|---|---|
| [labor-dispatch.md](labor-dispatch.md) | 居民岗位到 worker 池、机器等级分配、刷新与存档边界 | Partial |
| [town-model.md](town-model.md) | Mechanics, formulas, simulator, and balance evidence | Transitional |
| [hybrid-simulation-architecture.md](hybrid-simulation-architecture.md) | Citizen behavior, movement, rendering, synchronization, and persistence | Transitional |
| [town-cache-tick-performance.md](town-cache-tick-performance.md) | Main-server tick CPU/wall budget after section TTL caching | Current |
| [town-path-world-performance.md](town-path-world-performance.md) | Natural-world connectivity timing, section waits/repeated copies and blocked-entrance control | Current |
| [citizen-road-performance.md](citizen-road-performance.md) | Real managed-citizen road load, fixed-camera measurements, JFR and software-rendering limits | Current |
| [citizen-rendering-at-scale.md](citizen-rendering-at-scale.md) | Current 1,000-visible render pipeline, Flywheel instancing backend, validation contract, and remaining rollout path | Transitional |
| [implementation-reference.md](implementation-reference.md) | State ownership, lifecycle, extension points, and town-data synchronization | Partial |
| [persistence-and-runtime.md](persistence-and-runtime.md) | Team-owned checkpoints, migration, settlement completion and full-view recovery | Partial |
| [building-data.md](building-data.md) | Building ownership, partial recovery, core lifecycle and nonloading scans | Partial |
| [workshops.md](workshops.md) | 工坊基类、逐样板阈值、线程分配与合成工坊岗位 | Partial |
| [production-patterns.md](production-patterns.md) | 样板工作台、模拟输出、Tag 材料和记录类型扩展 | Partial |
| [p2p-logistics.md](p2p-logistics.md) | P2P terminals, pairing, capacity, buffers, filters, transfer, and lifecycle | Current |

Primary anchors: `TeamTownData`, `TeamTown`, `TownModelParameters`, `CitizenSim`, `FHConfig.SERVER.TOWN`.

Verify transitional claims against source. Inspect the companion repository when recipes, loot, datapacks, or pack configuration supply town inputs.

For state ownership and save/restart behavior, start with [persistence-and-runtime.md](persistence-and-runtime.md). [Building data](building-data.md) owns the implemented format, recovery and scan contracts. Source remains authoritative; working plans and historical investigations are not required to use these systems.

铁匠铺的熔炉/高炉容量与共享岗位规则见 [工坊机制](workshops.md#铁匠铺)。
