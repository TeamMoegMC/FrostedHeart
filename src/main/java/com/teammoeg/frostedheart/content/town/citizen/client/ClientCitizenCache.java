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

import java.util.Collection;
import java.util.List;

import com.teammoeg.frostedheart.content.town.citizen.sync.S2CCitizenBatchPacket;
import com.teammoeg.frostedheart.content.town.citizen.sync.S2CCitizenSpawnPacket;


import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.world.entity.player.Player;

/**
 * 客户端居民缓存：id → 渲染状态。
 * 接收三类同步包并维护本地世界快照；同时提供准星射线选取（交互用）。
 * 仅存在于逻辑客户端，退出世界时清空。
 * <p>
 * Client-side citizen cache: id → render state. Consumes the three sync
 * packet types and maintains the local world snapshot; also provides
 * crosshair ray picking (for interaction). Logical client only; cleared on
 * world exit.
 */
public final class ClientCitizenCache {

	private static final Int2ObjectOpenHashMap<ClientCitizen> CITIZENS = new Int2ObjectOpenHashMap<>();

	private ClientCitizenCache() {
	}

	@FunctionalInterface
	interface SpawnApplyListener {
		void onApplied(ClientCitizen citizen, boolean added);
	}

	/**
	 * 应用出生包。
	 * <p>
	 * Applies a spawn packet.
	 *
	 * @param entry 出生或外观刷新条目 / spawn or appearance-refresh entry
	 * @return 是否创建了新的客户端居民 / whether a new client citizen was created
	 */
	public static boolean applySpawn(S2CCitizenSpawnPacket.Entry entry) {
		return applySpawn(entry, ClientCitizen.currentTimeSeconds(), null);
	}

	static boolean applySpawn(S2CCitizenSpawnPacket.Entry entry, double now, SpawnApplyListener listener) {
		ClientCitizen existing = CITIZENS.get(entry.id());
		if (existing != null) {
			existing.setAge(entry.age());
            existing.roadTown = entry.roadTown();
			if (listener != null)
				listener.onApplied(existing, false);
			return false;
		}
		ClientCitizen citizen = new ClientCitizen(entry.id(), entry.px(), entry.py(), entry.pz(),
				entry.stateDir(), entry.age(), entry.name(), now);
		citizen.roadTown = entry.roadTown();
		CITIZENS.put(entry.id(), citizen);
		if (listener != null)
			listener.onApplied(citizen, true);
		return true;
	}

	/**
	 * 应用移动增量批包（chunk 相对坐标还原为绝对定点坐标）。
	 * state+dir 打包字节恒携带当前值，直接下发给 ClientCitizen 解包。
	 * <p>
	 * Applies a movement delta batch (restores chunk-relative coords to absolute fixed-point).
	 *
	 * @param groups chunk 分组 / chunk groups
	 */
    public static void applyBatch(List<S2CCitizenBatchPacket.Group> groups) {
		applyBatch(groups, ClientCitizen.currentTimeSeconds(), null);
	}

	static void applyBatch(List<S2CCitizenBatchPacket.Group> groups, double now,
			List<ClientCitizen> updatedCitizens) {
        for (S2CCitizenBatchPacket.Group g : groups) {
            int baseX = g.cx() << 14;
            int baseZ = g.cz() << 14;
            for (S2CCitizenBatchPacket.Entry e : g.entries()) {
                ClientCitizen c = CITIZENS.get(e.id());
                if (c == null)
                    continue;
                int px = baseX + e.lx() * S2CCitizenBatchPacket.LOCAL_QUANT;
                int py = e.ly() << 6;
                int pz = baseZ + e.lz() * S2CCitizenBatchPacket.LOCAL_QUANT;
				c.update(px, py, pz, e.stateDir(), now, e.relocated());
				if (updatedCitizens != null)
					updatedCitizens.add(c);
            }
        }
    }

	/**
	 * 应用销毁包。
	 * <p>
	 * Applies a despawn packet.
	 *
	 * @param ids 居民 id 列表 / citizen id list
	 */
	public static void applyDespawn(IntList ids) {
		for (int i = 0; i < ids.size(); i++)
			CITIZENS.remove(ids.getInt(i));
	}

	/**
	 * 按稳定 id 获取客户端居民，不存在返回 null。
	 * <p>
	 * Gets a cached citizen by stable id, or null if absent.
	 *
	 * @param id 居民 id / citizen id
	 * @return 居民实例或 null / the citizen or null
	 */
	public static ClientCitizen get(int id) {
		return CITIZENS.get(id);
	}

	/** Installs a client-only benchmark citizen without replacing synchronized data. */
	static boolean installBenchmark(ClientCitizen citizen) {
		return CITIZENS.putIfAbsent(citizen.id, citizen) == null;
	}

	/** Removes a benchmark citizen only while the cache still holds the same object. */
	static void removeBenchmark(ClientCitizen citizen) {
		if (CITIZENS.get(citizen.id) == citizen)
			CITIZENS.remove(citizen.id);
	}

	/**
	 * 清空缓存（退出世界时调用）。
	 * <p>
	 * Clears the cache (called on world exit).
	 */
	public static void clear() {
		CITIZENS.clear();
	}

	/**
	 * 当前缓存的居民数量。
	 * <p>
	 * Current cached citizen count.
	 *
	 * @return 数量 / count
	 */
	public static int size() {
		return CITIZENS.size();
	}

	/**
	 * 全部居民渲染状态（渲染器遍历用）。
	 * <p>
	 * All citizen render states (for the renderer to iterate).
	 *
	 * @return 居民集合 / citizen collection
	 */
	public static Collection<ClientCitizen> values() {
		return CITIZENS.values();
	}

	public static int pick(Player player, float partialTick, double maxDist) {
		return CITIZENS.isEmpty() ? -1 : CitizenHitTest.pick(player, partialTick, maxDist);
	}
}
