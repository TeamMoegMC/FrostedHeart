# 3D Blowing Snow Grains, Asynchronous Weather Startup, and Turbulence Default

- Time: `2026-11-29 12:55:00 +0200`
- Author: `Google Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done`, checked in game.
- Scope:
  - Changed: `SkySetting`, `FogStructure`, `FlakeShapeTexture`, `SnowTurbulence`, `SnowTurbulenceTexture`, `SnowFlakes`, `WeatherFogRenderer`, `SnowfallRenderer`, `TranslucentFogTarget`, `LampFogPass`, `FogCavityMap`, `SnowLeeMap`, `assets/frostedheart/shaders/snow_flakes.glsl`, `assets/frostedheart/shaders/snow_flake_update.fsh`, `assets/frostedheart/shaders/snow_flake_look.fsh`, `SnowFlakesGameTests`, `SnowLeeGameTests`, `FogSettingsGameTests`, `docs/climate/calculated-sky.md`

## Completed

**Why.** The first in-game blizzard test revealed two blowing-grain defects (bright crawling puddles on frozen river ice and a dense trapped swarm carpeting sheltered pit floors), a render-thread freeze when weather arrived, and overly lively swirling during plain snow at `snowTurbulence = 0.8`.

**What changed.**
- **3D divergence-free blowing grains (`SnowFlakes.java`, `SnowTurbulence.java`, `snow_flakes.glsl`, `snow_flake_update.fsh`, `snow_flake_look.fsh`, `SnowfallRenderer.java`):**
  - Removed 2D top-face skimming (`BLOWING_GRAIN_SKIM_CLEARANCE`) and near-ground `turb.y` damping, which previously collapsed grains into 2D where `du_x/dx + du_z/dz = -du_y/dy != 0` created horizontal sinks on flat ice.
  - Added `SnowTurbulence.sampleTwoScaleBlowing` and `snowBlowingTurbulenceAt`: a world-locked boundary-layer turbulence mapping using an exact integer horizontal repeat (`2.0`, half-scale eddies) and vertical aspect squash `alpha = clamp(0.12 * Hb, 0.06, 0.40)` (`y_sample = worldY / alpha`, `u_y = alpha * v_y`). Because `Tr(D^-1 R^T J R D) = Tr(J) = 0`, 3D divergence stays identically zero across all `Hb` with zero extra textures or uniforms and no tile wrap seams, while preventing tall downdrafts from stripping shallow `Hb = 0.5` drift layers bare.
  - Replaced blowing-grain re-entry with 8-candidate RIS across the 4 vertical box faces plus open-ground updrafts (`cavityOpen >= 0.5`, `localUp > 0`, balanced by `groundFluxHeight = 2.0 * safeScale`), matching `SnowFlakes.blowingGrainReenterTurbulent`.
  - Top-face hits (`face == 1`) in open air (`cavityOpen >= 0.5`) re-enter cleanly; inside cavities (`cavityOpen < 0.5`) they stop cleanly (`stopped = true`). Added cavity settling (`1 - windScale`), upper-layer recycling above `4.0 * safeScale` (`BLOWING_LAYER_TOP_MULTIPLES`), and smooth ground-launch (`0.2` blocks), upper-layer (`2.5..4.0 * safeScale`), and cavity (`0.15..0.75`) opacity fades in `snow_flake_look.fsh`.
- **Leaner motion shader (`snow_flake_update.fsh`):**
  - Slimmed `snowReenterBoxTurbulent` so its 8-candidate loop calls only `snowTurbulenceAt(facePoint)` rather than inlining all of `snowTargetVelocity` 8 times.
- **Asynchronous weather assets and amortized shader linking (`FogStructure.java`, `WeatherFogRenderer.java`, `FlakeShapeTexture.java`, `SnowTurbulenceTexture.java`, `SnowfallRenderer.java`, `TranslucentFogTarget.java`, `LampFogPass.java`, `FogCavityMap.java`, `SnowLeeMap.java`):**
  - Moved `FogStructure.build`, both initial `meanShape` scans, and direct `ByteBuffer` packing onto `Util.backgroundExecutor()`, installing cached means via `FogStructure.setTextureWithCachedMeans`, guarding shader structure uniforms on `structureReady`, pre-uploading on clear frames once done, and having `selfTest()` wait for completion.
  - Moved direct `ByteBuffer` and `FloatBuffer` packing into `bakeAsync()` in `FlakeShapeTexture` and `SnowTurbulenceTexture`, and started both bakes on join while `ownsPrecipitation(level)` is active.
  - Added 14-step `WeatherFogRenderer.warmupWeatherShaders()` that compiles and links one weather or snowfall GL program per frame on clear frames while saving and restoring `GL_CURRENT_PROGRAM`.
- **Turbulence default (`SkySetting.java`, `FogSettingsGameTests.java`):**
  - Tuned the `snowTurbulence` default from `0.8` to `0.5` after in-game review.

**Gameplay effect.** Client rendering only, with no server, packet, or save changes.

## Validation

- Shader validation (`glslangValidator`): all 7 snowfall stages (`motion.frag`, `look.frag`, `draw.vert/geom/frag`, `compact.vert/geom`) passed cleanly.
- GameTests (`agent-tools/gametest.sh frostedheart_weather,frostedheart_calculated_sky`): all `301` required tests passed (`189` in `frostedheart_weather`, `112` in `frostedheart_calculated_sky`), including `SnowFlakesGameTests.blowingGrainsStay3DWithoutIcePuddlesOrPitTrapping` (verifying world-locking across tile wraps, central-difference 3D divergence `< 0.08`, 30 s blizzard and light-drift river 4x4 tile uniformity and non-collapse, and sheltered 12x12 pit visibility `< 0.12` relative to open rim), updated `SnowLeeGameTests.sharedShaderConstantsMatchJavaDefinitions`, and updated `FogSettingsGameTests`.
- Checked in game (`runClient`) by the user with `snowTurbulence = 0.5`.

## Documentation

- `docs/climate/calculated-sky.md`: updated blowing-grain behavior, async `FogStructure`/texture/shader warmup, `snowTurbulence` default (`0.5`), and GameTest coverage.

## Remaining

- None for this change.
