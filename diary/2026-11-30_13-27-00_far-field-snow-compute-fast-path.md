# OpenGL 4.3+ Far-Field Snowfall Compute Shader Fast Path

- Time: `2026-11-30 13:27:00 +0200`
- Author: `Google Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done`, checked in game.
- Scope:
  - Added: `assets/frostedheart/shaders/snow_far_cull.comp`, `assets/frostedheart/shaders/snow_far_generate.comp`, `assets/frostedheart/shaders/snow_far_draw_indirect.glsl`
  - Changed: `SnowFarField`, `FHShaders`, `SnowfallRenderer`, `CalculatedSkyClientCommand`, `SnowFarFieldGameTests`, `docs/climate/calculated-sky.md`

## Completed

**Why.** On the OpenGL 4.0/4.1 far-field snowfall path (required for macOS compatibility), Pass 2A rasterizes every candidate cell batch into a `1024 x 2048` three-MRT framebuffer (`32 MB` VRAM, including zero writes for culled candidates), Pass 2B compacts surviving texels through transform feedback, and Pass 3 runs a geometry shader over all visible flakes on both foreground and behind-translucent draws (`0.607 ms` worst-case far snow at 1080p). On Windows and Linux (OpenGL 4.3+), compute shaders, SSBOs, and indirect draws eliminate the MRT atlas, Pass 2B compaction, geometry shaders, and non-behind vertex scans.

**What changed.**
- **Plain-Java compute constants and packing twin (`SnowFarField.java`):**
  - Added compute workgroup sizes (`64`), `COMPUTE_BATCHES_PER_GROUP = 2`, `COMPUTE_SHAPE_CAPACITY = 131072`, 32-byte `FarFlake` record size, 96-byte `FarControlBuffer` indirect command offsets (`0`, `16`, `32`, `48`, `64`), shape-metadata packing constants (`16`-bit FP16 `dotAlpha` | `10`-bit `shapeWeight` | `6`-bit `shapeIndex`), `computeCullGroupCount`, `computeGenerateGroupCount` (capped at `32768 <= 65535`), and `packShapeMeta`/`unpackShape*` helpers.
- **OpenGL 4.3+ compute and indirect draw shaders (`snow_far_cull.comp`, `snow_far_generate.comp`, `snow_far_draw_indirect.glsl`):**
  - `snow_far_cull.comp`: 64-thread workgroup cell culling with shared-memory compaction into `farCellKeys` (`65536` uints) and overflow-safe `atomicMax` update of `dispatchGroupsX` (`<= 32768`).
  - `snow_far_generate.comp`: 64-thread `glDispatchComputeIndirect` pass expanding two 32-flake batches per workgroup and compacting surviving flakes directly into 32-byte (`2 x uvec4`) `farDots` (`524288` capacity) and `farShapes` (`131072` capacity) SSBOs, appending 4-byte slot indices to `farBehindDotIndices`/`farBehindShapeIndices` when `hasTranslucentDepth != 0`, and updating all four `DrawArraysIndirectCommand` vertex counts in `farControlBuffer`.
  - `snow_far_draw_indirect.glsl`: geometry-shader-free vertex + fragment draw using non-instanced `glDrawArraysIndirect(GL_TRIANGLES, 6 * N, 1)`, compiled into four specialized variants (`dotForeground`, `dotBehind`, `shapeForeground`, `shapeBehind`) with radius-normalized coordinates on the pure-ALU dot path.
- **Shader loaders, capability gating, lazy fallback, and A/B command (`FHShaders.java`, `SnowfallRenderer.java`, `CalculatedSkyClientCommand.java`):**
  - Added reload-safe `FHShaders.ComputeShader` wrappers and lazy loaders/reload listeners for `snow_far_cull.comp`, `snow_far_generate.comp`, and all four `snow_far_draw_indirect.glsl` variants.
  - Added OpenGL 4.3 capability and limit checks (`GL_MAX_COMPUTE_TEXTURE_IMAGE_UNITS >= 16`, `GL_MAX_COMPUTE_SHADER_STORAGE_BLOCKS >= 6`, `GL_MAX_VERTEX_SHADER_STORAGE_BLOCKS >= 2`, `GL_MAX_COMPUTE_WORK_GROUP_INVOCATIONS >= 64`, `GL_MAX_COMPUTE_SHARED_MEMORY_SIZE >= 1024`, `GL_MAX_COMPUTE_WORK_GROUP_COUNT[0] >= 32768`) with automatic transparent fallback to the OpenGL 4.0/4.1 path on unsupported GPUs or runtime errors.
  - Deferred both compute SSBOs (`~22.75 MB`) and fallback MRT/TF resources (`~34.25 MB`) to lazy first-use allocation so Windows/Linux save `~11.5 MB` net VRAM unless fallback is activated.
  - Added zero-allocation save/restore of generic and indexed SSBO bindings (`buffer`, `start`, `size`), `GL_DISPATCH_INDIRECT_BUFFER`, and `GL_DRAW_INDIRECT_BUFFER`, updated shader warmup steps `14..17` to warm only the active backend, added `[compute]`/`[fallback]` reporting to `/calculatedSky snow`, and added `/calculatedSky snow compute [auto|on|off]` for live in-game A/B comparison.
- **Tests (`SnowFarFieldGameTests.java`):**
  - Added `computeDispatchCountsAndShapeMetaPackingAreExact` and constant/structure verification across `snow_far_cull.comp`, `snow_far_generate.comp`, and `snow_far_draw_indirect.glsl`.

**Gameplay effect.** Client rendering only; no visual, gameplay, config, server, packet, or save changes. Preserves the OpenGL 4.0/4.1 path unchanged for macOS and older OpenGL drivers.

## Validation

- Shader validation (`glslangValidator -l` and `agent-tools/glsl-check.sh`): all 10 GLSL 4.30 stages compiled and all 4 indirect draw programs linked cleanly with zero warnings or errors.
- Build and GameTests (`agent-tools/build.sh`, `agent-tools/gametest.sh frostedheart_weather,frostedheart_calculated_sky`): all `313` required tests passed (`201` in `frostedheart_weather`, `112` in `frostedheart_calculated_sky`).
- Checked in game (`runClient`) at the 1080p fullscreen worst-case blizzard spot (`integrate = 0.027 ms`, max clocks, `0 bytes/frame` allocated, zero GL errors) with same-spot live A/B toggle (`/calculatedSky snow compute off` vs `auto`):
  - Far `update`: `0.347 ms -> 0.127 ms` (`-0.220 ms`, `2.73x` faster; CPU `0.063 -> 0.031 ms`).
  - Far `behind`: `0.053 ms -> 0.030 ms` (`-0.023 ms`, `1.77x` faster).
  - Far `draw`: `0.207 ms -> 0.202 ms` (`-0.005 ms`; confirms `far draw` is ROP/alpha-blending overdraw bound).
  - Far snow subtotal: `0.607 ms -> 0.359 ms` (`-0.248 ms`, `-40.9%`); snowfall total `1.092 ms -> 0.850 ms` (`-0.242 ms`, `-22.2%`; `0.788 ms` at a slightly different angle, grand total weather `~1.37 - 1.43 ms`).

## Documentation

- `docs/climate/calculated-sky.md`: updated verification header, code anchors, OpenGL 4.3+ far-field compute fast-path architecture and `/calculatedSky snow compute` command, and `SnowFarFieldGameTests` summary.

## Remaining

- Evaluate OpenGL 4.3+ compute fast paths for froxel fog (`inject + integrate`) and near-field snowfall (`look`/compact/motion) to bring worst-case 1080p blizzard weather GPU time within the `1.000 ms` budget.
