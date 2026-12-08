package com.teammoeg.frostedheart.content.town.citizen.nav;

import java.util.*;
import com.teammoeg.frostedheart.content.town.block.blockscanner.*;
import com.teammoeg.frostedheart.content.town.citizen.sim.*;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * Shared routes per town, runtime cursors per stable citizen id. Never persists route indices.
 * <p>
 * 路线是一格一步的四连通航点，斜向路线因此呈阶梯形。居民不逐格走阶梯：在同一层地面上，
 * 它直线走向前方 {@value #LOOKAHEAD} 个航点内最远的、身体能直线通过的航点，同层转弯处的剩余
 * 步长计入下一段，所以速度均匀、朝向稳定。楼梯、梯子与建筑端口转接仍逐个航点处理。
 * <p>
 * Routes are four-connected waypoints one block apart, so diagonal routes are staircases.
 * Residents do not walk the staircase cell by cell: on one floor they head straight for the
 * farthest waypoint, within {@value #LOOKAHEAD} ahead, that their body can reach in a straight
 * line, and the step left over at a waypoint carries into the next segment on the same floor, so
 * speed stays even and the heading steady. Stairs, ladders and building-port transfers still go
 * waypoint by waypoint.
 */
public final class TownRoadNavigation {
    /** Farthest waypoint ahead a resident may walk to in one straight line; waypoints are one block apart. */
    static final int LOOKAHEAD = 6;
    /** Spacing of body-footprint samples along a straight line, in fixed-point units (a quarter block). */
    private static final int LINE_SAMPLE_STEP = CitizenState.FIXED_SCALE / 4;
    /** Segments one tick may cover; the budget left after reaching a waypoint carries into the next. */
    private static final int MAX_SEGMENTS_PER_TICK = 4;
    /** Steps a resident may move on from where its trip ends, or from its home exit, to stand on a free cell. */
    static final int STANDING_SEARCH_STEPS = 2;

    private static final class Cursor {
        List<TownRoadNetwork.Waypoint> path = List.of();
        int next, targetX, targetZ;
        /** Waypoint steered at in a straight line, or -1 to choose again from the resident's position. */
        int aim = -1;
        /** Aim the heading below was measured for; the heading stays fixed along one straight segment. */
        int headingFor = -1;
        int headingX, headingZ;
        /** Standing spot taken at the end of this trip, reserved against other arrivals; null while walking. */
        BlockPos spot;
        byte state;
        boolean waiting;
        long retryAt;
    }
    private final Map<Integer, Cursor> cursors = new HashMap<>();
    private UUID version;
    private TownRoadNetwork network;
    private LoadedTownWorld terrain;
    private long terrainTick = Long.MIN_VALUE;
    /** Standability answers for the current tick's terrain sample, keyed by packed block position. */
    private final LongOpenHashSet standable = new LongOpenHashSet(), unstandable = new LongOpenHashSet();
    private final AbstractWorld pathWorld = new AbstractWorld() {
        public BlockType getBlockType(BlockPos pos) { return terrain.getPathBlockType(pos); }
        public int getMaxY(BlockPos pos) { return terrain.getMaxY(pos); }
    };

    private void sampleTerrain(ServerLevel level, long time) {
        if (terrainTick != time) {
            terrain = new LoadedTownWorld(level);
            terrainTick = time;
            standable.clear();
            unstandable.clear();
        }
    }

    /** Returns a standable road exit for initial placement and wake-up, or null for ordinary house placement. */
    public BlockPos homeRoadExit(ServerLevel level, BlockPos home) {
        BlockPos entry = network.entrance(home, null);
        if (entry == null || !network.working(home)) return null;
        sampleTerrain(level, level.getGameTime());
        return RoomPathfinder.canStandAt(pathWorld, entry) ? entry : null;
    }

    /**
     * 住宅道路出口附近、没有其他居民站着的一格，用于初始安置与起床；所有同屋居民不再叠在同一格。
     * <p>
     * A cell by the home's road exit that no other resident stands on, for initial placement and
     * waking, so housemates no longer stack on one cell.
     *
     * @return 出口或附近的空闲格；没有道路出口时返回 null / the exit or a free cell near it; null without a road exit
     */
    public BlockPos homeRoadSpot(ServerLevel level, BlockPos home, CitizenSim sim, int index) {
        BlockPos exit = homeRoadExit(level, home);
        if (exit == null) return null;
        List<BlockPos> steps = freeSpot(sim, index, exit);
        return steps == null || steps.isEmpty() ? exit : steps.get(steps.size() - 1);
    }

    public void update(TownConnectivity connectivity) {
        update(connectivity.version(), connectivity.view());
    }
    public void clear() {
        version = null; network = null; cursors.clear(); terrain = null; terrainTick = Long.MIN_VALUE;
        standable.clear(); unstandable.clear();
    }
    public void update(UUID nextVersion, TownConnectivity.Result view) {
        if (!nextVersion.equals(version)) {
            version = nextVersion; network = new TownRoadNetwork(view); cursors.clear();
        }
    }
    public void remove(int id) { cursors.remove(id); }
    public boolean arrived(CitizenSim sim, int i) {
        Cursor cursor = cursors.get(sim.id[i]);
        return cursor != null && !cursor.waiting && cursor.next >= cursor.path.size()
                && cursor.state == sim.state[i] && cursor.targetX == sim.tx[i] && cursor.targetZ == sim.tz[i];
    }
    public void tick(CitizenSimScheduler scheduler, CitizenContainer container, CitizenSim sim,
            ServerLevel level, int i, long time) {
        BlockPos home = BlockPos.of(sim.homePos[i]);
        if (sim.homePos[i] == CitizenSim.NO_HOME_POS) home = new BlockPos(sim.homeX[i], sim.py[i] >> 10, sim.homeZ[i]);
        if (!network.working(home)) { sim.halt[i] = 1; cursors.remove(sim.id[i]); return; }
        if (!CitizenState.MOVING[sim.state[i]]) {
            cursors.remove(sim.id[i]);
            sim.halt[i] = 1; return;
        }
        sampleTerrain(level, time);
        Cursor cursor = cursors.get(sim.id[i]);
        if (cursor == null || cursor.state != sim.state[i] || cursor.targetX != sim.tx[i] || cursor.targetZ != sim.tz[i]
                || (cursor.waiting && time >= cursor.retryAt)) {
            cursor = new Cursor(); cursor.state = sim.state[i];
            BlockPos goal = switch (sim.state[i]) {
                case CitizenState.WORK -> container.workBuildingPosition(i);
                case CitizenState.RETURN_HOME -> home;
                default -> network.wanderTarget(home, CitizenState.nextRand(sim.id[i], time));
            };
            BlockPos position = new BlockPos(sim.px[i] >> 10, sim.py[i] >> 10, sim.pz[i] >> 10);
            // On the upper half of a step the integer feet cell can still be the raised floor.
            if ((sim.py[i] & 1023) != 0 && pathWorld.getBlockType(position) == AbstractWorld.BlockType.WALL
                    && RoomPathfinder.canStandAt(pathWorld, position.above())) position = position.above();
            if (goal != null) cursor.path = network.fromPosition(position, home, goal,
                    BlockPos.of(container.homeEntrancePosition(i)), pathWorld);
            // Stop in front of the destination's doorway instead of standing in it.
            if (cursor.path.size() >= 2 && isDoor(cursor.path.get(cursor.path.size() - 1).pos()))
                cursor.path = cursor.path.subList(0, cursor.path.size() - 1);
            cursor.waiting = cursor.path.isEmpty();
            if (cursor.waiting) {
                // Local obstacles can change without changing the shared road graph.
                cursor.retryAt = time + 100 + Math.floorMod(sim.id[i] - time, 20);
            } else {
                BlockPos last = cursor.path.get(cursor.path.size() - 1).pos();
                sim.tx[i] = (last.getX() << 10) + 512; sim.tz[i] = (last.getZ() << 10) + 512;
            }
            cursor.targetX = sim.tx[i]; cursor.targetZ = sim.tz[i]; cursors.put(sim.id[i], cursor);
        }
        if (cursor.waiting || cursor.next >= cursor.path.size()) { sim.halt[i] = 1; return; }
        int startX = sim.px[i], startZ = sim.pz[i];
        double budget = CitizenState.SPEED[sim.state[i]];
        boolean transfer = false;
        for (int pass = 0; pass < MAX_SEGMENTS_PER_TICK && budget > 0 && cursor.next < cursor.path.size(); pass++) {
            if (cursor.aim < cursor.next) cursor.aim = chooseAim(cursor, sim, i);
            var waypoint = cursor.path.get(cursor.aim);
            BlockPos target = waypoint.pos();
            int x = (target.getX() << 10) + 512, y = target.getY() << 10, z = (target.getZ() << 10) + 512;
            if (waypoint.buildingTransfer()) {
                // Each segment starts at a building port. Entrance-to-exit transfer is intentionally not indoor navigation.
                sim.px[i] = x; sim.py[i] = y; sim.pz[i] = z;
                cursor.next = cursor.aim + 1; cursor.aim = -1;
                transfer = true;
                scheduler.sync.notifyRelocated(sim.id[i]);
                break;
            }
            // A new obstacle on the route: wait in place, and continue once it is gone.
            if (!standable(target.getX(), target.getY(), target.getZ())) break;
            int dx = x - sim.px[i], dy = y - sim.py[i], dz = z - sim.pz[i];
            if (cursor.headingFor != cursor.aim) {
                cursor.headingFor = cursor.aim;
                cursor.headingX = dx;
                cursor.headingZ = dz;
            }
            double distance = Math.sqrt((double) dx * dx + (double) dy * dy + (double) dz * dz);
            boolean reached = distance <= budget;
            int nx = reached ? x : sim.px[i] + (int) Math.round(dx * budget / distance);
            int ny = reached ? y : sim.py[i] + (int) Math.round(dy * budget / distance);
            int nz = reached ? z : sim.pz[i] + (int) Math.round(dz * budget / distance);
            if (cursor.aim > cursor.next && !enterCells(cursor, sim, i, nx, nz)) break;
            sim.px[i] = nx; sim.py[i] = ny; sim.pz[i] = nz;
            if (!reached) break;
            budget -= distance;
            cursor.next = cursor.aim + 1; cursor.aim = -1;
            // Only a continuation on the same floor carries the step; stairs, ladders and transfers start a new tick.
            if (cursor.next < cursor.path.size()) {
                TownRoadNetwork.Waypoint following = cursor.path.get(cursor.next);
                if (following.buildingTransfer() || following.pos().getY() != target.getY()) break;
            }
        }
        if (cursor.next >= cursor.path.size() && cursor.spot == null) cursor.spot = standingSpot(cursor, sim, i);
        boolean movedHorizontally = sim.px[i] != startX || sim.pz[i] != startZ;
        if (!transfer && movedHorizontally && (cursor.headingX != 0 || cursor.headingZ != 0)) {
            // One heading per straight segment; re-measuring toward the aim every tick lets rounding flip the 16-way bin.
            byte direction = (byte) CitizenState.dirFromVector(cursor.headingX, cursor.headingZ);
            if (direction != sim.dir[i]) scheduler.sync.notifyImmediate(sim.id[i]);
            sim.dir[i] = direction;
        }
        sim.halt[i] = (byte) (transfer || !movedHorizontally ? 1 : 0);
        sim.sepX[i] = sim.sepZ[i] = 0;
    }

    /**
     * 选择直线前进的航点：当前航点之后 {@value #LOOKAHEAD} 个以内、与居民同层、途中没有建筑
     * 转接、且身体沿直线能通过的最远航点。居民正在台阶上或当前航点就要换层时只走当前航点。
     * <p>
     * Picks the waypoint to walk straight at: the farthest one within {@value #LOOKAHEAD} after the
     * current waypoint that is on the resident's floor, has no building transfer before it, and
     * that the body can reach along a straight line. On a step, or when the current waypoint changes
     * floor, only the current waypoint is used.
     */
    private int chooseAim(Cursor cursor, CitizenSim sim, int i) {
        int first = cursor.next;
        List<TownRoadNetwork.Waypoint> path = cursor.path;
        if ((sim.py[i] & (CitizenState.FIXED_SCALE - 1)) != 0) return first;
        int feetY = sim.py[i] >> 10;
        TownRoadNetwork.Waypoint start = path.get(first);
        if (start.buildingTransfer() || start.pos().getY() != feetY) return first;
        int best = first;
        int limit = Math.min(path.size() - 1, first + LOOKAHEAD);
        for (int k = first + 1; k <= limit; k++) {
            TownRoadNetwork.Waypoint waypoint = path.get(k);
            BlockPos pos = waypoint.pos();
            if (waypoint.buildingTransfer() || pos.getY() != feetY
                    || !clearLine(sim.px[i], sim.pz[i], (pos.getX() << 10) + 512, (pos.getZ() << 10) + 512, feetY))
                break;
            best = k;
        }
        return best;
    }

    /** Whether every cell the body overlaps along a straight line is standable on {@code feetY}. */
    private boolean clearLine(int fromX, int fromZ, int toX, int toZ, int feetY) {
        long dx = (long) toX - fromX, dz = (long) toZ - fromZ;
        int samples = Math.max(1, (int) Math.ceil(Math.sqrt((double) (dx * dx + dz * dz)) / LINE_SAMPLE_STEP));
        int radius = CitizenState.COLLISION_RADIUS;
        for (int s = 0; s <= samples; s++) {
            int x = fromX + (int) (dx * s / samples), z = fromZ + (int) (dz * s / samples);
            for (int cellX = (x - radius) >> 10; cellX <= (x + radius - 1) >> 10; cellX++)
                for (int cellZ = (z - radius) >> 10; cellZ <= (z + radius - 1) >> 10; cellZ++)
                    if (!standable(cellX, feetY, cellZ)) return false;
        }
        return true;
    }

    /**
     * 直线段上的一步：检查身体本步新覆盖的格子（地形可能在选定直线后改变），并记录途经的路线航点。
     * 被挡的是路线格就原地等待，与逐格行走相同；被挡的是直线抄近路经过的非路线格，就回到路线本身。
     * <p>
     * One step along a straight segment: checks the cells the body newly covers (terrain may change
     * after the line was chosen) and records route waypoints passed on the way. A blocked route cell
     * means waiting in place, as when walking cell by cell; a blocked off-route cell that the line
     * cut across sends the resident back to the route itself.
     */
    private boolean enterCells(Cursor cursor, CitizenSim sim, int i, int nextX, int nextZ) {
        int feetY = sim.py[i] >> 10, radius = CitizenState.COLLISION_RADIUS;
        int oldMinX = (sim.px[i] - radius) >> 10, oldMaxX = (sim.px[i] + radius - 1) >> 10;
        int oldMinZ = (sim.pz[i] - radius) >> 10, oldMaxZ = (sim.pz[i] + radius - 1) >> 10;
        for (int cellX = (nextX - radius) >> 10; cellX <= (nextX + radius - 1) >> 10; cellX++) {
            for (int cellZ = (nextZ - radius) >> 10; cellZ <= (nextZ + radius - 1) >> 10; cellZ++) {
                if (cellX >= oldMinX && cellX <= oldMaxX && cellZ >= oldMinZ && cellZ <= oldMaxZ) continue;
                if (!standable(cellX, feetY, cellZ)) {
                    if (routeIndex(cursor, cellX, feetY, cellZ) < 0) cursor.aim = cursor.next;
                    return false;
                }
            }
        }
        int centerX = nextX >> 10, centerZ = nextZ >> 10;
        if (centerX != sim.px[i] >> 10 || centerZ != sim.pz[i] >> 10) {
            int passed = routeIndex(cursor, centerX, feetY, centerZ);
            if (passed >= 0 && passed < cursor.aim) cursor.next = passed + 1;
        }
        return true;
    }

    /** Index of the route waypoint at a cell between the cursor's next waypoint and its aim, or -1. */
    private static int routeIndex(Cursor cursor, int x, int y, int z) {
        for (int k = cursor.next; k <= cursor.aim; k++) {
            BlockPos pos = cursor.path.get(k).pos();
            if (pos.getX() == x && pos.getZ() == z && pos.getY() == y) return k;
        }
        return -1;
    }

    /**
     * 行程结束处的站位：优先走到路边最近的空闲格（作为追加航点），路边没有空位时才站在路上的空闲格，
     * 并为本次到达保留该格。同一目的地的多名居民因此分散站开、给行人让路，不再叠在一点。
     * <p>
     * Where this trip ends: the nearest free cell beside the road, walked to as extra waypoints, or a free
     * cell on the road when nothing beside it is free, reserved for this arrival. Several residents
     * heading to one place therefore stand apart and out of the walkers' way instead of stacking on one point.
     */
    private BlockPos standingSpot(Cursor cursor, CitizenSim sim, int i) {
        BlockPos end = cursor.path.get(cursor.path.size() - 1).pos();
        List<BlockPos> steps = freeSpot(sim, i, end);
        if (steps == null || steps.isEmpty()) return end;
        List<TownRoadNetwork.Waypoint> extended = new ArrayList<>(cursor.path.size() + steps.size());
        extended.addAll(cursor.path);
        for (BlockPos step : steps) extended.add(new TownRoadNetwork.Waypoint(step, false));
        cursor.path = extended;
        return steps.get(steps.size() - 1);
    }

    /**
     * Steps from {@code root} to a standing cell on its floor at most {@value #STANDING_SEARCH_STEPS} steps away, never
     * a doorway or a ladder, where no other present resident of {@code sim} stands or has reserved the end of its trip. The
     * nearest such cell beside the roads wins, so standing residents keep the way clear for walkers; the nearest
     * one on a road is used only when nothing beside it is free. Empty when that cell is {@code root} itself; null
     * when every cell nearby is taken.
     */
    private List<BlockPos> freeSpot(CitizenSim sim, int self, BlockPos root) {
        Map<BlockPos, BlockPos> parent = new HashMap<>();
        ArrayDeque<BlockPos> frontier = new ArrayDeque<>();
        parent.put(root, root);
        frontier.add(root);
        BlockPos onRoad = null;
        for (int depth = 0; depth <= STANDING_SEARCH_STEPS && !frontier.isEmpty(); depth++) {
            for (int count = frontier.size(); count > 0; count--) {
                BlockPos cell = frontier.remove();
                if (standingCell(cell) && !occupied(sim, self, cell)) {
                    if (!network.onRoute(cell)) return stepsTo(parent, root, cell);
                    if (onRoad == null) onRoad = cell;
                }
                if (depth == STANDING_SEARCH_STEPS) continue;
                // Stand aside on the same floor; stepping up onto a ledge just to wait looks wrong.
                for (BlockPos next : RoomPathfinder.getNeighbors(pathWorld, root, cell))
                    if (next.getY() == root.getY() && standingCell(next) && parent.putIfAbsent(next, cell) == null)
                        frontier.add(next);
            }
        }
        return onRoad == null ? null : stepsTo(parent, root, onRoad);
    }

    private static List<BlockPos> stepsTo(Map<BlockPos, BlockPos> parent, BlockPos root, BlockPos cell) {
        List<BlockPos> steps = new ArrayList<>();
        for (BlockPos step = cell; !step.equals(root); step = parent.get(step)) steps.add(step);
        Collections.reverse(steps);
        return steps;
    }

    /** A cell a resident may stand on: not in a doorway and not on a ladder. */
    private boolean standingCell(BlockPos cell) {
        return !isDoor(cell) && pathWorld.getBlockType(cell) != AbstractWorld.BlockType.LADDER
                && pathWorld.getBlockType(cell.above()) != AbstractWorld.BlockType.LADDER;
    }

    private boolean isDoor(BlockPos pos) {
        return terrain.getBlockState(pos).getBlock() instanceof net.minecraft.world.level.block.DoorBlock;
    }

    /** Whether another present resident of {@code sim} stands on {@code cell} or has reserved it for its arrival. */
    private boolean occupied(CitizenSim sim, int self, BlockPos cell) {
        int x = cell.getX(), y = cell.getY(), z = cell.getZ();
        for (int j = 0; j < sim.size(); j++) {
            if (j != self && CitizenPresence.spatialPresent(sim.state[j])
                    && sim.px[j] >> 10 == x && sim.py[j] >> 10 == y && sim.pz[j] >> 10 == z) return true;
        }
        int selfId = sim.id[self];
        for (var entry : cursors.entrySet())
            if (entry.getKey() != selfId && cell.equals(entry.getValue().spot)) return true;
        return false;
    }

    private boolean standable(int x, int y, int z) {
        long key = BlockPos.asLong(x, y, z);
        if (standable.contains(key)) return true;
        if (unstandable.contains(key)) return false;
        boolean result = RoomPathfinder.canStandAt(pathWorld, new BlockPos(x, y, z));
        (result ? standable : unstandable).add(key);
        return result;
    }
}
