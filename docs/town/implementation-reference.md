# Town Implementation Reference

> Status: Partial
> Last verified: 2026-11-09 (39 unified Forge cases and real staffing/housing management client); 2026-11-07 (three real rendered building GUIs and sparse wire fields); 2026-10-23 (independent-process restart read)
> Verification limit: The later 2026-11-09 editor-reply changes have source review only; the added `TownEditorClientChecks` have not been compiled or run.
> Scope: State ownership, daily lifecycle, building extension, transport reservations, and town-data synchronization
> Code anchors: `TeamTownData`, `TeamTown`, `ITownBuilding.CODEC`, `DataSyncCache`, `TownSync.ensureCurrent/requestFull`, `TownClientUpdates.pending`, `ObjectWriter.readWithType`, `TownTransportState`, `TownTransportSnapshot`, `TransportReservationModel`, `TransportEndpointKind`, `TransportAdmissionStatus`, `TownResourceUpdatePacket`, `WarehouseUpdatePacket`, `SimpleItemKey.writeTo/fromBuffer`, `WarehouseInterfaceBlockEntity`, `WarehouseInterfaceTransportView`

This document records invariants that are easy to violate when extending the town system. Source remains authoritative; gameplay formulas and simulator behavior belong in [town-model.md](town-model.md), while citizen presence and movement belong in [hybrid-simulation-architecture.md](hybrid-simulation-architecture.md).

## State And Entry Points

`TeamTownData` owns persistent town state through team `SpecialData`: buildings, residents, resources, history, plans, policies, transport state, and settlement-day state. `TeamTown` is the `ITown` facade used to mutate that state. Do not create a second persistent owner. `TownTransportState` belongs to the town and holds both endpoint reservations and the aggregate daily transport report; an individual `TransportStationBuilding` owns only its station report.

`TownBuildingStore` owns logical building records and exposes a read-only resolved map. Disk storage uses `BuildingRecordsCodec.DISK`; the management baseline uses `TeamTownData.MANAGEMENT_CODEC`, while known-building deltas retain `ITownBuilding.CODEC`. Physical cores use `TeamTown.onCorePlaced`, `ensureCoreBound`, and `onCoreRemoved`; getters do not create records. Removal must use the facade so assignments, recovery intent, plans, retained records, mine links and derived capacity are cleaned together. See [building-data.md](building-data.md) for the format and lifecycle contract.

Open a transaction with `TeamTownResourceHolder.openTransaction()`, check the amounts returned by `insert`, `extract` or `extractLevels`, and commit only when the caller accepts the result.

The current file layout, server binding, migration, automatic scheduling and synchronization recovery are owned by [persistence-and-runtime.md](persistence-and-runtime.md).

## Warehouse Item Synchronization

[`WarehouseMenu.detectAndSendChanges`](../../src/main/java/com/teammoeg/frostedheart/content/town/buildings/warehouse/WarehouseMenu.java) sends full and incremental inventory views through [`WarehouseUpdatePacket`](../../src/main/java/com/teammoeg/frostedheart/content/town/network/WarehouseUpdatePacket.java). The payload is a boolean incremental flag, a VarInt entry count, and one `SimpleItemKey` followed by a VarLong quantity for each entry. An incremental quantity of zero removes that item from the client view.

[`SimpleItemKey.writeTo/fromBuffer`](../../src/main/java/com/teammoeg/frostedheart/content/town/buildings/warehouse/SimpleItemKey.java) use the matching Forge `writeRegistryId` / `readRegistryId` methods, followed by nullable NBT. The registry prefix is the UTF-8 resource location `minecraft:item`, then the item's numeric registry ID. Reading only an ID with `readRegistryIdUnsafe` would leave that prefix in the NBT stream: its characters `i` and `n` become the false length `0x696E = 26990`, causing the reported `EOFException`. The 2026-11-05 correction changes the reader to match the existing writer; the transmitted fields and town persistence formats stay compatible.

[`WarehouseNetworkGameTests`](../../src/gametest/java/com/teammoeg/frostedheart/content/town/WarehouseNetworkGameTests.java), namespace `frostedheart_warehouse_network`, checks plain and modded item keys, nested NBT, quantities beyond the int range, and full/incremental packets with multiple entries. Warehouse-core removal and stale-menu access continue to follow the [building lifecycle contract](building-data.md).

## Daily Lifecycle

`TownSettlement.advanceOneDay` is the settlement boundary; `TeamTownData.tickMorning` is its manual-call entry.

The boundary requires the current registered holder, the current `TOWN_DATA` instance, and its actual `TeamTownData.executionLevel`. A retired instance or a different world returns `SKIPPED` before world reads or economic changes; active reentry returns `IN_PROGRESS`. The debug refugee entry follows the same context rule. Both `/town tick` and `/town spawn_refugees` select the town's execution level.

The settlement order is behavior:

1. Validate buildings and occupied-area overlap.
2. Activate pending policy, apply daily nutrition loss, allocate housing, and assign work.
3. Update refugees, mine links, and terrain resources.
4. Run production buildings, hand research-institute labor to the knowledge system (`TownResearchSettlement`), then centralized ration allocation and priority-ordered house menus through `TownHousingMealService`.
5. Apply aging, recovery, resident exit, resource recovery, history, and signal events.

Changing this order changes gameplay contracts and requires updates to tests, [town-model.md](town-model.md), and the development diary.

Inside `TeamTownData#buildingsWork`, service reconstruction has a stricter nested order:

1. `TeamTownResourceHolder#resetAllServices` clears all service resources, including `MAX_CAPACITY` and `TRANSPORT_CAPACITY`.
2. `TeamTownData#reloadMaxCapacity` rebuilds warehouse capacity.
3. Every non-house building whose `shouldRunDailySettlement()` is true executes once in descending work-priority order, with x/y/z coordinate order breaking ties. A workable `TransportStationBuilding` adds its deterministic output through `TeamTownResourceHolder.insert`; it never writes the holder directly.
4. `TeamTownData#finishDailyTransportSettlement` snapshots town total transport capacity and the reservation map's current nominal reserved capacity into `TownTransportState.DailyReport`.

`RESEARCH_LABOR` is the leveled daily service of research institutes (level = researcher education 0–5); `resetAllServices` clears every level. Right after `buildingsWork`, `TownResearchSettlement.settle` reads the levels into a `ResearchLaborPool`, lets `KnowledgeService.workLabor` assign it to labor requirements (drawing daily items through `TownResearchSupplies`), rolls the day's association for the idle labor, and records the team's `LaborReport` in knowledge state. A morning with no labor at all only replaces a report that still shows labor with an empty one (`retireReport`), once. It writes no town state of its own and logs, rather than propagates, knowledge-side failures. Institutes also register the `KnowledgeCapacity` provider in common setup; see [town-model.md §24](town-model.md).

`TRANSPORT_CAPACITY` is a daily service, not a consumable stock. It does not use warehouse capacity, does not carry into the next settlement, and consumers reserve capacity instead of applying a resource `COST` action.

Transport operations remain available through `TeamTown`; their implementation now lives in the package-private `TownTransportService`. Keeping that helper beside `TeamTownData` lets it maintain the existing state through package access without exposing setters as a new public API.

History and town age are prepared before their common commit. Automatic completion joins that commit; post-commit notification failures request rebinding without replaying production.

## Transport Reservations

Companion-pack acquisition (source verified 2026-10-18): TWR `kubejs/server_scripts/src/recipes/shaped/new.js` crafts one `frostedheart:transport_station` with pattern `BAB / ACA / BAB`, where `A = #minecraft:planks`, `B = minecraft:stone_bricks`, and `C = minecraft:minecart`. The recipe belongs to TWR rather than FH's standalone data. After construction and staffing, the station provides `TRANSPORT_CAPACITY` through daily settlement as described above.

`TransportEndpointId.endpointPos` is the physical consumer position. For a warehouse interface this is the interface block's `GlobalPos` and the only positional identity in its reservation. Interfaces are town-owned devices and do not select or persist one supplying warehouse core.

All warehouse-interface player setting changes go through `TeamTown#registerOrUpdateTransportEndpoint` or `#unregisterTransportEndpoint`. `TransportEndpointRequest` contains only endpoint identity, kind, and the proposed integer rate; the server derives the distance metric from the applied town topology. `TransportReservation.rateItemsPerSecond` is the one accepted setting, while effective rate is derived at runtime from the town scale and is not persisted as a second setting. A rejected change to an existing endpoint returns `TransportReservationDecision.INSUFFICIENT_CAPACITY` while leaving the reservation and transport dirty state unchanged. A rejected new warehouse interface records `rateItemsPerSecond = 0`, `reservedTransportCapacity = 0`, and `TransportAdmissionStatus.DISABLED`.

`WarehouseTopologySnapshot` is transient server state owned by `TeamTownData`. It contains the authoritative town dimension and a stable core-position-sorted list of `WarehouseTopologyEntry(corePos, capacityWeight)` for workable warehouses with finite positive capacity. Building add/remove and relevant setters mark the topology dirty. `TeamTownData#refreshWarehouseTopologyIfDirty` rebuilds it once, compares the complete snapshot, atomically replaces every warehouse-interface reservation, marks transport dirty at most once, and then notifies loaded `WarehouseTopologyListener`s. A clean prepare does not rebuild the list or iterate endpoints.

For endpoint `e`, `TransportReservationModel#warehouseWeightedDistance` computes `sum(W_i * Manhattan(e, i)) / sum(W_i)`. The implementation normalizes weights by their maximum before summation. `warehouseDistanceFactor` returns `1 + warehouseDistanceCostPerBlock * distance`, with a default cost of `0.05` per block; reserved capacity is rate times this factor. Missing/empty topology, dimension mismatch, or invalid numeric output yields `TransportAdmissionStatus.UNAVAILABLE`, preserves the setting rate, and sets both derived metric and capacity to zero. A later factual topology refresh restores `ACTIVE` or zero-rate `DISABLED` without admission rejection.

P2P bindings use a separate authority path: `TeamTown#bindOrRebindP2PTerminals`, `#setP2PTransportRate`, `#setP2PEndpointRedstonePowered`, and `#unbindP2PConnection`. `P2PBindingState` owns stable directed connections and indexes; the block entity never writes the reservation map or derives authoritative distance. A candidate rebind computes every added and removed reservation before committing binding state and `TownTransportState` together. Load recovery re-derives direct Manhattan distance from both stored `GlobalPos` facts. The warehouse registration and metric-refresh paths continue to reject `P2P_DIRECT_LINK`. See [p2p-logistics.md](p2p-logistics.md) for device behavior, formulas, redstone, transfer, and lifecycle guarantees.

`TownTransportState` keeps the aggregate reserved capacity as a derived O(1) cache and remembers the `TransportConsumerParameters` snapshot used to calculate every reservation. Repeated interface/menu/status reads with unchanged parameters do not rescan or reconstruct the reservation map. A parameter change performs one full recalculation; endpoint replace/remove paths update the aggregate incrementally. Neither cache is an additional persisted authority: persisted reservations still omit `reservedTransportCapacity`, and the first read after load rebuilds it from the current parameters.

`TownWarehouseDeviceAccess` is the shared authority boundary for warehouse interfaces and level emitters. First valid interaction claims an unowned device for the player's team. Every menu command rechecks the current menu instance, live block entity identity, eight-block range, owner team, town dimension, and device dimension. `TeamTownProvider` is persisted on the device; no warehouse position is stored. Both devices may be placed anywhere in the authoritative town dimension and are no longer discovered by `WarehouseBlockScanner`.

`WarehouseInterfaceBlockEntity` creates or verifies its town reservation on claim, load, and before balancing. New claims use the configured default `20 items/s`. Breaking or replacing the interface unregisters its endpoint; ordinary chunk unload preserves the reservation and resets only loaded runtime state. Warehouse removal changes topology but never unregisters a device.

`WarehouseLevelEmitterBlockEntity` is not a transport endpoint and consumes no transport capacity. While loaded and its town has usable warehouse topology, it owns one exact-item `TownResourceWatcher`; filter changes reset and recreate that watcher. It compares the watched long stock against a normalized threshold (`>= 1`) in the selected `WarehouseRedstoneMode`, emits either `0` or `15`, and notifies neighbors only when the output bit changes. Stock-only changes still persist/synchronize state but do not cause neighbor-update storms. Unavailable topology immediately resets the watcher and output; recovery recreates it and refreshes current stock. Menu display saturates long stock at `Integer.MAX_VALUE` instead of overflowing.

`TransportTransferBudget` is a runtime-only state machine shared by warehouse interfaces and P2P senders. The configured rate sets the base attempt interval: `1..32 items/s` → 20 ticks, `33..64` → 10, `65..128` → 5, `129..640` → 2, and `641..1280` → 1. The first attempt after initialization or reset also waits for that base interval. The effective town-scaled rate only generates fractional tokens, capped at one second of effective capacity (at most 64 items). A real zero-move attempt doubles the current interval up to 80 ticks; a move of at least one item halves it back toward base. The first success after backoff clears remaining tokens. `pause` clears offline allowance while preserving the schedule; `defer` additionally schedules the next probe at the current interval and is used when a P2P receiver is not loaded. No scheduling state is persisted. Each warehouse interface and each P2P sender owns one budget instance. `WarehouseInterfaceTransfer` applies the returned budget to exports before restocking, caps every `ItemStackAction`, and deducts only the action result's actual item count.

## Adding A Building

1. Implement the logical `<Name>Building`, normally from `AbstractTownBuilding` or `AbstractTownResidentWorkBuilding`.
2. Define its `Codec` and register a stable key in `ITownBuilding.CODEC`.
3. Implement the block and `AbstractTownBuildingBlockEntity`; add a scanner only when the structure requires one.
4. Register the block, block entity, tags, and optional menu and screen through `FHBlocks`, `FHBlockEntityTypes`, `FHRegistrateTags`, `FHMenuTypes`, and `FHScreens` as applicable.
5. Route resource changes through actions and lifecycle removal through `TeamTown.removeTownBlock`.
6. Test codec round trips, registration/removal cleanup, work eligibility, resource capacity, and client synchronization affected by the building.

`isBuildingWorkable()` requires initialization, a valid structure, and no occupied-area overlap. Residential buildings use centralized housing and meal settlement; they are not ordinary work buildings.

## Synchronization Invariants

`ObservableTownMap`, object change listeners, and resource listeners feed independent persistence versions and the network change collection in `TeamTownData.DataSyncCache`. Server `tick()` prepares dirty warehouse topology before draining transport state, then flushes dirty keys through `TownBuildingUpdatePacket`, `TownResidentUpdatePacket`, and `TownResourceUpdatePacket`. Full `TeamTownDataS2CPacket` synchronization uses explicit PENDING/PRESENT/ABSENT states through TownSync; a connection needs a complete baseline before receiving management deltas.

Building registration changes also synchronize the final authoritative staffing and housing plans, after the building records they reference. Only changed plans are sent; ordinary building updates retain authored order and guarantees without resending plans. Do not derive a missing staffing target from a newly received roster: the current employee count can already exceed a zero guarantee. The owning contract and recovery behavior are documented in [management views](persistence-and-runtime.md#管理视图).

Building menus and the Mayor's Seal call `TownSync.ensureCurrent` to reuse a ready baseline. `requestFull` coalesces pending work until the server boundary; ordinary record changes no longer invalidate every player's baseline. `TownClientUpdates.currentTown` retains the current display during a same-holder refresh while `canApply`/`apply` suspend deltas until the new complete view installs. Ownership changes, confirmed absence and logout clear that display. Full-request reasons and the exceptional metadata path are documented in [the current synchronization contract](persistence-and-runtime.md#管理视图).

`ObjectWriter.readWithType` preserves Java `null` in sparse compressed-map lists. Replacing those absent slots with a sentinel object makes strict optional building fields fail during real wire decoding, even when direct Codec or server-only checks succeed. The wire regression exercises all seven building types through the actual writer and reader; the rendered-client run additionally exercises packet handlers and GUI continuity.

The station report is persisted and incrementally synchronized as part of its building object. The town state is persisted in `TeamTownData.transportState`. Both `TownResourceUpdatePacket` and `TeamTownDataS2CPacket` carry an immutable `TownTransportSnapshot` containing the daily report, stable reservation list, current total capacity, server-derived reservation capacities, effective warehouse count, and server `warehouseDistanceCostPerBlock`. Incremental application updates the resource holder and snapshot before firing one resource callback. Full sync decodes the persistent town data, applies the accompanying snapshot, replaces the client instance, and then fires one existing full-sync callback batch. This is required because `TransportReservation.CODEC` intentionally omits derived capacity while `TransportReservation.SNAPSHOT_CODEC` includes it. Snapshot decoding limits the reservation count and rejects invalid numeric fields.

The warehouse interface menu uses `WarehouseInterfaceTransportView.CODEC` through a custom `CDataSlot`; the view includes the server's current `maximumRateItemsPerSecond` and derived distance factor so client validation and display do not assume local server config. The client sends only one proposed integer setting. Typed values above the synchronized maximum are rejected locally, and scrolling the rate field submits a clamped adjustment with `1/8/16/64` steps for none/Shift/Ctrl/Shift+Ctrl. `WarehouseInterfaceBlockEntity#setTransportRate` reuses `TownWarehouseDeviceAccess` and does not trust client distance, effective rate, or capacity values. Rejected increases reset the unfocused input to the accepted server value and expose only transient command feedback. A newly claimed interface that cannot reserve its default rate remains owned at rate zero and notifies only the interacting player; load and background checks do not broadcast this failure.

New or changed building and resident setters must return when the value is unchanged, then call `fireChange()` after a real change. Some legacy setters do not yet apply that guard. Resource updates receive additional value-level deduplication; buildings and residents do not.

Client building screens resolve the synchronized snapshot through `AbstractTownBuildingBlockEntity.getTown()` and `CClientTeamDataManager`. They must not use server-only `CTeamDataManager`. Data panels should read current values through suppliers during rendering; data-change callbacks must not rebuild the content layer and discard scroll or selection state.

The Mayor's Seal `TownVirtualResourcesTab` lists every `VirtualResourceType` and keeps specialized presentation in
`TownVirtualResourcesPanel`. Warehouse capacity reads `MAX_CAPACITY`, `TeamTownResourceHolder#getOccupiedCapacity`, and
their difference. The transport page derives its live aggregate and stable endpoint rows from the synchronized
`TownTransportSnapshot`: the endpoint key is labeled as the interface position and no individual warehouse core is shown. Live summary appears first and `DailyReport` follows in
a latest-morning settlement section. Device details are last and default to collapsed; the clickable
`TownInfoPanel.Row` control toggles only `TownVirtualResourcesPanel.TransportDetailsState`, so supplier-driven snapshot
refreshes do not rebuild the panel or reset its scroll. Expanded rows show the accepted setting, effective rate, capacity-weighted
average distance, reserved capacity, derived throttled/admission state, and the server-authoritative distance factor. Unavailable
rows show no distance or factor; raw `scaleMetric` is not exposed as a debug label.
`TownManagerClientHelper#openTransportCapacity` opens this page directly for notification actions.

`WarehouseInterfaceBlock.TRANSPORT_STATE` is a four-value visual property: `active`, `disabled`, `shortage`, and
`unavailable`. An active reservation throttled by a town-wide shortfall uses the shortage model. Admission rejection is a
transient command result: an existing endpoint keeps its prior visual state, while a rejected new endpoint is disabled.
Unowned interfaces and interfaces whose town topology is unavailable share the unavailable model because their detailed reason remains in the menu.
`WarehouseInterfaceBlockEntity#updateTransportBlockState` recomputes the derived state on the server but calls
`Level#setBlock` with `Block.UPDATE_CLIENTS` only after a net property change, so it does not create neighbor-update or
per-tick BlockState write storms.

Every town building core carries `AbstractTownBuildingBlock.STATUS` (`stopped`, `limited`, `running`), the same stamp as
the header of the building's board, so its model tells players how the building is doing before they open it.
`AbstractTownBuildingBlockEntity#refreshStatus` asks `boardStatus`, which the house, warehouse, mine, mine base, hunting
base, transport station and research institute implement by calling their own `*ViewPresenter.present(...)` on the server
with the inputs their screens pass: residents filtered by house or work position as the menus filter them, and for the
warehouse the food reserve from `TownOperationalStatusProvider#foodReserveDays`. The labor dispatch, which has no board, is
stopped while unworkable or while nobody on its roster can work, and limited while slots are empty or someone cannot work.
The status is refreshed after every structure refresh and at most every 40 ticks from the scheduler queue; a failing
presenter is logged once and leaves the state alone; the write uses `Block.UPDATE_CLIENTS` only on a net change. The models
switch a red/amber/green status beacon and their props (an empty, low or heaped ore cart, a bare or stocked shelf, and so
on); the house, hunting base and research institute also switch on `lit`, which their heat endpoints already set: warm
glows ember-red, cold is rimed with frost. Cores now face the placing player horizontally; `facing=up/down` from older saves
read as south. `WarehouseLevelEmitterBlock.POWERED` mirrors the emitter's output for its lamp only (the signal still comes
from the block entity), and the P2P terminals are full-cube shapes. Art, models and blockstates are generated by
`Scripts/block_art/`.

Morning transport shortage feedback is server-owned. `TeamTownData#finishDailyTransportSettlement` evaluates
`TransportReservationModel#meaningfullyGreater(reserved, total)` once for the next town settlement day and queues no
recovery notice. `TownTransportShortageNotificationPacket` is a bounded S2C-only numeric notice containing validated total,
reserved, shortfall, and effective scale values; it never carries arbitrary display text. The shared `sendToOnline` path
delivers it to current team members, and the localized Tip click action only opens the Mayor's Seal transport page.


## Building Extension

A building type declares a typed `MAP_CODEC` and its `CODEC`, registers its stable storage identity in `TownBuildingTypes`, and supplies the known-building wire dispatch in `ITownBuilding.CODEC`. Keep the fixed legacy integer mapping unchanged. New nested payload formats require a higher record version; top-level owned keys come from the MapCodec.

Expose rosters and links as read-only collections. Use value comparisons in setters, `replaceResidents` / `replaceLinkedMines` for final collections, and `updateBatch` for related field commits. Report named `TownBuildingChangeEvent.ChangeKind` values: `DATA`, `STRUCTURE`, `AVAILABILITY`, or `REGISTRATION`. Temperature and reports must not invalidate warehouse topology. Compute scan inputs before applying fields and leave the previous snapshot intact when terrain is unavailable.

Actual resident assignments stay in `housePos` / `workPos`; unavailable building references belong to `PendingAssignments`. Management export is a read path and must not call allocation or daily settlement. Full and incremental views prepare room overlap before warehouse and transport data.

## Investigation Anchors

| Concern | Start at |
|---|---|
| Persistent state and settlement | `TeamTownData`, `TeamTown` |
| Buildings and codecs | `TownBuildingStore`, `BuildingRecordsCodec`, `TownBuildingTypes`, `AbstractTownBuildingBlockEntity` |
| Residents and nutrition | `resident/Resident`, `resident/ResidentNutrition` |
| Resources and storage | `resource/TeamTownResourceHolder`, `resource/action`, `buildings/warehouse` |
| Citizen presence | `citizen/sim`, `citizen/sync`, `citizen/client` |
| Operational history | `observation`, `TownHistoryEntry` |
| Network packets | `network`, `FHNetwork` |

### Demand priorities

The Mayor’s Seal supplies tab holds stock limits and demand priorities. Food and fuel each keep a draft while the screen is open. The list and catalog scroll independently. Click a candidate to append it or drop it between rows. The catalog uses resident food levels and the coal tag, including items with no stock. The food column shows units per default item.

Apply sends the selected category through `TownDemandPacket`. The server checks the item tags and duplicates, then echoes the rule to the team. Automatic selection removes the override. A custom order is an exclusive list of at most 4096 item IDs. Only Disable submits an empty list. Reset selects automatic mode and requires Apply.

The top row switches between stock limits and priorities. The priorities page groups category icons and consumption radio controls on a separate strip. Below 310 GUI units, hover a category icon for its name.
