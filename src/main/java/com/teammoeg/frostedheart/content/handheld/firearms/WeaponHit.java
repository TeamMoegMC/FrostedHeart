package com.teammoeg.frostedheart.content.handheld.firearms;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** One bounded Minecraft query after settlement, with no entity representing a traveling shot. */
final class WeaponHit {
    static final int MAX_BLOCKS = 24;
    static final double DAMAGE = 2.0;
    private static final double EPSILON = 1.0e-7;
    private static final EntityTypeTest<net.minecraft.world.entity.Entity, LivingEntity> LIVING =
            EntityTypeTest.forClass(LivingEntity.class);

    enum Outcome { MISS, BLOCKED, UNLOADED, ENTITY, PROTECTED }

    record Result(Outcome outcome, Vec3 end, int blocksVisited, int entityCandidates) {}
    private record Stop(Outcome outcome, Vec3 point) {}

    private WeaponHit() {}

    /** Check close obstructions at action time using only chunks already loaded on this server. */
    static boolean canFire(ServerPlayer player) {
        if (player.isSprinting()) return false;
        LoadedBlocks view = new LoadedBlocks(player.serverLevel());
        return WeaponMotion.WallProbe.DEFAULT.weight(player, view) == 0 && !view.missing;
    }

    static Result resolve(ServerPlayer source, int range, float damage) {
        Vec3 from = source.getEyePosition();
        Vec3 end = from.add(Vec3.directionFromRotation(source.getXRot(), source.getYRot()).scale(range));
        return resolve(source, from, end, range, damage);
    }

    /** Segment overload keeps block/occlusion tests independent of how an input packet is received. */
    static Result resolve(ServerPlayer source, Vec3 from, Vec3 requestedEnd) {
        return resolve(source, from, requestedEnd, MAX_BLOCKS, (float) DAMAGE);
    }

    private static Result resolve(ServerPlayer source, Vec3 from, Vec3 requestedEnd, int range, float damage) {
        Vec3 delta = requestedEnd.subtract(from);
        double length = delta.length();
        if (!(length > EPSILON) || !Double.isFinite(length)) return new Result(Outcome.MISS, from, 0, 0);
        Vec3 to = length > range ? from.add(delta.scale(range / length)) : requestedEnd;
        ServerLevel level = source.serverLevel();
        LoadedBlocks world = new LoadedBlocks(level);
        ClipContext clip = new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, source);
        Stop stop = BlockGetter.traverseBlocks(from, to, world, (view, pos) -> {
            ++view.visited;
            if (!level.getWorldBorder().isWithinBounds(pos)) return new Stop(Outcome.BLOCKED, enters(from, to, pos));
            view.missing = false;
            BlockState state = view.getBlockState(pos);
            if (view.missing) return new Stop(Outcome.UNLOADED, enters(from, to, pos));
            if (state.isAir()) return null;
            BlockHitResult hit = clip.getBlockShape(state, view, pos).clip(from, to, pos);
            if (view.missing) return new Stop(Outcome.UNLOADED, enters(from, to, pos));
            return hit == null ? null : new Stop(Outcome.BLOCKED, hit.getLocation());
        }, view -> new Stop(Outcome.MISS, to));

        if (from.distanceToSqr(stop.point) <= EPSILON) {
            return new Result(stop.outcome, stop.point, world.visited, 0);
        }
        AABB search = new AABB(from, stop.point).inflate(EPSILON);
        var candidates = level.getEntities(LIVING, search, e -> e != source && e.isAlive()
                && !e.isSpectator() && e.isPickable());
        LivingEntity closest = null;
        Vec3 impact = stop.point;
        double best = from.distanceToSqr(impact);
        for (LivingEntity candidate : candidates) {
            AABB box = candidate.getBoundingBox();
            Vec3 contact = box.contains(from) ? from : box.clip(from, stop.point).orElse(null);
            if (contact == null) continue;
            double distance = from.distanceToSqr(contact);
            if (distance < best - EPSILON || (closest != null && Math.abs(distance - best) <= EPSILON
                    && candidate.getId() < closest.getId())) {
                closest = candidate;
                best = distance;
                impact = contact;
            }
        }

        if (closest == null) return new Result(stop.outcome, stop.point, world.visited, candidates.size());
        // Ordinary Minecraft damage attribution retains the target's PvP, team and Forge damage hooks.
        // A refused hit still occludes the entity behind it. No projectile or melee-attack event is emitted.
        boolean applied = closest.hurt(source.damageSources().playerAttack(source), damage);
        return new Result(applied ? Outcome.ENTITY : Outcome.PROTECTED, impact, world.visited, candidates.size());
    }

    private static Vec3 enters(Vec3 from, Vec3 to, BlockPos pos) {
        AABB cell = new AABB(pos);
        return cell.contains(from) ? from : cell.clip(from, to).orElse(from);
    }

    /**
     * Read-only collision view. The shape also gets this view when querying neighboring cells, never
     * the full Level. Any absent neighbor queried by a shape conservatively stops the segment.
     */
    private static final class LoadedBlocks implements BlockGetter {
        private final ServerLevel level;
        private int lastX = Integer.MIN_VALUE;
        private int lastZ = Integer.MIN_VALUE;
        @Nullable private LevelChunk lastChunk;
        private int visited;
        private boolean missing;

        LoadedBlocks(ServerLevel level) {
            this.level = level;
        }

        @Nullable
        private LevelChunk loaded(BlockPos pos) {
            int x = pos.getX() >> 4;
            int z = pos.getZ() >> 4;
            if (x != lastX || z != lastZ) {
                lastX = x;
                lastZ = z;
                lastChunk = level.getChunkSource().getChunkNow(x, z);
            }
            if (lastChunk == null) missing = true;
            return lastChunk;
        }

        @Override
        public BlockState getBlockState(BlockPos pos) {
            if (isOutsideBuildHeight(pos)) return Blocks.VOID_AIR.defaultBlockState();
            LevelChunk chunk = loaded(pos);
            return chunk == null ? Blocks.VOID_AIR.defaultBlockState() : chunk.getBlockState(pos);
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            if (isOutsideBuildHeight(pos)) return Fluids.EMPTY.defaultFluidState();
            LevelChunk chunk = loaded(pos);
            return chunk == null ? Fluids.EMPTY.defaultFluidState() : chunk.getFluidState(pos);
        }

        @Override
        @Nullable
        public BlockEntity getBlockEntity(BlockPos pos) {
            if (isOutsideBuildHeight(pos)) return null;
            LevelChunk chunk = loaded(pos);
            return chunk == null ? null : chunk.getBlockEntity(pos);
        }

        @Override public int getHeight() { return level.getHeight(); }
        @Override public int getMinBuildHeight() { return level.getMinBuildHeight(); }
    }
}
