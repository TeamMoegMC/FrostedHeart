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

package com.teammoeg.frostedheart.content.research;

import com.teammoeg.frostedresearch.api.ClientKnowledgeDataAPI;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import javax.annotation.Nullable;

/** Client-side facade over {@link KnowledgeViews} reading {@link ClientKnowledgeDataAPI}. */
@OnlyIn(Dist.CLIENT)
public final class ClientKnowledgeViews {
    private ClientKnowledgeViews() {
    }

    public static int visibleForecastDays(@Nullable Player player) {
        return KnowledgeViews.visibleForecastDays(
                ClientKnowledgeDataAPI.knowledgeProjection(),
                ClientKnowledgeDataAPI.bypassesInfoLocks(player));
    }

    /** Forecast days shown on the HUD: knowledge tiers plus the synced server switches; 0 hides the forecast. */
    public static int forecastDays(@Nullable Player player) {
        return KnowledgeViews.applyForecastConfig(visibleForecastDays(player));
    }

    public static boolean isCropTemperatureUnlocked(@Nullable Block block, @Nullable Player player) {
        return KnowledgeViews.isCropTemperatureUnlocked(
                block,
                ClientKnowledgeDataAPI.knowledgeProjection(),
                ClientKnowledgeDataAPI.bypassesInfoLocks(player));
    }

    public static boolean isFoodNutritionUnlocked(@Nullable Player player) {
        return KnowledgeViews.isFoodNutritionUnlocked(
                ClientKnowledgeDataAPI.knowledgeProjection(),
                ClientKnowledgeDataAPI.bypassesInfoLocks(player));
    }

    public static int infraredScanRadius(@Nullable Player player) {
        return KnowledgeViews.infraredScanRadius(
                ClientKnowledgeDataAPI.knowledgeProjection(),
                ClientKnowledgeDataAPI.bypassesInfoLocks(player));
    }
}
