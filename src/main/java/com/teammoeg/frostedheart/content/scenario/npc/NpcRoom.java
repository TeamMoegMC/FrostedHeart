package com.teammoeg.frostedheart.content.scenario.npc;

import com.teammoeg.frostedheart.content.town.block.blockscanner.LoadedTownWorld;
import com.teammoeg.frostedheart.content.town.citizen.nav.RoadPresentation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.BiPredicate;

/**
 * The walkable part of one room. Vertices are actual support heights, never the block
 * containing a wall-mounted prop. The graph retains no chunk or level references.
 */
final class NpcRoom {
    private static final int MAX_FLOOR = 384;
    private static final int MAX_COLUMN = 32;
    private static final int LOCAL_DISTANCE = 3;
    static final double EPS = 1e-5;

    final Map<Vec3, List<Vec3>> edges = new LinkedHashMap<>();
    final Set<Vec3> entrances = new LinkedHashSet<>();
    final Set<Vec3> openings = new LinkedHashSet<>();
    final Map<Block, Set<BlockPos>> objects = new HashMap<>();
    final boolean local;

    private NpcRoom(boolean local) {
        this.local = local;
    }

    static AABB body(Vec3 p) {
        return new AABB(p.x - .3, p.y + EPS, p.z - .3, p.x + .3, p.y + 1.8, p.z + .3);
    }

    static Vec3 eyes(Vec3 p) {
        return p.add(0, 1.62, 0);
    }

    static boolean visible(LoadedTownWorld world, Vec3 from, Vec3 contact) {
        return world.clip(new ClipContext(from, contact.lerp(from, .001), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, null)).getType() == HitResult.Type.MISS;
    }

    /** Check the whole sweep, including blocks such as fences extending above their own cell. */
    static boolean clear(LoadedTownWorld world, AABB box) {
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY - 1, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            BlockState state = world.getBlockState(pos);
            if (state.isAir()) continue;
            if (!state.getFluidState().isEmpty() && pos.getY() + 1 > box.minY) return false;
            for (AABB part : state.getCollisionShape(world, pos).toAabbs()) {
                if (box.intersects(part.move(pos))) return false;
            }
        }
        return true;
    }

    static boolean canStand(LoadedTownWorld world, Vec3 foot) {
        BlockPos cell = BlockPos.containing(foot);
        if (!world.hasChunkAt(cell) || world.getBlockState(cell).getBlock() instanceof DoorBlock
                || world.getBlockState(cell.above()).getBlock() instanceof DoorBlock) return false;
        Double surface = RoadPresentation.surface(world, foot.x, foot.y, foot.z);
        if (surface == null || Math.abs(surface - foot.y) > EPS || !clear(world, body(foot))) return false;
        // The centre of a fence post can support a ray, but cannot support both feet.
        int corners = 0;
        for (int dx = -1; dx <= 1; dx += 2) for (int dz = -1; dz <= 1; dz += 2) {
            Double y = RoadPresentation.surface(world, foot.x + dx * .25, foot.y, foot.z + dz * .25);
            if (y != null && Math.abs(y - foot.y) < EPS) corners++;
        }
        return corners >= 2;
    }

    @Nullable
    static Vec3 floor(LoadedTownWorld world, double x, double y, double z) {
        Double h = RoadPresentation.surface(world, x, y, z);
        // At the centre of a stair the two treads meet. The upper one clears the body.
        BlockPos cell = BlockPos.containing(x, y, z);
        if (world.getBlockState(cell).getBlock() instanceof StairBlock) h = cell.getY() + 1.;
        if (h == null) return null;
        Vec3 foot = new Vec3(x, h, z);
        return canStand(world, foot) ? foot : null;
    }

    private static boolean canStep(LoadedTownWorld world, Vec3 a, Vec3 b) {
        double dy = Math.abs(a.y - b.y);
        if (dy > .6 && (dy > 1 || !(world.getBlockState(BlockPos.containing(a.y > b.y ? a : b).below())
                .getBlock() instanceof StairBlock))) return false;
        double y = Math.max(a.y, b.y);
        return clear(world, body(new Vec3(a.x, y, a.z)).minmax(body(new Vec3(b.x, y, b.z))));
    }

    /** Scan once for the requested block types. On incomplete terrain the caller may retry locally. */
    @Nullable
    static NpcRoom scan(LoadedTownWorld world, Vec3 seed, Direction facing, Set<Block> wanted, boolean local) {
        NpcRoom room = new NpcRoom(local);
        Direction[] order = {facing, facing.getClockWise(), facing.getOpposite(), facing.getCounterClockWise()};
        Queue<Vec3> queue = new ArrayDeque<>();
        Map<Vec3, Integer> steps = new HashMap<>();
        steps.put(seed, 0);
        queue.add(seed);
        while (!queue.isEmpty()) {
            Vec3 p = queue.remove();
            BlockPos cell = BlockPos.containing(p);
            List<Vec3> links = new ArrayList<>(4);
            room.edges.put(p, links);
            if (!local && (!room.column(world, cell, wanted) || !world.hasCompleteData())) return null;
            for (Direction dir : order) {
                BlockPos next = cell.relative(dir);
                BlockState door = world.getBlockState(next);
                if (door.getBlock() instanceof DoorBlock) {
                    if (!local && door.getValue(DoorBlock.FACING).getAxis() == dir.getAxis()
                            && world.getBlockState(next.above()).is(door.getBlock())) room.entrances.add(p);
                    continue;
                }
                Vec3 q = floor(world, p.x + dir.getStepX(), p.y, p.z + dir.getStepZ());
                if (q == null) {
                    // A missing wall over a drop is open terrain even if the actor cannot step down.
                    if (!local && world.getMaxY(next) <= cell.getY() + 1
                            && clear(world, body(p.add(dir.getStepX(), 0, dir.getStepZ())))) return null;
                    continue;
                }
                if (!canStep(world, p, q)) continue;
                if (doorway(world, BlockPos.containing(q), dir)) {
                    if (!local) room.openings.add(p);
                    continue;
                }
                if (!steps.containsKey(q)) {
                    if (local && steps.get(p) >= LOCAL_DISTANCE) continue;
                    if (steps.size() == MAX_FLOOR || Math.abs(q.x - seed.x) > 16
                            || Math.abs(q.z - seed.z) > 16 || Math.abs(q.y - seed.y) > MAX_COLUMN) return null;
                    queue.add(q);
                    steps.put(q, steps.get(p) + 1);
                }
                links.add(q);
            }
        }
        if (local) {
            var nearby = room.distances(List.of(seed), LOCAL_DISTANCE, (a, b) -> true, new HashMap<>()).keySet();
            room.edges.keySet().retainAll(nearby);
            room.edges.values().forEach(links -> links.retainAll(nearby));
        }
        return local || world.hasCompleteData() ? room : null;
    }

    /** Index the room-facing boundary as well as decorations with no collision volume. */
    private boolean column(LoadedTownWorld world, BlockPos cell, Set<Block> wanted) {
        int top = Math.min(cell.getY() + MAX_COLUMN, world.getMaxY(cell));
        for (int y = cell.getY() - 1; y <= top; y++) {
            BlockPos pos = new BlockPos(cell.getX(), y, cell.getZ());
            BlockState state = index(world, pos, wanted);
            if (y >= cell.getY() + 2 && !state.getCollisionShape(world, pos).isEmpty()) return true;
            for (Direction side : Direction.Plane.HORIZONTAL) index(world, pos.relative(side), wanted);
        }
        return false;
    }

    private BlockState index(LoadedTownWorld world, BlockPos pos, Set<Block> wanted) {
        BlockState state = world.getBlockState(pos);
        if (wanted.contains(state.getBlock())) objects.computeIfAbsent(state.getBlock(), b -> new LinkedHashSet<>()).add(pos);
        return state;
    }

    private static boolean doorway(LoadedTownWorld world, BlockPos pos, Direction dir) {
        // A one-block-wide passage with a lintel is a boundary even without a door leaf.
        for (BlockPos wall : List.of(pos.above(2), pos.relative(dir.getClockWise()), pos.relative(dir.getCounterClockWise()))) {
            if (!world.getBlockState(wall).isCollisionShapeFullBlock(world, wall)) return false;
        }
        Vec3 outside = Vec3.atBottomCenterOf(pos.relative(dir));
        return floor(world, outside.x, outside.y, outside.z) != null;
    }

    private record Visit(Vec3 foot, double distance) {}

    /** Shortest paths from one or more room-side access cells. Costs match the returned step polyline. */
    Map<Vec3, Double> distances(Collection<Vec3> seeds, double limit, BiPredicate<Vec3, Vec3> pass,
                                Map<Vec3, Vec3> previous) {
        Map<Vec3, Double> distances = new HashMap<>();
        PriorityQueue<Visit> frontier = new PriorityQueue<>(Comparator.comparingDouble(Visit::distance));
        for (Vec3 seed : seeds) {
            distances.put(seed, 0.);
            frontier.add(new Visit(seed, 0));
        }
        while (!frontier.isEmpty()) {
            Visit v = frontier.poll();
            if (v.distance > distances.get(v.foot)) continue;
            for (Vec3 next : edges.getOrDefault(v.foot, List.of())) {
                double cost = v.distance + length(v.foot, next);
                if (cost > limit + EPS || cost >= distances.getOrDefault(next, Double.POSITIVE_INFINITY)
                        || !pass.test(v.foot, next)) continue;
                distances.put(next, cost);
                previous.put(next, v.foot);
                frontier.add(new Visit(next, cost));
            }
        }
        return distances;
    }

    private static double length(Vec3 a, Vec3 b) {
        return a.subtract(b).horizontalDistance() + Math.abs(a.y - b.y);
    }

    private static void step(List<Vec3> line, Vec3 next) {
        Vec3 prev = line.get(line.size() - 1);
        if (prev.equals(next)) return;
        if (prev.y != next.y && prev.subtract(next).horizontalDistance() > EPS) {
            line.add(next.y > prev.y ? new Vec3(prev.x, next.y, prev.z) : new Vec3(next.x, prev.y, next.z));
        }
        line.add(next);
    }

    /** Recheck only existing room edges. An obstruction cannot redirect the actor through a new room. */
    List<Vec3> route(LoadedTownWorld world, Vec3 start, Vec3 goal, double max, List<AABB> busy) {
        if (start.equals(goal)) return List.of(start);
        if (!clear(world, body(start))) return List.of();
        if (!canStand(world, goal) || blocked(busy, start, start) || blocked(busy, goal, goal)) return List.of();
        Vec3 end = edges.keySet().stream().filter(p -> p.distanceToSqr(goal) < .25).findFirst().orElse(null);
        if (end == null || !canStand(world, end) || !canStep(world, end, goal) || blocked(busy, end, goal)) return List.of();
        Map<Vec3, Vec3> previous = new HashMap<>();
        Map<Vec3, Double> costs = distances(List.of(end), max - length(end, goal),
                (p, q) -> !blocked(busy, p, q) && canStand(world, q) && canStep(world, p, q), previous);
        // A replan may start between two vertices. Try both ends of that segment.
        Vec3 first = null;
        double best = max + EPS;
        for (Vec3 p : edges.keySet()) {
            if (p.subtract(start).horizontalDistance() > 1 + EPS || Math.abs(p.y - start.y) > 1) continue;
            double length = costs.getOrDefault(p, Double.POSITIVE_INFINITY) + length(start, p) + length(end, goal);
            if (length < best && canStep(world, start, p) && !blocked(busy, start, p)) {
                best = length;
                first = p;
            }
        }
        if (first == null) return List.of();
        List<Vec3> line = new ArrayList<>();
        line.add(start);
        for (Vec3 p = first; p != null; p = previous.get(p)) step(line, p);
        step(line, goal);
        return line;
    }

    static boolean blocked(List<AABB> occupied, Vec3 a, Vec3 b) {
        AABB sweep = body(a).minmax(body(b));
        for (AABB other : occupied) if (sweep.intersects(other)) return true;
        return false;
    }
}
