package com.teammoeg.frostedheart.content.scenario.npc;

import com.teammoeg.frostedheart.content.town.block.blockscanner.LoadedTownWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.*;

import static com.teammoeg.frostedheart.content.scenario.npc.NpcRoom.*;

/** An exact block part and contact face. The master position is used only to count distinct objects. */
record NpcProp(BlockPos pos, BlockPos master, Block block, String orientation, Direction face, Vec3 contact,
               @Nullable Vec3 observer) {
    private static final double PAIR_RANGE = 6;

    private static BlockPos master(BlockPos pos, BlockState state) {
        if (state.getOptionalValue(BlockStateProperties.DOUBLE_BLOCK_HALF).orElse(null) == DoubleBlockHalf.UPPER)
            return pos.below();
        if (state.getBlock() instanceof BedBlock && state.getValue(BedBlock.PART) == BedPart.FOOT)
            return pos.relative(state.getValue(BedBlock.FACING));
        return pos;
    }

    @Nullable
    static NpcProp trigger(LoadedTownWorld world, NpcOrigin origin) {
        BlockPos pos = origin.pos();
        if (pos == null) return null;
        BlockState state = world.getBlockState(pos);
        if (!BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(origin.block())) return null;
        return new NpcProp(pos, master(pos, state), state.getBlock(), origin.orientation(), origin.face(),
                Vec3.atLowerCornerOf(pos).add(origin.hit()), null).refresh(world);
    }

    /** Reproject the stored hit onto the same face of the current outline, e.g. after a button pops out. */
    @Nullable
    NpcProp refresh(LoadedTownWorld world) {
        BlockState state = world.getBlockState(pos);
        if (!world.hasChunkAt(pos) || !state.is(block) || !orientation.equals(NpcSite.orientation(state))) return null;
        Vec3 best = null;
        for (AABB box : state.getShape(world, pos).toAabbs()) {
            AABB b = box.move(pos);
            Vec3 p = new Vec3(face == Direction.EAST ? b.maxX : face == Direction.WEST ? b.minX : Mth.clamp(contact.x, b.minX, b.maxX),
                    face == Direction.UP ? b.maxY : face == Direction.DOWN ? b.minY : Mth.clamp(contact.y, b.minY, b.maxY),
                    face == Direction.SOUTH ? b.maxZ : face == Direction.NORTH ? b.minZ : Mth.clamp(contact.z, b.minZ, b.maxZ));
            if (best == null || p.distanceToSqr(contact) < best.distanceToSqr(contact)) best = p;
        }
        if (best == null || observer != null && !visible(world, observer, best)) return null;
        return new NpcProp(pos, master, block, orientation, face, best, observer);
    }

    boolean seenFrom(LoadedTownWorld world, Vec3 from) {
        return from.subtract(contact).dot(Vec3.atLowerCornerOf(face.getNormal())) >= -EPS && visible(world, from, contact);
    }

    /** Equidistant floors count together. Picking just the first would make pairing depend on scan order. */
    private List<Vec3> access(LoadedTownWorld world, NpcRoom room) {
        List<Vec3> result = new ArrayList<>();
        double best = 9;
        Vec3 center = Vec3.atCenterOf(pos);
        var outline = world.getBlockState(pos).getShape(world, pos);
        for (Vec3 p : room.edges.keySet()) {
            double dist = eyes(p).distanceToSqr(center);
            if (dist > best + EPS) continue;
            // A specific click locks its face. A freestanding object can be approached from either side.
            if (observer == null ? !seenFrom(world, eyes(p)) : hit(world, outline, pos, eyes(p)) == null) continue;
            if (dist < best - EPS) result.clear();
            best = dist;
            result.add(p);
        }
        return result;
    }

    @Nullable
    private static BlockHitResult hit(LoadedTownWorld world, VoxelShape outline, BlockPos pos, Vec3 eye) {
        var hit = outline.clip(eye, outline.bounds().move(pos).getCenter(), pos);
        return hit == null || !visible(world, eye, hit.getLocation()) ? null : hit;
    }

    @Nullable
    private static NpcProp inspect(LoadedTownWorld world, Collection<Vec3> observers, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        var outline = state.getShape(world, pos);
        if (outline.isEmpty()) return null;
        Vec3 center = Vec3.atCenterOf(pos);
        NpcProp best = null;
        double distance = 64;
        for (Vec3 foot : observers) {
            Vec3 eye = eyes(foot);
            double d = eye.distanceToSqr(center);
            if (d >= distance) continue;
            var hit = hit(world, outline, pos, eye);
            if (hit == null) continue;
            best = new NpcProp(pos, master(pos, state), state.getBlock(), NpcSite.orientation(state),
                    hit.getDirection(), hit.getLocation(), eye);
            distance = d;
        }
        return best;
    }

    @Nullable
    static NpcProp find(LoadedTownWorld world, NpcRoom room, Block type, @Nullable NpcProp near) {
        if (room.local) return null;
        NpcProp match = nearest(world, room, type, near);
        if (match == null || near == null) return match;
        NpcProp reverse = nearest(world, room, near.block, match);
        return reverse != null && reverse.master.equals(near.master) ? match : null;
    }

    /** Without an anchor there must be exactly one visible object. With one, distance means walking distance. */
    @Nullable
    private static NpcProp nearest(LoadedTownWorld world, NpcRoom room, Block type, @Nullable NpcProp near) {
        List<Vec3> access = near == null ? List.of() : near.access(world, room);
        Map<Vec3, Double> paths = room.distances(access, PAIR_RANGE, (a, b) -> true, new HashMap<>());
        double shortest = Double.POSITIVE_INFINITY;
        NpcProp best = null;
        boolean tied = false;
        for (BlockPos pos : room.objects.getOrDefault(type, Set.of())) {
            NpcProp candidate = inspect(world, near == null ? room.edges.keySet() : access, pos);
            if (candidate == null || near != null && candidate.master.equals(near.master)) continue;
            if (near == null && candidate.observer.distanceToSqr(Vec3.atCenterOf(pos)) > 9) continue;
            double cost = 0;
            if (near != null) {
                cost = candidate.access(world, room).stream().filter(paths::containsKey)
                        .mapToDouble(paths::get).min().orElse(Double.POSITIVE_INFINITY);
                if (cost > PAIR_RANGE) continue;
            }
            if (cost < shortest - EPS) {
                shortest = cost;
                best = candidate;
                tied = false;
            } else if (cost <= shortest + EPS && !candidate.master.equals(best.master)) {
                if (near == null) return null;
                tied = true;
            }
        }
        return tied ? null : best;
    }
}
