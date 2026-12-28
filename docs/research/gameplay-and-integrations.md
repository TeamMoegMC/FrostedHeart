# Research Gameplay And Integrations

- Status: `Current`
- Last verified: `2026-12-28` (old archive closed to players, desk operations, dismantling, calculator; the rest as of 2026-12-26)
- Scope: Player entry points, what is left of the legacy progression, the knowledge experiment table, V2 result command/prototype shell, unified unlock enforcement, APIs, events, commands, and compatibility modules
- Code anchors: [`ResearchHooks`](../../src/main/java/com/teammoeg/frostedresearch/ResearchHooks.java), [`TechnologyAccessResolver`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/TechnologyAccessResolver.java), [`TeamResearchService`](../../src/main/java/com/teammoeg/frostedresearch/api/TeamResearchService.java), [`UpgradePrototypeItem`](../../src/main/java/com/teammoeg/frostedresearch/item/UpgradePrototypeItem.java), [`ResearchCommand`](../../src/main/java/com/teammoeg/frostedresearch/ResearchCommand.java), [`JEICompat`](../../src/main/java/com/teammoeg/frostedresearch/compat/JEICompat.java)

## Player-Facing Loop

Players research in the [knowledge system](../knowledge/README.md): they collect notes, get ideas, run studies and
apply results. Start with the [player guide](../knowledge/player-guide.md).

The old tech tree is closed to them. What is left of it:

- `config/fhresearches/*.json` and `TeamResearchData` stay, so old saves load and `LegacyResearchBridge` can carry their
  progress over. See [what became of each old study](legacy-content-disposition.md).
- Only creative players can open the old archive, with the button **Catalogue** in the journal header
  (`DrawDeskScreen.showCatalogue`). `/research` commands reach the same data.
- Old studies lock and unlock nothing. The numbers their `EffectStats` left on a team still count, see
  [stats](#stats-and-cross-system-variants).
- Items and experience of finished old studies that nobody had collected go to the first team member who logs in
  (`LegacyResearchBridge.handOverGifts`).
- There are no insight points to earn. Quests give experience instead, and old machinery is
  [taken apart](#taking-machinery-apart) for experience and hints. The stored numbers and `/research insight` remain.

Layout and navigation of the archive are described in [research-ui.md](research-ui.md).

## Drawing Desk Entry

The block ID is `frostedresearch:drawing_desk`; the menu ID is `frostedresearch:draw_desk`. `DrawingDeskBlock` is a two-block structure with its block entity on the main half.

A normal open requires:

- server-side main-hand interaction while not sneaking;
- either creative mode or local raw brightness of at least `8`;
- an uncancelled `DrawDeskOpenEvent`;
- for non-creative players, body temperature of at least `-1.0` as enforced by `ResearchCommonEvents#onDrawDeskOpen`;
- team ownership: the first open assigns the current Chorda team UUID, and later opens require the same team.

The owner is provided by the `IOwnerTile` mixin contract. `BlockEntityMixin_Research` writes a `fhowner` value into block-entity NBT, so ownership survives reload.

## Drawing Desk Inventory And Operations

`DrawDeskContainer` exposes three block-entity slots:

| Slot | Constant | Accepted content |
|---:|---|---|
| `0` | `EXAMINE_SLOT` | any item |
| `1` | `PAPER_SLOT` | an ingredient matching a `frostedresearch:paper` recipe |
| `2` | `INK_SLOT` | an `IPen` with usable durability |

The client sends `FHDrawingDeskOperationPacket` operations against the desk's `BlockPos`:

| `op` | Server action |
|---:|---|
| `0` | start a card game for the calculation this desk was opened for |
| `1` | flip/select one card position |
| `2` | try to combine two card positions |
| `4` | reset the current idea-link matching puzzle |
| `5` | select the final tile of the idea-link puzzle |
| `6` | combine two tiles of the idea-link puzzle |

`ClientResearchGame` performs interaction/display checks but does not authoritatively advance the game. `DrawingDeskTileEntity` owns game state, consumes paper/pen durability, checks matches, synchronizes its NBT, and records the calculation on success.

The packet endpoint treats its position and card coordinates as untrusted. Before executing an operation, `FHDrawingDeskOperationPacket#handle` requires the sender's current menu to be a `DrawDeskContainer` bound to that exact loaded tile, in the sender's server level, no farther than 8 blocks from the tile center, with an `IOwnerTile` owner equal to the sender's current Chorda team UUID. Operations `0` and `4` accept no card positions; operations `1` and `5` accept exactly one, and `2` and `6` exactly two; every supplied position must be inside the `9 x 9` board.

## Theory Card Game

The board serves the calculations of knowledge studies. The journal's research page sends `CALCULATE`, which stores a target on the desk: `calculation_run`, `calculation_requirement` and `calculation_numbers` in the block entity NBT, synchronized to clients. Without a target the desk has no game.

Starting a game (operation `0`) requires:

- a target whose requirement still needs a game (`KnowledgeService#calculationLevel`);
- one paper matched by a `ResearchPaperRecipe` whose tier meets `GenerateInfo.toolLevel(level)`;
- an `IPen` whose tier meets that same tool level and which can pay `5` durability/uses.

The desk consumes one paper and the initial pen cost, then creates a server-side `ResearchGame` using `GenerateInfo.all[level]`. Each successful combine attempt costs another `1` pen use. A win calls `KnowledgeService#recordCalculation`.

The target clears itself once the requirement is satisfied or its run is no longer open, and `STOP_CALCULATION` clears it explicitly. When the last game is won, the screen returns to the journal by itself and says 「算好了。」. While a target is set, the desk's top-left corner, `DeskProgressPanel`, shows the project the games count toward, the wins out of `count` and the number count, derived from the client knowledge snapshot; it rebuilds when the target or the snapshot serial changes.

Testing shortcut: a player with permission level `2` or higher (cheats allowed in singleplayer, or an operator) can click the final card at the board centre, `ResearchGame.FINAL_CARD` = `(4, 4)`, while a game is running. The client shows a hand cursor and a tooltip and sends the ordinary single-card operation `1`. `DrawingDeskTileEntity#tryCombine` checks the permission again and calls `ResearchGame#forceWin`, which clears the board and marks the game won without spending pen uses. The win is then credited exactly like a normal one.

The built-in recipe JSON shape is:

```json
{
  "type": "frostedresearch:paper",
  "item": { "item": "namespace:item" },
  "level": 0
}
```

The definition's `level` indexes `GenerateInfo.all` and counts the Roman numeral tiles. At level 4 the player pairs Ⅰ, Ⅱ, Ⅲ and Ⅳ with magnifiers in order. Paper recipe levels and pen tiers use their own scale. `GenerateInfo.toolLevel(level)` gives the minimum tier for both.

| Definition `level` (Roman numeral tiles) | Visible tiles, including centre | Minimum paper/pen tier |
|---:|---:|---:|
| 0 | 9 | 0 |
| 1 | 13 | 0 |
| 2 | 23 | 0 |
| 3 | 29 | 0 |
| 4 | 39 | 0 |
| 5 | 53 | 1 |
| 6 | 65 | 2 |
| 7 | 81 | 3 |

The first four boards grow from a 3×3 area through 5×3, 5×5 and 7×5 (randomly transposed). The number sequence, matching workload and available layout area increase with difficulty. Zero-number games still contain symbol pairs and the central final tile, which is not counted as an ordered number. Player-facing calculation text and the old clue editor show the actual number count.

When loading older saves, the desk translates the board's `lvl` and the target's `calculation_level` from historical IDs. New saves store `number_count` on the board and `calculation_numbers` on the target. Research history and saved stage progress read old `calculations` win lists with the same translation and write counts under `calculation_numbers`. The board's tile positions and next number are stored independently. Completed research and granted results keep their existing identifiers.

`ResearchGame.init` constructs a removal order, places it in reverse, and plays every pair plus the final centre click on a copy before accepting a random board. `initWithSolution` additionally returns that removal order for debug tooling without saving or synchronizing the solution; the existing `void init` entry remains compatible. Random placement tries at most 64 times, then constructs a solvable symmetric layout from opposite exposed corners; it does not return an empty game or retry forever. Both paths preserve the requested tile types and counts. This guarantees an initial solution; it does not guarantee that every arbitrary player choice leaves a solution.

While a knowledge calculation board is running, `DrawDeskLayer` shows **代做一局** beside the journal. [Personal energy and town work](player-energy.md#绘图台一键完成) depend on the number of Roman numerals. Starting the board still consumes paper and pen uses. `DeskCompletionTimer` survives card updates. Each successful `initGame` increments the live `calculation_round` sent to the client. A discarded round's personal countdown or delayed town request cannot complete its replacement. `DrawingDeskTileEntity.finishCalculation` handles manual and personal wins. `DeskAssignments` reserves the paid board during town work and credits one win through the same `KnowledgeService.recordCalculation` counter. Further rounds and required labor remain separate.

### Debug research

The mod includes the normally hidden `frostedresearch:matching_debug` idea, project and finding in `data/frostedresearch/frostedresearch/knowledge/`. Enable it with cheats/operator access:

```mcfunction
/knowledge grant idea frostedresearch:matching_debug
```

Open the drawing desk's journal, choose **Debug: matching puzzle difficulties** (Chinese: **调试：各难度连连看**), start the project and enter its stage tasks. Eight independent optional tasks cover 0 through 7 numbers, each accepting 16 wins. Choose any task's calculation action to use the ordinary desk and C2S path; a running game's reset button samples another board. Abandon and restart to clear task counts. Basic stone tablets and a charcoal pencil suffice for 0–4 numbers; higher difficulties retain their previous equipment needs. Avoid the operator centre-tile shortcut when checking normal play. The final finding has no production unlocks. The debug idea has no natural acquisition trigger or link recipe, so the project stays hidden until explicitly granted.

Run the `frostedresearch_matching` GameTests for seeded generation, legal completion, save restoration, forced fallback, difficulty ordering and the shipped debug definitions.

Idea links and knowledge calculations both open the original drawing-desk surface and its shared `MainGamePanel`, including the grid, statistics, order widgets, help and reset. The top-left corner shows the active idea while linking; Esc (after closing help) or the journal button cancels and returns to the previous journal view. Completion also returns there. `KnowledgeLinkSessions` owns that per-player transient board, and operations `4..6` act only on it. Its number count is the missing optional-knowledge count, capped at the supported seven numbers. It has no timer, paper/pen cost or research-calculation credit. The [knowledge workbench](../knowledge/workbench.md#桌面上的联络) owns its candidate selection, cancellation and settlement rules.

## Taking Machinery Apart

The upper holder (`EXAMINE_SLOT`) takes notes and items to inspect on the [copy desk](../knowledge/workbench.md). When the item in it matches a `frostedresearch:inspire` recipe, a second button **Take it apart** (「拆开看看」) appears beside the inspection. It sends the workbench action `TAKE_APART`, and `DrawingDeskTileEntity.takeApart`:

1. uses up one item;
2. gives the player `amount` experience points;
3. moves the team's next hint up one level, like pondering but without its daily limit and energy cost. When there is nothing left to hint at, the experience is all.

```json
{
  "type": "frostedresearch:inspire",
  "item": { "item": "namespace:item" },
  "amount": 50
}
```

`InspireRecipe.find(ItemStack)` is the one test for the button, the action and the tooltip line. The pack's list is `kubejs/server_scripts/src/recipes_types/frostedheart/inspire.js`: intelligence, broken electronics and robots, and the ferrocerium fire starter.

## Mechanical Calculator

`frostedresearch:mechanical_calculator` (`MechCalcTileEntity`) counts while Create turns it. Its recipe is public and nothing takes the count for now; studies are calculated by hand at the desk.

| Property | Source value/behavior |
|---|---|
| accepted absolute speed | `0 < speed <= 64` RPM as exposed by Create |
| one step | `20` counts per `6400` accumulated speed-ticks |
| full at | `100` counts, then it rests |
| stress impact while counting | `64` |

A right click clears the count. The goggle tooltip shows the count and says when the machine is full or turns too fast. It has no owner and gives no points.

## Knowledge Experiment Table

`frostedresearch:experiment_table` runs the `experiment` requirements of knowledge research projects ([schema](../knowledge/definitions.md), [screen](../knowledge/workbench.md#实验台)). It is separate from the legacy experiment points above and neither produces nor consumes them. The table records its team in `IOwnerTile` on first use, and only that team's members can open it. `ExperimentTableActionPacket` acts only when the sender's open menu is this table, the table is within 8 blocks, and the sender's team owns it.

[`ExperimentTableBlockEntity`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/experiment/ExperimentTableBlockEntity.java) holds three material slots, four extraction-only output slots and one target, a run UUID plus requirement id, set by `SELECT`. `START` checks every condition and then reserves space for the configured result and returned input stacks before taking all materials at once. A successful research credit releases the products saved for that batch. After that the table needs no player, only a loaded chunk. Every 20 ticks it reads `WorldTemperature` at the table, and every fifth check it rescans the room with a `ConfinedSpaceScanner` bounded at 4096 air blocks. A failing condition pauses the run and keeps its progress. `STOP`, selecting another experiment, or the run closing ends it without returning materials. When progress reaches the requirement's `duration`, the table calls `KnowledgeService#recordExperiment`, and a satisfied requirement clears the target. While idle with a target, every 20-tick check rebuilds the material and temperature lines without a room scan, synchronizes only when the report changed, and clears a target that is no longer needed. The target, progress and last report are saved and synchronized to clients; the slot contents go only into full saves.

## Unified Unlock Model

Execution consumes `TechnologyAccessProjection`, built only from knowledge results. The retired legacy tree's unlock
lists are still populated but no longer feed it (see [results and access](results-and-access.md#legacy-locks-retired)):

| Channel               | Managed by                                               | Valid team sources                           |
|-----------------------|----------------------------------------------------------|----------------------------------------------|
| recipe                | V2 Design targets and knowledge stage completion recipes | acquired Design or an open run's ready stage |
| multiblock formation  | V2 Construction targets                                  | acquired Construction                        |
| right-click block use | V2 Procedure targets                                     | acquired Procedure                           |

The access rule remains default-open: a target outside the knowledge managed universe is available, including every
target only a legacy effect declared. A managed target needs at least one source. JEI no longer hides legacy
`CATEGORY_UNLOCK_LIST` categories.

`AccessDecision` preserves current provenance. Sources identify topic, result type and result ID, or the temporary
research run and stage.

### Execution Ownership Contract

All current enforcement entry points resolve authority through one of two contexts:

- player paths use the real player's current Chorda team; a null player or `FakePlayer` fails closed for restricted content;
- machine paths use a persisted owner UUID; a null/unknown owner may execute unrestricted content but fails closed for research-restricted content.

This is an integration contract, not a global interception mechanism. Every recipe executor, formation path, or automation mod still needs an explicit call site.

### Enforcement Sites

| Resource | Enforcement path | Important boundary |
|---|---|---|
| block use | Forge `PlayerInteractEvent.RightClickBlock` via `ResearchHooks#canUseBlock` | restricts right-click interaction, not placement, breaking, capability access, or every automation path |
| vanilla crafting | `RecipeManager`/result-container mixins and crafting-player context; `CraftingMenuMixin_Research` names the player while the grid looks for its recipe | absent/fake player fails closed for locked recipes. When two recipes share one grid, the player is offered the one the team may use |
| campfire | player passed into the real campfire placement recipe path | follows the same player-team rule |
| Create mechanical crafting | `MechanicalCrafterBlockEntityMixin` scopes persisted owner around `tryToApplyRecipe`; recipe-grid and recipe `matches` read it | nested, exception-safe `ThreadLocal`; ownerless locked recipes fail closed |
| IE multiblocks | player formation event plus persisted owner UUID for machine/server checks | FakePlayer formation is rejected; ownerless locked targets fail closed |
| IE assembler | persisted pattern owner on server, client team only for preview | checks recipe unlock for the owning team |
| generator upgrade | generator state's persisted owner | client preview uses local team; server mutation uses owner and fails closed |
| JEI | `ResearchJeiBridge#sync` / `JEICompat#syncJEI` | presentation only: schedules visibility changes on the client main thread and matches runtime entries by stable recipe ID, including after grant/revoke |

The system is not a universal authorization layer. A new crafting machine, automated placer, alternate recipe executor, or direct capability path must opt into these contracts if research should restrict it. The outstanding third-party-machine audit is tracked in `plans/`; current code does not claim unknown paths are covered automatically.

## Stats And Cross-System Variants

`EffectStats` adds a number to `TeamResearchData.variants`, an arbitrary `CompoundTag`:

```text
delta = percent ? val / 100 : val
variants[vars] = existing + delta
```

The enum `ResearchVariant` documents common tokens but does not constrain `EffectStats.vars`:

| Token | Current consumers |
|---|---|
| `generator_effi` | generator fuel duration, through `KnowledgeModifiers`; the larger of this and the learned [improvements](../knowledge/tower-upgrades.md) counts |
| `generator_heat` | heat a tier two tower sends out, compared the same way |
| `overdrive_recover` | generator overdrive recovery, compared the same way; also the town operational status |
| `has_forecast` | no current consumer; forecast availability now comes from the `frostedheart:weather_forecast/days_1` Finding view |
| `vlg_relationship` | what refugees and villagers think of the team, through `KnowledgeModifiers`; the larger of this and the learned [relief supplies](../knowledge/refugees-and-stories.md) counts |
| `vlg_forgive` | how many killings they no longer hold against the player, compared the same way with the memorial and the changed face |
| `max_energy` | enum token present; no current repository consumer found |
| `max_energy_multiplier` | enum token present; no current repository consumer found |

Other systems may also read raw string keys. Because the NBT is mutable and untyped, a key's numeric type and additive semantics are part of the integration contract. Administrative reset reverses recorded `EffectStats` applications, including completed infinite iterations. Load replay does not add them again because the exact typed NBT is already persisted.

## Public APIs

`ResearchDataAPI` is the main bridge:

- `getData(Player)` resolves server team data or the client mirror;
- `getData(UUID)` resolves a team holder by internal UUID;
- `isResearchComplete(Player, String)` is the stable compatibility check used by Tetra;
- `getVariantDouble/Long`, `putVariantDouble/Long`, `getVariants`, and `sendVariants` expose attributes.

`ClientResearchDataAPI` exposes the local Chorda mirror. The older `ClientResearchData.last` field is only a legacy UI selection cache, not authoritative progress.

V2 Phase 1 adds:

- `KnowledgeDataAPI` / `ClientKnowledgeDataAPI` for independent team knowledge and the atomic client projection mirror;
- `TechnologyAccessResolver#hasFinding`, `#isRecipeUnlocked`, `#canFormMultiblock`, and `#canUseBlock` as the narrow Boolean adapters;
- `TeamResearchService#grantResult` as the mutation/fabrication boundary;
- `TeamResearchManager#grantResult` as a compatibility facade rather than a mutable store.

Callers should note:

- `getVariants` returns the mutable underlying `CompoundTag`, not a defensive copy;
- mutations through the raw tag require an explicit sync;
- both typed and raw-string `putVariantLong` overloads write `LongTag`, including values above `2^53`, and variant snapshots preserve that type through save/sync/reset;
- `TeamResearchManager` is a compatibility facade; new result mutations belong in `TeamResearchService`.

## Events

| Event | Side/timing | Intended use |
|---|---|---|
| `ResearchLoadEvent.Pre/Post/Finish` | server definition load | extend/observe catalogue indexing |
| `PopulateUnlockListEvent` | common rebuild | add global research-controlled objects |
| `ResearchDataLoadedEvent` | team load/init | observe reconstructed team state |
| `ResearchStatusEvent` | server progress/completion | react to authoritative state changes |
| `ClientResearchStatusEvent` | client incremental update | refresh integrations such as JEI |
| `DrawDeskOpenEvent` | server block interaction, cancelable | impose additional drawing-desk access rules |

Archive-specific client notifications are not Forge events; they route through `ResearchUtils`/`ResearchGui`.

## Administrative Commands

All branches require permission level `2` and are registered under both `/research ...` and `/frostedheart research ...`:

```text
insight add|get|getLevel|getUsedLevel|set|setLevel|setUsedLevel
complete <research-id>|all
transfer <from-team-uuid> <to-team-uuid>
edit <true|false>
attribute <name>|all|set <name> <nbt>
reset <research-id>|all
info <research-id>
get <research-id> <field>
result grant|revoke|info <result-resource-id>
<online-player> result grant|revoke|info <result-resource-id>
```

`complete` bypasses normal materials, insight, parents, points, and clues; `complete all` skips definitions marked locked/incompletable and also files every idea and result of the journal for the calling player's team. `reset` rolls back recorded reversible effects, selection, progress, and repeat level, but cannot recover already-issued item/experience/command rewards or infer activation-cost refunds; see [state-persistence-and-sync.md](state-persistence-and-sync.md). `transfer` delegates Chorda team data transfer and operates on team UUIDs, not research IDs.

Without a player argument, `result` operates on the command source's team. `/research <online-player> result ...` instead resolves that player's current Chorda team; the same shape is available under the `/frostedheart research` alias.

`result grant` accepts only a result in the current V2 snapshot. Finding, Design, Construction, and Procedure acquire an idempotent team ID. Prototype creates a non-stackable `frostedresearch:upgrade_prototype` for the affected player with frozen profile revision, a new serial UUID, and that player's current team UUID, then uses Forge's existing inventory-or-nearby-drop delivery helper. It does not issue the topic's ordinary rewards.

`result revoke` idempotently removes a Finding, Design, Construction, or Procedure ID and sends a full projection refresh. It can remove retained orphan IDs even when their catalogue definition is absent. Prototype revoke is rejected because Prototype authority is the physical item, not team knowledge. `result info` reports the affected team, catalogue topic/type/payload, acquisition categories, orphan status, and prototype profile revision without mutating state. Suggestions include both current catalogue results and the affected team's orphan IDs.

The valid names are `/research edit true` or `/frostedheart research edit true`; the shorter historical `/frostedheart edit true` is not registered by current code.

## Optional-Mod Integrations

| Mod | Registration/ID | Behavior |
|---|---|---|
| JEI | plugin UID `frostedresearch:jei_plugin` | hides locked recipes/categories, supplies research info and tooltips, resyncs on relevant effect progress |
| FTB Teams | Chorda team backend | Chorda's event bridge is the sole contract for join, leave, creation/deletion, ownership transfer, data transfer, and `PlayerTeamChangedEvent`; Frosted Research has no duplicate FTB event registration |
| Tetra | crafting requirement `frostedheart:research` | JSON field `research`; calls `ResearchDataAPI.isResearchComplete` |
| Create | calculator, stress registration, mechanical-crafting mixins | required by the product; gates owner-team recipes |
| Immersive Engineering | event/mixin hooks | required by the product; gates player/team multiblock formation and owner-team assembler recipes |

Ordinary research code accesses JEI through `ResearchJeiBridge`, so no-JEI startup does not load the annotated plugin class. FTB-specific mixins are gated by class presence and the sidebar mixin is `@Pseudo`. The Forge GameTest run supports `-PwithoutJei -PwithoutFtb`; both that combination and the full runtime have passed dedicated-server startup plus the calculator, listener lifecycle, orphan, non-current completion, and reversible-effect tests. Create and IE remain required in the product and their absence is outside the supported matrix.

## Adding A New Integration

1. Decide whether it reads completion, reads a variant, or enforces a locked object.
2. Resolve authoritative team data on the server; do not trust the client mirror for game rules.
3. If enforcing an object, populate both the global restriction declaration and the per-team grant/replay path.
4. Define ownership for automation and fake players explicitly.
5. Add full-load/relogin behavior, not only incremental event behavior.
6. Test no-team fallback, FTB team changes, `/reload`, and an existing saved team.
7. Document identifiers, units, defaults, bypasses, and revocation/reset behavior here.
