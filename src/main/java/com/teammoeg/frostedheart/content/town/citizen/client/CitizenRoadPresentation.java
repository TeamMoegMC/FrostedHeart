package com.teammoeg.frostedheart.content.town.citizen.client;

import java.util.*;
import com.teammoeg.frostedheart.content.town.citizen.nav.RoadPresentation;
import com.teammoeg.frostedheart.content.town.citizen.sim.CitizenState;
import com.teammoeg.frostedheart.content.town.render.TownRoadRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;

/**
 * 道路表现：每客户端 tick 计算一次，详细实体、CPU 批量与 GPU 快照共用。
 * <p>
 * 采样时刻为名义 tick 时刻并领先一个 tick，所以两次采样之间的一 tick 混合恰好覆盖渲染帧，
 * 显示位置与普通快照插值同一时刻。横向车道偏移按居民 id 稳定选择，以平滑后的视觉朝向为基准：
 * 转弯时偏移随朝向旋转而不是翻到另一侧。偏移变化限速——收窄快（并向前看一格，提前为门、台阶、
 * 墙让路），放宽慢；离开道路时先收回到零再退出，不瞬移。
 * <p>
 * Road presentation, evaluated once per client tick and shared by detailed entities, CPU
 * batches and GPU snapshots.
 * <p>
 * Targets are sampled at the nominal tick time, one tick ahead, so the one-tick blend between
 * two samples spans exactly the frames that show it, at the same moment as plain snapshot
 * interpolation. The lateral lane is a stable per-resident choice applied relative to the
 * smoothed visual heading: a turn rotates the lane instead of flipping it to the other side.
 * Lane changes are rate-limited, narrowing fast (and one block early for doors, steps and walls
 * ahead) and widening slowly; leaving the road first brings the lane back to zero, so the
 * resident never jumps sideways.
 */
final class CitizenRoadPresentation {
    private record Key(int id, BlockPos cell, int direction) {}
    private static final Map<Key, RoadPresentation.Pose> CACHE = new LinkedHashMap<>(256, .75f, true) {
        protected boolean removeEldestEntry(Map.Entry<Key, RoadPresentation.Pose> entry) { return size() > 4096; }
    };
    /** Lateral speed when a lane widens away from the road centre, in blocks per second. */
    static final double LANE_WIDEN_RATE = 1.2;
    /** Lateral speed when a lane narrows toward the road centre, in blocks per second. */
    static final double LANE_NARROW_RATE = 4.0;
    /** Largest lane kept while standing, so bodies on neighbouring cells (one block apart) never overlap. */
    static final double STANDING_LANE = 0.2;
    /** Speed at which stepping onto or off a ladder face is absorbed, in blocks per second. */
    static final double POSE_CARRY_RATE = 4.0;
    /** How far ahead along the walking direction a narrower lane is anticipated, in blocks. */
    private static final double LANE_LOOKAHEAD = 1.0;
    /** Presentation stops beyond this distance from the player, in blocks. */
    private static final int PRESENTATION_RANGE = 128;
    private static Object lastLevel;
    private static long cacheTick;

    private CitizenRoadPresentation() {
    }

    static void clear() { CACHE.clear(); lastLevel = null; cacheTick = 0; }

    static void tick(Minecraft mc) {
        if (lastLevel != mc.level || mc.level == null || mc.level.getGameTime() - cacheTick >= 10) {
            CACHE.clear(); lastLevel = mc.level; cacheTick = mc.level == null ? 0 : mc.level.getGameTime();
        }
        ClientLevel level = mc.level;
        if (level == null) return;
        double tickTime = ClientCitizen.tickTimeSeconds();
        for (ClientCitizen citizen : ClientCitizenCache.values()) {
            double[] raw = citizen.renderPos(tickTime + ClientCitizen.TICK_SECONDS);
            double rx = raw[0], ry = raw[1], rz = raw[2];
            BlockPos base = BlockPos.containing(rx, ry, rz);
            boolean presentable = citizen.state != CitizenState.SLEEP && level.hasChunkAt(base)
                    && (mc.player == null || base.distSqr(mc.player.blockPosition()) <= PRESENTATION_RANGE * PRESENTATION_RANGE);
            if (!presentable) {
                citizen.endRoadPose(tickTime);
                continue;
            }
            boolean onRoad = citizen.roadTown != null && TownRoadRenderer.matches(citizen.roadTown)
                    && TownRoadRenderer.nearRoad(base);
            if (!onRoad) {
                fadeOut(level, citizen, rx, ry, rz, tickTime);
                continue;
            }
            RoadPresentation.Pose pose = pose(level, citizen, base, ry);
            if (pose.climbing()) {
                // Ladders cancel the spread and stand at the ladder face; the 3D progress stays authoritative.
                citizen.roadLane = 0;
                present(citizen, pose.x(), ry, pose.z(), pose.ladderYaw(), tickTime);
                continue;
            }
            double target = laneOf(pose, base, citizen.dir);
            if (!citizen.isMoving()) {
                // Standing residents keep to their own cell; the server spreads them over separate cells.
                target = Math.max(-STANDING_LANE, Math.min(STANDING_LANE, target));
            } else {
                double forwardX = CitizenState.DIR_X_16[citizen.dir] / (double) CitizenState.FIXED_SCALE;
                double forwardZ = CitizenState.DIR_Z_16[citizen.dir] / (double) CitizenState.FIXED_SCALE;
                BlockPos ahead = BlockPos.containing(rx + forwardX * LANE_LOOKAHEAD, ry, rz + forwardZ * LANE_LOOKAHEAD);
                if (!ahead.equals(base) && level.hasChunkAt(ahead) && TownRoadRenderer.nearRoad(ahead)) {
                    RoadPresentation.Pose next = pose(level, citizen, ahead, ry);
                    double aheadLane = next.climbing() ? 0 : laneOf(next, ahead, citizen.dir);
                    if (Math.abs(aheadLane) < Math.abs(target))
                        target = aheadLane;
                }
            }
            place(level, citizen, rx, ry, rz, approachLane(citizen.roadLane, target), tickTime);
        }
    }

    /** Off the road: keep presenting while the lane returns to the road line, then hand back to plain interpolation. */
    private static void fadeOut(ClientLevel level, ClientCitizen citizen, double rx, double ry, double rz, double tickTime) {
        if (!citizen.roadPoseActive)
            return;
        if (citizen.roadClimbing || citizen.roadLane == 0 && citizen.roadCarryX == 0 && citizen.roadCarryZ == 0) {
            citizen.endRoadPose(tickTime);
            return;
        }
        place(level, citizen, rx, ry, rz, approachLane(citizen.roadLane, 0), tickTime);
    }

    /**
     * 写入道路目标。在行走与梯面姿态之间切换时，把两者的水平差作为残余偏移按
     * {@link #POSE_CARRY_RATE} 衰减到零，而不是一 tick 内贴到梯面或弹回路线。
     * <p>
     * Writes a road target. Switching between walking and the ladder face turns the horizontal
     * difference into a carried offset that decays at {@link #POSE_CARRY_RATE}, instead of snapping
     * onto the ladder face, or back to the road, within one tick.
     */
    private static void present(ClientCitizen citizen, double x, double y, double z, int ladderYaw, double tickTime) {
        if (citizen.roadPoseActive && (ladderYaw >= 0) != citizen.roadClimbing) {
            citizen.roadCarryX = citizen.roadX1 - x;
            citizen.roadCarryZ = citizen.roadZ1 - z;
        }
        double scale = carryScale(Math.hypot(citizen.roadCarryX, citizen.roadCarryZ));
        citizen.roadCarryX *= scale;
        citizen.roadCarryZ *= scale;
        citizen.updateRoadPose(x + citizen.roadCarryX, y, z + citizen.roadCarryZ, ladderYaw, tickTime);
    }

    /** Factor that shortens a carried offset of {@code length} blocks by one tick of {@link #POSE_CARRY_RATE}. */
    static double carryScale(double length) {
        double step = POSE_CARRY_RATE * ClientCitizen.TICK_SECONDS;
        return length <= step ? 0 : (length - step) / length;
    }

    /** Places the resident at {@code lane} beside its road position, narrowing at once if the body would not fit. */
    private static void place(ClientLevel level, ClientCitizen citizen, double rx, double ry, double rz,
            double lane, double tickTime) {
        int yaw = citizen.headingYaw(tickTime);
        // Same side convention as RoadPresentation.resolve: (-forwardZ, forwardX).
        double sideX = -CitizenState.DIR_Z_256[yaw] / (double) CitizenState.FIXED_SCALE;
        double sideZ = CitizenState.DIR_X_256[yaw] / (double) CitizenState.FIXED_SCALE;
        for (int attempt = 0; attempt < 3; attempt++) {
            double candidate = attempt == 0 ? lane : attempt == 1 ? lane * .5 : 0;
            if (attempt > 0 && candidate == lane)
                continue;
            double x = rx + sideX * candidate, z = rz + sideZ * candidate;
            Double surface = RoadPresentation.surface(level, x, ry, z);
            if (surface != null && RoadPresentation.clearBody(level, x, surface, z)) {
                citizen.roadLane = candidate;
                present(citizen, x, surface, z, -1, tickTime);
                return;
            }
        }
        citizen.roadLane = 0;
        present(citizen, rx, ry, rz, -1, tickTime);
    }

    private static RoadPresentation.Pose pose(ClientLevel level, ClientCitizen citizen, BlockPos cell, double y) {
        // Cache only the preferred offset; feet height is re-evaluated at the interpolated X/Z for stairs.
        return CACHE.computeIfAbsent(new Key(citizen.id, cell, citizen.dir), ignored -> RoadPresentation.resolve(level,
                citizen.id, cell.getX() + .5, y, cell.getZ() + .5,
                CitizenState.DIR_X_16[citizen.dir], CitizenState.DIR_Z_16[citizen.dir]));
    }

    /** Signed lateral offset of a resolved pose from its cell centre, measured across the walking direction. */
    static double laneOf(RoadPresentation.Pose pose, BlockPos cell, int dir) {
        double sideX = -CitizenState.DIR_Z_16[dir] / (double) CitizenState.FIXED_SCALE;
        double sideZ = CitizenState.DIR_X_16[dir] / (double) CitizenState.FIXED_SCALE;
        return (pose.x() - cell.getX() - .5) * sideX + (pose.z() - cell.getZ() - .5) * sideZ;
    }

    /** Moves the lane one tick toward {@code target}: fast toward the road centre, slow away from it. */
    static double approachLane(double current, double target) {
        double rate = Math.abs(target) < Math.abs(current) || target * current < 0 ? LANE_NARROW_RATE : LANE_WIDEN_RATE;
        double step = rate * ClientCitizen.TICK_SECONDS;
        double delta = target - current;
        return Math.abs(delta) <= step ? target : current + Math.copySign(step, delta);
    }
}
