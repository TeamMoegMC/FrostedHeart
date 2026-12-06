# Snowy Leaves

- Status: `current` (source, GameTests, and Overworld `runClient` visuals verified; Embeddium Fast Leaves Quality, *Fabulous!*, and Oculus shaderpack toggles not separately recorded)
- Last verified: `2026-12-06`
- Scope: Purely visual, climate-reactive 4-tier snow accumulation across vanilla, FrostedHeart, and modded `LeavesBlock`s, including chunk-promotion worldgen, runtime snowfall and thawing, procedural texture and coverage-preserving mipmap synthesis, and zero-bias client model rendering.
- Code anchors:
  - Blockstate and mechanics (`com.teammoeg.frostedheart.content.climate.snowyleaves`): `SnowyLeaves`, `SnowyLeafRules`, `SnowyLeafWorldgen`, `LeavesBlockMixin_Snowy`, `ClimateBlockUpdates`
  - Pure-Java texture and UV math (`com.teammoeg.frostedheart.content.climate.snowyleaves.texture`): `SnowyLeafOrientation`, `SnowyLeafSpriteIds`, `SnowyLeafTextureGenerator`, `SnowyLeafMipmapGenerator`, `SnowyLeafQuadMath`
  - Client atlas and model pipeline (`com.teammoeg.frostedheart.content.climate.snowyleaves.client`): `SpriteResourceLoaderMixin_SnowyLeaves`, `SnowyLeafTextureDiscovery`, `SnowyLeafSpriteSource`, `SnowSpriteContents`, `SnowyLeavesBakedModel`, `SnowyLeavesClientEvents`
  - Mixin config: `src/main/resources/frostedheart.mixins.json` (`minecraft.climate.LeavesBlockMixin_Snowy`, `client.SpriteResourceLoaderMixin_SnowyLeaves`)
  - Tests (`frostedheart_snowy_leaves`): `SnowyLeavesGameTests`, `SnowyLeafTextureGameTests`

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

- **Sprite IDs (`SnowyLeafSpriteIds`):** For each discovered leaf texture `<ns>:<path>` on `TextureAtlas.LOCATION_BLOCKS`, `10` sprites are generated:
  - Fast-mode opaque base: `frostedheart:snowy_leaves/<ns>/<path>/opaque`
  - Snow overlays (`tier` in `1..3`, `orientation` in `{top, side, bottom}`): `frostedheart:snowy_leaves/<ns>/<path>/t<tier>_<orientation>`
- **Overlay synthesis (`SnowyLeafTextureGenerator`):**
  - Operates on row-major ABGR32 arrays; places snow strictly on opaque leaf pixels (`alpha >= 128`) so Fancy cutout holes stay transparent.
  - Ranks opaque pixels once per `(sourceSpriteId, orientation)` by `0.50 * noise + 0.25 * density3x3 + 0.15 * luminance` using deterministic FNV-1a seeded 2-octave wrapped value noise (`0.65`) plus per-texel hash (`0.35`). On `SIDE`, rank-normalizes the 2D score onto `[0, 1]` and adds `0.30 * (0.5 - v)` so vertical seams across stacked `3 -> 2 -> 1 -> 0` canopies blend smoothly.
  - Target snow fractions of opaque leaf pixels (`SnowyLeafOrientation`):
    - `TOP`: `0.30`, `0.62`, `0.90`
    - `SIDE`: `0.25`, `0.55`, `0.85`
    - `BOTTOM`: `0.15`, `0.38`, `0.68`
  - Rank thresholding guarantees `tier 1 subset tier 2 subset tier 3`. Snowy pixels are shaded in cool-white (`RGB(212, 225, 238)` to `RGB(246, 250, 255)`) with `alpha = 255`; transparent pixels keep `alpha = 0` with mid snow RGB `(232, 240, 248)` to prevent dark filtering fringes.
  - Fast-mode opaque base copies source RGB verbatim and forces `alpha = 255`.
- **Coverage-preserving mipmaps (`SnowyLeafMipmapGenerator`):**
  - Averages snowy texels in linear RGB (`gamma = 2.2`) so distant snow stays bright white instead of darkening into gray.
  - Ranks mip texels with non-zero snow coverage (deterministic spatial hash tie-breaking) and activates the top `round(targetCoverage * mipTexelCount)` texels (`alpha = 255`), preserving distant Tier 1-3 visibility and monotonic density across mip levels (`1x1` threshold `0.35`).

## 4. Client Atlas Injection And Zero-Bias Model Pipeline

- **Atlas injection (`SpriteResourceLoaderMixin_SnowyLeaves`, `SnowyLeafTextureDiscovery`, `SnowyLeafSpriteSource`, `SnowSpriteContents`):**
  - Appends `SnowyLeafSpriteSource.INSTANCE` when `SpriteResourceLoader.load` loads `minecraft:blocks`.
  - `SnowyLeafTextureDiscovery` scans registered snowable `LeavesBlock`s and walks blockstate `variants`/`multipart`, model `parent` chains, and Forge `children` sub-models to collect concrete leaf texture IDs.
  - `SnowyLeafSpriteSource` decodes each source texture once via a refcounted `LazyLoadedImage` (`10` references, guarded release on `get()` and `discard()`, frame-0 sizing via `AnimationMetadataSection.calculateFrameSize`), registering `1` plain `SpriteContents` (opaque base) and `9` `SnowSpriteContents` (overriding `increaseMipLevel` with `SnowyLeafMipmapGenerator`).
- **Model wrapping and rendering (`SnowyLeavesBakedModel`, `SnowyLeavesClientEvents`):**
  - On `ModelEvent.ModifyBakingResult` (`EventPriority.LOWEST`), wraps every snowable `LeavesBlock` state with `snow > 0` in a deduplicated `SnowyLeavesBakedModel` (per `(baseModel, tier)` for static models, per `(multiPartModel, selectors, tier)` for `MultiPartBakedModel`). States with `snow == 0` keep their original `BakedModel`.
  - On `ModelEvent.BakingCompleted` (main thread, after `AtlasSet.StitchResult::upload`), calls `bakeQuads(blockAtlas)` on every unique wrapper, remapping UVs via `SnowyLeafQuadMath.remapQuadVerticesUv` with zero vertex bias and `tintIndex = -1` on snow overlays.
  - Always returns `ChunkRenderTypeSet.of(RenderType.cutoutMipped())` (matching vanilla `minecraft:grass_block`). In `getQuads`, checks `ItemBlockRenderTypes.getRenderLayers(state).contains(RenderType.cutoutMipped())` to select pre-baked immutable `fancyQuads[7]` or `fastQuads[7]` with `0 B` heap allocation (falling back to dynamic augmentation for `WeightedBakedModel`/custom `IDynamicBakedModel`, keeping secondary face decals cutout in Fast mode, and falling back to base quads whenever a generated sprite is absent).
  - Server block updates trigger client section remeshing via standard `ClientLevel.sendBlockUpdated` -> `LevelRenderer.blockChanged` without requiring a `ModelManager` mixin.
