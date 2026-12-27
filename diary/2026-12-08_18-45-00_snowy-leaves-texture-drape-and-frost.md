# Snowy Leaves Cushioned Textures, Hanging Drape, And Foliage Frost

- Time: `2026-12-08 18:45:00 +0200`
- Author: `Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done` (heavy-winter cushioned overlay synthesis, `ModelData`-driven hanging side drape, progressive cold foliage frost for tinted and untinted leaves, living documentation, GameTests, and Overworld `runClient` visuals verified; full graphics compatibility matrix remains open).
- Scope:
  - Added: `BlockColorsAccessor_SnowyLeaves`, `diary/2026-12-08_18-45-00_snowy-leaves-texture-drape-and-frost.md`
  - Modified: `SnowyLeafOrientation`, `SnowyLeafSpriteIds`, `SnowyLeafTextureGenerator`, `SnowyLeafRules`, `SnowyLeafSpriteSource`, `SnowyLeavesBakedModel`, `SnowyLeavesClientEvents`, `frostedheart.mixins.json`, `SnowyLeafTextureGameTests`, `docs/climate/snowy-leaves.md`

## Completed

**Why.** On dense winter canopies, sparse uniform snow overlays over untinted bright green foliage left trees reading too green beneath stacked snow layers, while large snow patches needed sculpted 3D branch shading so heavy tiers do not read as flat white stickers.

**What changed.**
- **Pure-Java cushioned snow synthesis, drape, and foliage frost (`SnowyLeafOrientation`, `SnowyLeafSpriteIds`, `SnowyLeafTextureGenerator`, `SnowyLeafRules`):**
  - Updated target opaque-pixel snow fractions in `SnowyLeafOrientation` to `0.26 / 0.54 / 0.80` for `TOP` and `SIDE`, and `0.06 / 0.16 / 0.30` for `BOTTOM`.
  - Replaced the overlay generator in `SnowyLeafTextureGenerator` with a lazy max-heap and union-find greedy cluster-cap algorithm that stays fast on high-resolution resource packs and scales neighbor offsets with texture size (`scaleX = max(1, width / 16)`, `scaleY = max(1, height / 16)`).
  - Added a single non-cascading enclosed-pinhole bridging pass on `TOP` and `SIDE` tiers `2..3` (filling only transparent 1-texel pinholes surrounded on at least 3 orthogonal sides by opaque snowy foliage) so heavy cushions read solid while keeping outer Fancy cutout silhouettes transparent and preserving strict `tier 1 subset tier 2 subset tier 3` monotonicity.
  - Added periodic 2-octave branch-mound bump shading (`computeBranchMoundField`), vertical pad-profile curvature, and concave pinhole shading across the vanilla cyan-white snow ramp (`SHADED (170, 205, 214)` -> `MID (218, 239, 242)` -> `CREST (255, 255, 255)`) so wide snow cushions and thick drapes show rounded sunlit crests and cool shadowed undersides rather than uniform flat patches.
  - Added `generateDrapedSideOverlay` (`1..2 / 2..4 / 3..6` px contoured hanging snow band under snow layers with a 1-row clear separation below the shaded lip) and `SnowyLeafRules.isSnowCoverForDrape` (`SnowLayerBlock` or `Blocks.SNOW_BLOCK`).
  - Added cold dark-evergreen foliage frosting (`desaturate 0.25 / 0.48 / 0.65`, `whiten 0.03 / 0.07 / 0.12` toward `(175, 200, 218)`) via `frostTintRgb` (preserving `-1`) and `generateFrostedBase` (for untinted pre-colored leaves).
  - Expanded `SnowyLeafSpriteIds` to `19` generated sprites per discovered leaf texture (`opaque`, `3` Fancy frosted bases, `3` Fast opaque frosted bases, `9` base snow overlays, and `3` draped side overlays).
- **Client atlas sprites, `ModelData` drape, and `BlockColors` frost (`SnowyLeafSpriteSource`, `SnowyLeavesBakedModel`, `SnowyLeavesClientEvents`, `BlockColorsAccessor_SnowyLeaves`, `frostedheart.mixins.json`):**
  - Updated `SnowyLeafSpriteSource` to register all `19` sprites per leaf texture against a matching refcounted `LazyLoadedImage` (standard leaf mipmaps on frosted bases, `SnowSpriteContents` coverage-preserving mipmaps on snow and draped overlays).
  - Updated `SnowyLeavesBakedModel` to pre-bake Fancy/Fast undraped and draped quad tables, query `pos.above()` in `getModelData` using a `ThreadLocal<BlockPos.MutableBlockPos>` and static `DRAPED_MODEL_DATA` singleton (`0 B` allocation, no new blockstate property), and remap untinted base quads (`tintIndex < 0`, such as `frostedheart:jack_pine_leaves` and `minecraft:azalea_leaves`) to the frosted base sprites.
  - Added `BlockColorsAccessor_SnowyLeaves` and `SnowyLeavesClientEvents.onRegisterBlockColors` (`EventPriority.LOWEST`) to wrap existing tinted leaf `BlockColor` providers through `event.register(...)`, so both vanilla rendering and Embeddium's `BlockColorsMixin` apply the progressive frost tint automatically.
- **GameTests (`SnowyLeafTextureGameTests`):**
  - Updated tests to verify upper-edge cap preference, enclosed-pinhole-only bridging, strict subset monotonicity, opaque-leaf handling, draped top-band behavior, minimum crest-to-shadow shading contrast (`>= 45` red span) across tier-3 `SIDE`/`TOP`/draped blotches, progressive frost tint and frosted base behavior, vanilla-palette mipmap brightness, and all `19` sprite IDs.

**Decisions.**
- Used Forge `ModelData` (`pos.above()` lookup at chunk mesh time) for the snow-layer drape instead of adding a second blockstate property on `LeavesBlock`, avoiding doubling leaf state counts from `112` to `224` per block while staying within vanilla's 2-block `RenderChunkRegion` border and automatic neighbor section dirtying.
- Kept whitening low (`0.03 / 0.07 / 0.12`) while increasing desaturation (`0.25 / 0.48 / 0.65`) so winter foliage stays dark evergreen behind white snow rather than washing out into light gray.
- Wrapped tinted leaf `BlockColor` providers via `RegisterColorHandlersEvent.Block` (`event.register`) rather than intercepting `BlockColors.getColor`, ensuring Embeddium's color provider registry honors the wrapped handler without an Embeddium-specific mixin.

**Gameplay effect.** Purely visual upgrade to snowy leaf density, snow-layer draping, rounded snow shading, and cold foliage frosting. No blockstate count increase, no worldgen or runtime climate rule changes, and no save or gameplay impact.

**Documentation impact.** Updated [docs/climate/snowy-leaves.md](../docs/climate/snowy-leaves.md) to reflect the `19`-sprite layout, cushioned/draped/frosted synthesis, `ModelData` drape pipeline, and `BlockColors` frost wrapper.

## Validation

- Build (`compileJava`, `compileGameTestJava`): succeeded (`0` errors); verified `BlockColorsAccessor_SnowyLeaves` mapped `blockColors` to `f_92571_:Ljava/util/Map;` in `chorda.refmap.json`.
- GameTests (`frostedheart_snowy_leaves`): `14` of `14` passed on the dedicated GameTest server.
- Client (`runClient`): visually inspected and approved in Overworld winter forests (heavy snow cushion density, rounded shading across large blotches, scalloped drape under snow layers, and cold foliage frosting across canopy tiers). Full graphics compatibility matrix (Fast Leaves Quality, *Fabulous!*, Embeddium off, Oculus shaderpack toggling, `F3+T` reload) remains open.
