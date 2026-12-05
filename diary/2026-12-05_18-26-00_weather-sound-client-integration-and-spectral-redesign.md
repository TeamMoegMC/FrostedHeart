# Procedural Weather Sound Client Integration, Formant DSP and Perceptual Shelter Model

- Time: `2026-12-05 18:26:00 +0200`
- Author: `Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done` (working end-to-end Overworld weather audio wired on the client, GameTests passing, initial blizzard audition completed; refinement pass pending).
- Scope:
  - Added: `ClientWeatherSound`
  - Modified: `StormSynthesizer`, `HadamardFdnReverb`, `AcousticMaterial`, `AcousticProbe`, `WeatherSoundClientCommand`, `LightPillarWorldChanges`, `LevelRendererMixin`, `FHClientEvents`, `WeatherSoundDspGameTests`, `WeatherSoundProbeGameTests`

## Completed

**Why.** The OpenAL Soft FOA backend, procedural storm synthesizer, and voxel acoustic probe needed to be connected to live client ticks, weather state, block changes, and legacy wind guards so the unified spatial storm audio runs in the Overworld. At the same time, shaping the procedural bed around band-limited moving wind formants and perceptual shelter attenuation gives interiors, caves, and open snowfields natural winter storm character without high-frequency static, metallic reverb comb coloration, or abrupt cutouts inside enclosed buildings and shallow caves.

**What changed.**
- **Client integration (`ClientWeatherSound`, `LightPillarWorldChanges`, `LevelRendererMixin`, `FHClientEvents`):**
  - `ClientWeatherSound` runs on the client tick in the Overworld when both `FHConfig.CLIENT.windSounds` and `WeatherSoundSetting.ENABLED` are active, updates `ClimateWeather.update(level, 1.0F)`, probes the voxel world via `ClientAcousticBlockReader` and `AcousticProbe`, populates `AcousticFrame` with weather scalars (`windLevel / HIGHEST_PINNED_WIND_LEVEL`), camera pose, and fluid state, and publishes zero-allocation snapshots to `StormOpenAlOutput`.
  - `LightPillarWorldChanges.onBlockChanged(...)` notifies `ClientWeatherSound.onBlockChanged(level, pos)`, triggering an immediate re-probe and incrementing `snapGeneration` for changes within 6 blocks (such as slamming doors or flipping trapdoors). Underwater transitions also increment `snapGeneration`.
  - Both legacy `wind.ogg` playback paths in `LevelRendererMixin` and `WeatherSoundLoop.INSTANCE.tick(...)` in `FHClientEvents` are guarded with `!ClientWeatherSound.ownsWindSound(...)`, leaving `FHSoundEvents.WIND` untouched for `CuriosityEntity`.
  - `ClientWeatherSound` clears `SnowFaces` and `AcousticMaterial` caches on `TagsUpdatedEvent` and resets probe/stream state on world unload and logout.
  - `WeatherSoundClientCommand` extends `/weatherSound` with live weather, probe (`open`, `lee`, `edge`, `foliage`, `skyDepth`, room `L / enc / alpha`), octahedral band sums, portal/BFS, spot emitter, and per-second probe timing/allocation readouts.
- **Band-limited moving-formant DSP (`StormSynthesizer`, `HadamardFdnReverb`):**
  - Replaced the flat pink-noise crossover bed with six decorrelated FOA lobes combining a 4-pole band-limited warm storm body (`48-380 Hz` with 2-pole subsonic rolloff), wandering moderate-Q mid-band wind formants (`180-720 Hz` driven by a shared atmospheric swirl process plus per-lobe lag and `-24 dB/oct` upper rolloff), and a gust-gated upper air rush (`1.0-2.2 kHz`, `-24 dB/oct` upper rolloff).
  - Tuned aeroacoustics toward a wandering moderate-Q portal draft (`260-580 Hz`, `Q = 3.5-5.5`) paired with a noise-modulated low-mid turbulent eddy surge (`110-240 Hz`), and kept spiky squared-envelope blowing-snow grain hiss with a steep SVF low-pass (`2.4-3.5 kHz` outdoors, `2.0 kHz` indoors) and precomputed constant filter coefficients.
  - Lowered `HadamardFdnReverb` loop damping (`650 Hz` bright to `260 Hz` dark), reduced max feedback (`0.65`) and wet send (`0.22`), and added slow incommensurate delay modulation (`0.17-0.41 Hz`) so enclosed rooms get warm low-mid bloom without comb-filter ringing.
- **Perceptual shelter transmission and cave depth falloff (`AcousticMaterial`, `AcousticProbe`):**
  - Tuned 1-block energy transmission to perceptual shelter targets (`GLASS_ICE > WOOD > STONE_BRICK`) so closed wood cabins, glazed windows, and stone shelters retain audible, warm muffled storm presence with clear directional contrast at openings.
  - Added a continuous 21-point radial overburden sky-proximity floor in `AcousticProbe` (smoothly windowed within the `25`-block heightmap cache radius and scaled by `enclosure`), preserving muffled volumetric low-band cave rumble through `0-25` blocks underground and fading smoothly to exact silence by `45` blocks deep without relying solely on BFS reach.
- **GameTests (`WeatherSoundDspGameTests`, `WeatherSoundProbeGameTests`):**
  - Replaced the old crossover flatness test with a spectral rolloff and sub-bass balance test (`v2BlizzardSpectrumRollsOffSteeplyAboveTwoKhzAndAvoidsSubBassBoom`), upgraded `BandProbe` to 4th-order Butterworth to measure underwater `>2 kHz` attenuation without low-frequency skirt bleed, and extended cave/bunker probe tests to verify both `20`-block muffled cavern rumble and `48`-block deep silence alongside surface stone-bunker ordering.
- **Docs:** Deferred living documentation updates until the follow-up refinement pass finalizes tuning.

**Decisions.**
- Using a smoothly windowed 3D overburden sky-proximity floor combined via per-lobe `max` with direct rays and diffracted BFS ensures buildings and shallow caves never drop to silence when walls exceed 4 blocks thick or when BFS terminates, while leaving open plains and 1-block wood/glass walls controlled by direct material transmission.
- Driving all six lobes' formant center frequencies with a shared slow atmospheric swirl process (70%) plus local per-lobe wander (30%) preserves full 3D stereo/FOA decorrelation via independent noise generators while letting wind pitch rise and fall coherently across the sky.
- Adding slow delay modulation and steep loop damping (`<= 650 Hz`) to `HadamardFdnReverb` prevents standing-wave comb peaks on continuous wind noise while preserving diffuse interior coloration.

**Gameplay effect.** In the Overworld, when `Weather.windSounds` and `WeatherSound.enabled` are on, procedural spatial storm audio replaces legacy `wind.ogg` playback independently of Weather Fog and Calculated Sky. No save, block, or network changes.

## Validation

- Build (`compileJava` + `compileGameTestJava`): succeeded.
- GameTests (`frostedheart_weather_sound` + `frostedheart_calculated_sky`): `148` of `148` passed (`0` failures). Measured telemetry:
  - Allocations: `0 B` in `StormSynthesizer` (100 blocks), `0 B` in `AcousticProbe`, `0 B` in `ClientAcousticBlockReader`.
  - Timing: `162.4 us` average for forced-BFS bent-cave probe; `1.07 ms` average per `30 ms` block under the all-layers-simultaneous stress test.
  - Spectrum: `sub50VsBody = -22.4 dB`, `high2kVsBody = -22.8 dB`, `high6kVs2k = -16.7 dB`; underwater `-26.0 dB` above `2 kHz` and `+2.3 dB` below `200 Hz`; blowing snow hiss `+23.1 dB` above `3 kHz` at `blowingAmount = 0.9` (exact `0.0` when warm or calm); spot power conservation within `0.03 dB`.
  - Cave depth: `20.5 m` deep sealed cavern `low = 0.086 / high = 0.0`; `48.5 m` deep sealed cavern `0.0` across all bands.
- Live client audition (blizzard pinned): verified open-field blizzard, shelters, and tunnels end-to-end; identified three concrete refinement items listed below.

## Remaining Work

- Smooth transitions inside very large tunnels where stepping one block currently switches abruptly between bright outdoor-like wind and deep cave rumble (investigate `MAX_RAY_DISTANCE = 20` ray cutoff, binary `eyeUnderRoof` threshold, `BFS_MAX_VISITED = 2048` saturation in wide caverns, and non-snap geometry smoothing rate).
- Investigate and eliminate occasional crackling observed at specific world coordinates (inspect `StormOpenAlOutput` buffer underruns and `spotActive` boundary toggling, plus sub-block filter/reset edges).
- Raise the blizzard gust trough floor and shorten long lulls in `GustField` so full blizzards stay consistently intense without dropping too low for too long.
- Audition non-blizzard weather regimes (calm snow, moderate wind, clear drifting snow, conifer forest, underwater) and finalize living docs in `docs/climate/weather-sound.md`.
