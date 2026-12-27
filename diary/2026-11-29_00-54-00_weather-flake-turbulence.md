# Weather Flake Turbulence: Divergence-Free 3D Field and Two-Scale Sampling

- Time: `2026-11-29 00:54:00 +0200`
- Author: `Google Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done`, checked in game (default `snowTurbulence` tuned to `0.5`).
- Scope:
  - Added: `SnowTurbulence`, `SnowTurbulenceTexture`, `SnowTurbulenceGameTests`
  - Changed: `SnowLee`, `SkySetting`, `SnowfallRenderer`, `assets/frostedheart/shaders/snow_flakes.glsl`, `assets/frostedheart/shaders/snow_flake_update.fsh`, `SnowLeeGameTests`, `FogSettingsGameTests`, `docs/climate/calculated-sky.md`

## Completed

**Why.** Uniform flake drift looks rigid across the near snowfall box. Real snowfall breaks into swirling gusts, lulls, and curling eddies driven by a divergence-free turbulent wind field moving with the snow without bunching flakes or pulsing when the camera moves.

**What changed.**
- **Plain-Java turbulence bake and twin (`SnowTurbulence.java`):**
  - Bakes a `64^3` periodic velocity grid over 6 half-octave wave-number bands covering wavelengths `4..32` blocks (`k in [2, 16]`) with Kolmogorov `k^(-5/3)` shell energy weights.
  - Groups 270 Fourier modes into 90 cyclic axis triplets whose amplitudes are projected perpendicular to the discrete central-difference wave vector `sin(2 * pi * k / 64)`. This makes discrete central-difference divergence near zero (`3.99e-7` in float32, `2.50e-4` after IEEE FP16 quantization) and guarantees identical RMS `1.0` on all three axes under a single scalar normalization.
  - Uses 64-entry cosine/sine lookup tables and the angle-sum rule; bakes in about `190..240 ms` on a single thread.
  - Adds `sampleTrilinear`, `sampleTwoScale` (64-block primary tile plus 41-block secondary tile rotated by an exact rational proper rotation `R` in `SO(3)` with `R^T` applied back to the sampled velocity so `div(R^T u(R x)) = 0`), `strength`, `clampScale`, and zero-allocation `DriftTracker` that tracks tile UV offsets in double precision to avoid precision loss far from the world origin.
- **GPU 3D texture (`SnowTurbulenceTexture.java`):**
  - Bakes asynchronously once per session on `Util.backgroundExecutor()` when `snowTurbulence > 0`, uploads to a `GL_RGBA16F` `64^3` `GL_TEXTURE_3D` (`GL_LINEAR`, `GL_REPEAT`), and restores the active 3D texture binding.
- **Motion pass and renderer (`snow_flakes.glsl`, `snow_flake_update.fsh`, `SnowLee.java`, `SnowfallRenderer.java`):**
  - Bound `turbulenceField` on unit `2` (`TURBULENCE_UNIT`, saving/restoring `GL_TEXTURE_BINDING_3D`), keeping the motion pass at 10 samplers (well inside OpenGL 4.1's 16-sampler limit).
  - Added `snowTurbulenceAt` scaled by cavity `windScale` inside `snowTargetVelocity`, so gusts brake inside sheltered cavities alongside mean wind and turn off cleanly at `snowTurbulence 0`.
  - Added 8-candidate streaming weighted reservoir sampling (`SnowLee.reenterBoxTurbulent` / `snowReenterBoxTurbulent`) when `turbulenceStrength > 0`, weighting each candidate by `max(0, (v_target(p) - v_camera) . n_in) / proposalFlux` and placing it at local depth `depthUnit * min(localInward, boxSide)`. This eliminated crosswind/downwind face bounce-backs and tightened standing `inertia = 0` 10 s sub-box means to `[0.896, 1.131]`.
- **Settings (`SkySetting.java`):**
  - Added `SNOW_TURBULENCE` (`snowTurbulence`, default `0.5` after in-game tuning from the initial `0.8`, range `0.0..3.0`) and `SNOW_TURBULENCE_SCALE` (`snowTurbulenceScale`, default `1.0`, range `1.0..4.0`).

**Gameplay effect.** Client rendering only, with no server, packet, or save changes.

## Validation

- Shader validation (`glslangValidator`): all 7 snowfall stages (`motion.frag`, `look.frag`, `draw.vert/geom/frag`, `compact.vert/geom`) passed cleanly.
- `SnowTurbulenceGameTests`:
  - `turbulenceFieldIsPeriodicDivergenceFreeBandLimitedAndDeterministic`: bake `236.4 ms`, divergence ratio `3.99e-7` (float32) and `2.50e-4` (float16), 3D FFT `inBandShare = 1.000000` (`lowK = 0.6839 > highK = 0.1412`), exact periodicity, determinism, `R^T R = I`, `det(R) = +1`, and `1e7` drift precision.
  - `turbulentFlakeDensityTwinStaysTrapFreeStandingAndWalking` (30 s, 8192 flakes, 64 sub-boxes):
    - standing `inertia = 0`: final `[0.711, 1.234]`, last 10 s mean `[0.896, 1.131]`, exited `100.0%`
    - walking `inertia = 0`: final `[0.789, 1.281]`, last 10 s mean `[0.915, 1.103]`, exited `99.99%`
    - standing `inertia = 1`: final `[0.688, 1.313]`, last 10 s mean `[0.836, 1.197]`, exited `100.0%`
    - walking `inertia = 1`: final `[0.781, 1.352]`, last 10 s mean `[0.889, 1.119]`, exited `99.98%`
- `SnowLeeGameTests.sharedShaderConstantsMatchJavaDefinitions` and `FogSettingsGameTests` updated and passing.

## Documentation

- `docs/climate/calculated-sky.md`: documented `SnowTurbulence`, two-scale rotated sampling, RIS box re-entry, `snowTurbulence` (default `0.5`), `snowTurbulenceScale`, and `SnowTurbulenceGameTests`.

## Remaining

- None for this piece; checked in game alongside blowing snow grains and asynchronous weather startup (`2026-11-29_12-55-00_weather-blowing-grains-3d-and-async-warmup.md`).
