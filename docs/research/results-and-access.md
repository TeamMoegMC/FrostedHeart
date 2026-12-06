# Research Results And Technology Access

- Status: `Current`
- Last verified: `2026-12-06` (legacy research locks retired; access comes only from knowledge results)
- Scope: Result payloads, compatibility topic catalogue, active knowledge projections, legacy entitlement provenance,
  physical prototype shell, and existing result commands
- Code anchors: [`ResearchResult`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/ResearchResult.java), [`ResearchResultCatalogLoader`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/ResearchResultCatalogLoader.java), [`ResearchResultCatalog`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/ResearchResultCatalog.java), [`TeamKnowledgeData`](../../src/main/java/com/teammoeg/frostedresearch/data/TeamKnowledgeData.java), [`TechnologyAccessResolver`](../../src/main/java/com/teammoeg/frostedresearch/knowledge/TechnologyAccessResolver.java), [`TeamResearchService`](../../src/main/java/com/teammoeg/frostedresearch/api/TeamResearchService.java), [`UpgradePrototypeItem`](../../src/main/java/com/teammoeg/frostedresearch/item/UpgradePrototypeItem.java)

## Implemented Boundary

The five existing `ResearchResult` payloads are reused by the independent [knowledge system](../knowledge/README.md).
Observations, ideas, results, inbox learning, linking, notes, and hints are implemented there. This document owns the
result/access bridge and the existing topic/prototype formats. Existing `config/fhresearches/*.json`, including
`generator_efficiency_1` and its `generator_effi` stats effect, retain their legacy behavior. Evidence/experiment
execution, research-institute work scheduling, and installed numerical upgrades remain outside the implemented knowledge
core.

Five result definitions exist:

| Type           | Stable payload                 |         Team acquisition | Direct consumer                                                                                                         |
|----------------|--------------------------------|-------------------------:|-------------------------------------------------------------------------------------------------------------------------|
| `finding`      | `id`, optional `views`         |                      yes | `KnowledgeProjection` only                                                                                              |
| `design`       | `id`, nonempty `recipes`       |                      yes | recipe access                                                                                                           |
| `construction` | `id`, nonempty `multiblocks`   |                      yes | multiblock formation access                                                                                             |
| `procedure`    | `id`, nonempty `usable_blocks` |                      yes | right-click block access                                                                                                |
| `prototype`    | `id`, `profile`                | yes, as result knowledge | no numerical upgrade consumer yet; the existing `/research result grant` command separately fabricates a physical shell |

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

`KnowledgeProjection` contains only acquired, currently resolvable Finding IDs, their views, and result provenance. A Finding never changes a technology target.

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

The public Boolean adapters are `TechnologyAccessResolver#hasFinding`, `#isRecipeUnlocked`, `#canFormMultiblock`, and `#canUseBlock`. `ResearchHooks`, vanilla/campfire/Create/IE recipe call sites, IE formation, right-click block enforcement, generator formation checks, and JEI consume this same compiled answer. The server caches one `TechnologyAccessProjection` per team (and one for ownerless fake players and machines) and rebuilds it only after an input changes; the invalidation rules are in 「生命周期、同步与命令」 of the [knowledge state and API](../knowledge/state-and-api.md).

## Legacy Locks Retired

The legacy research tree is retired on this branch. Its access effects no longer lock or grant anything:

| Legacy effect        | Before                                               | Now                                   |
|----------------------|------------------------------------------------------|---------------------------------------|
| `EffectCrafting`     | managed the recipe and granted it on completion      | ignored by `TechnologyAccessResolver` |
| `EffectBuilding`     | managed the multiblock and granted it on completion  | ignored                               |
| `EffectUse`          | managed right-click use and granted it on completion | ignored                               |
| `EffectShowCategory` | hid the JEI category until completion                | JEI no longer hides categories        |

A target that only the legacy tree declared is therefore default-open. A target that a knowledge result also declares
stays locked until the team acquires that result; completing the old research, including
`/frostedheart research complete all`, no longer opens it. JEI's locked-recipe hiding reads only the projection, and the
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
| `stage`   | recipes only: a known project's stage, or one of its variants, declares the recipe in `completion_recipes`            | the project title                             |
| `unknown` | every other source, including a project the team has not discovered, a topic-catalogue result, or no knowledge source | omitted, so the name never reaches the client |

A project is known when it appears in the team's journal list: its access is discovered or the team has a run of it.
Creative catalogue disclosure does not change the hints. Named needs come first; one `unknown` entry stands for all
undiscovered sources of a target. Item tooltips and tips word a need the same way through `LockedAccessText`: 「需要知识：%s」,
「研究「%s」的相应阶段可用」 or 「需要尚未发现的知识」.

### Recipes

JEI hides a recipe the team cannot use, so the player is told separately that it exists. `encodeRecipes` adds
`locked_recipes` to the team knowledge view sent in each snapshot: one entry per managed recipe whose projection
decision is not allowed, with its distinct `needs`.

On the client, `LockedRecipeIndex` groups the entries by output item and exact NBT, rebuilt when the snapshot serial or
the client recipe manager changes. JEI shows them in a category of its own, `LockedRecipeCategory`
(`frostedresearch:locked_recipes`, 「尚未了解的配方」), rather than JEI's information page, which always draws a scroll
box. Each notice puts the output in a slot, so it appears on that item's recipe page, and below it one centred sentence:
「你还有%s个合成此物的配方尚未了解，需要掌握新的知识。」 The page does not name the knowledge or tell discovered projects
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

IE gives no feedback of its own for a cancelled formation, and it posts the event before it checks the structure, so
the tip appears whenever a locked multiblock's trigger block is hit with a hammer. The tip id is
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
knowledge element does not fabricate another shell or stack numerical effects.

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

`knowledge_snapshot` transports one logical full S2C replacement containing:

- `catalogRevision`;
- compiled `KnowledgeProjection`;
- compiled `TechnologyAccessProjection`, including provenance;
- `archive_view`, the current team-visible entries, actual discovered relations, acquisition history, and revealed
  hints.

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

- Finding view IDs are structural references only until view handlers are implemented.
- Topic presentation currently compiles only its icon; workflow fields are ignored.
- Prototype profiles are identity/revision declarations only.
- Ordinary knowledge gameplay can import result notes and learn them after satisfying independent understanding
  requirements. Full new research execution remains a separate integration; the knowledge API records starts/completions
  and preserves produced results.
- Existing third-party execution boundaries remain explicit integrations rather than automatic global interception.

## Temporary stage recipe sources (M4, verified 2026-11-12)

`AccessSource.TemporaryResearchSource(project, run, stage)` is an independent recipe source. All declared stage
`completion_recipes` are managed even before a team starts; a ready visit grants its recorded recipes until that
run completes, is abandoned or receives legacy completion credit. Sources are unioned with results, legacy grants
and other open runs. No stage mutates a global unlock list. The dedicated prototype-tuyere product is indexed on
final recipe reload so its recipe stays managed if its project definition is removed. Missing content retains saved
facts but contributes no current source. See [stage state and lifecycle](../knowledge/stages-and-airflow.md).

Legacy mappings now accept a nonempty set of Design/Construction targets, including one Design owning both the
ordinary tuyere and bloomery recipes. Completion/effect facts, per-result receipts and prerequisite equivalence
retain the M3 bridge semantics; neither temporary grants nor external results manufacture completion history.

## 控温实验炉

`ControlledFurnaceBlockEntity.start` 从配方系统读取控温烧制条件，玩家可独立开炉。控温烧制配方已从 JEI 移除。见 [控温实验炉](../knowledge/controlled-furnace.md)。

## M6 备用run的临时来源

`TechnologyAccessResolver` 与 `KnowledgeService` 共用 `ResearchRuns.standby`：必须有真实completed run且当前全部成果有效已学，才暂停同项目其余open run的TemporaryResearchSource。只暂停来源，不删除stage visit保存的temporary_recipes；遗忘或失效后重新投影恢复。外来成果不构造完成，跨项目/永久/旧研究来源继续取并集。KnowledgeState仍为schema5，旧完成承接规则不变。
