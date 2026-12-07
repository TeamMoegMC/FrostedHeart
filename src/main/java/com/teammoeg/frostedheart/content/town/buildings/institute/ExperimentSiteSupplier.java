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

package com.teammoeg.frostedheart.content.town.buildings.institute;

import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedheart.content.town.TeamTown;
import com.teammoeg.frostedheart.content.town.citizen.sim.BehaviorSystem;
import com.teammoeg.frostedheart.content.town.resident.Resident;
import com.teammoeg.frostedheart.content.town.resource.ItemStackResourceKey;
import com.teammoeg.frostedheart.content.town.resource.TeamTownResourceHolder;
import com.teammoeg.frostedheart.content.town.resource.action.ResourceActionMode;
import com.teammoeg.frostedheart.content.town.resource.action.ResourceActionType;
import com.teammoeg.frostedheart.content.town.resource.action.TownResourceActions;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentSiteSupply;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * 研究所为实验台布置实验空间出人出料：判断现在能不能派研究员，从镇仓领料、往镇仓退料。派谁仍由 {@link ResearchPostPlanner}
 * 按岗位安排。
 * <ul>
 *   <li>能派人：本队有研究所；有一名可工作研究所的合格研究员空着，或者已经在这张实验台的岗位上；岗位没有暂停；正在上工时间。</li>
 *   <li>领料：在接受的物品里挑库存最多的一种，同样多时按物品 id 定，最多取要的数量。</li>
 *   <li>退料：放回镇仓，仓库满了放不下的交回调用方。</li>
 * </ul>
 * <p>
 * The research institute's hands and stock for experiment site preparation: whether researchers can come now, and
 * taking from and giving back to the town warehouse. Who goes is still the {@link ResearchPostPlanner}'s post. Researchers
 * can come when the team has an institute, a qualified researcher of a workable institute is free or already holds this
 * table's post, the post is not paused and it is work time. Taking picks the accepted item the warehouse holds most of,
 * by item id among equals, up to the count asked for. Giving back adds to the warehouse and hands back what does not
 * fit.
 */
public final class ExperimentSiteSupplier implements ExperimentSiteSupply.Provider {
    @Override
    public Optional<String> availability(TeamDataHolder team, ServerLevel level, BlockPos table) {
        TeamTown town = ResearchPostPlanner.town(team).orElse(null);
        if (town == null) return Optional.empty();
        List<ResearchInstituteBuilding> institutes = ResearchPostPlanner.institutes(town);
        if (institutes.isEmpty()) return Optional.of(ExperimentSiteSupply.NO_INSTITUTE);
        var post = new ResearchInstituteBuilding.PostRef(level.dimension(), table);
        if (ResearchPostPlanner.paused(institutes).contains(post)) return Optional.of("post_paused");
        if (!free(town, institutes, post)) return Optional.of("no_researcher");
        if (!BehaviorSystem.isWorkTime(level)) return Optional.of("off_shift");
        return Optional.of("");
    }

    /** Whether a qualified researcher of a workable institute is free, or already holds this table's post. */
    private static boolean free(TeamTown town, List<ResearchInstituteBuilding> institutes, ResearchInstituteBuilding.PostRef post) {
        for (var institute : institutes) {
            if (!institute.isBuildingWorkable()) continue;
            var holding = institute.getPosts().experiment();
            for (Resident resident : institute.eligibleResearchers(town)) {
                var held = holding.get(resident.getUUID());
                if (held == null || held.equals(post)) return true;
            }
        }
        return false;
    }

    @Override
    public Optional<ItemStack> take(TeamDataHolder team, Predicate<ItemStack> accepts, int count) {
        TeamTown town = ResearchPostPlanner.town(team).orElse(null);
        if (town == null) return Optional.empty();
        List<Map.Entry<ItemStackResourceKey, Double>> stock = new ArrayList<>(town.getResourceHolder().getAllItems().entrySet());
        stock.sort(Comparator.comparing((Map.Entry<ItemStackResourceKey, Double> entry) -> BuiltInRegistries.ITEM.getKey(entry.getKey().getItem()).toString())
                .thenComparing(entry -> String.valueOf(entry.getKey().getCompoundTag())));
        ItemStackResourceKey best = null;
        double most = 0;
        for (var entry : stock) {
            double held = entry.getValue();
            if (held < 1 - TeamTownResourceHolder.DELTA || !accepts.test(entry.getKey().toItemStack())) continue;
            if (best == null || held > most + TeamTownResourceHolder.DELTA) {
                best = entry.getKey();
                most = held;
            }
        }
        if (best == null) return Optional.of(ItemStack.EMPTY);
        int amount = (int) Math.min(count, Math.floor(most + TeamTownResourceHolder.DELTA));
        ItemStack wanted = best.toItemStack();
        wanted.setCount(Math.max(1, amount));
        var result = town.getActionExecutorHandler().execute(new TownResourceActions.ItemStackAction(wanted, ResourceActionType.COST,
                ResourceActionMode.MAXIMIZE));
        ItemStack taken = result.itemStackModified();
        return Optional.of(taken == null ? ItemStack.EMPTY : taken.copy());
    }

    @Override
    public Optional<ItemStack> give(TeamDataHolder team, ItemStack stack) {
        TeamTown town = ResearchPostPlanner.town(team).orElse(null);
        if (town == null) return Optional.empty();
        var result = town.getActionExecutorHandler().execute(new TownResourceActions.ItemStackAction(stack.copy(), ResourceActionType.ADD,
                ResourceActionMode.MAXIMIZE));
        ItemStack left = result.itemStackLeft();
        return Optional.of(left == null ? ItemStack.EMPTY : left.copy());
    }
}
