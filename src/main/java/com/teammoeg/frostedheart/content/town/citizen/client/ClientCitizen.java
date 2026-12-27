/*
 * Copyright (c) 2026 TeamMoeg
 *
 * This file is part of Frosted Heart.
 *
 * Frosted Heart is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * Frosted Heart is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Frosted Heart. If not, see <https://www.gnu.org/licenses/>.
 *
 */

package com.teammoeg.frostedheart.content.town.citizen.client;

import com.teammoeg.frostedheart.content.town.citizen.sim.CitizenState;
import com.teammoeg.frostedheart.content.town.resident.Resident;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.AABB;

/**
 * 客户端居民渲染状态，快照插值 + 16 向方向外推。
 * 渲染位置 = lerp(上一帧渲染位置（含外推尾巴）, 最新快照) + 超出窗口后沿当前方向
 * 按实测前进速度外推（钳制 {@value #EXTRAPOLATE_CLAMP} 秒）：普通快照到达时以当前渲染
 * 位置为新插值起点。服务端标记的离散换位及睡眠切换会重置插值端点。
 * <p>
 * Client-side citizen render state: snapshot interpolation plus directional
 * extrapolation from observed travel along the synced 16-way direction.
 *
 * <p><b>朝向模型：</b>网络只同步 16 向移动方向 {@link #dir}（与状态打包为一个字节），
 * 连续视觉朝向 {@link #visYaw}（0-255）由客户端本地闭环追赶生成——按游戏时间步进，
 * 卡顿不积累误差，收敛必然。dir 变化时按实测包间隔 {@code prevGap} 预推进
 * （回溯转向），抵消一个发包档位的网络延迟。该值纯属渲染，位置外推永远走
 * 精确的 DIR_X_16/DIR_Z_16 查表。</p>
 */
public final class ClientCitizen {

    /**
     * 外推钳制时长（秒）。与服务端最远档心跳（20 tick = 1 秒，最粗节奏）对齐
     * 并留余量，保证心跳更新到来前外推持续不中断，避免"跑几步就停住"的现象。
     */
    private static final double EXTRAPOLATE_CLAMP = 1.5;

    /** 视觉转向基础速率（visYaw 步/秒）：3 步/tick，与原服务端软转向一致 */
    private static final double TURN_RATE = 60.0;
    /** 大角度转向加速倍率：|diff| 超过 32 步（45°）时追赶提速，纯视觉收敛 */
    private static final double TURN_RATE_FAST = TURN_RATE * 4.0;

    private static final double MIN_WINDOW = 1.0 / 20.0;
    /** Covers the far tier at 10 server TPS and bounds the first window after a long idle period. */
    private static final double MAX_WINDOW = 2.0;
    /** A delayed batch may catch up at twice commuting speed, in blocks per local second. */
    private static final double CATCH_UP_SPEED = 2.0 * 20 * CitizenState.SPEED[CitizenState.WORK] / CitizenState.FIXED_SCALE;
    private static final PresentationClock CLOCK = new PresentationClock();

    /** One client tick in seconds: the road presentation segment length and the detailed-entity lead. */
    static final double TICK_SECONDS = 1.0 / 20.0;

    public final int id;
    boolean resetDetailedPosition;
    java.util.UUID roadTown;
    boolean roadPoseActive, roadClimbing;
    int roadYaw = -1;
    /** Road presentation segment: previous and current tick targets, and the nominal tick time of the current one. */
    double roadX0, roadY0, roadZ0, roadX1, roadY1, roadZ1, roadTime;
    /** Signed lateral lane offset applied to the road pose, in blocks; changes are rate-limited. */
    double roadLane;
    /**
     * Horizontal offset still being absorbed after a discrete pose change (stepping onto or off a ladder face),
     * in blocks; it decays to zero instead of letting the body snap.
     */
    double roadCarryX, roadCarryZ;
    /** Shared CPU/Flywheel walk phase at the start of the current road presentation segment. */
    float roadWalkPhase;
    private final double[] roadBuffer = new double[3];

    /**
     * 写入本 tick 的道路表现目标。新段从当前表现位置与当前步态相位开始，
     * 所以进入道路表现、换段和换方向都不会让位置或四肢跳变。
     * <p>
     * Sets this tick's road presentation target. The new segment starts at the current
     * presented position and walk phase, so entering road presentation, ordinary segment
     * changes and turns never make the body or limbs jump.
     */
    void updateRoadPose(double x, double y, double z, int yaw, double now) {
        if (roadPoseActive && Math.abs(x - roadX1) + Math.abs(y - roadY1) + Math.abs(z - roadZ1) < .00001 && yaw == roadYaw) return;
        float phase = roadPoseActive ? roadWalkPhaseAt(now) : networkWalkPhaseAt(now);
        double[] previous = presentationPos(now);
        roadX0 = previous[0]; roadY0 = previous[1]; roadZ0 = previous[2];
        roadX1 = x; roadY1 = y; roadZ1 = z; roadTime = now;
        roadWalkPhase = phase;
        roadYaw = yaw; roadClimbing = yaw >= 0; roadPoseActive = true;
    }

    /**
     * 退出道路表现，回到网络快照插值。调用方需先把横向偏移收回到零，
     * 此时两种表现位置一致；步态相位在这里对齐。
     * <p>
     * Leaves road presentation for plain snapshot interpolation. Callers first bring the
     * lane back to zero, where both presentations agree; the walk phase is aligned here.
     */
    void endRoadPose(double now) {
        if (!roadPoseActive)
            return;
        walkPhase = CitizenBatchRenderLayout.wrapWalkPhase(walkPhase + roadWalkPhaseAt(now) - networkWalkPhaseAt(now));
        roadPoseActive = false;
        roadClimbing = false;
        roadLane = 0;
        roadCarryX = roadCarryZ = 0;
    }

    public boolean hasRoadPresentation() { return roadPoseActive; }
    public boolean isRoadClimbing() { return roadClimbing; }
    public double[] presentationPos(double now) {
        if (!roadPoseActive) return renderPos(now);
        double blend = roadBlend(now);
        roadBuffer[0] = roadX0 + (roadX1 - roadX0) * blend;
        roadBuffer[1] = roadY0 + (roadY1 - roadY0) * blend;
        roadBuffer[2] = roadZ0 + (roadZ1 - roadZ0) * blend;
        return roadBuffer;
    }
    public double[] presentationPos() { return presentationPos(now()); }

    /**
     * 详细实体本 tick 写入的位置。原版实体渲染在上一 tick 与本 tick 的位置之间按 partial tick
     * 插值，所以这里取比 tick 时刻领先一个 tick 的位置：道路表现取本 tick 目标，否则取下一 tick
     * 的快照插值。这样详细实体与批量渲染在同一时刻显示同一位置，LOD 切换不跳。
     * <p>
     * Position a detailed entity stores this tick. Vanilla entity rendering lerps from the
     * previous tick's position to this one by the partial tick, so this leads the tick time by
     * one tick: the current road target, or the snapshot interpolation one tick ahead. Detailed
     * entities and the batch paths then show the same position at the same time.
     *
     * @param tickTime 本 tick 的名义时刻（秒） / nominal time of this tick in seconds
     * @return 复用的位置缓冲 / a reused position buffer
     */
    double[] tickTargetPos(double tickTime) {
        if (!roadPoseActive)
            return renderPos(tickTime + TICK_SECONDS);
        roadBuffer[0] = roadX1;
        roadBuffer[1] = roadY1;
        roadBuffer[2] = roadZ1;
        return roadBuffer;
    }

    /** Progress through the current one-tick road presentation segment. */
    float roadBlend(double now) {
        return (float) Math.max(0, Math.min(1, (now - roadTime) / TICK_SECONDS));
    }

    /** Horizontal length of the current road presentation segment, in blocks. */
    float roadSegmentDistance() {
        double dx = roadX1 - roadX0;
        double dz = roadZ1 - roadZ0;
        return (float) Math.sqrt(dx * dx + dz * dz);
    }

    /** Walk phase presented at {@code now} along the current road presentation segment. */
    float roadWalkPhaseAt(double now) {
        return CitizenBatchRenderLayout.wrapWalkPhase(roadWalkPhase
                + roadBlend(now) * roadSegmentDistance() * CitizenBatchRenderLayout.WALK_PHASE_PER_BLOCK);
    }

    /**
     * 网络快照插值在 {@code now} 时刻显示的步态相位，与 CPU/Flywheel 的步态公式一致：
     * 段起点相位 + 已插值距离 + 已外推距离。
     * <p>
     * Walk phase that snapshot interpolation presents at {@code now}, using the same formula
     * as the CPU and Flywheel gaits: segment-start phase, plus interpolated and extrapolated travel.
     */
    float networkWalkPhaseAt(double now) {
        float durationTicks = (float) (snapshotDurationSeconds() * 20.0);
        float elapsedTicks = (float) Math.max(0.0, (now - t0) * 20.0);
        float blend = Math.max(0.0f, Math.min(1.0f, elapsedTicks / Math.max(1.0f, durationTicks)));
        double dx = x1 - x0;
        double dz = z1 - z0;
        float distance = (float) Math.sqrt(dx * dx + dz * dz);
        float extrapolationTicks = Math.max(0.0f, Math.min(30.0f, elapsedTicks - durationTicks));
        return CitizenBatchRenderLayout.wrapWalkPhase(walkPhase
                + (blend * distance + extrapolationTicks * extrapolationSpeed)
                * CitizenBatchRenderLayout.WALK_PHASE_PER_BLOCK);
    }
    /** 真实姓名（spawn 包同步，城镇托管居民）；空串 = 未托管，回退 CitizenNames 派生名 */
    public final String name;
	/** Mirrored Resident age group used only for presentation. */
	private byte age;

    /** 上一快照 / Previous snapshot */
    public double x0, y0, z0;
    /** 最新快照 / Latest snapshot */
    public double x1, y1, z1;

    /** 16 向移动方向索引（0-15），网络同步值 / Synced 16-way direction index (0-15) */
    public int dir;
    /** 行为状态 / Behavior state */
    public byte state;
    /** 停步标记：移动类状态但服务端实测未位移（到岗/卡住/贴墙），见到即停止外推 / Halt flag: MOVING-class state but no actual displacement server-side */
    private boolean halt;

    /** 批量渲染光照缓存；包可见以便同包渲染器无映射表读取。 */
    int packedLight;
    int lightBlockX = Integer.MIN_VALUE;
    int lightBlockY = Integer.MIN_VALUE;
    int lightBlockZ = Integer.MIN_VALUE;
    long nextLightSampleTick = Long.MIN_VALUE;

    /** 客户端本地连续视觉朝向（0-255），闭环追赶 DIR_TO_YAW[dir]，纯渲染用 */
    private int visYaw;
    /** visYaw 上次步进的游戏时刻（秒）与零头累积器（亚步进度不丢帧） */
    private double visYawLast = -1, turnAccum;
    /** 快照到达时间（游戏时间秒） / Snapshot arrival times (game-time seconds) */
    private double t0, t1;
    /** Observed forward travel per local tick, initially zero until a second position arrives. */
    private float extrapolationSpeed;
	/** Shared CPU/Flywheel walk phase at the start of the current snapshot segment. */
	private float walkPhase;
    private final double[] posBuf = new double[3];
	/** Snapshot-swept frustum bounds, materialized only when the CPU renderer needs them. */
	private AABB cullBox;
	private boolean cullBoxDirty = true;

    ClientCitizen(int id, int px, int py, int pz, byte stateDir, String name) {
		this(id, px, py, pz, stateDir, (byte) Resident.AGE_ADULT, name);
	}

	ClientCitizen(int id, int px, int py, int pz, byte stateDir, byte age, String name) {
		this(id, px, py, pz, stateDir, age, name, now());
	}

	ClientCitizen(int id, int px, int py, int pz, byte stateDir, byte age, String name, double now) {
        this.id = id;
        this.name = name == null ? "" : name;
		setAge(age);
        this.x0 = this.x1 = px / 1024.0;
        this.y0 = this.y1 = py / 1024.0;
        this.z0 = this.z1 = pz / 1024.0;
        this.dir = CitizenState.unpackDir(stateDir);
        this.state = (byte) CitizenState.unpackState(stateDir);
        this.halt = CitizenState.unpackHalt(stateDir);
		this.walkPhase = CitizenBatchRenderLayout.initialWalkPhase(id);
        // spawn 直接对齐目标朝向：该客户端没有任何历史朝向，"从旧方向过渡"
        // 的旧方向根本不存在，snap 不可感知且是唯一无争议的选择。
        this.visYaw = CitizenState.DIR_TO_YAW[this.dir] & 0xFF;
		this.t0 = this.t1 = now;
    }

	public int age() {
		return age;
	}

	public float modelScale() {
		return switch (age) {
			case Resident.AGE_INFANT -> 0.4F;
			case Resident.AGE_CHILD -> 0.5F;
			default -> 1.0F;
		};
	}

	void setAge(int age) {
		byte normalized = (byte) (age >= Resident.AGE_INFANT && age <= Resident.AGE_ELDER
				? age : Resident.AGE_ADULT);
		if (this.age == normalized)
			return;
		this.age = normalized;
		invalidateCullBox();
	}

    /**
     * 快照到达：用当前渲染位置作为新插值起点，保证位置连续。
     * @param px 绝对定点 X
     * @param py 绝对定点 Y
     * @param pz 绝对定点 Z
     * @param stateDir 状态+方向打包字节
     */
    void update(int px, int py, int pz, byte stateDir) {
		update(px, py, pz, stateDir, now());
	}

	void update(int px, int py, int pz, byte stateDir, double now) {
        update(px, py, pz, stateDir, now, false);
    }

    /** Starts a continuous segment, or discards the old pose on a server-marked transfer. */
    void update(int px, int py, int pz, byte stateDir, double now, boolean relocated) {
        advanceVisualYaw(now);
        // Continue the gait from what is on screen now. Adding the whole previous segment instead
        // made the limbs jump whenever a packet arrived before or after that segment finished.
		walkPhase = networkWalkPhaseAt(now);
        int newDir = CitizenState.unpackDir(stateDir);
        byte newState = (byte) CitizenState.unpackState(stateDir);
        boolean sleepTransition = newState != this.state
                && (newState == CitizenState.SLEEP || this.state == CitizenState.SLEEP);
        if (relocated || sleepTransition) {
            roadPoseActive = false;
            roadClimbing = false;
            roadLane = 0;
            roadCarryX = roadCarryZ = 0;
            resetDetailedPosition = true;
            this.x0 = this.x1 = px / 1024.0;
            this.y0 = this.y1 = py / 1024.0;
            this.z0 = this.z1 = pz / 1024.0;
            this.t0 = this.t1 = now;
            extrapolationSpeed = 0;
            this.dir = newDir;
            this.state = newState;
            this.halt = CitizenState.unpackHalt(stateDir);
            this.visYaw = CitizenState.DIR_TO_YAW[newDir] & 0xFF;
            this.visYawLast = now;
            this.turnAccum = 0;
			invalidateCullBox();
            return;
        }
        double[] cur = renderPos(now);
        double elapsed = now - t0;
        double prevGap = Math.max(MIN_WINDOW, Math.min(MAX_WINDOW, elapsed));
        double x = px / (double) CitizenState.FIXED_SCALE;
        double y = py / (double) CitizenState.FIXED_SCALE;
        double z = pz / (double) CitizenState.FIXED_SCALE;
        double forward = ((x - x1) * CitizenState.DIR_X_16[newDir] + (z - z1) * CitizenState.DIR_Z_16[newDir])
                / CitizenState.FIXED_SCALE;
        double dx = x - cur[0], dy = y - cur[1], dz = z - cur[2];
        double travelTime = Math.sqrt(dx * dx + dy * dy + dz * dz) / CATCH_UP_SPEED;
        // Packets delivered in one local tick share the interpolation time already in progress.
        double window = elapsed < MIN_WINDOW ? Math.max(prevGap, t1 - now) : prevGap;
        this.x0 = cur[0];
        this.y0 = cur[1];
        this.z0 = cur[2];
        this.t0 = now;
        this.t1 = now + Math.max(window, travelTime);
        this.x1 = x;
        this.y1 = y;
        this.z1 = z;
        if (newDir != this.dir) {
            // 回溯转向：dir 变化经过一个发包档位的网络延迟才到达，假设服务端
            // 在上一个快照后即开始转向，按实测包间隔 prevGap 预推进 visYaw
            // （封顶不越过目标）。零带宽开销抹平转向延迟。
            int target = CitizenState.DIR_TO_YAW[newDir] & 0xFF;
            int diff = target - visYaw;
            if (diff > 128) diff -= 256;
            else if (diff < -128) diff += 256;
            int advance = (int) (prevGap * TURN_RATE);
            if (diff > 0) visYaw = (visYaw + Math.min(diff, advance)) & 0xFF;
            else if (diff < 0) visYaw = (visYaw + Math.max(diff, -advance)) & 0xFF;
        }
        this.dir = newDir;
        this.state = newState;
        this.halt = CitizenState.unpackHalt(stateDir);
        extrapolationSpeed = 0;
        if (isMoving() && elapsed >= MIN_WINDOW && forward > 0) {
            double ratedSpeed = CitizenState.SPEED[newState] / (double) CitizenState.FIXED_SCALE;
            extrapolationSpeed = (float) Math.min(ratedSpeed, forward / (20.0 * elapsed));
        }
		invalidateCullBox();
    }

    /**
     * 当前是否实际在移动。state 为移动类且服务端未标停步（halt）才算——
     * 到岗站立的 WORK、卡住、贴墙钳制的居民不外推，消除"漂移↔回拉"振荡。
     */
    public boolean isMoving() {
        int s = state & 0xFF;
        return s < CitizenState.STATE_COUNT && CitizenState.MOVING[s] && !halt;
    }

    /**
     * 连续视觉朝向（0-255），供渲染使用。
     * 闭环追赶 DIR_TO_YAW[dir]：短路径角差，基础速率 {@value #TURN_RATE} 步/秒，
     * 大角度（&gt;45°）加速至 {@value #TURN_RATE_FAST}。步进按游戏时间计，
     * 客户端卡顿时不积累偏差，恢复后自动补进度；误差单调收敛，不存在漂移。
     */
    public int visualYaw() {
		return visualYaw(now());
	}

	int visualYaw(double now) {
		return roadClimbing ? roadYaw : advanceVisualYaw(now);
    }

    private int advanceVisualYaw(double now) {
        if (visYawLast < 0) {
            visYawLast = now;
            return visYaw;
        }
        double dt = now - visYawLast;
        visYawLast = now;
        if (dt <= 0)
            return visYaw;
        int target = CitizenState.DIR_TO_YAW[dir] & 0xFF;
        int diff = target - visYaw;
        if (diff > 128) diff -= 256;
        else if (diff < -128) diff += 256;
        if (diff == 0)
            return visYaw;
        turnAccum += dt * (Math.abs(diff) > 32 ? TURN_RATE_FAST : TURN_RATE);
        int step = (int) turnAccum;
        turnAccum -= step;
        if (step <= 0)
            return visYaw;
        if (diff > 0) visYaw = (visYaw + Math.min(diff, step)) & 0xFF;
        else visYaw = (visYaw + Math.max(diff, -step)) & 0xFF;
        return visYaw;
    }

	double snapshotStartSeconds() {
		return t0;
	}

	/** Segment duration in seconds, shared with the CPU and GPU animation paths. */
	double snapshotDurationSeconds() {
		return t1 - t0;
	}

    /** Horizontal extrapolation speed in blocks per local tick, shared with both batch renderers. */
    float extrapolationSpeedPerTick() {
        return extrapolationSpeed;
    }

	float walkPhase() {
		return walkPhase;
	}

	static double currentTimeSeconds() {
		return now();
	}

	/**
	 * 当前客户端 tick 的名义时刻（秒），不含 partial tick。tick 内采样的表现目标必须用它：
	 * 若带上处理该 tick 那一帧的 partial tick，采样间隔会随帧率抖动，低帧率下表现速度忽快忽慢。
	 * <p>
	 * Nominal time of the current client tick in seconds, without the partial tick. Targets
	 * sampled during a tick must use it: including the partial tick of the frame that ran the
	 * tick spaces the samples unevenly, which makes presented speed pulse at low frame rates.
	 */
	static double tickTimeSeconds() {
		Minecraft mc = Minecraft.getInstance();
		if (mc == null || mc.level == null) return 0.0;
		return CLOCK.sample(mc.gui.getGuiTicks(), 0.0f, mc.isPaused());
	}

	/** Smoothed walking heading (0-255) for lane placement; ignores the ladder pose. */
	int headingYaw(double now) {
		return advanceVisualYaw(now);
	}

    /**
     * 计算当前渲染位置，插值窗口结束后按已观测到的速度沿同步方向外推。
     */
    public double[] renderPos() {
		return renderPos(now());
	}

	double[] renderPos(double now) {
        double interval = snapshotDurationSeconds();
        double g = interval > 0.0 ? Math.max(0.0, Math.min(1.0, (now - t0) / interval)) : 1.0;

        double x = x0 + (x1 - x0) * g;
        double y = y0 + (y1 - y0) * g;
        double z = z0 + (z1 - z0) * g;

        if (extrapolationSpeed > 0 && now > t1) {
            double distance = Math.min(now - t1, EXTRAPOLATE_CLAMP) * 20.0 * extrapolationSpeed;
            x += CitizenState.DIR_X_16[dir] / (double) CitizenState.FIXED_SCALE * distance;
            z += CitizenState.DIR_Z_16[dir] / (double) CitizenState.FIXED_SCALE * distance;
        }
        posBuf[0] = x;
        posBuf[1] = y;
        posBuf[2] = z;
        return posBuf;
    }

	AABB cullingBox() {
		if (cullBoxDirty) {
			cullBox = createCullingBox(x0, y0, z0, x1, y1, z1, state & 0xFF, dir, halt, modelScale());
			cullBoxDirty = false;
		}
		return roadPoseActive ? cullBox.inflate(1.05 + Math.abs(roadCarryX) + Math.abs(roadCarryZ)) : cullBox;
	}

	private void invalidateCullBox() {
		cullBoxDirty = true;
	}

	static AABB createCullingBox(double x0, double y0, double z0,
			double x1, double y1, double z1, int state, int dir, boolean halt) {
		return createCullingBox(x0, y0, z0, x1, y1, z1, state, dir, halt, 1.0f);
	}

	static AABB createCullingBox(double x0, double y0, double z0,
			double x1, double y1, double z1, int state, int dir, boolean halt, float modelScale) {
		double extrapolatedX = x1;
		double extrapolatedZ = z1;
		boolean moving = state < CitizenState.STATE_COUNT && CitizenState.MOVING[state] && !halt;
		if (moving) {
			double speed = CitizenState.SPEED[state] * 20.0 / CitizenState.FIXED_SCALE;
			extrapolatedX += CitizenState.DIR_X_16[dir] / 1024.0 * speed * EXTRAPOLATE_CLAMP;
			extrapolatedZ += CitizenState.DIR_Z_16[dir] / 1024.0 * speed * EXTRAPOLATE_CLAMP;
		}
		double minX = Math.min(Math.min(x0, x1), extrapolatedX);
		double maxX = Math.max(Math.max(x0, x1), extrapolatedX);
		double minY = Math.min(y0, y1);
		double maxY = Math.max(y0, y1);
		double minZ = Math.min(Math.min(z0, z1), extrapolatedZ);
		double maxZ = Math.max(Math.max(z0, z1), extrapolatedZ);
		if (state == CitizenState.SLEEP) {
			return new AABB(minX - 1.35 * modelScale, minY + 0.45, minZ - 1.35 * modelScale,
					maxX + 1.35 * modelScale, maxY + 0.45 + 0.5 * modelScale,
					maxZ + 1.35 * modelScale);
		}
		return new AABB(minX - 0.5 * modelScale, minY, minZ - 0.5 * modelScale,
				maxX + 0.5 * modelScale, maxY + 2.0 * modelScale, maxZ + 0.5 * modelScale);
	}

    /** Local presentation timeline shared by network handlers, picking and renderers. */
    private static double now() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) return 0.0;
        return CLOCK.sample(mc.gui.getGuiTicks(), mc.getFrameTime(), mc.isPaused());
    }

    /** GUI ticks advance locally while unpaused. A partial-tick rollover can precede the next GUI tick. */
    static final class PresentationClock {
        private double lastTime;

        double sample(int guiTicks, float partialTick, boolean paused) {
            if (!paused) {
                double seconds = (Integer.toUnsignedLong(guiTicks) + (double) partialTick) / 20.0;
                lastTime = Math.max(lastTime, seconds);
            }
            return lastTime;
        }
    }
}
