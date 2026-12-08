# Citizen walking jitter and snap-back fixes

- Author: Claude (claude-opus-5-5)
- Date: 2026-12-01 22:58 CST
- Status: completed; all 26 `frostedheart_citizen_roads` GameTests pass; not yet checked in a graphical client
- Scope: player-town road residents — server road movement and client presentation (CPU batch, Flywheel, detailed entities)

## Symptom

Residents sometimes twitched or snapped back while walking.

## Causes found

1. CPU batch clock mismatch. Since `173cbbe9b` (2026-11-29) `ClientCitizen.now()` uses GUI ticks, but
   `ClientCitizenRenderer.render` still passed `(level.getGameTime() + partialTick) / 20` to `presentationPos`,
   `visualYaw` and `sampleBodyMotion`. On the CPU fallback (any Oculus shader pack; the owner's Prism log shows
   `cpu_batch` active on 2026-11-30) residents were drawn at the end of the 1.5 s extrapolation (or frozen at the
   segment start, depending on which clock was larger) and snapped back on every packet; yaw and limbs jumped too.
2. Road lane flips. `CitizenRoadPresentation` placed the stable side offset (up to 0.9 blocks) perpendicular to
   the 16-way `dir`. Every turn moved it to the other axis within one tick (up to 1.27 blocks sideways); on the
   staircase routes produced by four-connected BFS that happened at every block.
3. Road presentation ended with an instant snap (`roadPoseActive = false`) whenever a resident left the
   one-block road neighbourhood or a placement check failed.
4. Presentation targets were sampled at `now` including the partial tick of the frame that ran the tick, so
   sample spacing followed frame timing; at low FPS presented speed pulsed.
5. Detailed entities stored `presentationPos(tick now)` and vanilla lerped toward it, a tick behind the batch
   renderers; LOD and Top-K handoffs jumped by one tick of travel.
6. Gait phase. Flywheel road instances received one-tick road segments with the network segment's base phase,
   so limbs swung back every tick. On packet arrival both paths added the whole previous network segment,
   so the phase jumped whenever a packet arrived before or after that segment finished.
7. Flywheel snapshots written during the client tick were mapped to `uTime` with the tick-time animation clock;
   Flywheel advances that clock in its own END handler, so the mapping depended on handler order.
8. Server staircase walking. Routes are four-connected cells, so diagonal routes were walked cell by cell: the
   heading alternated east/south about every 5 ticks (yaw wiggle, lane flips, an immediate packet per turn),
   the leftover step at each waypoint was dropped (about 85% of rated commuting speed, dipping once per block),
   and a new trip first walked back to the current cell centre.

## Changes

- `ClientCitizenRenderer`: sample the shared presentation clock; world time only schedules light resampling.
- `ClientCitizen`: `TICK_SECONDS`, `tickTimeSeconds()` (nominal tick time), `tickTargetPos`, `roadLane`,
  `roadWalkPhase`, `roadWalkPhaseAt`, `networkWalkPhaseAt`, `endRoadPose`, `headingYaw`; `updateRoadPose` starts
  each segment from the presented position and gait; `update` keeps the presented phase across packets.
- `CitizenRoadPresentation`: sample at nominal tick time one tick ahead; signed lane applied relative to the
  smoothed heading; rate limits (narrow 4 blocks/s, widen 1.2 blocks/s) with a one-block lookahead; half/zero
  fallback when the body does not fit; fade the lane to zero before leaving road presentation.
- `FakeCitizenManager`: proxies store `tickTargetPos`, matching the batch paths frame for frame.
- `CitizenBatchRenderLayout.sampleBodyMotion`: road mode uses the road segment and phase; removed the unused
  `advanceWalkPhase`. `FlywheelCitizenBackend`: road instances carry `roadWalkPhase`; `animationOffsetTicks`
  is measured once per frame in `render` and used for all snapshot and yaw timestamps.
- `TownRoadNavigation`: straight-line aims up to `LOOKAHEAD = 6` waypoints ahead on the same floor, validated
  by a quarter-block body-footprint sweep; per-tick standability memo; step carry-over between same-floor
  segments; one sync heading per segment; footprint checks while walking a straight segment (route cell blocked:
  wait; off-route corner blocked: return to the route). Stairs, ladders and port transfers stay waypoint-by-waypoint.
- GameTests: `walkPhaseIsContinuousAcrossPackets`, `roadPresentationHandoffsAreSeamless`,
  `laneChangesAreRateLimited`, `detailedTargetLeadsByOneTick`, `staircaseRouteWalksStraightOnOpenGround`,
  `walledStaircaseStaysOnRouteCells`, `tripStartNeverStepsBackToTheCellCentre`,
  `obstacleOnStraightSegmentStopsAndResumes`.

## Validation

- `./gradlew compileJava compileGameTestJava` pass (existing deprecation warnings only).
- `./gradlew runGameTestServer -PgameTestNamespaces=frostedheart_citizen_roads`: all 26 required tests passed
  (18 existing, 8 new). The first run failed `newWallStopsAndRemovedWallResumes`, because the step carried
  onto the ladder and the resident never ended a tick on its bottom waypoint; carry-over is now same-floor only.
- Temporary timing probe (deleted, not committed): 200 walkers on one shared 33-step staircase route,
  600 measured ticks per round, master's navigation copied verbatim as the baseline. Master 129–176 µs/tick,
  new 52–95 µs/tick, over 4 rounds; 1356 trips completed versus 825 in the same ticks.
- Worked in worktree `.claude/worktrees/citizen-sim` (branch `claude/citizen-sim-fixes` from `master`),
  because the main checkout had active uncommitted block-art edits and a running dev client on `build/classes`.
- Not done: a graphical client check of the visual result, a 1000-resident render benchmark, and the Oculus CPU path on screen.

## Documentation impact

- `docs/town/citizen-rendering-at-scale.md`: Flywheel timing contract (render-time offset, shared clock note);
  road presentation continuity contract.
- `docs/town/hybrid-simulation-architecture.md`: straight-line road walking; corrected the §7.3 clock wording.

## Remaining work

- Batch positions are quantized to 1/16 block (`S2CCitizenBatchPacket.LOCAL_QUANT = 64`): near the player
  that is up to about ±8% speed variance per 4-tick segment; finer local coordinates need a protocol bump.
- `ClientCitizen.update` uses the last measured packet gap as the next window, so arrival jitter still
  modulates speed slightly; a smoothed gap or server tick stamps would remove it.
