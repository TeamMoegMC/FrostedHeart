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

/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedresearch.knowledge.experiment;

import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * 研究员布置实验空间的人手与物料扩展点。实验台只提出要什么，不分派人员、不引用城镇类型；城镇研究所注册一个提供者，
 * 负责判断能否派人、从镇仓领料与退料。没有提供者时，队伍不能请研究员布置。
 * <p>
 * Extension point for the hands and stock that prepare an experiment site. The table only says what it needs, assigns
 * nobody and knows no town types. The town's research institute registers a provider that says whether researchers can
 * come and takes from or gives back to the town warehouse. Without one a team cannot ask for a preparation.
 */
public final class ExperimentSiteSupply {
    private static final Map<ResourceLocation, Provider> PROVIDERS = new LinkedHashMap<>();
    private static volatile List<Provider> orderedProviders = List.of();
    /** Reason given when no provider takes the team: research runs without a town. */
    public static final String NO_INSTITUTE = "no_institute";

    private ExperimentSiteSupply() {
    }

    /**
     * 提供者：返回空表示这个队伍不归它管。 / A provider; an empty result leaves the team to the next one.
     */
    public interface Provider {
        /**
         * Whether researchers can come to the table now: empty when the team is not this provider's, an empty string
         * when they can, otherwise the reason key ({@code no_institute}, {@code no_researcher}, {@code off_shift}).
         */
        Optional<String> availability(TeamDataHolder team, ServerLevel level, BlockPos table);

        /**
         * Takes up to {@code count} items the predicate accepts from the team's stock, from the kind it holds most of.
         * Empty when the team is not this provider's; an empty stack when nothing fits.
         */
        Optional<ItemStack> take(TeamDataHolder team, Predicate<ItemStack> accepts, int count);

        /**
         * Gives items back to the team's stock. Empty when the team is not this provider's; otherwise what did not fit.
         */
        Optional<ItemStack> give(TeamDataHolder team, ItemStack stack);
    }

    public static synchronized void register(ResourceLocation id, Provider provider) {
        PROVIDERS.put(id, provider);
        orderedProviders = List.copyOf(PROVIDERS.values());
    }

    /** An empty string when researchers can come now, otherwise why not. */
    public static String availability(TeamDataHolder team, ServerLevel level, BlockPos table) {
        for (Provider provider : orderedProviders) {
            var answer = provider.availability(team, level, table);
            if (answer.isPresent()) return answer.get();
        }
        return NO_INSTITUTE;
    }

    /** Up to {@code count} accepted items from the team's stock; empty when there are none. */
    public static ItemStack take(TeamDataHolder team, Predicate<ItemStack> accepts, int count) {
        if (count <= 0) return ItemStack.EMPTY;
        for (Provider provider : orderedProviders) {
            var taken = provider.take(team, accepts, count);
            if (taken.isPresent()) return taken.get();
        }
        return ItemStack.EMPTY;
    }

    /** Gives the items back; returns what did not fit, all of it when no provider takes the team. */
    public static ItemStack give(TeamDataHolder team, ItemStack stack) {
        if (stack.isEmpty()) return ItemStack.EMPTY;
        for (Provider provider : orderedProviders) {
            var left = provider.give(team, stack);
            if (left.isPresent()) return left.get();
        }
        return stack;
    }
}
