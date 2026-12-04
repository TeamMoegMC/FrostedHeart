package com.teammoeg.frostedheart.content.town.citizen.nav;

import java.util.*;
import com.teammoeg.frostedheart.content.town.block.blockscanner.AbstractWorld;
import com.teammoeg.frostedheart.content.town.block.blockscanner.RoomPathfinder;
import com.teammoeg.frostedheart.content.town.block.blockscanner.TownConnectivity;
import net.minecraft.core.BlockPos;

/** Immutable building-node graph; every entrance of a building is the same logical node. */
public final class TownRoadNetwork {
    private static final int MAX_JOIN_STEPS = 8;

    public record Waypoint(BlockPos pos, boolean buildingTransfer) {}
    private record Edge(BlockPos to, List<BlockPos> steps) {}
    private record Pair(BlockPos from, BlockPos to) {}
    private record Location(BlockPos node, List<BlockPos> prefix) {}
    private final Map<BlockPos, List<Edge>> edges = new HashMap<>();
    private final Map<BlockPos, BlockPos> components = new HashMap<>();
    private final Map<BlockPos, List<Location>> locations = new HashMap<>();
    private final Map<Pair, List<Waypoint>> cache = new LinkedHashMap<>(64, .75f, true) {
        protected boolean removeEldestEntry(Map.Entry<Pair, List<Waypoint>> entry) { return size() > 256; }
    };
    private final Set<BlockPos> working;

    public TownRoadNetwork(TownConnectivity.Result result) {
        working = result.working();
        working.forEach(pos -> edges.put(pos, new ArrayList<>()));
        for (var route : result.routes()) {
            if (route.steps().isEmpty() || (!working.contains(route.from()) && !working.contains(route.to()))) continue;
            add(route.from(), route.to(), route.steps());
            List<BlockPos> reversed = new ArrayList<>(route.steps()); Collections.reverse(reversed);
            add(route.to(), route.from(), List.copyOf(reversed));
        }
        for (BlockPos node : edges.keySet().stream().sorted().toList()) {
            if (components.containsKey(node)) continue;
            ArrayDeque<BlockPos> queue = new ArrayDeque<>(); queue.add(node); components.put(node, node);
            while (!queue.isEmpty()) for (Edge edge : edges.get(queue.remove())) {
                if (components.putIfAbsent(edge.to(), node) == null) queue.add(edge.to());
            }
        }
    }
    private void add(BlockPos from, BlockPos to, List<BlockPos> steps) {
        edges.computeIfAbsent(from, key -> new ArrayList<>()).add(new Edge(to, steps));
        edges.computeIfAbsent(to, key -> new ArrayList<>());
        // Index points once; prefixes are built lazily, not copied for each resident or point.
        for (int i = 0; i < steps.size(); i++) {
            locations.computeIfAbsent(steps.get(i), key -> new ArrayList<>())
                    .add(new Location(to, steps.subList(i, steps.size())));
        }
    }
    public BlockPos entrance(BlockPos node, BlockPos fallback) {
        var list = edges.get(node);
        if (list == null || list.isEmpty()) return fallback;
        var steps = list.get(0).steps();
        return steps.get(Math.min(1, steps.size() - 1));
    }
    public boolean working(BlockPos node) { return working.contains(node); }
    /** Whether some road of this network steps on {@code pos}. */
    public boolean onRoute(BlockPos pos) { return locations.containsKey(pos); }
    public BlockPos nodeAt(int x, int z, BlockPos fallback) {
        return working.stream().filter(pos -> pos.getX() == x && pos.getZ() == z).sorted().findFirst().orElse(fallback);
    }
    public BlockPos wanderTarget(BlockPos home, int seed) {
        List<BlockPos> candidates = edges.keySet().stream()
                .filter(pos -> Objects.equals(components.get(home), components.get(pos)) && !pos.equals(home))
                .sorted().toList();
        return candidates.isEmpty() ? home : candidates.get(Math.floorMod(seed, candidates.size()));
    }
    public List<Waypoint> between(BlockPos from, BlockPos to) {
        if (!edges.containsKey(from) || !edges.containsKey(to)
                || !Objects.equals(components.get(from), components.get(to))) return List.of();
        Pair key = new Pair(from, to);
        return cache.computeIfAbsent(key, ignored -> {
            if (from.equals(to)) return List.of();
            Map<BlockPos, BlockPos> parent = new HashMap<>();
            Map<BlockPos, Edge> via = new HashMap<>();
            ArrayDeque<BlockPos> queue = new ArrayDeque<>(); queue.add(from); parent.put(from, from);
            while (!queue.isEmpty() && !parent.containsKey(to)) {
                BlockPos current = queue.remove();
                for (Edge edge : edges.get(current)) if (!parent.containsKey(edge.to())) {
                    parent.put(edge.to(), current); via.put(edge.to(), edge); queue.add(edge.to());
                }
            }
            List<Edge> segments = new ArrayList<>();
            for (BlockPos node = to; !node.equals(from); node = parent.get(node)) segments.add(via.get(node));
            Collections.reverse(segments);
            List<Waypoint> path = new ArrayList<>();
            for (Edge edge : segments) append(path, edge.steps(), !path.isEmpty());
            return List.copyOf(path);
        });
    }

    private static void append(List<Waypoint> path, List<BlockPos> steps, boolean transferAtStart) {
        for (int i = 0; i < steps.size(); i++) {
            BlockPos pos = steps.get(i);
            if (!path.isEmpty() && path.get(path.size() - 1).pos().equals(pos)) continue;
            path.add(new Waypoint(pos, i == 0 && transferAtStart));
        }
    }

    /**
     * Resumes at the resident's physical feet. An off-road resident may walk up to eight
     * traversable steps to their component. Only a crossing between two ports of a building
     * already reached on this route can produce a transfer waypoint.
     *
     * @return the physical approach and road route, or an empty list to wait in place
     */
    public List<Waypoint> fromPosition(BlockPos position, BlockPos home, BlockPos target, BlockPos entrance,
            AbstractWorld terrain) {
        if (!working(home) || !Objects.equals(components.get(home), components.get(target))) return List.of();
        BlockPos destinationEntrance = home.equals(target) ? entrance : null;
        Location road = bestAt(position, home, target);
        if (road != null || position.equals(destinationEntrance))
            return finishRoute(new ArrayList<>(), position, road, target, destinationEntrance);

        if (terrain.getBlockType(position) == AbstractWorld.BlockType.WALL
                || terrain.getBlockType(position.above()) == AbstractWorld.BlockType.WALL) return List.of();
        // Allocate a connector search only on a route miss, never during ordinary road movement.
        Map<BlockPos, BlockPos> parent = new HashMap<>();
        ArrayDeque<BlockPos> frontier = new ArrayDeque<>();
        parent.put(position, position);
        frontier.add(position);
        for (int depth = 0; depth < MAX_JOIN_STEPS && !frontier.isEmpty(); depth++) {
            for (int count = frontier.size(); count > 0; count--) {
                BlockPos current = frontier.remove();
                for (BlockPos next : RoomPathfinder.getNeighbors(terrain, position, current)) {
                    if (parent.putIfAbsent(next, current) != null) continue;
                    road = bestAt(next, home, target);
                    if (road != null || next.equals(destinationEntrance)) {
                        List<Waypoint> path = new ArrayList<>();
                        for (BlockPos step = next; !step.equals(position); step = parent.get(step))
                            path.add(new Waypoint(step, false));
                        if (RoomPathfinder.canStandAt(terrain, position)) path.add(new Waypoint(position, false));
                        Collections.reverse(path);
                        return finishRoute(path, next, road, target, destinationEntrance);
                    }
                    frontier.add(next);
                }
            }
        }
        return List.of();
    }

    private Location bestAt(BlockPos position, BlockPos home, BlockPos target) {
        List<Location> candidates = locations.get(position);
        if (candidates == null) return null;
        Location best = null;
        int shortest = Integer.MAX_VALUE;
        for (Location candidate : candidates) {
            if (!Objects.equals(components.get(home), components.get(candidate.node()))) continue;
            int length = candidate.prefix().size() + between(candidate.node(), target).size();
            if (length < shortest) {
                shortest = length;
                best = candidate;
            }
        }
        return best;
    }

    private List<Waypoint> finishRoute(List<Waypoint> path, BlockPos join, Location road, BlockPos target,
            BlockPos destinationEntrance) {
        if (join.equals(destinationEntrance))
            return path.isEmpty() ? List.of(new Waypoint(join, false)) : List.copyOf(path);
        append(path, road.prefix(), false);
        List<Waypoint> onward = between(road.node(), target);
        if (!onward.isEmpty()) {
            // Our prefix ended at this building. Only its other exit is a discrete transfer.
            Waypoint first = onward.get(0);
            if (!path.get(path.size() - 1).pos().equals(first.pos())) path.add(new Waypoint(first.pos(), true));
            path.addAll(onward.subList(1, onward.size()));
        }
        return List.copyOf(path);
    }
}
