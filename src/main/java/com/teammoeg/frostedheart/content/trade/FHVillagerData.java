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

package com.teammoeg.frostedheart.content.trade;

import java.util.HashMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.UUID;

import com.teammoeg.chorda.dataholders.team.CTeamDataManager;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.chorda.util.CUtils;
import com.teammoeg.frostedheart.bootstrap.common.FHEntityTypes;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.WorldClimate;
import com.teammoeg.frostedheart.content.trade.gui.TradeContainer;
import com.teammoeg.frostedheart.content.trade.policy.TradePolicy;
import com.teammoeg.frostedheart.content.trade.policy.snapshot.PolicySnapshot;
import com.teammoeg.frostedheart.util.Lang;
import com.teammoeg.frostedresearch.api.ResearchDataAPI;
import com.teammoeg.frostedresearch.data.ResearchVariant;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.ServerStatsCounter;
import net.minecraft.stats.Stats;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;

import javax.annotation.Nullable;

public class FHVillagerData implements MenuProvider {
    // same as name in policy class
    public ResourceLocation policytype;
    public Map<String, Float> storage = new HashMap<>();
    public Map<String, Integer> flags = new HashMap<>();
    Map<UUID, PlayerRelationData> relations = new HashMap<>();
    long lastUpdated = -1;
    public int bargain;
    // traded amount of total price, same unit as exp
    public long totaltraded;
    private int tradelevel;
    public AbstractVillager parent;
    /** 非实体居民的稳定 id（-1 表示附着在真实实体上） / Stable id for entity-less citizens (-1 if attached to a real entity) */
    private int citizenId = -1;
    /** 所属玩家城镇的队伍 id，无则为 null；由城镇容器设置，不存档 / Team id of the player town this citizen lives in, or null; set by the town container, never saved */
    @Nullable
    private UUID townTeamId;

    private static ServerStatsCounter getStats(Player pe) {
        if (pe instanceof ServerPlayer)
            return ((ServerPlayer) pe).getStats();
        return null;
        //return pe.getStats();
    }

    public FHVillagerData(AbstractVillager parent) {
        super();
        this.parent = parent;
    }

    @Override
    public AbstractContainerMenu createMenu(int p1, Inventory p2, Player p3) {
        TradeContainer tc = new TradeContainer(p1, p2, parent);
        tc.setData(this, p3);
        return tc;
    }

    public void deserialize(CompoundTag data) {
        if (data.contains("citizenId"))
            citizenId = data.getInt("citizenId");
        CompoundTag nbt = data.getCompound("storage");
        storage.clear();
        for (String k : nbt.getAllKeys())
            storage.put(k, nbt.getFloat(k));
        flags.clear();
        nbt = data.getCompound("flags");
        for (String ks : nbt.getAllKeys())
            flags.put(ks, nbt.getInt(ks));
        setTradelevel(data.getInt("level"));
        totaltraded = data.getLong("total");
        ListTag rel = data.getList("relations", Tag.TAG_COMPOUND);
        relations.clear();
        for (Tag u : rel) {
            CompoundTag item = (CompoundTag) u;
            PlayerRelationData prd = new PlayerRelationData(0);
            prd.deserialize(item);
            relations.put(item.getUUID("id"), prd);
        }
        if (data.contains("type"))
            policytype = new ResourceLocation(data.getString("type"));
        lastUpdated = data.getLong("last");
    }

    public void deserializeFromRecv(CompoundTag data) {
        CompoundTag nbt = data.getCompound("storage");
        storage.clear();
        for (String k : nbt.getAllKeys())
            storage.put(k, nbt.getFloat(k));
        flags.clear();
        nbt = data.getCompound("flags");
        for (String ks : nbt.getAllKeys())
            flags.put(ks, nbt.getInt(ks));
        setTradelevel(data.getInt("level"));
        totaltraded = data.getLong("total");
        if (data.contains("type"))
            policytype = new ResourceLocation(data.getString("type"));
    }

    @Override
    public Component getDisplayName() {
        return Lang.translateGui("trade.title");
    }

    public PolicySnapshot getPolicy() {
        if (policytype == null) return PolicySnapshot.empty;
        return TradePolicy.policies.get(policytype).get(this);
    }

    public TradePolicy getPolicyType() {
        if (policytype == null) return null;
        return TradePolicy.policies.get(policytype);
    }

    public PlayerRelationData getRelationDataForRead(Player pe) {
        return relations.getOrDefault(pe.getUUID(), PlayerRelationData.EMPTY);
    }

    public PlayerRelationData getRelationDataForWrite(Player pe,long date) {
        return relations.computeIfAbsent(pe.getUUID(), d -> new PlayerRelationData(date));
    }

    public void setTownTeamId(@Nullable UUID townTeamId) {
        this.townTeamId = townTeamId;
    }

    /** Whether this citizen is a resident of the player's own team town. */
    private boolean livesInTownOf(Player pe) {
        if (townTeamId == null) return false;
        TeamDataHolder team = CTeamDataManager.get(pe);
        return team != null && townTeamId.equals(team.getId());
    }

    /**
     * Get relation list given player's current interaction history and research stuff with villager.
     * @param pe
     * @return
     */
    public RelationList getRelationShip(Player pe) {
        RelationList list = new RelationList();
        PlayerRelationData player = relations.getOrDefault(pe.getUUID(), PlayerRelationData.EMPTY);
        if (!livesInTownOf(pe))
            list.put(RelationModifier.FOREIGNER, -10);
        if (!ResearchDataAPI.isResearchComplete(pe, TradeConstants.VILLAGER_LANGUAGE_RESEARCH_ID))
            list.put(RelationModifier.UNKNOWN_LANGUAGE, -20);
        else
            list.put(RelationModifier.KNOWN_LANGUAGE, +10);
        list.put(RelationModifier.CHARM, (int) ResearchDataAPI.getVariantDouble(pe, ResearchVariant.VILLAGER_RELATION));
        int killed=0;
        
        if(getStats(pe)!=null) {
            killed = getStats(pe).getValue(Stats.ENTITY_KILLED.get(EntityType.VILLAGER));
            killed += getStats(pe).getValue(Stats.ENTITY_KILLED.get(FHEntityTypes.WANDERING_REFUGEE.get()));
            killed += getStats(pe).getValue(Stats.ENTITY_KILLED.get(EntityType.WANDERING_TRADER));
        }
        int kdc = (int) Math.min(killed, ResearchDataAPI.getVariantDouble(pe, ResearchVariant.VILLAGER_FORGIVENESS));
        list.put(RelationModifier.KILLED_HISTORY, (killed - kdc) * -5);
        if (parent instanceof Villager villager) {
            if (villager.getGossips().getReputation(pe.getUUID(), e -> e == GossipType.MINOR_NEGATIVE) > 0)
                list.put(RelationModifier.HURT, -10);
        }
        list.put(RelationModifier.KILLED_SAW, -25 * player.sawmurder);
        if (pe.getEffect(MobEffects.HERO_OF_THE_VILLAGE) != null)
            list.put(RelationModifier.SAVED_VILLAGE, 10);
        list.put(RelationModifier.RECENT_BARGAIN, -bargain * 10);
        list.put(RelationModifier.TRADE_LEVEL, getTradeLevel() * 5);
        list.put(RelationModifier.RECENT_BENEFIT, player.totalbenefit);
        return list;
    }

    public long getTotaltraded() {
        return totaltraded;
    }

    public int getTradeLevel() {
        return tradelevel;
    }

    /**
     * Init the data with a radnom policy type from all loaded policies (recipes) if not yet have one.
     *
     * Set the old villager profession.
     *
     * @param ve
     */
    public void initWithRandomPolicy(AbstractVillager ve) {
        if (policytype == null) {
            TradePolicy policy = TradePolicy.random(ve.getRandom());
            if (policy == null)
                policytype = null;
            else
                policytype = policy.getName();
            if (ve instanceof Villager villager)
                villager.setVillagerData(villager.getVillagerData().setProfession(getPolicyType().getProfession()));
        }
    }

    public CompoundTag serialize(CompoundTag data) {
        ListTag list = new ListTag();
        CompoundTag stor = new CompoundTag();
        for (Entry<String, Float> k : storage.entrySet()) {
            stor.putFloat(k.getKey(), k.getValue());
        }
        CompoundTag flag = new CompoundTag();
        for (Entry<String, Integer> k : flags.entrySet())
            flag.putInt(k.getKey(), k.getValue());
        data.put("flags", flag);
        for (Entry<UUID, PlayerRelationData> i : relations.entrySet()) {
            CompoundTag items = new CompoundTag();
            items.putUUID("id", i.getKey());
            i.getValue().serialize(items);
            list.add(items);
        }
        data.putLong("total", getTotaltraded());
        data.putInt("level", getTradeLevel());
        data.put("storage", stor);
        data.put("relations", list);
        if (policytype != null)
            data.putString("type", policytype.toString());
        data.putLong("last", lastUpdated);
        if (citizenId != -1)
            data.putInt("citizenId", citizenId);
        return data;
    }

    public CompoundTag serializeForSend(CompoundTag data) {
        ListTag list = new ListTag();
        CompoundTag stor = new CompoundTag();
        for (Entry<String, Float> k : storage.entrySet()) {
            stor.putFloat(k.getKey(), k.getValue());
        }
        CompoundTag flag = new CompoundTag();
        for (Entry<String, Integer> k : flags.entrySet())
            flag.putInt(k.getKey(), k.getValue());
        data.put("flags", flag);
        data.putLong("total", getTotaltraded());
        data.putInt("level", getTradeLevel());
        data.put("storage", stor);
        data.put("relations", list);
        if (policytype != null)
            data.putString("type", policytype.toString());
        return data;
    }

    public void setTradelevel(int tradelevel) {
        this.tradelevel = tradelevel;
    }

    /**
     * Must be called before a player attempts to trade
     * @param w
     * @param trigger
     */
    /**
     * 获取非实体居民的稳定 id。
     * <p>
     * Gets the stable id for an entity-less citizen.
     *
     * @return 居民 id，-1 表示无 / citizen id, or -1 if none
     */
    public int getCitizenId() {
        return citizenId;
    }

    /**
     * 设置非实体居民的稳定 id。
     * <p>
     * Sets the stable id for an entity-less citizen.
     *
     * @param citizenId 居民 id / citizen id
     */
    public void setCitizenId(int citizenId) {
        this.citizenId = citizenId;
    }

    public void update(ServerLevel w, Player trigger) {
        // 无实体居民不初始化随机政策（保持 policytype=null → 空政策快照，仅作接口入口）
        if (parent != null)
            initWithRandomPolicy(parent);
        long day = WorldClimate.getWorldDay(w);
        CUtils.ofMap(relations, trigger.getUUID()).ifPresent(t -> t.update(day));
        if (lastUpdated == -1) {
            lastUpdated = day - 1;
        }
        if (day > lastUpdated) {
            long delta = day - lastUpdated;
            bargain = 0;
            lastUpdated = day;
            getPolicy().calculateRecovery((int) delta, this);
        }
    }

    public void updateLevel() {
        if (totaltraded > 4000) {
            setTradelevel(4);
            return;
        }
        for (int i = 1; i < 5; i++) {
            if (totaltraded < 400 * (i * (i + 1) / 2)) {
                setTradelevel(i - 1);
                break;
            }
        }
    }
}
