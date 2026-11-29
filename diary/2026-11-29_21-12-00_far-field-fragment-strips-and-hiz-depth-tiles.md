# Far-Field Snowfall Fragment-Strip Pipeline and Hi-Z Depth Tile Culling

- Time: `2026-11-29 21:12:00 +0200`
- Author: `Google Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done`, checked in game.
- Scope:
  - Added: `assets/frostedheart/shaders/snow_far_compact.glsl`, `assets/frostedheart/shaders/snow_depth_tiles.fsh`
  - Changed: `SnowFarField`, `SnowfallRenderer`, `FHShaders`, `WeatherFogRenderer`, `assets/frostedheart/shaders/snow_far_generate.glsl`, `assets/frostedheart/shaders/snow_far_draw.glsl`, `assets/frostedheart/shaders/snow_flakes_draw.glsl`, `SnowFarFieldGameTests`, `docs/climate/calculated-sky.md`

## Completed

**Why.** GPU timing in a worst-case blizzard (`91,105` falling + `39,967` blowing near flakes, `box 20` tier 2, `3` far shells out to `80` blocks at 1080p fullscreen max clocks) showed total weather rendering at `4.222 ms` (`0.574 ms` fog + `3.648 ms` snowfall), dominated by two bottlenecks:
1. Far-field Pass 2 (`snow_far_generate.glsl`) took `2.732 ms` (`64.7%` of total weather GPU time) because expanding up to `32` flakes per invocation in a `384`-component Geometry Shader with `14` texture fetches crushed SM occupancy.
2. Behind-translucent snow draws (`0.303 ms`: `0.217 ms` far + `0.086 ms` near) expanded every visible flake in the Geometry Shader and only rejected non-translucent screen areas in the Fragment Shader.

**What changed.**
- **Fragment-shader Pass 2A + 1-`uint` Pass 2B compaction (`SnowFarField.java`, `SnowfallRenderer.java`, `FHShaders.java`, `WeatherFogRenderer.java`, `snow_far_generate.glsl`, `snow_far_compact.glsl`, `snow_far_draw.glsl`):**
  - Replaced Pass 2's 32-vertex heavy Geometry Shader with a minimal 4-vertex Geometry Shader that maps each surviving Pass 1 cell-batch key 1-to-1 to a non-overlapping `32 x 1` pixel strip inside a `1024 x 1024` three-MRT framebuffer (`farGenerateFramebuffer`: `RGBA32F` `farDrawPosRadius`, `RGBA32F` `farDrawStreakCluster`, `RGBA16F` `farDrawColorWeight`, capacity `32,768` strips matching `CELL_TF_CAPACITY`).
  - Moved all per-flake generation, shelter, lee, cavity, lighting, and froxel fog evaluation into parallel Fragment Shader warps using `15` texture units (staying within OpenGL 4.0/4.1's `16`-sampler limit). Every valid strip is always rasterized and culled pixels write `vec4(0.0)` to all three outputs (never `discard`) so previous-frame texels are overwritten without clearing.
  - Added Pass 2B (`snow_far_compact.glsl`), running via `glDrawTransformFeedback` over only Pass 1's active strips (after unbinding `farGenerateFramebuffer`) to emit 1-`uint` packed texel coordinates `(y << 10) | x` into `farVisibleTransformFeedback` (shrinking `farVisibleBuffer` from `12 MB` to `1 MB`).
  - Updated Pass 3 (`snow_far_draw.glsl`) to read `in uint farVisibleTexel` and `texelFetch` the three MRT attachments, and bumped `WeatherFogRenderer.SHADER_WARMUP_STEPS` from `17` to `19` to warm up `FarCompactProgram` and `DepthTilesProgram`.
- **Two-step `16 x 16` Hi-Z depth tile pyramid and vertex-stage early culling (`snow_depth_tiles.fsh`, `SnowfallRenderer.java`, `snow_far_generate.glsl`, `snow_far_draw.glsl`, `snow_flakes_draw.glsl`):**
  - Added `snow_depth_tiles.fsh`, building a resizable `RG32F` `16 x 16` tile pyramid in two `4 x 4` passes with `.r` = conservative max opaque depth and `.g` = conservative min effective translucent depth (`tDepth < opaqueDepth ? tDepth : 1.0`, matching `TranslucentFogTarget`'s pre-copied opaque depth so non-translucent tiles stay `1.0`).
  - Pass 2A (`snow_far_generate.glsl`) conservatively culls far flakes behind `maxOpaqueDepth` ahead of lamp and froxel fog lookups; `snow_far_draw.glsl` and `snow_flakes_draw.glsl` early-cull quads (including 4-corner depth bounds on 3D splats and long blizzard streaks up to `8` tiles) in the Vertex Shader while preserving exact per-pixel fragment checks on surviving and oversized quads.
- **Zero snowfall CPU allocations (`SnowfallRenderer.java`):**
  - Cached `FlakeShapeSet.ShapeCategory.values()` in `SHAPE_CATEGORIES`, reducing per-frame snowfall allocations from `80 bytes` to `0 bytes`.

**Gameplay effect.** Client rendering only; no visual, gameplay, server, packet, or save changes.

## Validation

- Shader validation (`glslangValidator`): all `14` GLSL 1.50 stages compiled cleanly and all `5` multi-stage programs linked cleanly.
- Build and GameTests (`agent-tools/build.sh`, `agent-tools/gametest.sh frostedheart_weather,frostedheart_calculated_sky`): all `312` required tests passed (`200` in `frostedheart_weather`, `112` in `frostedheart_calculated_sky`), including new `SnowFarFieldGameTests.stripAtlasTexelPackingAndDepthTileDimensions` and expanded shader constant checks across all five snow shaders.
- Checked in game (`runClient`) at the same worst-case blizzard spot (1080p fullscreen max clocks, `integrate = 0.028 ms`):
  - Far `update`: `2.732 ms -> 0.332 ms` (`8.2x` faster).
  - Snow `behind`: `0.303 ms -> 0.136 ms` (`far behind 0.217 -> 0.074 ms`, `near behind 0.086 -> 0.062 ms`).
  - Hi-Z `depth` tiles: `0.062 ms`.
  - Snowfall subtotal: `3.648 ms -> 1.148 ms` (`-2.500 ms`, `-68.5%`); grand total weather GPU time: `4.222 ms -> 1.717 ms` (`-2.505 ms`, `-59.3%`); snowfall CPU allocations: `0 bytes/frame`.

## Documentation

- `docs/climate/calculated-sky.md`: updated far-field pipeline stages, Hi-Z depth tile culling, shader warmup count (`19`), primary code anchors, and `SnowFarFieldGameTests` summary.

## Remaining

- Optimize fog `inject` (`0.266 ms`), eliminate the remaining per-frame fog CPU allocation (`1248 bytes`), and trim remaining snowfall GPU cost (`far update`, `far draw`, `near draw`, `near motion`) to bring worst-case total weather GPU time within the `1.000 ms` budget.
