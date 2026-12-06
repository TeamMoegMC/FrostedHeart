# Procedural Spatial Winter Storm Audio

- Status: `Current` (source and GameTests verified; Overworld blizzard and shelter transitions verified in client; calm snowfall and non-blizzard fine-tuning open)
- Last verified: `2026-12-05`
- Scope: Client-side procedural spatial winter storm audio in the Overworld, voxel acoustic probing, OpenAL streaming output, settings, and `/weatherSound` client command
- Primary code anchors: `ClientWeatherSound`, `AcousticProbe`, `ClientAcousticBlockReader`, `AcousticBlockReader`, `AcousticMaterial`, `AcousticFrame`, `StormSynthesizer`, `GustField`, `HadamardFdnReverb`, `CytomicSvf`, `FoaEncoder`, `FastNoiseRng`, `StormAudioProducer`, `StormOpenAlOutput`, `AudioRingBuffer`, `WeatherSoundSetting`, `WeatherSoundClientCommand`, `WeatherSoundLoop`, `FHConfig`

This document covers the implemented client-side procedural winter storm audio system. Server weather state, snow rendering, and fallback `WeatherSoundLoop` behavior live in [weather-rendering.md](weather-rendering.md); world climate and wind speed live in [world-climate-and-temperature.md](world-climate-and-temperature.md).

## 1. Architecture

Procedural storm audio runs entirely on the client and requires no server packets or save data. A client tick probes the local voxel geometry and weather state into an `AcousticFrame`, a dedicated daemon synthesis thread renders `30 ms` (`1440` samples at `48 kHz`) audio blocks into a lock-free ring buffer, and the OpenAL output streams those blocks on the Minecraft audio thread.

```text
Client tick (20 Hz)
  ClientWeatherSound.tick
    |-- ClientAcousticBlockReader (5x5 chunk snapshot, SnowFaces porous masks)
    |-- AcousticProbe (64 Fibonacci rays + throttled 3D BFS + overburden floor)
    +-- publishes AcousticFrame snapshot (volatile double-buffered copy)
                   |
                   v
Daemon synthesis thread (frostedheart-weather-sound-synth)
  StormSynthesizer (48 kHz, 32-sample control sub-blocks, zero heap allocs)
    |-- GustField (asymmetric Ornstein-Uhlenbeck wind gust envelope)
    |-- 6-lobe octahedral storm bed (low body, moving mid formants, upper rush)
    |-- headwind ear buffet, doorway/edge aeroacoustics, blowing snow hiss
    |-- foliage canopy rustle (muffled indoors)
    |-- 4-line Hadamard FDN room/cave reverb (per-sample delay interpolation)
    +-- writes 4-channel FOA (ACN/SN3D) + mono spot PCM into AudioRingBuffer
                   |
                   v
OpenAL streaming (StormOpenAlOutput)
  mainSourceId (AL_FORMAT_BFORMAT3D_16 when AL_EXT_BFORMAT is present, else stereo)
  spotSourceId (3D mono source with AL_SOURCE_RADIUS, queued in 3-buffer lockstep)
```

When active in the Overworld, `ClientWeatherSound.isProceduralAudioActive()` is `true` and suppresses the legacy non-positional `WeatherSoundLoop` (`frostedheart:wind`). When disabled (`WeatherSound.enabled = false` or `Weather.windSounds = false`), outside the Overworld, or quarantined after repeated OpenAL errors, ownership cleanly falls back to `WeatherSoundLoop`.

## 2. Voxel Acoustic Probe

`AcousticProbe` evaluates the environment around the camera eye each client tick with zero heap allocations:

- **64-ray Fibonacci sphere DDA (`MAX_RAY_DISTANCE = 28` blocks):**
  - Uses `SnowFaces` 4x4 face-occupancy masks so fences, iron bars, slabs, stairs, doors, and trapdoors transmit sound proportionally to their open face fraction, while solid blocks apply per-material low/mid/high transmission from `AcousticMaterial` (`LEAVES`, `GLASS_ICE`, `WOOD`, `STONE_BRICK`, `SNOW_WOOL`, `DIRT`, `WATER`).
  - Interior rays exiting into exterior sky smoothly taper their open-sky credit over `firstExteriorDist` in `[10, 28]` blocks so large tunnels fade monotonically without a range cliff while outdoor plains (`firstExteriorDist == 0`) and close cabin openings stay untouched.
  - Energy is projected onto a 6-face octahedral directional basis (`octLow`, `octMid`, `octHigh`) normalized by `OPEN_PLAIN_NORM`.
- **Capped 3D BFS doorway and cave diffraction (`BFS_RADIUS = 24`, `BFS_MAX_VISITED = 3072`):**
  - Runs only when under roof cover (`roofCoverage > 0`) and `directOpenShare < 0.35`, throttled to voxel movement or every `4` ticks (`BFS_THROTTLE_TICKS`).
  - Reconstructs the shortest porous path to the nearest exterior sky voxel, string-pulls it to taut Euclidean segments, and applies a Maekawa path-excess low-pass cutoff (`maekawaCutoffHz`) plus a smooth queue-utilization fade across `40%..100%` of `BFS_MAX_VISITED`.
- **Continuous shelter and overburden floor:**
  - `roofCoverage` uses a continuous tent-weighted footprint over `1.5` blocks around `(eyeX, eyeZ)` rather than a binary voxel check.
  - Underground chambers receive a continuous low/mid structural transmission floor derived from smoothed rock/soil overburden depth (`STRUCTURAL_LOW_FADE_START = 8` to `45` blocks, `STRUCTURAL_MID_FADE_START = 4` to `22` blocks).
- **Focused narrow-aperture spot emitter:**
  - When indoors facing a tight opening (such as a doorway or `1x1` trapdoor), `AcousticProbe` moves an energy-conserving fraction of aperture mid/high energy from the octahedral bed onto the 3D mono spot source (`spotMid`, `spotHigh`, `spotHiss`), smoothly faded over aperture distance `[10, 22]` blocks and `directOpenShare` `[0, 0.03]`.
- **Foliage propagation across openings, walls, and windows:**
  - Open rays accumulate leaf hits directly; wall-penetrating rays with `tM >= 0.04` (glass, wood, and single-block stone/dirt/snow walls, excluding thick multi-block stone bunkers) continue scanning up to `14` blocks past exterior sky exit solely for `tM`-attenuated leaf hits.
  - When BFS finds an exterior mouth, `sampleMouthFoliage` runs a zero-allocation 32-ray leaf check at the mouth (cached with the BFS result) and diffracts foliage through the opening along `bfsBendDir` with `bandLowPassPower(1400 Hz, bfsCutoffHz)`.
- **Nearby block-change snaps:**
  - `ClientWeatherSound` listens for block changes within `8` blocks of the camera and bumps `snapGeneration`, switching synthesizer smoothing from `280 ms` walking transitions to `20 ms` closing / `45 ms` opening snaps (so slamming a door or trapdoor responds immediately).

## 3. Procedural DSP Pipeline

`StormSynthesizer` runs at `48 kHz` in `32`-sample control sub-blocks (`0.67 ms`) using Cytomic state-variable filters (`CytomicSvf`) and `FastNoiseRng`:

- **Gust field (`GustField`):** Ornstein-Uhlenbeck macro wind variation (`MACRO_TAU_SECONDS = 3.2 s`) shaped by an asymmetric attack/release follower (`0.22 s` rise, `1.25 s` fall) with a smooth soft floor (`MIN_GUST_FACTOR = 0.50`) so blizzards stay intense through troughs while surging dynamically. Directional lobes sample delayed gust lags (`0..0.64 s`) so squalls sweep across the stereo/ambisonic field.
- **Octahedral storm bed:** Six independent directional voices carrying low pressure body, moving mid-band formants that shift upward with wind speed and swirl, and upper turbulent rush. Shelter muffling (`computeShelterMuffle`) lowers formant and rush presence inside rooms and tunnels.
- **Secondary layers:**
  - Headwind ear buffeting when facing into exposed wind (`leeFactor`).
  - Geometry-gated doorway/edge aeroacoustic whistles and cavity draft moan driven by `portalGain`, `apertureNarrowness`, and `edgeFactor`.
  - Blowing and saltating snow grain hiss outdoors (weighted upwind and below horizon) and through glass windows and openings indoors, gated by cold temperature and blowing snow intensity.
  - Two-voice conifer/leaf canopy rustle (`950 Hz` and `2300 Hz`), whose upper voice and center frequencies soften with shelter `muffle`.
- **Room coloration and output stage:**
  - 4-line Hadamard FDN (`HadamardFdnReverb`) driven by `meanFreePath` and `meanAbsorption`, interpolating delay-line slew and LFO modulation per sample to avoid zipper noise while moving.
  - Subtle indoor presence dip (`1800 Hz`), underwater low-pass (`320 Hz`), and soft limiter (`0.85` threshold).

## 4. OpenAL Streaming and Spatialization

`StormOpenAlOutput` streams `30 ms` blocks (`TARGET_QUEUED_BUFFERS = 3`, `90 ms` queue depth):

- Uses `AL_FORMAT_BFORMAT3D_16` (16-bit 4-channel First-Order Ambisonics, ACN/SN3D) when `AL_EXT_BFORMAT` is supported and `forceStereoFallback` is `false`. World-space FOA is rotated into listener head space using the current camera orientation so turning the head tracks sound directions cleanly.
- Falls back to a head-tracked virtual stereo cardioid decoder (`AL_FORMAT_STEREO16`) when `AL_EXT_BFORMAT` is unavailable or `forceStereoFallback` is `true`.
- Streams `spotSourceId` (mono 3D source with `AL_SOURCE_RADIUS` when `AL_SOFT_source_radius` is present) in strict 3-buffer lockstep with `mainSourceId`, queuing a pre-allocated silent buffer when the spot emitter is inactive and exponentially smoothing `spotX/Y/Z/Radius` while active.
- Handles `F3+T` sound-engine reloads, pause/menu muting, Minecraft's Master and Weather volume sliders, world unloads, and OpenAL error quarantine without leaking native sources or buffers.

## 5. Configuration and Commands

Settings live in the Forge client config under the `WeatherSound` group (`WeatherSoundSetting`):

| Key | Default | Range / Type | Meaning |
|---|---:|---|---|
| `enabled` | `true` | boolean | Enables procedural spatial storm audio in the Overworld when `Weather.windSounds` is also `true` |
| `masterGain` | `1.0` | `[0.0, 2.0]` | Master gain multiplier alongside Minecraft's Weather volume slider |
| `bedGain` | `1.0` | `[0.0, 2.0]` | Octahedral broadband wind turbulence bed gain |
| `aeroGain` | `1.0` | `[0.0, 2.0]` | Doorway/edge aeroacoustic howl and cavity moan gain |
| `snowHissGain` | `1.0` | `[0.0, 2.0]` | Blowing snow grain hiss gain |
| `foliageGain` | `1.0` | `[0.0, 2.0]` | Canopy and foliage rustle gain |
| `reverbWet` | `1.0` | `[0.0, 2.0]` | Hadamard FDN room/cave reverb wet multiplier |
| `buffetGain` | `1.0` | `[0.0, 2.0]` | Headwind ear buffeting gain |
| `spotGain` | `1.0` | `[0.0, 2.0]` | Narrow-aperture 3D spot emitter gain |
| `forceStereoFallback` | `false` | boolean | Forces stereo fallback decoder even when `AL_EXT_BFORMAT` is available |

Client command (`/weatherSound`, `WeatherSoundClientCommand`):

- `/weatherSound`: prints OpenAL capabilities (`AL_EXT_BFORMAT`, `AL_SOFT_source_radius`), active mode, underrun and AL error counters, effective gain, and live `AcousticProbe` readouts (`open`, `encl`, `lee`, `edge`, `foliage`, `skyDepth`, `portal`, `spot`).
- `/weatherSound on` / `/weatherSound off`: enables (clearing quarantine) or disables procedural storm audio.
- `/weatherSound set <setting> <value>`: updates and persists any `WeatherSoundSetting` live.
- `/weatherSound reset`: restores all `WeatherSound` settings to defaults.
- `/weatherSound tone <north|south|east|west|up|down|diffuse|spot [radius]|off>`: plays spatial calibration tones to verify head tracking and spot positioning.

## 6. Verification

Automated coverage lives under `src/gametest/suites/environment/com/teammoeg/frostedheart/content/climate/sound/` (namespace `frostedheart_weather_sound`):

- `WeatherSoundProbeGameTests`: verifies open plains normalization, leaf canopies, porous fences/bars, wood/glass/stone material attenuation, trapdoor open/close spot energy conservation, doorway threshold smoothness, diagonal and bent-cave BFS diffraction, overburden cave floors, large-tunnel continuity across BFS saturation and ray range, cabin hole/glass/bunker foliage continuity, live `ClientAcousticBlockReader` height peeling, and zero-allocation probe budgets.
- `WeatherSoundDspGameTests`: verifies `FastNoiseRng`, `CytomicSvf` stability, `FoaEncoder` rotation invariance, `GustField` asymmetry and floor, `HadamardFdnReverb` decay and stability, underwater filtering, snow hiss, spot power conservation, spectral shaping, stereo/FOA decorrelation, and zero-allocation block synthesis budgets.
- `WeatherSoundPlumbingGameTests`: verifies `AudioRingBuffer` lock-free transfer, `StormOpenAlOutput` lifecycle and quarantine guards, `WeatherSoundSetting` caching, and `ClientWeatherSound` activation/fallback contracts.
