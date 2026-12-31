# Research Results And Technology Access

- Status: `Current`
- Last verified: `2026-12-30` for what the journal's detail page draws and for the edit mode, `2026-12-28` for the tip on a refused multiblock, `2026-12-08` for the rest (base forecast view `days_1`, scenario `completeResearchResult`, forecast broadcast horizon, and food-nutrition lock on Town Hall/work boards/tips added on top of the 2026-12-07 Finding views and `/knowledge info_locks`)
- Scope: Result payloads, compatibility topic catalogue, active knowledge projections, Finding informational views & info-lock bypass, legacy entitlement provenance,
  physical prototype shell, and existing result commands
- Code anchors: [`ResearchResult`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/ResearchResult.java), [`ResearchResultCatalogLoader`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/ResearchResultCatalogLoader.java), [`ResearchResultCatalog`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/ResearchResultCatalog.java), [`TeamKnowledgeData`](../../src/main/java/com/teammoeg/frostedresearch/data/TeamKnowledgeData.java), [`KnowledgeProjection`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeProjection.java), [`KnowledgeInfoLocks`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeInfoLocks.java), [`TechnologyAccessResolver`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/TechnologyAccessResolver.java), [`TeamResearchService`](../../src/main/java/com/teammoeg/frostedresearch/api/TeamResearchService.java), [`UpgradePrototypeItem`](../../src/main/java/com/teammoeg/frostedresearch/item/UpgradePrototypeItem.java), [`KnowledgeViews`](../../src/main/java/com/teammoeg/frostedheart/content/research/KnowledgeViews.java)

## Implemented Boundary

The five existing `ResearchResult` payloads are reused by the independent [knowledge system](../knowledge/README.md).
Observations, ideas, results, inbox learning, linking, notes, and hints are implemented there. This document owns the
result/access bridge and the existing topic/prototype formats. Existing `config/fhresearches/*.json` keep their legacy
behavior; a `generator_effi` or `generator_heat` number they left on a team is compared with the team's
[improvements](../knowledge/tower-upgrades.md) and the larger one counts.

Five result definitions exist:

| Type           | Stable payload                 |         Team acquisition | Direct consumer                                                                                                         |
|----------------|--------------------------------|-------------------------:|-------------------------------------------------------------------------------------------------------------------------|
| `finding`      | `id`, optional `views`         |                      yes | `KnowledgeProjection` (`managedViews` / `acquiredViews`) and `KnowledgeViews` informational consumers                   |
| `design`       | `id`, nonempty `recipes`       |                      yes | recipe access                                                                                                           |
| `construction` | `id`, nonempty `multiblocks`   |                      yes | multiblock formation access                                                                                             |
| `procedure`    | `id`, nonempty `usable_blocks` |                      yes | right-click block access                                                                                                |
| `prototype`    | `id`, `modifiers` (knowledge results) or `profile` (compatibility topics) | yes, as result knowledge | `KnowledgeProjection#modifier` sums `modifiers`, read by `KnowledgeModifiers` for the towers and for what refugees think of the team; the existing `/research result grant` command separately fabricates a physical shell |

Construction and Procedure are intentionally separate. Construction cannot declare `usable_blocks`; Procedure cannot declare `multiblocks`. Procedure currently means exactly the `RightClickBlock` permission already enforced by `ResearchHooks#canUseBlock`; it does not claim placement, breaking, capability, automation, maintenance, or numerical behavior.

All recipe, multiblock, block, item, result, topic, and profile identities remain raw `ResourceLocation` values in definitions and projections. Decoding does not replace them with runtime objects.

## Minimal Datapack Catalogue

The server reads effective resources from:

```text
data/<namespace>/frostedresearch/topics/<path>.json
data/<namespace>/frostedresearch/prototypes/<path>.json
```

A topic currently compiles only:

- required `format: 3`;
- optional `presentation.icon`;
- a list of typed `results`;
- ordinary item `rewards`, which are validated but not granted by `/research result grant`.

Unknown future fields may remain in the JSON but have no runtime meaning yet. A prototype declaration currently requires
`format: 1` and a positive integer `revision`; additional host, material, and numerical contribution fields currently
have no runtime implementation.

Catalogue validation aggregates diagnostics for wrong formats/revisions, duplicate global result IDs, empty or duplicate target lists, cross-type Construction/Procedure fields, missing recipes, multiblocks, blocks, reward items, and prototype profiles. Finding view-handler semantics are deferred until a Finding consumer exists.

`ResearchResultCatalog.Snapshot` is immutable. Every valid install receives a monotonically increasing `catalogRevision` and derives three managed target universes. Empty directories install a valid empty snapshot. An invalid reload logs all diagnostics and leaves the previous snapshot installed.

The compatibility topic catalogue remains available. New knowledge results use
`data/<namespace>/frostedresearch/knowledge/results/<path>.json`: `ResultDefinition` wraps the same payload with title,
body, independent understanding requirements, and an enabled flag. See [knowledge definitions](../knowledge/README.md)
for current examples and loading rules.

## Team Authority

`FRSpecialDataTypes.KNOWLEDGE_DATA` retains the Chorda component ID `frostedresearch:knowledge`. `TeamKnowledgeData` now
extends `KnowledgeState`, whose schema `2` saves the archive, inbox, original records, actual link/research/acquisition
history, hints, and daily opportunities. The earlier four acquired-ID sets are no longer the persisted authority; this
schema change does not migrate that experimental knowledge format. Legacy `TeamResearchData` persistence is separate and
unchanged.

All result kinds, including Prototype, use one idempotent `KnowledgeKey.result(id)` archive identity. Missing or
disabled definitions make archived knowledge dormant while preserving its identity and history. `KnowledgeService`
supplies ordinary learning, special initial/command grants, forgetting, events, and synchronization;
`TeamResearchService` bridges existing result commands to it.
See [knowledge state and API](../knowledge/state-and-api.md).

## Projection And Default-Open Rule

`KnowledgeProjection` contains acquired, currently resolvable Finding IDs, their views, result provenance, and `managedViews` (the union of all view IDs declared by currently enabled `Finding` definitions across `KnowledgeDefinitions` and `ResearchResultCatalog`, with `KnowledgeDefinitions` overriding same-ID catalog entries including `enabled: false`). A Finding never changes a technology target.

Finding views use the same default-open contract (`isViewAllowed(viewId) = !isViewManaged(viewId) || hasView(viewId)`): when no enabled Finding declares a view family (or no declared view matches a specific crop block), consumers keep their existing unrestricted behavior.

`FrostedHeart` resolves five view families in [`KnowledgeViews`](../../src/main/java/com/teammoeg/frostedheart/content/research/KnowledgeViews.java) (client facade [`ClientKnowledgeViews`](../../src/main/java/com/teammoeg/frostedheart/content/research/ClientKnowledgeViews.java)):

| Family | View IDs / Prefixes | Managed Default | Unlocked Behavior | Consumers |
|---|---|---|---|---|
| Weather forecast | `frostedheart:weather_forecast/days_1` (base forecast), `frostedheart:weather_forecast/days_3`, `frostedheart:weather_forecast/days_5` (also parses `days_<N>`) | No forecast at all when an enabled Finding declares `days_1` (the replacement for legacy `has_forecast`); otherwise 1 day (`8` frames). The right-side unforecasted area is covered by a frosted mask | Largest acquired tier: 1 day (`8` frames) → 3 days (`24` frames) → 5 days (`40` frames). Legacy `ResearchVariant.HAS_FORECAST` gate is removed. Server switches apply on top (`KnowledgeViews#applyForecastConfig`): `forceEnableTemperatureForecast` keeps at least 1 day regardless of story progress, `enablesTemperatureForecast=false` shows nothing. Chat broadcasts stay within `days × 24` hours: none before the base tier, morning/evening reports read at most 24 hours ahead, and the evening "tomorrow" outlook scans up to 29 hours when the tier allows | `FrostedHud`, `ForecastHandler` |
| Crop cold tolerance | `frostedheart:crop_temperature` (wildcard), `frostedheart:crop_temperature/tag/<ns>/<path>`, `frostedheart:crop_temperature/block/<ns>/<path>` | Inventory `S` shows locked hint; Soil Thermometer still measures temperature and shows qualitative status, hiding exact °C bands & `Shift` details | Full exact °C survival/grow/fertilize/light ranges & `Shift` details for matching crops/trees | `PlantTempStats`, `CultivatedTreeTempStats`, `PlantOverlayInformation` |
| Food nutrition & House menu advice | `frostedheart:food_nutrition` | Food `N` tooltip shows qualitative grades (`trace` / `moderate` / `rich` / `abundant`) without exact `%`; House UI hides four-channel deficit bars, specific nutrient notes, and menu recommendations; the mayor's seal (Town Hall) resident cards drop the four nutrient bars; unfit-worker notes on house, mine, hunting, transport and institute boards, Town Hall nutrition alerts/event log and town event tips say "malnourished" without naming the nutrient | Food `N` shows exact `%` & ratio bar; House Meal tab shows four-channel reserves, deficit diagnosis, and warehouse-based **Recommended Menu** (or nutrient stocking advice); every board names the short nutrient | `FoodNutritionStats`, `HouseViewPresenter`, `HouseScreen`, `TownHallPresenter`, `BoardPresenters#unfitNote`, `WorkPresenters#crewNotes`, `InstituteViewPresenter`, `TownSignalTipPresentation` |
| Infrared scan radius | `frostedheart:infrared_view/tier_1`, `tier_2`, `tier_3` | Always toggleable via `I`; radius starts at `8` blocks (`FHConfig.SERVER.INFRARED_VIEW`) | `8 → 16 → 32 → 64` blocks with smooth tick-interpolated shader radius transition | `InfraredViewRenderer`, `FHConfig.Server.InfraredView` |
| Refugee language | `frostedheart:refugee_language` | Refugees and villagers are not understood: −20 instead of +10 in what they think of the player, so they do not trade. A talk still leaves the idea for the study | They trade as their opinion allows. This is not an info lock: creative mode and `/knowledge info_locks` do not change it, only the edit mode does | `KnowledgeViews.speaksRefugeeLanguage`, `FHVillagerData.getRelationShip`, `WanderingRefugeeDiscussMessage` |

The journal's [detail page](../knowledge/workbench.md#条目的详情页) draws what a result unlocks from the same payload: recipes, multiblocks, views, tool actions, blocks and modifiers. Recipes, multiblocks, tools and blocks already have names. View and modifier ids belong to the mod that defines them, so that mod registers an icon and words for each through [`KnowledgeEffectTexts`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/client/KnowledgeEffectTexts.java) while the client starts. `ClientKnowledgeViews.registerTexts` does it for the families above (`gui.frostedheart.knowledge_view.*`) and for `KnowledgeModifiers`, whose numbers keep the names of the old studies (`gui.frostedresearch.effect.stats.*`, paired in `KnowledgeModifiers.VARIANTS`). An id nobody registered is shown as it is, so a new view or modifier needs an entry there.

### Info-Lock Bypass (`KnowledgeInfoLocks`)

[`KnowledgeInfoLocks`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/KnowledgeInfoLocks.java) provides a unified developer/admin bypass so builders and testers are not impeded by info locks and can still verify locked survival UI:

- Per-player persisted `Mode` in `Player.PERSISTED_NBT_TAG` (`frostedresearch:info_locks_mode`):
  - `auto` (default): Creative and Spectator bypass all info locks; Survival and Adventure enforce team knowledge.
  - `bypass`: bypasses all info locks even in Survival/Adventure.
  - `enforce`: enforces team knowledge even in Creative/Spectator.
- Permission-level-2 command `/knowledge info_locks [auto|bypass|enforce] [targets]` updates and immediately resyncs the player's snapshot; losing permission level 2 resets the override to `auto` on login.
- Server switch `FRConfig.SERVER.enableKnowledgeInfoLocks` (default `true`) disables all info locks globally when set to `false`.

### Edit mode

While an operator has the journal's [edit mode](../knowledge/workbench.md#编辑模式) on (`/knowledge edit`), no research lock
holds for that player: recipes, multiblocks, blocks, tool actions and every view above, whatever `info_locks` says. It
uses the default-open rule: such a player is answered from the `EMPTY` projections, which manage nothing.

- `ResearchHooks` (recipes, multiblocks, blocks) and `KnowledgeViews` pick the projection per player on the server.
  `ProspectorPick` and the generator's upgrade button ask `KnowledgeEditMode.active` themselves.
- The player's snapshot carries the same two empty projections and no `locked_recipes`, so client prediction, the views
  and JEI need no rule of their own.
- A machine belongs to a team, so mechanical crafters and assemblers make locked recipes while any online member of the
  owning team has the mode on (`KnowledgeEditMode.activeIn`).
- The team's knowledge, its cached projections and other members' snapshots do not change. The permission is read at each
  check, so a player who loses it is locked again at once.

`TechnologyAccessProjection` contains three independent managed sets and three target-to-source maps:

```text
Design       -> managed/unlocked recipe IDs
Construction -> managed/formable multiblock IDs
Procedure    -> managed/usable block IDs
```

For each target:

```text
managed = declared by a knowledge result, compatibility topic result, or a knowledge stage's completion recipes
allowed = !managed || sources is not empty
```

`AccessDecision` returns all three values: `managed`, `allowed`, and `sources`. An ordinary target absent from both systems therefore retains the historical default-open behavior.

The public Boolean adapters are `TechnologyAccessResolver#hasFinding`, `#hasView`, `#isViewAllowed`, `#isRecipeUnlocked`, `#canFormMultiblock`, and `#canUseBlock`. `ResearchHooks`, vanilla/campfire/Create/IE recipe call sites, IE formation, right-click block enforcement, generator formation checks, JEI, and `KnowledgeViews` consume these compiled answers. The server caches both `TechnologyAccessProjection` and `KnowledgeProjection` together per team (and one entry for ownerless fake players and machines) and rebuilds them only after an input changes; the invalidation rules are in 「生命周期、同步与命令」 of the [knowledge state and API](../knowledge/state-and-api.md).

## Legacy Locks Retired

The legacy research tree is retired on this branch. Its access effects no longer lock or grant anything:

| Legacy effect        | Before                                               | Now                                   |
|----------------------|------------------------------------------------------|---------------------------------------|
| `EffectCrafting`     | managed the recipe and granted it on completion      | ignored by `TechnologyAccessResolver` |
| `EffectBuilding`     | managed the multiblock and granted it on completion  | ignored                               |
| `EffectUse`          | managed right-click use and granted it on completion | ignored                               |
| `EffectShowCategory` | hid the JEI category until completion                | JEI no longer hides categories        |

A target that only the legacy tree declared is therefore default-open. A target that a knowledge result also declares
stays locked until the team acquires that result; completing one old research no longer opens it.
`/frostedheart research complete all`, which the message in a new creative world offers as a link, also files every idea
and result of the journal (`KnowledgeService#learnAll`), so nothing stays locked. JEI's locked-recipe hiding reads only
the projection, and the
legacy "unlockable by research" tooltips are no longer built; the knowledge-based replacement is described
in [Locked Access Hints](#locked-access-hints).

The legacy definitions, `ResearchHooks` lock lists and per-team unlock lists are still loaded and maintained; nothing
reads them for access. `AccessSource.LegacySource` remains in the codec but is never produced. `LegacyResearchBridge`
still imports completed old research into knowledge results (
see [legacy content disposition](legacy-content-disposition.md)), so a world where old research was completed can still
mark the replacing projects done.

## Locked Access Hints

A research lock always tells the player what it refused and what would open it. `LockedAccessHints` computes the
requirements for every channel with one rule:

| `kind`    | When                                                                                                                  | `title`                                       |
|-----------|-----------------------------------------------------------------------------------------------------------------------|-----------------------------------------------|
| `result`  | an enabled knowledge result declares the target and a project the team knows lists that result                        | the result title                              |
| `stage`   | a known project's stage lists the recipe in `completion_recipes` (a variant's list counts too) or the multiblock in `completion_multiblocks` | the project title     |
| `unknown` | every other source, including a project the team has not discovered, a topic-catalogue result, or no knowledge source | omitted, so the name never reaches the client |

A project is known when it appears in the team's journal list: its access is discovered or the team has a run of it.
Creative catalogue disclosure does not change the hints. Named needs come first; one `unknown` entry stands for all
undiscovered sources of a target. Item tooltips and tips word a need the same way through `LockedAccessText`: 「要先弄懂：%s」,
「做「%s」研究时，走到动手那一步就能用」 or 「还不知道该从哪儿学起」.

### Recipes

JEI hides a recipe the team cannot use, so the player is told separately that it exists. `encodeRecipes` adds
`locked_recipes` to the team knowledge view sent in each snapshot: one entry per managed recipe whose projection
decision is not allowed, with its distinct `needs`.

[Basin heating](../knowledge/heating-basin.md) uses the original Create recipe and its ID for JEI lookups and bookmarks. During a trial the burner can be crafted while its heat hint remains concealed. The permanent design reveals the heat hint on the same layout.

On the client, `LockedRecipeIndex` groups the entries by output item and exact NBT, rebuilt when the snapshot serial or
the client recipe manager changes. JEI shows them in a category of its own, `LockedRecipeCategory`
(`frostedresearch:locked_recipes`, 「还没学会的配方」), rather than JEI's information page, which always draws a scroll
box. Each notice puts the output in a slot, so it appears on that item's recipe page, and below it one centred sentence:
「它还有%s个配方没学会。多看看，多试试，总会想到的。」 The page does not name the knowledge or tell discovered projects
apart; the count is read when drawn. JEI cannot remove recipes, so a notice is hidden when the output has no locked
recipe
left and shown again if it gets one back. Notices follow every JEI sync, so they track the latest snapshot rather than
the
login order of the legacy catalogue and the knowledge snapshot.

`ResearchClientEvents` adds the count and the needs to the item tooltip; a stack with extra NBT falls back to the plain
item.

### Multiblocks, blocks and tools

A refused action sends `LockedAccessTipPacket` from the server, and the client shows it with the tip system
(`LockedAccessTip`): a title line, then one line per need, for 8 seconds.

| Refusal                    | Where                                              | Title                                        | Icon              |
|----------------------------|----------------------------------------------------|----------------------------------------------|-------------------|
| Construction: IE formation | `ResearchCommonEvents.onIEMultiBlockForm`          | 「还不会搭建%s」 with the multiblock's display name | the clicked block |
| Procedure: right-click use | `ResearchCommonEvents.canUseBlock`, main hand only | 「还不会使用%s」 with the block name                | the block         |
| Procedure: tool action     | `ProspectorPick.doProspect`                        | 「还不会使用%s」 with the tool's item name          | the tool          |

IE gives no feedback of its own for a cancelled formation. It also posts the event before it checks the structure, once
for every multiblock whose trigger block was hit, and several machines share one: a cauldron starts both the fermenter
and the arc furnace. So the tip is sent only when `LockedAccessHints.stands` finds at least two thirds of that
multiblock's blocks around the clicked one, facing any way. A part turned the wrong way still counts. The hammer then stops there:
`HammerItemMixin` asks `LockedAccessHints.refusesMachine` before IE goes on to turn or configure the block it hit, so the
machine still stands as it was laid when the study lends it. The tip id is
`/research/locked/<action>/<target>`; the tip system skips a tip whose id is already queued, so repeated attempts do not
stack. Tips are temporary and respect the client's tip setting. The prospector pick still grants the prospecting idea on
its first refused use, before the tip names what is missing.

## Physical Prototype Shell

`frostedresearch:upgrade_prototype` is non-stackable, is not added to the ordinary creative tab, and currently reuses the Frosted Research intelligence icon. A fabricated stack has a namespaced `frostedresearch:prototype` compound containing:

```text
schema: 1
profile: ResourceLocation string
profile_revision: positive integer frozen at fabrication
serial: random UUID
owner_team: Chorda team UUID
```

Every fabrication creates a new serial. `ItemHandlerHelper#giveItemToPlayer` supplies the existing
inventory-or-nearby-drop delivery path. Uninitialized or damaged shells remain items and expose no valid identity. The
shell has no host, socket, installation, contribution, tint, overlay, or upgrade GUI behavior. Learning a Prototype
knowledge element does not fabricate another shell; its `modifiers` apply to the team once.

## Command And Synchronization

Permission-level-2 commands are:

```text
/research result grant <result-id>
/research result revoke <result-id>
/research result info <result-id>
/research <online-player> result grant|revoke|info <result-id>
/frostedheart research result grant|revoke|info <result-id>
/frostedheart research <online-player> result grant|revoke|info <result-id>
```

The unqualified form targets the command source's current team. Placing an online player immediately after `research` targets that player's current team instead; `/frostedheart research <online-player> result ...` is the equivalent alias.

These existing commands resolve definitions from `ResearchResultCatalog`. Finding, Design, Construction, and Procedure
grants invoke `KnowledgeService` as special command grants. The Prototype branch of `/research result grant` retains its
physical behavior: each invocation fabricates a new shell for the affected player. Its revoke branch still rejects known
Prototype definitions. Other revocations call the unified forget operation, including for retained unknown IDs. Info
reports the compatibility catalogue and its existing four-kind acquisition view. These commands do not grant ordinary
topic rewards.

The independent `/knowledge grant result <id>` grants a knowledge archive identity, including Prototype, idempotently;
it does not fabricate physical prototypes. `/knowledge forget result <id>` removes that knowledge identity through the
shared event flow. Use the [knowledge API and command reference](../knowledge/state-and-api.md) for ordinary acquisition
and learning.

Scenario scripts unlock a result with `[completeResearchResult id=<result-id>]` (`MCCommands`), which calls
`TeamResearchService#completeResult` with acquisition mechanism `scenario`. Unlike `/research result grant`, it accepts
results from `knowledge/results` as well as the compatibility catalogue, skips understanding requirements, never
fabricates a prototype shell, and only logs unknown or rejected IDs so the story keeps running. TWR's prelogue uses it for
`the_winter_rescue:radar_forecast` (views `frostedheart:weather_forecast/days_1`), replacing the old
`[setResearchAttribute k=has_forecast v=1]`. The same pack also lets every team research that Finding from an initial idea
(one calculation round), and produces `the_winter_rescue:three_day_forecast` (`days_3`) and
`the_winter_rescue:five_day_forecast` (`days_5`) from cold-wave/warm-current observation projects; see
[weather forecast research](../knowledge/weather-forecast.md).

TWR declares the other four families as well, so a new team starts with them locked:

- Crop ranges: `the_winter_rescue:field_crop_tolerance` views `frostedheart:crop_temperature/tag/minecraft/crops` (field
  crops only) and `the_winter_rescue:plant_hardiness` views the wildcard `frostedheart:crop_temperature`; see
  [crop temperature research](../knowledge/crop-temperature-research.md).
- Exact nutrition: `the_winter_rescue:winter_nutrition` views `frostedheart:food_nutrition`; see
  [nutrition research](../knowledge/nutrition-research.md).
- Infrared radius: `the_winter_rescue:heat_mapping`, `heat_field_survey` and `thermal_diagnostics` view
  `frostedheart:infrared_view/tier_1`, `tier_2` and `tier_3`; see [infrared research](../knowledge/infrared-research.md).
- Refugee language: `the_winter_rescue:refugee_language` views `frostedheart:refugee_language`; see
  [refugees and the revolver](../knowledge/refugees-and-stories.md).

`knowledge_snapshot` (protocol suffix `:knowledge-views-1`) transports one logical full S2C replacement containing:

- `catalogRevision`;
- compiled `KnowledgeProjection` (object format `{findings, managed_views}` with legacy list decode fallback);
- compiled `TechnologyAccessProjection`, including provenance;
- `archive_view`, the current team-visible entries, actual discovered relations, acquisition history, and revealed
  hints;
- `info_lock_mode` (`auto` / `bypass` / `enforce`) and `info_locks_enabled` (server config state).

The persisted `TeamKnowledgeData` stays on the server. Knowledge mutations, relevant legacy effect grant/reset, team
change, and the datapack sync after a reload mark the team; each marked team with an online member gets one snapshot at
the end of the server tick. Login and the drawing desk's refresh send immediately. Client installation replaces both
projections, installs `KnowledgeClientState`, and requests JEI synchronization. Knowledge synchronization encodes the
full snapshot once as compressed NBT, divides it into 128 KiB fragments, and installs the replacement only after all
fragments arrive. This avoids the single-NBT packet limit without adding a knowledge-record limit. Batch
learning/deletion sends captured selections in requests of at most 128 keys, coalesces each request's team update, and
accumulates all per-entry outcomes before showing the final selection summary. Unrevealed link input definitions are not
sent.

## Current Limits

- Topic presentation currently compiles only its icon; workflow fields are ignored.
- Prototype profiles of the compatibility topics are identity/revision declarations only. Numbers come from the `modifiers` of knowledge results.
- Ordinary knowledge gameplay can import result notes and learn them after satisfying independent understanding
  requirements. Full new research execution remains a separate integration; the knowledge API records starts/completions
  and preserves produced results.
- Existing third-party execution boundaries remain explicit integrations rather than automatic global interception.

## Temporary stage sources (recipes verified 2026-11-12, multiblocks 2026-12-28)

`AccessSource.TemporaryResearchSource(project, run, stage)` is an independent recipe source. All declared stage
`completion_recipes` are managed even before a team starts; a ready visit grants its recorded recipes until that
run completes, is abandoned or receives legacy completion credit. Sources are unioned with results, legacy grants
and other open runs. No stage mutates a global unlock list. The dedicated prototype-tuyere product is indexed on
final recipe reload so its recipe stays managed if its project definition is removed. Missing content retains saved
facts but contributes no current source. See [stage state and lifecycle](../knowledge/stages-and-airflow.md).

A stage can lend multiblocks the same way with `completion_multiblocks`. `TechnologyAccessResolver.project` reads them from
the current definition of every ready visit, so they need no saved list, and they end with the run. The multiblocks a stage
declares are managed even before a team starts. Structures already formed keep running after the permission is taken back.

Legacy mappings now accept a nonempty set of Design/Construction targets, including one Design owning both the
ordinary tuyere and bloomery recipes. Completion/effect facts, per-result receipts and prerequisite equivalence
retain the M3 bridge semantics; neither temporary grants nor external results manufacture completion history.

## 控温实验炉

`ControlledFurnaceBlockEntity.start` 从配方系统读取控温烧制条件，玩家可独立开炉。控温烧制配方已从 JEI 移除。见 [控温实验炉](../knowledge/controlled-furnace.md)。

## M6 备用run的临时来源

`TechnologyAccessResolver` 与 `KnowledgeService` 共用 `ResearchRuns.standby`：必须有真实completed run且当前全部成果有效已学，才暂停同项目其余open run的TemporaryResearchSource。只暂停来源，不删除stage visit保存的temporary_recipes；遗忘或失效后重新投影恢复。外来成果不构造完成，跨项目/永久/旧研究来源继续取并集。KnowledgeState仍为schema5，旧完成承接规则不变。
