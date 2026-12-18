# Lamp Froxels: The Lamp Light of the Fog in Front of the Snow

- Time: `2026-11-30 15:40:00 +0200`
- Author: `Claude Opus 5.5, supervised by empireu (outside contributor)`
- Status: `done`, checked in game.
- Scope:
  - Added: `assets/frostedheart/shaders/weather_fog_lamp_froxels.glsl`, `assets/frostedheart/shaders/weather_fog_lamp_froxels.comp`, `assets/frostedheart/shaders/weather_fog_lamp_froxels.fsh`
  - Changed: `LampFogMarch`, `LampFogPass`, `LampLightBinding`, `SnowfallRenderer`, `SnowFlakes`, `WeatherFogRenderer`, `FHShaders`, `CalculatedSkyClientCommand`, `lamp_light.glsl`, `weather_fog_excess.glsl`, `snow_flake_look.fsh`, `snow_far_generate.comp`, `snow_far_generate.glsl`, `LampLightGameTests`, `docs/climate/calculated-sky.md`

## Completed

**Why.** Near flakes, blowing grains, splats, and far flakes draw after the weather fog's composite. Their color takes the fog in front of them as `mix(snowColor, litColor * relativeColor, exp(-tau))` (`snowLitColor` in `snow_flake_look.fsh`, `farLitColor` in both far generate shaders), with the full froxel `tau` but without the lamp light that this fog scatters toward the eye. The terrain composite adds that light (`lampGlow` from `weather_fog_lamp.fsh`). So at night near torches, a passing wisp of blowing snow raised `tau` in front of the flakes and pulled them toward the dark fog color while the terrain behind them stayed lit, and the snow flickered dark.

**What changed.**
- **Lamp froxels (`LampFogPass`, `weather_fog_lamp_froxels.glsl`, `.comp`, `.fsh`):**
  - A `GL_TEXTURE_2D_ARRAY` of `R11F_G11F_B10F`, one texel per froxel column (`240 x 135` at 1080p with `fogFroxelDivisor` `8`) and one layer per slice boundary. Layer `k - 1` holds the lamp light marched along the column's center ray from the eye to boundary `k`. Linear filtering, clamped, one mip level, made on first use.
  - Built right after the lamp glow, inside `LampFogPass.draw` while the excesses (unit `7`) and cascades (units `9` to `13`) are still bound, only when that draw ran, `snowEnabled` is on, the mode is not `off`, and the build has not failed. `LampFogPass.activeFroxelTexture` gives the texture only in the frame that built it.
  - The march is `lampFogMarched` of `weather_fog_lamp.fsh` with the same constants and lifts. It reads the column's own excesses with `texelFetch` (4-boundary layer cache), cuts a piece at every boundary it crosses (no coarse skip on a cut piece), and hands each boundary the light marched so far, scaled to the fog's opacity there where the depth at the boundary lies below the running maximum. A column ends at the farthest opaque point its pixels can show, from the `16x16` Hi-Z tiles (`SnowfallRenderer.opaqueDepthTileTexture`). Boundaries past the end keep the light marched to it.
  - OpenGL 4.3: `weather_fog_lamp_froxels.comp`, one dispatch of `8x8` groups writing through image unit `0`, then `glMemoryBarrier(TEXTURE_FETCH | SHADER_IMAGE_ACCESS)`. It is used when the driver has `OpenGL43`, `16` compute texture units, an image uniform, `64` invocations per group, and `256` groups per side.
  - OpenGL 4.1: `weather_fog_lamp_froxels.fsh`, `ceil(slices / 7)` full-screen draws on the `cols x rows` grid. Each draw writes `7` layers through `glFramebufferTextureLayer` attachments and carries the light and the running optical depth to the next draw through two ping-pong `RGBA16F` textures on unit `2`. The framebuffers (up to `10`) and carries are made the first time the draws run, and attached again only when the grid changes.
  - A compute build that fails warns once and falls back to the draws for the session. A failing draw warns once and turns the froxels off for the session. `/calculatedSky on` and a mode pick clear both.
  - GL state: image unit `0` (bound back to `0` with `GL_READ_ONLY`/`GL_RGBA8` when nothing was bound), unit `1` and unit `2` 2D bindings, the 3D units `9` to `13`, and the draw framebuffer are set back. The viewport and program are left to the two callers, which reset both right after, as for the lamp glow.
  - `SkyDrawTimer` `froxelsTimer`, nested in the `PASS_LAMP_GLOW` segment of `FogPassTimer`.
- **Snow reads the froxels (`weather_fog_excess.glsl`, the three consumers, `SnowfallRenderer`):**
  - Behind `#ifdef LAMP_FROXEL_INSCATTER`, `froxelExcessAndLampAtDistance` returns the excess as `froxelExcessAtDistance` does and the lamp light blended between the same two boundaries. Before the first boundary the lamp light is the first boundary's light times `distance / boundary(1)`.
  - `snowLitColor` and both `farLitColor` add that light, held to `lampLiftMax * (1 - exp(-tau))`. `lampLiftMax` is the per-channel maximum over the `16` lifts times `fogLampLight` (`LampFogPass.shownMaxLift`).
  - Look pass: froxels on unit `13`. Far generate (draws and compute): unit `5`, the one unit their other textures leave free. `renderPass` saves and restores the 2D array bindings of units `5` and `13` with raw GL and all five 3D units `11` to `15` through its own `LampLightBinding`.
- **Look pass sampler budget (`lamp_light.glsl`, `LampLightBinding`, `SnowFlakes`):**
  - `LAMP_NEAR_CASCADES_ONLY` declares only `lampCascade0` and `lampCascade1` and caps the cascades `lampSharesAt` reads (`LAMP_READ_CASCADES = 2`). The uniform arrays keep their size.
  - `LampLightBinding(firstUnit, maxCascades)` binds, saves, and restores only that many units and gives the program `min(count, maxCascades)` cascades. The look program uses `SnowFlakes.LOOK_LAMP_CASCADES` (`2`), going from `16` to `14` units.
  - This changes no lamp light of the near snow: a near flake's center or a splat's lamp sample lies at most `32 + (1 + 4) * 1.5 + 0.5 = 40` blocks from the eye along each axis, and cascade `1`'s blend band starts at `52` blocks.
- **Java twin (`LampFogMarch`):** `marchFroxels` mirrors the compute shader and `marchFroxelPasses` the draws of `7` boundaries, both allocation-free. `froxelLampAtDistance` and `clampInscatter` mirror the consumers' read and clamp. `COARSE_SAFE_MARGIN` is public now for the constant check.
- **Command (`CalculatedSkyClientCommand`):** `/calculatedSky lamps froxels [auto|compute|fallback|off]` prints or picks the build. `/calculatedSky lamps` adds the mode and the timer. `/calculatedSky lamps selftest` adds a froxel self test on the active build: all slices of the `64` self-test rays against `marchFroxels`, read back with `glGetTexImage`, within `3%` of the brightest channel plus `0.002`.
- **Warmup (`WeatherFogRenderer`):** `SHADER_WARMUP_STEPS` `19` to `20`. Step `19` makes the program of the build that will run.

**Gameplay effect.** Client rendering only. At night near lamps in falling or blowing snow, flakes, grains, splats, and far flakes take the lamp light of the fog in front of them, as terrain already did, so wisps no longer darken them. No server, packet, config, or save change. By day, in dark wilderness, and with no lamp in view the build does not run.

## Validation

- Shader checks (`agent-tools/glsl-check.sh` with the `FHShaders` defines and prepend order): `17` of `17` checks passed with no warnings. They cover both new shaders, `snow_flake_look.fsh`, `snow_far_generate.comp`, both stages of `snow_far_generate.glsl` with and without the defines, the unchanged `weather_fog_lamp.fsh`, both composites, `diamond_dust.glsl`, `lamp_light_debug.glsl`, and `weather_fog_excess.glsl` with and without `LAMP_FROXEL_INSCATTER`.
- Build (`agent-tools/build.sh`): `compileJava` and `compileGameTestJava` succeeded with no warning in a changed file.
- GameTests (`agent-tools/gametest.sh frostedheart_weather,frostedheart_calculated_sky`): all `318` required tests passed (`206` in `frostedheart_weather`, `112` in `frostedheart_calculated_sky`), with no known failure listed in `agent-tools/known-gametest-failures.txt` showing up.
- New GameTests in `LampLightGameTests`:
  - `lampFroxelMarchOfAnEvenFieldGivesTheFogsOpacityAtEveryBoundary`: one march and passes of `7` give the lamp color times the fog's opacity at every boundary within `0.01%`, under rising depth, two falling depths, and depth thick enough to stop the march early. For the early stop the tolerance also allows the last `1/512` of the light.
  - `lampFroxelMarchGivesTheMarchToEveryBoundary`: `180` rays through two torches in open air: into the near torch, past it into the dark, and across a dark foreground to a torch `50` blocks away. Half of them end at walls short of the range, and all end at the ground as a column ends at the terrain. Every boundary matches `march` to it, or to the wall, within `5%` of the brightest channel plus `0.0005`. The march takes each piece's light at its middle, so the cuts at the boundaries shift it a little where the cell filter bends. Across a hard edge such as the ground, where the air share drops to `0`, the shift reaches a whole piece's light. The passes match one march within `0.01%`. A ray without a direction stays dark, and a warm froxel march allocates `0` bytes.
  - `lampFroxelReadGivesTheMarchBetweenBoundaries`: the read gives each boundary's own light, `0` at the eye, and the march within `1%` at `400` distances.
  - `lampFroxelShaderConstantsMatchTheMarch`: the include's constants against `LampFogMarch`, `LampLightCascade`, `LampLightField`, and `SnowFarField.DEPTH_TILE_SHIFT`, `FOG_FROXEL_NEAR`, the fallback's `7` slice outputs and carry, and the compute work group size.
  - `nearSnowLampLightStaysInsideTheCascadesItReads`: `LAMP_READ_CASCADES` matches `SnowFlakes.LOOK_LAMP_CASCADES`, the `40`-block reach lies below cascade `1`'s band start across and up, and the three consumers read `froxelExcessAndLampAtDistance` with `lampLiftMax` and no longer `froxelExcessAtDistance`.
- In game (`runClient`, empireu): the seven checks below passed.
  1. A flat torch yard in blowing snow (`/calculatedSky law wind 90`, `/calculatedSky law hoursSinceSnow 0`) at night, toggling `/calculatedSky lamps froxels off`, `compute`, and `fallback`.
  2. Standing in the dark looking toward a lit yard.
  3. Standing next to a torch looking out, watching the horizon for pops.
  4. A torch behind a 1-block wall.
  5. Daytime and dark wilderness.
  6. `/calculatedSky lamps selftest`.
  7. GPU timers, and `0` bytes allocated per frame.
- GPU timing (1080p, the blizzard scene of the earlier weather timings, far snow compute on, means over `120` frames): `lamp glow` with the froxel build `0.217 ms` (max `0.253 ms`) against `0.093 ms` before, so the froxels cost about `0.12 ms`. Fog total `0.689 ms`, snowfall `0.792 ms` with the look, far update, and far draw unchanged, weather total about `1.48 ms`. `0` bytes allocated in the last frame.

## Documentation

- `docs/climate/calculated-sky.md`: verification header, code anchors, the look pass sampler count, a lamp froxels bullet under the weather law, rows for `/calculatedSky lamps`, `lamps selftest`, and `lamps froxels`, and the `LampLightGameTests` summary.

## Remaining

- `diamond_dust.glsl` still applies `froxelExcessAtDistance` without the lamp light. Diamond dust shows in clear cold air, where the froxel excess is small.
