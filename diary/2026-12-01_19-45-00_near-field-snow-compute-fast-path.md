# Near-Field Snow OpenGL 4.3+ Compute Fast Path (Stage C)

- Time: `2026-12-01 19:45:00 +0200`
- Author: `Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done`, checked in game.
- Scope:
  - Added: `assets/frostedheart/shaders/snow_flake_update.comp`, `assets/frostedheart/shaders/snow_flake_look.comp`, `assets/frostedheart/shaders/snow_flakes_draw_indirect.glsl`
  - Changed: `SnowFlakes`, `FHShaders`, `SnowfallRenderer`, `SnowFlakesGameTests`, `LampLightGameTests`, `docs/climate/calculated-sky.md`

## Completed

**Why.** After weather optimization pass 1 (`1.383 ms` worst-case night blizzard at 1080p), near-field snowfall was the largest remaining GPU pillar (`0.444 ms` across `motion 0.157`, `look 0.049`, `compact 0.030`, `near behind 0.055`, `near draw 0.153`), still running the OpenGL 4.0/4.1 MRT + transform-feedback + geometry-shader pipeline while far-field snow already used OpenGL 4.3+ compute and `glDrawArraysIndirect`.

**What changed.**
- **In-place SoA state SSBO and deferred fallback VRAM (`SnowFlakes`, `SnowfallRenderer`):**
  - Stored near flake states, splats, and velocities in a single 6.0 MB `nearStateSoaBuffer` (`3 * 131,072` contiguous `vec4` slices, 1 SSBO binding, keeping existing `COMPUTE_SSBO_SLOTS = 6` and `DRAW_SSBO_SLOTS = 2` gates unchanged).
  - Deferred allocation of the 20.0 MB OpenGL 4.0/4.1 near fallback textures, framebuffers, and transform-feedback objects (`ensureNearFallbackResources`) until fallback actually runs, matching far-field lazy allocation (`prepareState` creates only the shared `emptyVertexArray`).
- **Single-pass in-place motion compute (`snow_flake_update.comp`, `FHShaders.getSnowNearComputeUpdate`):**
  - Updates all `131,072` slots in 64-thread workgroups (`2048` groups) in place across `nearStateSoaBuffer`, reproducing `snow_flake_update.fsh` across falling flakes, blowing grains, exponential drag, two-scale turbulence, collision substeps, volumetric six-face re-entry, and 3-zone `snowEntryOccluded` while skipping writes to unchanged empty splats.
  - Note on iteration: an initial two-pass split (`motion` + `COMMAND_BARRIER_BIT` + indirect compacted `reenter`) regressed `motion` from `0.157 ms` to `0.176 ms` because the barrier drained the GPU and serialized the low-occupancy re-entry tail with no normal advection warps left to hide texture latency. Collapsing back to a single-pass in-place compute shader removed the pipeline drain and dropped `motion` to `0.120 ms` (`-24%`).
- **Fused look and shared-memory compaction (`snow_flake_look.comp`, `FHShaders.getSnowNearComputeLook`):**
  - Evaluates flake and splat visibility, shelter, lee, `16x16` Hi-Z `depthTiles` occlusion and `behindTranslucent`, `LAMP_NEAR_CASCADES_ONLY` lamp lighting, and `froxelExcessAndLampAtDistance` fog inscatter with an idle-gap workgroup early-out (`[fallingInstances, blowingGrainStart)`).
  - Compacts surviving records directly into full `131,072`-capacity SSBOs: `NearDot` (32 B, `4.0 MB`), `NearShape` (48 B, `6.0 MB`, precomputing `cos`/`sin`/`squash`/`mipLevel`), `NearSplat` (64 B, `8.0 MB`, pre-projected clip-space center and tangent steps with scaled `drawReach / cullReach`), three disjoint `131,072`-entry behind-translucent index partitions (`1.5 MB`), and six `DrawArraysIndirectCommand` structs in a 128-byte `nearControlBuffer` (`32` ints), eliminating the `snow_flakes_compact.glsl` transform-feedback pass.
- **Geometry-shader-free indirect draw (`snow_flakes_draw_indirect.glsl`, `FHShaders.getSnowNearDraw*`):**
  - Six specialized VS+FS variants (`NEAR_DRAW_DOT`, `NEAR_DRAW_SHAPE`, `NEAR_DRAW_SPLAT` x foreground / `CLIP_TRANSLUCENT`), expanding quads directly from `gl_VertexID` via `glDrawArraysIndirect(GL_TRIANGLES, 6 * N, 1)` with zero geometry shaders and zero `depthTiles` fetches. Draws splats, then lean pure-dot flakes (zero `flakeShapes` fetch, squared-distance discard), then shaped flakes.
- **State, barriers, warmup, and failure fallback (`SnowfallRenderer`):**
  - Saves and restores SSBO and indirect-buffer bindings whenever either near or far compute is active or ran in the last update (`useFarCompute() || farLastUsedCompute || useNearCompute() || nearLastUsedCompute`).
  - Issues `GL_SHADER_STORAGE_BARRIER_BIT` between update and look, and `GL_SHADER_STORAGE_BARRIER_BIT | GL_COMMAND_BARRIER_BIT | GL_BUFFER_UPDATE_BARRIER_BIT` after look (and after far generate) before indirect draws and next-frame `glBufferSubData` control resets.
  - Selects the draw backend strictly from `nearLastUsedCompute`. Mid-update compute failures immediately initialize and run the GL 4.1 fallback with `fill = true` on the same frame so no garbage frame is drawn; draw-stage compute failures (both near and far) catch, log once, switch to fallback (`stateFilled = false` for near), and skip that backend for the single frame instead of turning off all snowfall.
  - `/calculatedSky snow compute [auto|on|off]` switches both near and far paths live (resetting `stateFilled = false` so the newly active backend cleanly refills even while paused), and `/calculatedSky snow` reports `[compute]` or `[fallback]` for near snow.
  - Warms all Stage C programs inside existing `warmupMotionProgram`, `warmupLookProgram`, `warmupCompactProgram`, and `warmupDrawProgram` slots without increasing `WeatherFogRenderer.SHADER_WARMUP_STEPS`.

**Gameplay effect.** Client rendering only. No change to gameplay, saves, networking, or configs. Note that workgroup atomic compaction and drawing pure dots before shaped flakes do not preserve strict GL 4.1 per-index blend order where overlapping flakes cross, matching Stage A's accepted trade-off; in-game exploration showed clean visuals with no perceptible shimmering.

## Validation

- Shader checks (`glslangValidator` with `FHShaders` defines and prepend order): `27` of `27` checks passed with zero errors or warnings (`snow_flake_update.comp`, `snow_flake_look.comp`, all `12` VS/FS stages of `snow_flakes_draw_indirect.glsl`, plus existing weather/snow shaders).
- Build (`agent-tools/build.sh`): `compileJava` and `compileGameTestJava` succeeded.
- GameTests (`agent-tools/gametest.sh`): `310` of `310` passed across `frostedheart_weather,frostedheart_calculated_sky` on the initial pass, and `209` of `209` passed in `frostedheart_weather` after collapsing to single-pass `snow_flake_update.comp` and adding the reviewer fixes.
- New / updated GameTests:
  - `SnowFlakesGameTests.nearComputeConstantsAndPackingAreExact`: checks `SHAPE_COUNT <= 64`, full `CAPACITY` capacities, SoA/behind-index/control offsets, and shape/splat bit-packing round-trips.
  - `SnowFlakesGameTests.nearComputeShaderConstantsAndContractsMatchJava`: checks GLSL/Java constant parity across `snow_flake_update.comp`, `snow_flake_look.comp`, and `snow_flakes_draw_indirect.glsl`, 64-thread workgroup layouts, `snowEntryOccluded` presence, and zero `GEOMETRY_SHADER` / zero `depthTiles` in indirect draw.
  - `LampLightGameTests.nearSnowLampLightStaysInsideTheCascadesItReads`: added `snow_flake_look.comp` to the `froxelExcessAndLampAtDistance`, `lampLiftMax`, and `SNOW_SPLAT_SHARE_REACH` checks.
- Independent code review: checked physics parity, packing, barriers, GL state save/restore, mid-update fallback recovery, and allocations; both findings (draw-time fallback try/catch for near and far compute draws, and `GL_BUFFER_UPDATE_BARRIER_BIT` before control resets) were folded in.
- In-game timing (`runClient`, 1080p fullscreen worst-case night blizzard over river ice, `91016` falling + `40056` blowing flakes at `box 20`, tier `2`, far `3` shells to `80` blocks, means over `120` frames):
  - `motion`: `0.157 -> 0.120 ms` GPU (`-24%`), `0.028 -> 0.015 ms` CPU.
  - `look + compact`: `0.079 -> 0.065 ms` GPU (`-18%`; `look 0.062`, overhead `0.003`, `0.030 ms` TF compact removed).
  - `near behind`: `0.055 -> 0.042 ms` GPU (`-24%`).
  - `near draw`: `0.153 -> 0.147 ms` GPU (`-4%`).
  - Near snow subtotal: `0.444 -> 0.374 ms` GPU (`-16%`, `-0.070 ms`).
  - Snowfall total: `0.740 -> 0.658 ms` GPU (`update 0.384 -> 0.332`, `behind 0.082 -> 0.061`, `draw 0.274 -> 0.265`; vs `0.977 ms` full GL 4.1 fallback).
  - Total weather (fog `0.641` + snowfall `0.658`): `1.383 -> 1.299 ms` GPU (`-0.126 ms` vs `1.425 ms` post-lamp-froxels baseline), `0 B` snowfall allocations in the last frame, zero GL errors, clean visuals across world exploration.

## Documentation

- `docs/climate/calculated-sky.md`: updated `Last verified`, `Primary code anchors`, near-field snowfall compute pipeline details, and `SnowFlakesGameTests` summary.

## Remaining

- `0.299 ms` remains to the `1.000 ms` worst-case 1080p weather budget, with Lamp Froxels (`lamp glow 0.202 ms`) and fog `inject` (`0.239 ms`) scheduled next.
