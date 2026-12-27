# Weather ClientLevel Unload Cleanup, Blizzard Drift Cap Fix, And Snowy Leaf Tick Deduplication

- Time: `2026-12-11 22:17:00 +0200`
- Author: `Gemini 4 Neon, supervised by empireu (outside contributor)`
- Status: `done` (implemented, compiled, GameTest-verified, and verified in `runClient`).
- Scope:
  - Added: `diary/2026-12-11_22-17-00_weather-clientlevel-cleanup-drift-cap-and-leaf-tick.md`
  - Modified: `WeatherFogRenderer`, `SnowfallRenderer`, `FHClientEvents`, `SnowFlakes`, `ClimateBlockUpdates`, `SnowFlakesGameTests`

## Completed

**Why.** Three issues in the climate and weather subsystems needed cleanup:
1. Static `ClientLevel` references in `WeatherFogRenderer`, `SnowfallRenderer`, `FogCavityMap`, and `SnowLeeMap` were not cleared on client level unload, retaining the previous `ClientLevel` after dimension changes to the Nether/End or quitting to the title screen.
2. `SnowFlakes.maxDrift` treated `blizzardMaxDrift == 0.0` as unset and fell back to `snowMaxDrift`, preventing the `snowBlizzardMaxDrift` setting's lower bound (`0.0`) from making blizzard flakes fall straight.
3. `ClimateBlockUpdates.tickAfterThunder` ran the snowy-leaf random-tick check twice in the same per-block loop, repeating temperature and canopy-cap work whenever the first call returned `false`.

**What changed.**
- **Client level unload cleanup (`WeatherFogRenderer`, `SnowfallRenderer`, `FHClientEvents`):**
  - Added `WeatherFogRenderer.onLevelUnload()` to clear `keptFrameLevel`, the fluid check cache (`fluidCheckLevel`, `fluidCheckCamera`, `fluidCheckFrame`, cached coordinates, and `cachedFluidInCamera`), transient frame references (`frameCamera`, `capturedMainTarget`, translucent capture flags), `nearCavityQuery`, and invoke `FogCavityMap.onLevelChanged(null)`.
  - Factored the duplicated level-change reset block in `SnowfallRenderer` (`renderBehindTranslucent` and `onRenderLevelStage`) into `resetForLevel(@Nullable ClientLevel)` and added `SnowfallRenderer.onLevelUnload()` calling `resetForLevel(null)` (clearing `filledLevel`, drift/depth/tier/debug state, and calling `SnowLeeMap.onLevelChanged(null)`).
  - Invoked `WeatherFogRenderer.onLevelUnload()` and `SnowfallRenderer.onLevelUnload()` from the client branch of `FHClientEvents.unloadWorld`.
- **Blizzard drift cap (`SnowFlakes`, `SnowFlakesGameTests`):**
  - Changed `SnowFlakes.maxDrift` from `blizzardMaxDrift > 0.0` to `blizzardMaxDrift >= 0.0` so `0.0` is honored as a valid cap while negative and non-finite values still fall back to `snowMaxDrift`.
  - Added assertions for `blizzardMaxDrift = 0.0` at storm intensities `1.0` and `0.5` to `SnowFlakesGameTests.driftCapKeepsFlakesSteepAndLeavesLightWind`.
- **Snowy leaf random-tick deduplication (`ClimateBlockUpdates`):**
  - Removed the duplicate second `if (!handled && SnowyLeaves.isSnowableLeaf(blockstate2))` block after the `PlantTempData` check and kept the plant-gate comment directly above the `PlantTempData` check.

**Decisions.**
- Kept `FogCavityMap.onLevelChanged` and `SnowLeeMap.onLevelChanged` package-private and invoked them from `WeatherFogRenderer.onLevelUnload()` and `SnowfallRenderer.onLevelUnload()` so each renderer owns the lifecycle of its auxiliary map.
- Kept the first snowy-leaf check before the `PlantTempData` block so tick evaluation order is unchanged.

**Gameplay effect.** No change under default settings. Dimension switches and disconnects release all climate renderer references to the outgoing `ClientLevel`, setting `snowBlizzardMaxDrift` to `0.0` makes blizzard snowflakes fall straight as documented, and server random ticks in snowy forests avoid duplicate no-op leaf evaluations.

**Documentation impact.** None needed; existing climate documentation already describes these behaviors.

## Validation

- Build (`compileJava`, `compileGameTestJava`): succeeded (`0` errors).
- GameTests (`frostedheart_weather`, `frostedheart_snowy_leaves`):
  - Before the `SnowFlakes.maxDrift` fix: `1` failure in `frostedheart_weather` (`driftcapkeepsflakessteepandleaveslightwind: maxDrift in a blizzard with a cap of 0 is 4.0 instead of 0.0`).
  - After all fixes: `238` of `238` passed (`224` weather, `14` snowy leaves).
- Client (`runClient`, `jcmd` `GC.class_histogram` and heap dump inspection):
  - Before fix: `ClientLevel` live count was `1` in Overworld, `2` in Nether, and `2` at title screen.
  - After fix: `GC.class_histogram` still reported `2` in Nether and `2` at title screen in the dev environment because two third-party mods retain the previous level (`com.jozufozu.flywheel.backend.instancing.InstancedRenderDispatcher.instanceWorlds` and `com.lowdragmc.lowdraglib.test.TestJEIPlugin$TestJEIRecipe.modularUI`), so live heap dumps were inspected directly:
    - In the Nether: zero `content/climate` (or FrostedHeart) static fields referenced the old Overworld `ClientLevel`; `FogCavityMap.trackedLevel` and `SnowLeeMap.trackedLevel` referenced only the active Nether level, and `WeatherFogRenderer.keptFrameLevel`, `WeatherFogRenderer.fluidCheckLevel`, and `SnowfallRenderer.filledLevel` were null.
    - At the title screen: zero static fields anywhere in the JVM referenced any `ClientLevel`.
  - Visual check: re-entering the Overworld resumed weather fog, snowfall, and lamp light cleanly.
