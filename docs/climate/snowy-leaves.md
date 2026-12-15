# Snowy Leaves

- Status: `disabled` since `2026-12-14`: `minecraft.climate.LeavesBlockMixin_Snowy` is no longer registered in `frostedheart.mixins.json` (see "Disabled: Vanilla Block State IDs" below). The rest of this document describes the code as written, which stays in the tree but does nothing at runtime.
- Last verified: `2026-12-08` (before it was disabled)
- Scope: Purely visual, climate-reactive 4-tier snow accumulation across vanilla, FrostedHeart, and modded `LeavesBlock`s, including chunk-promotion worldgen, runtime snowfall and thawing, procedural cushioned/draped snow texture and coverage-preserving mipmap synthesis, cold foliage frosting, and zero-bias client model rendering.
- Code anchors:
  - Blockstate and mechanics (`com.teammoeg.frostedheart.content.climate.snowyleaves`): `SnowyLeaves`, `SnowyLeafRules`, `SnowyLeafWorldgen`, `LeavesBlockMixin_Snowy`, `ClimateBlockUpdates`
  - Pure-Java texture and UV math (`com.teammoeg.frostedheart.content.climate.snowyleaves.texture`): `SnowyLeafOrientation`, `SnowyLeafSpriteIds`, `SnowyLeafTextureGenerator`, `SnowyLeafMipmapGenerator`, `SnowyLeafQuadMath`
  - Client atlas and model pipeline (`com.teammoeg.frostedheart.content.climate.snowyleaves.client`): `SpriteResourceLoaderMixin_SnowyLeaves`, `BlockColorsAccessor_SnowyLeaves`, `SnowyLeafTextureDiscovery`, `SnowyLeafSpriteSource`, `SnowSpriteContents`, `SnowyLeavesBakedModel`, `SnowyLeavesClientEvents`
  - Mixin config: `src/main/resources/frostedheart.mixins.json` (`minecraft.climate.LeavesBlockMixin_Snowy`, `client.SpriteResourceLoaderMixin_SnowyLeaves`, `client.BlockColorsAccessor_SnowyLeaves`)
  - Tests (`frostedheart_snowy_leaves`): `SnowyLeavesGameTests`, `SnowyLeafTextureGameTests`

## Disabled: Vanilla Block State IDs

The network sends blocks as global block state IDs, which the client numbers by registry order and each block's possible states. Adding `snow` (4 values) to the 10 vanilla `LeavesBlock`s takes them from 28 to 112 states each, so every vanilla state after the first leaves (vanilla ID 237) moves up by 840 on a client with this mixin. A server without FrostedHeart, such as the plugin login lobby in front of TWR, still sends vanilla IDs, and the client reads the wrong blocks. In 1.20.1 vanilla snow layers (IDs 5772 to 5779) land on `spruce_hanging_sign`, whose odd layers are waterlogged: with no block entity the sign draws nothing, so snow showed as water or vanished in `0.7.0-rc1-pre25`. Servers running FrostedHeart agree with the client and were unaffected.

With the mixin unregistered, no leaves have `SnowyLeaves.SNOW`. Every reader checks `SnowyLeaves.isSnowableLeaf` (`hasProperty(SNOW)`) first, so worldgen, random ticks, the baked model and the block color all fall through to plain leaves. Chunks saved with a `snow` property load as plain leaves, because unknown block state properties are dropped on read. The `frostedheart_snowy_leaves` GameTests that need the property fail until the feature returns.

Before re-enabling, store the snow tier without changing vanilla block states, for example separately registered snowy leaf blocks (registered after vanilla, so vanilla IDs stay put) or a chunk attachment synced to clients and read through `ModelData`.

## 1. Blockstate Contract And Constants

`LeavesBlockMixin_Snowy` injects `SnowyLeaves.SNOW` (`IntegerProperty.create("snow", 0, 3)`) onto `net.minecraft.world.level.block.LeavesBlock`. Vanilla leaves, `frostedheart:jack_pine_leaves`, and modded `LeavesBlock` subclasses inherit the property while keeping block identity, tags (`#minecraft:leaves`), loot tables, light opacity (`1`), and thermal signatures unchanged.

Source defaults in `SnowyLeaves` (in-code constants, no Forge config entries):

| Constant | Value | Meaning |
|---|---|---|
| `MIN_TIER` / `MAX_TIER` / `TIER_COUNT` | `0` / `3` / `4` | Bare (`0`) through heavy snow (`3`) |
| `ACCUMULATE_TEMP_C` | `WorldTemperature.SNOW_REACHES_GROUND` (`-13.0 C`) | Upper temperature bound (strict `<`) for snow accumulation |
| `MELT_TEMP_C` | `WorldTemperature.WATER_ICE_MELTS` (`2.0 C`) | Lower temperature bound (`>=`) for thawing |
| `MAX_AIR_GAP_SCAN` | `6` blocks | Maximum vertical pass-through gap between stacked canopy layers/whorls |
| `CANOPY_DEPTH_STEP` | `1` tier | Snow tier reduction per vertical leaf layer (`3 -> 2 -> 1 -> 0`) |
| `SILENT_CLIENT_UPDATE_FLAGS` | `Block.UPDATE_CLIENTS \| Block.UPDATE_KNOWN_SHAPE` (`18`) | Updates clients and triggers remesh without firing neighbor shape updates or observer pulses |

Invariants:
- Default blockstate and `getStateForPlacement` always produce `snow = 0`.
- Any leaf with `LeavesBlock.WATERLOGGED == true` keeps `snow = 0`, enforced in `LeavesBlockMixin_Snowy.placeLiquid`, `SnowyLeafWorldgen`, and `SnowyLeafRules`.
- `SnowyLeaves.isSnowableLeaf(BlockState)` checks `state.getBlock() instanceof LeavesBlock && state.hasProperty(SNOW)`.

## 2. Unified Worldgen And Runtime Canopy Rules

Worldgen and runtime snowfall share the same pass-through predicate (`SnowyLeafRules.isCanopyGapPassThrough`: `air`, `minecraft:snow`, `minecraft:snow_block`) and vertical gap bound (`MAX_AIR_GAP_SCAN = 6`) so natural trees and runtime snowfall converge to the same steady state.

### 2.1 Runtime Tick (`ClimateBlockUpdates` -> `SnowyLeafRules`)
- `ClimateBlockUpdates.tickAfterThunder` hoists `isSnowing` (`wc == null ? level.isRaining() : wc.getClimate(chunkpos).isSnowyOrBlizzard()`) outside the `updateTempBlock` interval check and includes `SnowyLeaves.isSnowableLeaf` in `CLIMATE_RANDOM_ELIGIBILITY`.
- `SnowyLeafRules.computeAccumulationCap(LevelChunk, x, y, z)` scans strictly inside the leaf's own `LevelChunk` column (zero allocations, no neighbor chunk lookups):
  - `firstAboveBlockingY = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, lx, lz) + 1`.
  - If `y + 1 >= firstAboveBlockingY`, returns `MAX_TIER` (`3`).
  - Scans upward `1 .. MAX_AIR_GAP_SCAN + 1`: pass-through blocks reaching `firstAboveBlockingY` yield `MAX_TIER`; a non-waterlogged snowable leaf yields `max(0, tier(above) - CANOPY_DEPTH_STEP)`; a waterlogged leaf, any other block (roof, glass, log, under-canopy vine), or exceeding the gap limit yields `0`.
- `SnowyLeafRules.computeNextTier`:
  - Waterlogged leaves reset to `0` without querying temperature.
  - At `tier == 0`: exits immediately if `!isSnowing` or `computeAccumulationCap <= 0`, avoiding `WorldTemperature.getTempAtBlock(..., SURROUNDINGS)` for sheltered/indoor leaves; increments to `1` only when `tempC < ACCUMULATE_TEMP_C`.
  - At `tier > 0`: queries `WorldTemperature.getTempAtBlock(..., SURROUNDINGS)`. Thawing takes priority (`tempC >= MELT_TEMP_C` -> `tier - 1`); otherwise, if `isSnowing && tempC < ACCUMULATE_TEMP_C && tier < MAX_TIER` and `tier < computeAccumulationCap`, increments to `tier + 1`.
- Tier mutations call `level.setBlock(pos, state.setValue(SNOW, nextTier), SILENT_CLIENT_UPDATE_FLAGS)` (flag `18`).

### 2.2 Chunk-Promotion Worldgen (`SnowyLeafWorldgen`)
- Subscribes to `ChunkEvent.Load` when `event.isNewChunk() == true` on a `ServerLevel` with a `LevelChunk`, which runs after all 8 neighboring chunks have completed `ChunkStatus.FEATURES` (eliminating chunk-border canopy seams).
- Skips dimensions with `level.dimensionType().hasFixedTime()` (Nether/End) and chunks where no section's palette matches `SnowyLeaves.SNOWABLE_LEAF_PREDICATE`.
- Sweeps top-down from `max(topBlockingY)` to the lowest leaf section using `ThreadLocal` reusable scratch arrays (`byte[256]`, `boolean[256]`, `int[256]`) and chunk-local `LevelChunkSection` reads/writes only (deadlock-safe, zero warm heap allocations).
- Excludes `#frostedheart:not_improved_winter` and `#frostedheart:is_cave` biomes via `section.getNoiseBiome(lx >> 2, ly >> 2, lz >> 2)` and marks modified chunks unsaved (`chunk.setUnsaved(true)`).

## 3. Procedural Textures And Coverage-Preserving Mipmaps

All pixel-buffer, sprite-ID, and UV-remapping classes live in `...snowyleaves.texture` with no client-only imports so they run on dedicated servers.

- **Sprite IDs (`SnowyLeafSpriteIds`):** For each discovered leaf texture `<ns>:<path>` on `TextureAtlas.LOCATION_BLOCKS`, `19` sprites are generated:
  - Fast-mode opaque base: `frostedheart:snowy_leaves/<ns>/<path>/opaque`
  - Frosted bases for untinted pre-colored leaves (`tier` in `1..3`): `frostedheart:snowy_leaves/<ns>/<path>/t<tier>_frosted` (Fancy) and `.../t<tier>_frosted_opaque` (Fast)
  - Snow overlays (`tier` in `1..3`, `orientation` in `{top, side, bottom}`): `frostedheart:snowy_leaves/<ns>/<path>/t<tier>_<orientation>`
  - Draped `SIDE` overlays under snow cover (`tier` in `1..3`): `frostedheart:snowy_leaves/<ns>/<path>/t<tier>_side_draped`
- **Overlay, drape, and frost synthesis (`SnowyLeafTextureGenerator`):**
  - Operates on row-major ABGR32 arrays with texture-resolution scaling (`scaleX = max(1, width / 16)`, `scaleY = max(1, height / 16)`).
  - Grows monotonic snow masks (`tier 1 subset tier 2 subset tier 3`) across opaque leaf pixels (`alpha >= 128`) using a deterministic FNV-1a seeded greedy cluster-cap pass accelerated with a lazy max-heap and union-find clump tracking. `SIDE` favors exposed upper edges of foliage clusters with vertical stacking (`MAX_RUN = 5`, `STACK_BONUS = 0.22`), `TOP` grows organic cushions (`MAX_CLUMP = 6`), and `BOTTOM` applies a light clinging dusting.
  - Target snow fractions of opaque leaf pixels (`SnowyLeafOrientation`):
    - `TOP`: `0.26`, `0.54`, `0.80`
    - `SIDE`: `0.26`, `0.54`, `0.80`
    - `BOTTOM`: `0.06`, `0.16`, `0.30`
  - On `TOP` and `SIDE` tiers `2..3`, a single non-cascading pass bridges transparent 1-texel pinholes surrounded on at least `3` orthogonal sides by opaque snowy foliage, turning dense pads into solid snow cushions while preserving open cutout silhouettes and strict tier subset monotonicity.
  - Shades snow across a vanilla cyan-white ramp (`SHADED RGB(170, 205, 214)` -> `MID RGB(218, 239, 242)` -> `CREST RGB(255, 255, 255)`) using a periodic 2-octave branch-mound heightfield combined with smoothed leaf relief (`computeBranchMoundField`), directional bump slopes, vertical pad curvature (`distAbove` / `distBelow`), concave pinhole shading, and crystalline crest sparkles. Transparent pixels keep `alpha = 0` with mid snow RGB `(218, 239, 242)` to prevent dark filtering fringes.
  - `generateDrapedSideOverlay` adds a contoured scalloped hanging snow band (`1..2 / 2..4 / 3..6` px across tiers `1..3`, bridging holes inside the top band with a `1`-row clear separation below the shaded lip) matching vanilla `grass_block_snow`.
  - Cold dark-evergreen foliage frost (`desaturate 0.25 / 0.48 / 0.65`, `whiten 0.03 / 0.07 / 0.12` toward `RGB(175, 200, 218)`) is computed via `frostTintRgb` (preserving `-1`) for biome-tinted leaves and `generateFrostedBase` for untinted pre-colored leaves.
  - Fast-mode opaque base copies source RGB verbatim and forces `alpha = 255`.
- **Coverage-preserving mipmaps (`SnowyLeafMipmapGenerator`):**
  - Averages snowy texels in linear RGB (`gamma = 2.2`) so distant snow stays bright cyan-white instead of darkening into gray.
  - Ranks mip texels with non-zero snow coverage (deterministic spatial hash tie-breaking) and activates the top `round(targetCoverage * mipTexelCount)` texels (`alpha = 255`), preserving distant Tier 1-3 visibility and monotonic density across mip levels (`1x1` threshold `0.35`).

## 4. Client Atlas Injection And Zero-Bias Model Pipeline

- **Atlas injection (`SpriteResourceLoaderMixin_SnowyLeaves`, `SnowyLeafTextureDiscovery`, `SnowyLeafSpriteSource`, `SnowSpriteContents`):**
  - Appends `SnowyLeafSpriteSource.INSTANCE` when `SpriteResourceLoader.load` loads `minecraft:blocks`.
  - `SnowyLeafTextureDiscovery` scans registered snowable `LeavesBlock`s and walks blockstate `variants`/`multipart`, model `parent` chains, and Forge `children` sub-models to collect concrete leaf texture IDs.
  - `SnowyLeafSpriteSource` decodes each source texture once via a refcounted `LazyLoadedImage` (`19` references, guarded release on `get()` and `discard()`, frame-0 sizing via `AnimationMetadataSection.calculateFrameSize`), registering `7` plain `SpriteContents` (`opaque` + `6` frosted bases with standard leaf mipmaps) and `12` `SnowSpriteContents` (`9` base overlays + `3` draped side overlays overriding `increaseMipLevel` with `SnowyLeafMipmapGenerator`).
- **Model wrapping, `ModelData` drape, and foliage frost (`SnowyLeavesBakedModel`, `SnowyLeavesClientEvents`, `BlockColorsAccessor_SnowyLeaves`):**
  - On `RegisterColorHandlersEvent.Block` (`EventPriority.LOWEST`), `SnowyLeavesClientEvents.onRegisterBlockColors` inspects existing providers through `BlockColorsAccessor_SnowyLeaves` and re-registers wrapped `FrostedLeafBlockColor` instances for tinted snowable leaves via `event.register(...)`, so both vanilla rendering and Embeddium's `BlockColorsMixin` apply `SnowyLeafTextureGenerator.frostTintRgb`.
  - On `ModelEvent.ModifyBakingResult` (`EventPriority.LOWEST`), wraps every snowable `LeavesBlock` state with `snow > 0` in a deduplicated `SnowyLeavesBakedModel` (per `(baseModel, tier)` for static models, per `(multiPartModel, selectors, tier)` for `MultiPartBakedModel`). States with `snow == 0` keep their original `BakedModel`.
  - On `ModelEvent.BakingCompleted` (main thread, after `AtlasSet.StitchResult::upload`), calls `bakeQuads(blockAtlas)` on every unique wrapper, pre-baking Fancy/Fast undraped and draped quad tables via `SnowyLeafQuadMath.remapQuadVerticesUv` with zero vertex bias and `tintIndex = -1` on snow overlays. Base quads with `tintIndex < 0` (untinted pre-colored leaves such as `frostedheart:jack_pine_leaves` and `minecraft:azalea_leaves`) are remapped to the frosted base sprites.
  - `SnowyLeavesBakedModel.getModelData` checks `pos.above()` against `SnowyLeafRules.isSnowCoverForDrape` (`SnowLayerBlock` or `Blocks.SNOW_BLOCK`) using a `ThreadLocal<BlockPos.MutableBlockPos>` and static `DRAPED_MODEL_DATA` singleton (`0 B` allocation, no extra blockstate property).
  - Always returns `ChunkRenderTypeSet.of(RenderType.cutoutMipped())` (matching vanilla `minecraft:grass_block`). In `getQuads`, checks `ItemBlockRenderTypes.getRenderLayers(state).contains(RenderType.cutoutMipped())` and `DRAPED_PROPERTY` to select pre-baked immutable quad tables with `0 B` heap allocation (falling back to dynamic augmentation for `WeightedBakedModel`/custom `IDynamicBakedModel`, keeping secondary face decals cutout in Fast mode, and falling back to base quads whenever a generated sprite is absent).
  - Server block updates and snow-layer changes trigger client section remeshing via standard `ClientLevel.sendBlockUpdated` -> `LevelRenderer.blockChanged` (including across 16-block section boundaries for `pos.above()`) without requiring a `ModelManager` mixin.
