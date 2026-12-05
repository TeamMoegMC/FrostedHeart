# Weather Sound Spot Lockstep, Large-Tunnel Continuity and Blizzard Gust Floor

- Time: `2026-12-05 20:21:00 +0200`
- Author: `Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done` (spot underruns, large-tunnel transitions, and blizzard gust lulls resolved and verified; non-blizzard regime audition and living documentation remain).
- Scope:
  - Modified: `StormOpenAlOutput`, `HadamardFdnReverb`, `StormSynthesizer`, `AcousticProbe`, `ClientAcousticBlockReader`, `GustField`, `WeatherSoundDspGameTests`, `WeatherSoundProbeGameTests`

## Completed

**Why.** Live Overworld blizzard testing surfaced three audible defects: periodic crackling near openings and doorways, an abrupt one-block switch between bright outdoor-like wind and deep cave rumble inside large expanding tunnels (such as the spacecraft impact trench), and blizzard gust lulls that dropped too low and lasted too long.

**What changed.**
- **Spot emitter lockstep and smooth parameter updates (`StormOpenAlOutput`, `HadamardFdnReverb`, `StormSynthesizer`):**
  - Changed `StormOpenAlOutput` to queue `spotSourceId` buffers in strict 3-buffer (`90 ms`) lockstep with `mainSourceId`, feeding a pre-allocated silent mono `ByteBuffer` when the spot emitter is inactive instead of starting `spotSourceId` at queue depth 1 and calling `alSourceStop` on deactivation. This prevents 30 ms spot underrun clicks and mid-waveform chops, keeps FOA and spot queues sample-aligned, and tracks spot stalls in `underrunCount`.
  - Allowed `synthLoop` to pre-fill up to `TARGET_QUEUED_BUFFERS` without waiting a poll interval per block during startup or recovery, and exponentially smoothed `spotX/Y/Z/Radius` while active (snapping only on off-to-on activation).
  - Interpolated `HadamardFdnReverb` delay slew and LFO modulation per sample inside `processFoa` instead of stepping once per 32-sample sub-block, smoothed `meanFreePath` in `StormSynthesizer`, and reset `spotDipFilter`/`spotUnderwaterFilter` on spot off-to-on activation.
- **Large-tunnel acoustic continuity (`AcousticProbe`, `ClientAcousticBlockReader`, `StormSynthesizer`):**
  - Raised `RAY_COUNT` from `32` to `64` and `MAX_RAY_DISTANCE` from `20` to `28` (raising `ClientAcousticBlockReader.HEIGHT_CACHE_RADIUS` from `25` to `30`, still within the 5x5 chunk cache), and smoothly tapered open-sky ray credit over `firstExteriorDist` in `[10, 28]` blocks so interior rays never drop off a cliff at maximum range while leaving outdoor plains (`firstExteriorDist == 0`) and close cabin openings untouched.
  - Raised `BFS_RADIUS` from `20` to `24` and `BFS_MAX_VISITED` from `2048` to `3072`, multiplying `bfsBaseGain` by a smooth queue-utilization fade across `40%..100%` of `BFS_MAX_VISITED` so wide caverns taper cleanly to zero before BFS saturates.
  - Replaced binary `eyeUnderRoof` with a continuous tent-weighted `roofCoverage` over a `1.5`-block footprint around `(eyeX, eyeZ)`, aligned the `spotWeight` guard with its `0.32` ramp edge, and smoothly faded `spotWeight` over aperture distances of `10..22` blocks.
  - Lengthened non-snap walking smoothing `StormSynthesizer.MOVE_SECONDS` from `0.080 s` to `0.280 s` while preserving fast `20/45 ms` snaps on nearby block changes and underwater transitions.
- **Blizzard gust floor (`GustField`, `StormSynthesizer`):**
  - Shortened `MACRO_TAU_SECONDS` (`5.0 -> 3.2 s`), `ATTACK_SECONDS` (`0.25 -> 0.22 s`), and `RELEASE_SECONDS` (`1.6 -> 1.25 s`), shifted to `GUST_FACTOR_BASE = 0.80` and `GUST_FACTOR_DEPTH = 0.50` with a smooth soft floor at `MIN_GUST_FACTOR = 0.50`, and rebalanced `BED_LEVEL` (`0.25 -> 0.21`) and `GUST_FACTOR_REFERENCE` (`0.73 -> 0.86`) so full blizzards stay intense during lulls while still surging dynamically.
- **GameTests (`WeatherSoundProbeGameTests`, `WeatherSoundDspGameTests`):**
  - Added `largeExpandingTunnelTransitionsSmoothlyWithoutBfsOrRayCliffs` covering per-block low, total mid (`octMid + spotMid`), and spot continuity through a 17x10 stone tunnel across both BFS saturation and ray-range handoff zones.
  - Tightened `gustFieldStaysBoundedBreathesAndRisesFasterThanItFalls` to assert the `MIN_GUST_FACTOR` lower bound.

**Decisions.**
- Keeping `spotSourceId` continuously lockstep-queued with `mainSourceId` guarantees identical buffer headroom and sample alignment without adding heap allocations or per-block silence-generation loops.
- Applying a queue-utilization fade (`40%..100%` of `BFS_MAX_VISITED`) plus a range fade on interior open-sky rays (`10..28` blocks) guarantees continuity regardless of tunnel cross-section without needing unbounded BFS memory.

**Gameplay effect.** Crackling near doorways, windows, and tunnel mouths is eliminated, walking through large tunnels transitions smoothly from windy exterior sound to muffled underground rumble, and blizzards maintain steady intensity through gust troughs. No save, block, or network changes.

## Validation

- Build (`compileJava` + `compileGameTestJava`): succeeded.
- GameTests (`frostedheart_weather_sound` + `frostedheart_calculated_sky`): `149` of `149` passed (`30/30` weather sound, `119/119` calculated sky). Measured telemetry:
  - Allocations: `0 B` in `StormSynthesizer`, `0 B` in `AcousticProbe`, `0 B` in `ClientAcousticBlockReader`.
  - Timing: `185.1 us` average forced-BFS bent-cave probe; `1.30 ms` average per `30 ms` block under all-layers-simultaneous stress test.
  - Large tunnel walk (`17x10` bore): `mouthMid = 0.305` -> `deepLow = 0.029 / deepMid = 0.0`, `maxStepTotalMid = 0.0495`, deep BFS/ray handoff `deepMaxStepMid = 0.0433`, `deepMaxStepSpot = 0.162`.
  - Gust field (`600 s`): `speed = 0.502..1.40`, `macroStd = 0.357`, `bedGainSwing p10..p90 = 7.58 dB`.
- Live client audition: confirmed elimination of crackling, smooth large-tunnel transition, and improved blizzard gust consistency.

## Remaining Work

- Audition non-blizzard weather regimes and environments (calm snow, moderate wind, clear drifting snow, conifer forest, wood cabin doors/trapdoors/windows, underwater, and Weather Fog / Calculated Sky disabled) and bake any final default adjustments into `WeatherSoundSetting`.
- Write living documentation in `docs/climate/weather-sound.md`, link it from `docs/README.md`, and update `docs/climate/weather-rendering.md`.
