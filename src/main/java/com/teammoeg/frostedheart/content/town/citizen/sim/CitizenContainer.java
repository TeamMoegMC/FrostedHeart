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

package com.teammoeg.frostedheart.content.town.citizen.sim;

import com.teammoeg.frostedheart.content.trade.FHVillagerData;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * 居民模拟容器的统一接口：模拟层（调度器/行为/移动/同步）只依赖此接口，
 * 不关心居民挂靠在哪里——城镇容器（{@link TownSimData}，挂 team holder）
 * 与未托管容器（{@link UnmanagedCitizenData}，命令生成的野居民）都实现它。
 * "模拟完全挂靠 town"的反面：命令居民仍保留在 per-level 未托管容器里，
 * 两者经统一接口由 {@link CitizenSimScheduler} 调度。
 * <p>
 * Unified interface for citizen-simulation containers: the simulation layers
 * (scheduler / behavior / movement / sync) depend only on this interface,
 * regardless of where citizens are anchored — town containers
 * ({@link TownSimData}, on the team holder) and the unmanaged container
 * ({@link UnmanagedCitizenData}, for command-spawned citizens) both implement
 * it. The per-level scheduler drives them uniformly.
 */
public interface CitizenContainer {

	/**
	 * 本容器持有的模拟核心数据。
	 * <p>
	 * The simulation core data held by this container.
	 *
	 * @return 模拟数据 / the sim data
	 */
	CitizenSim sim();
    default com.teammoeg.frostedheart.content.town.citizen.nav.TownRoadNavigation roadNavigation() { return null; }
    default BlockPos workBuildingPosition(int index) { return null; }
    default java.util.UUID roadTownId() { return null; }
    /** 城镇托管居民对应的权威数据；未托管居民返回空。 */
    default java.util.Optional<com.teammoeg.frostedheart.content.town.resident.Resident> residentAt(int index) {
        return java.util.Optional.empty();
    }

	/**
	 * 返回居民用于返家导航的入口。默认回退到持久化的 X/Z 家锚点；城镇容器
	 * 可用住宅扫描得到的真实入口覆盖。Y 不参与当前二维导航。
	 * <p>
	 * Returns the entrance used for homeward navigation. The default falls back
	 * to the persisted home X/Z; town containers override it with scanned house
	 * layout data. Y is ignored by the current 2D navigator.
	 */
	default long homeEntrancePosition(int index) {
		CitizenSim data = sim();
		long home = data.homePos[index];
		return home != CitizenSim.NO_HOME_POS
				? home
				: BlockPos.asLong(data.homeX[index], 0, data.homeZ[index]);
	}

    /**
     * 居民在实验场地上的站立格（打包的方块坐标），不在实验岗位上时为 null。
     * <p>
     * Standing cells (packed block positions) of the experiment site a citizen works in, or null off any post.
     */
    default long[] siteCells(int index) {
        return null;
    }

    /**
     * 实验岗位结束后让居民离开场地：放回能正常导航的位置，恢复日常作息。
     * <p>
     * Takes a citizen off an ended experiment post back to where its routine can navigate again.
     */
    default void leaveSite(int index) {
        sim().state[index] = CitizenState.IDLE;
    }

	/** Called after the authoritative state changes to {@link CitizenState#SLEEP}. */
	default void onSleepEntered(int index) {
	}

	/** Called immediately before a sleeping citizen starts its morning trip. */
	default void onWake(ServerLevel level, int index, long worldDay) {
	}

	/**
	 * 居民显示名（同步层用于 spawn 包的姓名广播）。
	 * <p>
	 * Display name of a citizen (used by the sync layer for spawn packets).
	 *
	 * @param citizenId 稳定 id / stable id
	 * @return 显示名；无则返回 null（同步层回退空串）/ display name, or null if none
	 */
	String getCitizenName(int citizenId);

	/**
	 * 居民的交易数据（FH Trade 接口入口）。
	 * <p>
	 * Trade data of a citizen (FH Trade interface entry).
	 *
	 * @param citizenId 稳定 id / stable id
	 * @return 交易数据；无则懒创建 / the trade data, lazily created
	 */
	FHVillagerData getTradeData(int citizenId);

	/**
	 * 条目被移除时的清理回调（交易数据、显示名等身份状态）。
	 * 由调度器的统一移除路径调用，容器负责各自的缓存清理。
	 * <p>
	 * Cleanup callback when an entry is removed (trade data, display name
	 * and other per-container identity state). Called by the scheduler's
	 * unified removal path; each container cleans its own caches.
	 *
	 * @param citizenId 稳定 id / stable id
	 */
	default void onDataRemoved(int citizenId) {
	}

	/**
	 * 标记数据需要持久化。城镇容器把标记转发给全局
	 * {@code AITownManager} SavedData，未托管容器转发给本维度 SavedData。
	 * <p>
	 * Marks the data dirty for persistence. Town containers forward to the
	 * global {@code AITownManager} SavedData; the unmanaged container forwards
	 * to its per-level SavedData.
	 */
	default void markDirty() {
	}
}
