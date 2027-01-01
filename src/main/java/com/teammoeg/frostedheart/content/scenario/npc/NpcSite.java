package com.teammoeg.frostedheart.content.scenario.npc;

import com.teammoeg.frostedheart.content.town.block.blockscanner.LoadedTownWorld;
import com.teammoeg.frostedheart.content.town.citizen.nav.RoadPresentation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.*;

import static com.teammoeg.frostedheart.content.scenario.npc.NpcRoom.*;

/**
 * Resolves one reader's point declarations as a group. Names are local to the scene.
 * A fallback aliases an earlier point, so changes of outline and sound source stay in sync.
 */
public final class NpcSite {
    private record Point(String id, Block block, String slot, String near, String fallback) {
        boolean entrance() { return "entrance".equals(slot); }
        boolean partner() { return "partner".equals(slot); }
        boolean operator() { return "operate".equals(slot); }
    }

    private static final Set<String> ORIENTATION = Set.of("facing", "axis", "face", "rotation", "part",
            "half", "attachment", "hinge", "orientation", "mount", "horizontal_facing");
    private final ServerPlayer viewer;
    private final NpcOrigin origin;
    private final Map<String, Point> points = new LinkedHashMap<>();
    private final Map<String, Double> limits = new HashMap<>();
    private final Map<String, NpcProp> props = new HashMap<>();
    private final Set<String> aliases = new HashSet<>();
    private final Map<String, Vec3> slots = new HashMap<>();
    private NpcRoom room;

    public NpcSite(ServerPlayer viewer, @Nullable NpcOrigin origin) {
        this.viewer = viewer;
        this.origin = origin == null ? NpcOrigin.atPlayer(viewer) : origin;
    }

    /** Stable mounting metadata only. A button changing its powered state is still the same button. */
    public static String orientation(BlockState state) {
        StringJoiner result = new StringJoiner(",");
        state.getValues().forEach((property, value) -> {
            if (ORIENTATION.contains(property.getName())) result.add(property.getName() + "=" + value);
        });
        return result.toString();
    }

    /** Register a declaration. Backward references make cycles impossible, including chained fallbacks. */
    public void point(Map<String, String> args) {
        String id = args.get("id"), slot = args.get("slot"), from = args.get("from"), type = args.get("block");
        String near = args.get("near"), fallback = args.get("fallback");
        if (id == null || id.isBlank() || points.containsKey(id) || room != null)
            throw new IllegalArgumentException("Invalid or duplicate npcPoint " + id);
        if ((from == null ? 0 : 1) + (slot == null ? 0 : 1) + (type == null ? 0 : 1) != 1
                || from != null && !from.equals("trigger")
                || slot != null && !Set.of("operate", "visitor", "entrance", "partner").contains(slot))
            throw new IllegalArgumentException("Invalid point selector for " + id);
        Block block = null;
        if (type != null) {
            ResourceLocation key = ResourceLocation.tryParse(type);
            if (key == null || !BuiltInRegistries.BLOCK.containsKey(key))
                throw new IllegalArgumentException("Unknown npcPoint block " + type);
            block = BuiltInRegistries.BLOCK.get(key);
        }
        if (near != null || slot != null) require(near, "entrance".equals(slot) || "partner".equals(slot));
        if ("partner".equals(slot) && (points.get(near).entrance() || points.get(near).partner()))
            throw new IllegalArgumentException("Partner needs a permanent operate or visitor slot");
        if (fallback != null) require(fallback, slot != null);
        points.put(id, new Point(id, block, slot, near, fallback));
    }

    private void require(String id, boolean slot) {
        Point ref = points.get(id);
        if (ref == null || slot != (ref.slot != null))
            throw new IllegalArgumentException("Expected earlier " + (slot ? "slot " : "object ") + id);
    }

    /** Supply the movement budget in blocks before joint placement. */
    public void limit(String entryId, double distance) {
        limits.merge(entryId, distance, Math::min);
    }

    private LoadedTownWorld world() {
        if (!viewer.level().dimension().equals(origin.dimension())) throw new IllegalStateException("NPC site dimension changed");
        return new LoadedTownWorld(viewer.serverLevel());
    }

    private List<AABB> occupied(AABB area) {
        List<AABB> result = new ArrayList<>();
        for (Entity e : viewer.serverLevel().getEntities((Entity) null, area,
                e -> e.isAlive() && !e.isSpectator() && (e instanceof LivingEntity || e.canBeCollidedWith()))) {
            result.add(e.getBoundingBox());
        }
        return result;
    }

    private List<AABB> occupied() {
        return occupied(new AABB(origin.foot()).inflate(19, 34, 19));
    }

    private Vec3 seed(LoadedTownWorld world, @Nullable NpcProp trigger) {
        Vec3 start = Vec3.atBottomCenterOf(origin.foot());
        if (!world.hasChunkAt(origin.foot())) throw new IllegalStateException("NPC site unloaded");
        Vec3 best = null;
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            if (trigger == null && (x != 0 || z != 0)) continue;
            Vec3 p = floor(world, start.x + x, start.y, start.z + z);
            if (p == null || trigger != null && !trigger.seenFrom(world, eyes(p))) continue;
            if (x == 0 && z == 0) return p;
            if (visible(world, eyes(p), eyes(start)) && (best == null || p.distanceToSqr(start) < best.distanceToSqr(start)))
                best = p;
        }
        if (best == null) throw new IllegalStateException("No connected floor on the clicked side");
        return best;
    }

    /** Scan once and bind every required object and compatible set of standing places before spawning. */
    public void resolve() {
        if (room != null) return;
        LoadedTownWorld world = world();
        NpcProp source = NpcProp.trigger(world, origin);
        if (origin.pos() != null && source == null) throw new IllegalStateException("NPC trigger changed");
        Set<Block> wanted = new HashSet<>();
        for (Point p : points.values()) if (p.block != null) wanted.add(p.block);
        Vec3 start = seed(world, source);
        Direction facing = Direction.NORTH;
        if (source != null) {
            wanted.add(source.block());
            facing = world.getBlockState(source.pos()).getOptionalValue(BlockStateProperties.HORIZONTAL_FACING)
                    .orElse(source.face().getAxis().isHorizontal() ? source.face() : Direction.NORTH);
        }
        room = NpcRoom.scan(world, start, facing, wanted, false);
        if (room == null && source != null) room = NpcRoom.scan(world, start, facing, wanted, true);
        if (room == null) throw new IllegalStateException("No complete room or verifiable local NPC site");
        for (Point p : points.values()) {
            if (p.slot != null) continue;
            NpcProp found = p.block == null ? source : NpcProp.find(world, room, p.block, p.near == null ? null : prop(p.near));
            if (found == null) fallback(p.id);
            else props.put(p.id, found);
        }
        new Placement(world).solve();
    }

    private String bound(String id) {
        if (!points.containsKey(id)) throw new IllegalArgumentException("Unknown npcPoint " + id);
        while (aliases.contains(id)) id = points.get(id).fallback;
        return id;
    }

    private NpcProp prop(String id) {
        NpcProp prop = props.get(bound(id));
        if (prop == null) throw new IllegalStateException("No NPC object " + id);
        return prop;
    }

    /** Returns an object's visible contact point or the exact feet of a standing actor. */
    public Vec3 position(String id) {
        String key = bound(id);
        Vec3 foot = slots.get(key);
        return foot == null ? prop(key).contact() : foot;
    }

    /** Use the script's explicit fallback only. Never reselect another device after the scene starts. */
    public void fallback(String id) {
        Point p = points.get(id);
        if (p == null || p.fallback == null) throw new IllegalStateException("No valid NPC point " + id);
        aliases.add(id);
        props.remove(id);
        slots.remove(id);
    }

    private static Vec3 shoulder(Vec3 foot, Vec3 target) {
        Vec3 forward = target.subtract(foot).multiply(1, 0, 1).normalize();
        return foot.add(-forward.z * .3125, 1.375, forward.x * .3125);
    }

    private static Vec3 shoulder(Vec3 foot, Vec3 target, String arm) {
        Vec3 right = shoulder(foot, target);
        return arm.endsWith(".left_arm") ? foot.add(0, 1.375, 0).scale(2).subtract(right) : right;
    }

    /** Resolve both hands against the same fixed point, without following the other actor's moving palm. */
    private static Vec3 grip(LoadedTownWorld world, Vec3 first, Vec3 second, String firstArm, String secondArm) {
        if (body(first).intersects(body(second)) || first.distanceToSqr(second) > 4) return null;
        Vec3 a = shoulder(first, second, firstArm), b = shoulder(second, first, secondArm);
        Vec3 middle = a.lerp(b, .5).add(0, -.22, 0);
        if (!inReach(a, middle) || !inReach(b, middle) || !visible(world, a, middle) || !visible(world, b, middle))
            return null;
        return middle;
    }

    /** A station may be used for either hand. The bound action checks the exact two arms again. */
    private static boolean pairFits(LoadedTownWorld world, Vec3 first, Vec3 second) {
        return grip(world, first, second, "who.right_arm", "other.left_arm") != null
                || grip(world, first, second, "who.left_arm", "other.right_arm") != null
                || grip(world, first, second, "who.left_arm", "other.left_arm") != null
                || grip(world, first, second, "who.right_arm", "other.right_arm") != null;
    }

    private static boolean inReach(Vec3 from, Vec3 to) {
        double d = from.distanceToSqr(to);
        return d >= .3125 * .3125 && d <= 1;
    }

    Vec3 grip(Vec3 first, Vec3 second, NpcAction.Handoff exchange) {
        boolean giving = exchange.from().startsWith("who.");
        Vec3 point = grip(world(), first, second, giving ? exchange.from() : exchange.to(), giving ? exchange.to() : exchange.from());
        if (point == null) throw new IllegalStateException("Hands cannot meet at these positions");
        return point;
    }

    void checkTouch(Vec3 foot, String target, String arm) {
        var prop = prop(target);
        Vec3 from = shoulder(foot, prop.contact(), arm);
        if (!inReach(from, prop.contact()) || !prop.seenFrom(world(), from))
            throw new IllegalStateException("Cannot reach " + target + " with " + arm);
    }

    private static boolean suitable(LoadedTownWorld world, Point p, Vec3 foot, NpcProp target) {
        if (!target.seenFrom(world, eyes(foot))) return false;
        if (!p.operator()) return true;
        Vec3 arm = shoulder(foot, target.contact());
        return arm.distanceToSqr(target.contact()) <= 1 && target.seenFrom(world, arm);
    }

    /** Recheck live shapes and occupancy without rescanning the room or moving an actor already on stage. */
    public boolean validate() {
        LoadedTownWorld world = world();
        boolean changed = false;
        for (Point p : points.values()) {
            if (aliases.contains(p.id) || p.entrance()) continue;
            if (p.slot == null) {
                var original = props.get(p.id);
                NpcProp refreshed = original.refresh(world);
                changed |= refreshed == null || !refreshed.contact().equals(original.contact());
                if (refreshed == null) fallback(p.id);
                else props.put(p.id, refreshed);
            } else {
                Vec3 foot = position(p.id);
                boolean valid = p.partner() ? pairFits(world, position(p.near), foot)
                        : suitable(world, p, foot, prop(p.near));
                if (!canStand(world, foot) || !occupied(body(foot)).isEmpty() || !valid)
                    throw new IllegalStateException("NPC position no longer usable " + p.id);
            }
        }
        return changed;
    }

    private void reserve(List<AABB> busy, Vec3 start, Vec3 end) {
        slots.forEach((id, p) -> {
            if (!points.get(id).entrance() && !p.equals(start) && !p.equals(end)) busy.add(body(p));
        });
    }

    /** Revalidate one straight segment of a running animation against current blocks and occupants. */
    public boolean clear(Vec3 start, Vec3 end) {
        return clear(start, end, start, end);
    }

    /** The original endpoints belong to the walker, even halfway through a subsequent detour. */
    public boolean clear(Vec3 start, Vec3 end, Vec3 fromPoint, Vec3 toPoint) {
        AABB sweep = body(start).minmax(body(end));
        List<AABB> busy = occupied(sweep);
        reserve(busy, fromPoint, toPoint);
        LoadedTownWorld world = world();
        if (blocked(busy, start, end) || !NpcRoom.clear(world, sweep)) return false;
        // Vertical segments lift before a step and lower after it. Only a grounded endpoint needs support.
        if (start.y != end.y) return end.y > start.y || canStand(world, end);
        Double support = RoadPresentation.surface(world, end.x, end.y, end.z);
        return support != null && end.y - support <= 1 && support <= end.y + EPS;
    }

    /** Find a current route confined to the scanned room and the remaining movement budget. */
    public List<Vec3> route(Vec3 start, Vec3 goal, double maxDistance) {
        return route(start, goal, maxDistance, start);
    }

    /** A mid-segment replan preserves the walker's original reservation. */
    public List<Vec3> route(Vec3 start, Vec3 goal, double maxDistance, Vec3 fromPoint) {
        List<AABB> busy = occupied();
        reserve(busy, fromPoint, goal);
        return room.route(world(), start, goal, maxDistance, busy);
    }

    /** Temporary search state. Never keep the loaded-only world or its chunk cache between ticks. */
    private final class Placement {
        private record Option(Vec3 foot, double score) {}
        private final LoadedTownWorld world;
        private final List<AABB> busy = occupied();
        private final List<Point> order = new ArrayList<>();
        private final Map<String, List<Option>> options = new HashMap<>();
        private final Map<String, Vec3> trial = new LinkedHashMap<>();
        private final Set<String> skipped = new HashSet<>();
        private int remaining = 4096;
        private int bestFallbacks = Integer.MAX_VALUE;
        private double bestScore = Double.POSITIVE_INFINITY;
        private double bestWalk = Double.POSITIVE_INFINITY;
        private Set<String> bestSkipped;

        Placement(LoadedTownWorld world) {
            this.world = world;
        }

        void solve() {
            for (Point p : points.values()) {
                if (p.slot == null || p.entrance()) continue;
                order.add(p);
                if (!p.partner()) options.put(p.id, candidates(p));
            }
            for (Point p : points.values()) if (p.entrance()) order.add(p);
            choose(0, 0, 0);
            if (bestSkipped == null) throw new IllegalStateException("No compatible NPC positions");
            aliases.addAll(bestSkipped);
        }

        private List<Option> candidates(Point p) {
            NpcProp target = prop(p.near);
            List<Option> result = new ArrayList<>();
            for (Vec3 center : room.edges.keySet()) {
                Vec3 to = target.contact().subtract(center).multiply(1, 0, 1);
                double horizontal = to.horizontalDistance();
                if (horizontal > (p.operator() ? 1.2 : 3.5)) continue;
                Vec3 foot = center;
                if (p.operator()) {
                    // Lean toward a tabletop or away from a button in the actor's own cell.
                    foot = center.add(to.normalize().scale(Math.max(-.19, Math.min(.19, horizontal - .55))));
                    if (!canStand(world, foot)) continue;
                } else if (horizontal < .85) continue;
                if (blocked(busy, foot, foot) || !suitable(world, p, foot, target)) continue;
                double score = p.operator() ? shoulder(foot, target.contact()).distanceTo(target.contact())
                        : Math.abs(horizontal - 1.8);
                result.add(new Option(foot, score));
            }
            result.sort(Comparator.comparingDouble(Option::score));
            return result;
        }

        /** Partner slots are considered after their anchors, still inside the joint placement search. */
        private List<Option> partners(Point p) {
            Vec3 first = anchor(p.near);
            if (first == null) return List.of();
            List<Option> partners = new ArrayList<>();
            for (Vec3 foot : room.edges.keySet()) {
                if (foot.distanceToSqr(first) > 4 || blocked(busy, foot, foot)) continue;
                if (!pairFits(world, first, foot)) continue;
                // Prefer a side view so the nearer performer does not hide the hands or the other actor.
                Vec3 axis = foot.subtract(first).multiply(1, 0, 1).normalize();
                Vec3 sight = first.lerp(foot, .5).subtract(Vec3.atBottomCenterOf(origin.foot())).multiply(1, 0, 1).normalize();
                double alignment = axis.dot(sight);
                partners.add(new Option(foot, Math.abs(first.distanceTo(foot) - 1) + Math.abs(first.y - foot.y)
                        + alignment * alignment));
            }
            partners.sort(Comparator.comparingDouble(Option::score));
            return partners;
        }

        private Vec3 anchor(String id) {
            while (id != null && skipped.contains(id)) id = points.get(id).fallback;
            return trial.get(id);
        }

        private boolean obstructs(Point p, Vec3 foot, Vec3 other) {
            if (p.entrance() || p.partner()) return false;
            Vec3 target = position(p.near);
            Vec3 from = p.operator() ? shoulder(foot, target) : eyes(foot);
            AABB box = body(other).inflate(p.operator() ? .1 : 0);
            return box.contains(from) || box.clip(from, target).isPresent();
        }

        private boolean fits(Point p, Vec3 foot) {
            for (var entry : trial.entrySet()) {
                Vec3 other = entry.getValue();
                if (body(foot).intersects(body(other)) || obstructs(p, foot, other)
                        || obstructs(points.get(entry.getKey()), other, foot)) return false;
            }
            return true;
        }

        private void choose(int index, double score, double walk) {
            if (--remaining < 0 || skipped.size() > bestFallbacks
                    || skipped.size() == bestFallbacks && score > bestScore) return;
            if (index == order.size()) {
                if (skipped.size() == bestFallbacks && score == bestScore && walk >= bestWalk) return;
                bestFallbacks = skipped.size();
                bestScore = score;
                bestWalk = walk;
                slots.clear();
                slots.putAll(trial);
                bestSkipped = Set.copyOf(skipped);
                return;
            }
            Point p = order.get(index);
            List<Option> choices = p.entrance() ? entrances(p) : p.partner() ? partners(p) : options.get(p.id);
            for (Option option : choices) {
                if (!fits(p, option.foot)) continue;
                trial.put(p.id, option.foot);
                choose(index + 1, score + (p.entrance() ? 0 : option.score), walk + (p.entrance() ? option.score : 0));
                trial.remove(p.id);
            }
            if (p.fallback != null) {
                skipped.add(p.id);
                choose(index + 1, score, walk);
                skipped.remove(p.id);
            }
        }

        private List<Option> entrances(Point entry) {
            if (room.local || room.entrances.isEmpty() && room.openings.isEmpty()) return List.of();
            Vec3 destination = anchor(entry.near);
            if (destination == null) return List.of();
            List<AABB> obstacles = new ArrayList<>(busy);
            for (Vec3 actor : trial.values()) if (!actor.equals(destination)) obstacles.add(body(actor));
            double budget = limits.getOrDefault(entry.id, Double.POSITIVE_INFINITY);
            Map<Vec3, Double> distance = room.distances(List.of(destination), budget,
                    (a, b) -> !blocked(obstacles, a, b), new HashMap<>());
            for (Set<Vec3> group : List.of(room.entrances, room.openings)) {
                List<Option> result = new ArrayList<>();
                for (Vec3 at : group) if (!at.equals(destination) && distance.containsKey(at) && fits(entry, at))
                    result.add(new Option(at, distance.get(at)));
                if (!result.isEmpty()) {
                    result.sort(Comparator.comparingDouble(Option::score));
                    return result;
                }
            }
            return List.of();
        }
    }
}
