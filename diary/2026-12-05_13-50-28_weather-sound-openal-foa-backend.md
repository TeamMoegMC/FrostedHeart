# Procedural Weather Sound OpenAL Soft FOA Streaming Backend

- Time: `2026-12-05 13:50:28 +0200`
- Author: `Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done` (streaming backend, spatial contracts, calibration tones, and GameTests verified in game; procedural synthesizer, voxel acoustic probe, and legacy wind replacement are next).
- Scope:
  - Added: `AcousticFrame`, `FoaEncoder`, `AudioRingBuffer`, `StormAudioProducer`, `WeatherSoundSetting`, `StormOpenAlOutput`, `SoundEngineMixin_WeatherSound`, `WeatherSoundClientCommand`, `WeatherSoundPlumbingGameTests`
  - Changed: `FHConfig`, `frostedheart.mixins.json`

## Completed

**Why.** Procedural spatial winter storm audio needs a zero-allocation, main-thread-independent OpenAL Soft streaming backend that supports world-fixed First-Order Ambisonics (FOA) without competing for Minecraft's limited streaming channel pool, plus an auxiliary narrow-aperture mono spot source and an automatic stereo fallback. Establishing and verifying axis polarity, OpenAL lifecycle fencing, and gain scaling with deterministic calibration tones first prevents downstream DSP and voxel-probe stages from building on broken spatial assumptions.

**What changed.**
- **Pure-Java audio contracts and lock-free plumbing (`AcousticFrame`, `FoaEncoder`, `AudioRingBuffer`, `StormAudioProducer`):**
  - Added `AcousticFrame` holding weather scalars, camera pose/medium, 6-face octahedral 3-band energies (`+X, -X, +Y, -Y, +Z, -Z`), directional feature vectors, room geometry metrics, and narrow-aperture spot parameters, with `sanitize()` range clamping/normalization and a zero-allocation triple-buffered `SnapshotBuffer`.
  - Added `FoaEncoder` as the single source of truth for Minecraft world-to-ACN/SN3D (`[W, Y, Z, X]`) encoding (`+Y` West, `+Z` Up, `+X` North), +/-60 degree virtual cardioid stereo fallback decoding with per-sample linear orientation ramping across blocks for click-free head turns, and little-endian PCM16 packing with non-finite sanitization.
  - Added `AudioRingBuffer` (`48 kHz`, `1,440` frames / `30 ms` blocks, `4` direct `ByteBuffer` slots, `TARGET_QUEUED_BUFFERS = 3`) for lock-free SPSC transfer between synthesis and OpenAL upload.
  - Added `StormAudioProducer` and its deterministic `CalibrationToneProducer` (`north`, `south`, `east`, `west`, `up`, `down`, `diffuse`, `spot`, `off`).
- **Config, OpenAL Soft backend, mixin, and command (`WeatherSoundSetting`, `FHConfig`, `StormOpenAlOutput`, `SoundEngineMixin_WeatherSound`, `WeatherSoundClientCommand`):**
  - Added `WeatherSoundSetting` under the client config group `WeatherSound` in `FHConfig`, keeping volatile cached primitives synchronized via `ModConfigEvent` so the synthesis thread and pure-Java tests read settings without allocation or client-config coupling.
  - Added `StormOpenAlOutput` owning one dedicated `AL_FORMAT_BFORMAT3D_16` (`AL_ACN_SOFT` + `AL_SN3D_SOFT` configured before `alBufferData`, `AL_SOURCE_RELATIVE = AL_FALSE`) source and one `AL_FORMAT_MONO16` spot source (`AL_EXT_SOURCE_RADIUS`, `AL_ROLLOFF_FACTOR = 0.0F`), with automatic/configurable `AL_FORMAT_STEREO16` fallback.
  - Added a backpressured daemon synthesis thread (`alQueued + readable < 3` and `readable < 1`) that submits a pre-allocated coalesced refill task to `SoundEngineExecutor`, keeping 100% of OpenAL calls serialized on Minecraft's sound executor thread. Source `AL_GAIN` uses only the Weather slider and `WeatherSoundSetting.MASTER_GAIN` (with `AL_MAX_GAIN = 2.0F`) so Master is never squared.
  - Added `SoundEngineMixin_WeatherSound` (registered in `frostedheart.mixins.json`) hooking `loadLibrary`, `destroy`, `stopAll`, `pause`, `resume`, and `updateCategoryVolume` for reload, device-switch, pause, and world-unload safety.
  - Added `/weatherSound` status, `on|off`, `set <setting> <value>`, `reset`, and `tone <north|south|east|west|up|down|diffuse|spot [radius]|off>`.
- **Docs:** No living documentation updated yet because the backend is not wired to gameplay audio until the synthesizer, probe, and legacy wind replacement are complete.

**Gameplay effect.** Client-only plumbing; legacy wind audio is untouched until the procedural synthesizer and voxel probe are wired in. No save or network changes.

## Validation

- Build (`compileJava` + `compileGameTestJava`): succeeded.
- GameTests (`frostedheart_weather_sound`): `7` of `7` passed in `WeatherSoundPlumbingGameTests`, covering cardinal ACN/SN3D polarity, stereo fallback rotation and 90-degree head-turn ramp continuity, PCM16 clamping/sanitization, SPSC ring wraparound, `AcousticFrame` sanitization and triple-buffer handoff, all calibration tone modes, settings bounds, and `0 B` steady-state allocations.
- In game (`runClient`): verified `/weatherSound tone north|south|east|west|up|down|diffuse|spot`, stereo fallback (`forceStereoFallback true`) smooth camera rotation without crackle, and OpenAL lifecycle behavior.

## Remaining Work

- Implement the pure-Java 4-layer procedural blizzard synthesizer and 4-line Hadamard FDN reverb.
- Implement the unified 32-ray voxel acoustic probe, `SnowFaces` porosity integration, and capped isotropic BFS diffraction.
- Wire end-to-end updates into client ticks and block changes, guard legacy wind playback, and audition across winter scenarios before writing living docs.
