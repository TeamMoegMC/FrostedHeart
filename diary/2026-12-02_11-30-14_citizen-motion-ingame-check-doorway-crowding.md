# Citizen motion in-game check, ladder carry and doorway crowding

- Author: Claude (claude-opus-5-5)
- Date: 2026-12-02 11:30 CST
- Status: completed; all 28 `frostedheart_citizen_roads` GameTests pass; checked in a real bridge client against a master baseline
- Scope: follow-up to `2026-12-01_22-58-12_citizen-walking-jitter-snapback-fix.md` — in-game measurement, the ladder
  snap that remained, and residents crowding house doorways (reported by the owner from the running client)

## Method

- New development command `roads motion <ticks> [label]` (`devtools/TownRoadMotionProbe`, agent bridge only): every
  rendered frame it writes, for residents within 40 blocks of the camera, the detailed proxy's interpolated render
  position, the shared presentation position and the presentation position on world time (what the CPU batch drew
  before the fix) to `<gameDir>/agent/motion-<label>.csv`.
- Fixture: bridge client from the worktree `run/`, fresh flat world, `roads setup`, `roads populate` (16 real
  residents via `town.addResident`), camera at (9.5, 70, 15) over the street; 900-tick traces on Flywheel and on
  `cpu_batch`. Baseline: the same commands in a temporary detached worktree of `master` plus only the probe (removed).
- Per walking frame: one-frame jumps over 0.25 blocks, backward motion over 0.02, sideways over 0.05, frozen frames,
  speed coefficient of variation. Per frame and pair on one floor: bodies closer than 0.6 blocks (overlap) or 0.2 (stack).

## Results

| Path | Jumps >0.25 per 10k walking frames | Max backward step | Frozen frames | Speed CV |
|---|---|---|---|---|
| master Flywheel / detailed | 57–77 | 0.32–0.35 | ~4% | 0.77–0.84 |
| master CPU batch (as drawn) | 117 | 0.90 | 75% | 2.45 |
| fixed, before ladder carry | 25–28 (all at the ladder foot) | 0.06–0.07 | 5–6% | 0.56–0.57 |
| fixed, final (Flywheel, CPU) | 0–1 outside frame hitches | 0.04–0.09 | ~6% | 0.47–0.55 |

- In the fixed build the detailed proxies' drawn positions equal the shared presentation position frame for frame.
- Remaining one-frame jumps all fall in frames where game time advanced two or more ticks (several residents jump in
  the same frame), i.e. frame-time hitches, not presentation discontinuities.

Ground-level standing pairs (the dead-end walkway at y 74 excluded):

| Run | Overlapping | Stacked | Walkers through standing residents per frame |
|---|---|---|---|
| master Flywheel / CPU | 12.6% / 17.7% | 10.8% / 15.7% | 0.31 / 0.14 |
| jitter fixes only | 17.4% | 16.5% | 0.14 |
| spread over free cells | 2.3% | 0.6% | 0.15 |
| spread, preferring cells beside the road | 2.8% | 1.1% | 0.08 |

## Changes

- Ladder snap: stepping onto or off a ladder face moved the body up to ~1 block within one tick. The difference is
  now carried (`ClientCitizen.roadCarryX/Z`) and decays at `CitizenRoadPresentation.POSE_CARRY_RATE = 4` blocks/s.
- Doorway crowding: road mode has no separation, every housemate was placed on the single road exit cell, and every
  trip to a building ended on its door cell, so residents stacked on one point. Now a route ending in a doorway stops
  in front of it (`TownRoadNavigation.tick`), arrivals take the nearest free cell on the same floor within
  `STANDING_SEARCH_STEPS = 2` steps, preferring cells beside the road (`TownRoadNetwork.onRoute`), never doorways or
  ladders, and reserve it (`standingSpot`, `freeSpot`); placement and waking use the same search (`homeRoadSpot`,
  `TownSimData.placeAtHomeExit`). Standing residents keep a lane within `STANDING_LANE = 0.2` blocks.
- GameTests `arrivalsSpreadOutInFrontOfTheDoor`, `housematesTakeSeparateExitCells`; the staircase test checks speed
  and heading up to the route end, after which the resident steps aside.
- A first step-aside version climbed onto one-block "walls" in `walledStaircaseStaysOnRouteCells`; the search now
  stays on the end cell's floor.

## Validation

- `./gradlew runGameTestServer -PgameTestNamespaces=frostedheart_citizen_roads`: all 28 required tests passed.
- Real client runs as above; server `roads status` after populating showed 16 residents on 16 distinct cells (before:
  ids 1/3/4, 7–10 and 11/12/14/15 each shared one cell). Close-ups of the left house door showed nobody in the doorway.
- Test world copied to the main checkout as `run/saves/citizen-jitter-fixed-1202b`. Screenshots and traces stay in
  the worktree `run/agent/` as local artifacts, not committed.

## Documentation impact

- `docs/town/hybrid-simulation-architecture.md`: end-of-trip standing spots.
- `docs/town/citizen-rendering-at-scale.md`: standing lane clamp and ladder carry.

## Remaining work

- A dead end with fewer free cells than arriving residents (the fixture's one-block walkway in front of the ladder
  house) still stacks the extra arrivals on its end cell.
- Residents passing each other on a ladder overlap briefly; lanes are zero on ladders by design.
- Walking residents still pass through each other and through standing ones; road mode has no avoidance.
