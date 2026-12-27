# Procedural Weather Sound Storm DSP Engine

- Time: `2026-12-05 14:30:52 +0200`
- Author: `Claude Opus 5.5, supervised by empireu (outside contributor)`
- Status: `done` (pure-Java synthesizer and GameTests; not yet wired to the acoustic probe or heard in game).
- Scope:
  - Added: `FastNoiseRng`, `CytomicSvf`, `GustField`, `HadamardFdnReverb`, `StormSynthesizer`, `WeatherSoundDspGameTests`
  - Changed: `AcousticFrame` (added `SPOT_SHARE_PER_WEIGHT` and `spotShare()`)

## Completed

**Why.** The streaming backend from the previous entry needs a producer that turns an `AcousticFrame` into storm audio. Building the DSP as pure Java with deterministic seeds lets GameTests prove its filters, gusts, reverb, energy bookkeeping and allocation behavior before the voxel probe feeds it real geometry.

**What changed.**
- **Building blocks:**
  - `FastNoiseRng`: xoshiro128+ uniform noise and Marsaglia polar Gaussian noise, one independent stream per voice.
  - `CytomicSvf`: Andrew Simper's trapezoidal state variable filter with double state, per-sample and block (`lowPassInPlace`, `normalizedBandInPlace`, `lowShelfInPlace`, `splitInPlace`) processing. The cutoff is clamped to `[0.0004, 0.45] * fs` (about 20 Hz at 48 kHz) and Q to `[0.5, 16]`. `normalizedBand = k * v1` keeps a 0 dB peak at any Q.
  - `GustField`: macro (`tau = 5 s, sigma = 0.35`) and micro (`tau = 0.55 s, sigma = 0.22`) Ornstein-Uhlenbeck gusts through an asymmetric smoother (attack `0.25 s`, release `1.6 s`). `uEff = clamp(windNorm * max(0, 0.65 + 0.55 * envelope), 0, 1.4)`, with a 1024-step history for lagged taps up to 0.68 s.
  - `HadamardFdnReverb`: four delay lines interpolating from `11, 17, 23, 31 ms` (mean free path 1) to `31, 47, 67, 97 ms` (mean free path 20) with at most 0.01 samples per sample of slew. Sabine `RT60 = 0.04 * meanFreePath / meanAbsorption` is clamped to `[0.12, 3] s`, and the feedback per line is capped at 0.78. Damping runs from 8 kHz (hard rooms) to 1.2 kHz (absorbing rooms). The four lines are encoded as a tetrahedral diffuse field, and the network goes idle after a full buffer of silence.
- **`StormSynthesizer`** (implements `StormAudioProducer`, control rate every 32 samples, gains ramped per sample):
  - Six octahedral bed lobes: Kellet pink noise, a +3 dB shelf below 120 Hz and a 25 Hz high-pass, split by a 400 Hz / 2500 Hz Linkwitz-Riley crossover. Each lobe is weighted by `sqrt(octLow/octMid/octHigh)` and scaled by `pow(uEff, 1.6)` at gust lags `0, 150, 260, 380, 510, 640 ms`. Gusts brighten the mid band (`0.55 + 0.45 * u`) and high band (`0.25 + 0.75 * u^2`). Exposed lobes facing upwind gain up to `1 + 0.35 * leeFactor` in energy. The bed noise is normalized to unit RMS by a measurement when the class loads.
  - Headwind buffeting (110 Hz low-passed noise in W with a 7 Hz squall envelope) scaled by headwind alignment, `leeFactor` and `smoothstep(0.25, 0.8, uEff)`.
  - Two Aeolian whistles gated at `uCrit = 0.55` and `0.85` (width 0.22), 320 to 1150 Hz, Q from 13 down to 6 in chaotic gusts, with plus or minus 4 percent pitch wander. A 75 to 210 Hz cavity moan (Q 4.5) has a 6 to 10 Hz ripple. All come from the portal direction and are dulled above `portalCutoffHz`.
  - Blowing snow hiss: three outdoor grain streams (3.8 to 8 kHz) from upwind and below, spreading around as `stormIntensity` rises, and indoor window and portal traces (3.48 kHz). The hiss is exactly zero when `!coldEnoughToSnow` or `blowingAmount < 0.02`.
  - Two fluttering foliage voices (1.35 kHz and 3.6 kHz) from the foliage direction, with the gust 300 ms late.
  - Spot emitter from independent noise: `spotMid`, `spotHigh`, `spotHiss` and `spotShare` of the whistle energy. FOA whistles and portal hiss scale by `1 - spotShare`, and the reverb hears both FOA and spot, so total power is conserved.
  - Output stage: a presence dip of up to -2.5 dB at 1.8 kHz scaled by `enclosure`, a 350 Hz low-pass with 1.4 gain when underwater, and a direction-preserving tanh peak guard above 0.85.
  - Geometry parameters follow their targets in 80 ms, or close in 20 ms and open in 45 ms for 250 ms after `snapGeneration` changes. Probe magnitudes are treated as energy fractions.
- **`AcousticFrame`:** `SPOT_SHARE_PER_WEIGHT = 0.45` and `spotShare()` give the probe and the synthesizer one definition of the spot share.
- **Docs:** No living documentation updated, because the synthesizer is not connected to gameplay audio yet.

**Decisions.**
- Gusts brighten the mid and high bands as well as raising the level. Gusts that only change loudness make the bed sound like breathing noise instead of rushing wind.
- Exposed lobes facing upwind get up to `1 + 0.35 * leeFactor` more energy. The probe's octahedral energies describe geometry only, so without this an open plain would not tell where the wind comes from.
- The bed is high-passed at 25 Hz. Kellet pink noise has much of its energy below hearing, which would spend limiter headroom on nothing.
- The reverb lines are encoded as plane waves from the corners of a tetrahedron. That is a physically valid diffuse field in ACN/SN3D, while equal decorrelated energy in W, Y, Z and X is not.
- The reverb hears the spot signal as well as FOA W, so moving energy to the spot emitter leaves the room tail unchanged.
- Outdoor hiss is three independent streams 120 degrees apart. A full storm then surrounds the listener without a coherent omnidirectional signal, which would sound inside the head.
- Indoor hiss is scaled by `enclosure`. Outdoors the portal direction points upwind, and without this the portal hiss would double the outdoor hiss.
- Probe magnitudes (`oct*`, `portalGain`, `foliageGain`, `windowHissGain`, `spot*`) are energy fractions, and the synthesizer uses their square roots as amplitudes. Power is conserved when the probe sets `spotMid` and `spotHigh` to the share it removes from the opening's bands and `spotHiss = portalGain * spotShare()`.
- The crossover has no phase compensation on the low band. Skipping it costs at most 0.3 dB near 1.2 kHz and saves one filter per lobe.

**Gameplay effect.** None yet. Nothing constructs `StormSynthesizer` outside GameTests until the probe and client wiring land. No save or network changes.

## Validation

- Build (`compileJava` + `compileGameTestJava`): succeeded.
- GameTests (`frostedheart_weather_sound`): `18` of `18` passed, the `7` plumbing tests plus `11` in `WeatherSoundDspGameTests`. Measured values:
  - SVF response matches the bilinear prototype within `2e-7 dB`, and it stays bounded (peak `14.3`) under random cutoff jumps every 32 samples at Q 16.
  - The three crossover bands sum to between `-0.297` and `0 dB` from 20 Hz to 20 kHz.
  - Gusts stay within `[0.03, 1.39]` over 600 s, with macro standard deviation `0.36`. Rises are `2.8` times faster than falls, and the bed gain swings `9.8 dB` between the 10th and 90th percentile.
  - The FDN tail falls more than 60 dB within 5 s in the hardest room and stays bounded while rooms change. Steady-state tail relative to input is `-7.3 dB` (cabin), `-6.7 dB` (stone cave) and `-15.1 dB` (snow hut). With zero send it leaves the signal untouched.
  - Calm snowfall is exactly silent. Too-warm and barely-blowing frames render bit-identical output, and blowing snow adds `3.9 dB` above 4 kHz.
  - Underwater lowers energy above 2 kHz by `29.7 dB` and raises it below 200 Hz by `2.9 dB`.
  - On the diffuse plain the inter-channel correlations (`XY`, `YZ`, `XZ`) are at most `0.012`, and FOA W to spot is `0.003`.
  - At `spotWeight` 0.5 and 1.0 the spot carries `8%` and `16%` of the power, and total power changes by less than `0.015 dB`.
  - All ten scenarios stay finite and within full scale, including transitions and a sanitized broken frame. The open plain blizzard averages `-19.3 dBFS` RMS over 30 s with a `0.81` peak, and the stone bunker and calm snowfall are silent.
  - With every layer active, rendering allocates `0 B` over 100 blocks and averages `0.84 ms` (max `1.32 ms`) per 30 ms block.

## Remaining Work

- Implement the 32-ray voxel acoustic probe that fills `AcousticFrame`, using `AcousticFrame.spotShare()` when partitioning a narrow opening between the octahedral bands and the spot emitter.
- Wire the synthesizer and probe into client ticks, replace the legacy wind playback, and tune layer levels by ear.
