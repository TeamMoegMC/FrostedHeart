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

import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import com.teammoeg.frostedresearch.api.ClientKnowledgeDataAPI;
import com.teammoeg.frostedresearch.knowledge.client.KnowledgeEffectTexts;
import com.teammoeg.frostedresearch.knowledge.experiment.ExperimentReport;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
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

    /**
     * 登记札记成果页上本模组的视野与数值怎么写：数值沿用旧研究里同一项的名字。
     * <p>
     * Tells the journal how to write this mod's views and numbers on a result's page. A number keeps the name it had in
     * the old studies.
     */
    public static void registerTexts() {
        KnowledgeEffectTexts.registerViews(ClientKnowledgeViews::text);
        KnowledgeModifiers.VARIANTS.forEach((id, variant) -> KnowledgeEffectTexts.registerModifier(id,
                Component.translatable("gui.frostedresearch.effect.stats." + variant.getToken()), KnowledgeModifiers.percent(id)));
    }

    /** What a view shows and an item standing for it; null for views of other mods and ones this mod does not have. */
    @Nullable
    private static KnowledgeEffectTexts.Text text(ResourceLocation view) {
        String path = view.getPath();
        if (!KnowledgeViews.NAMESPACE.equals(view.getNamespace())) return null;
        if (view.equals(KnowledgeViews.FOOD_NUTRITION)) return text(Items.BREAD, "food_nutrition");
        if (view.equals(KnowledgeViews.REFUGEE_LANGUAGE)) return text(Items.WRITABLE_BOOK, "refugee_language");
        if (view.equals(KnowledgeViews.CROP_TEMPERATURE_ALL)) return text(Items.WHEAT, "crop_temperature");
        if (path.startsWith(KnowledgeViews.WEATHER_FORECAST_DAYS_PREFIX))
            return text(FHItems.weatherRadar, "weather_forecast", path.substring(KnowledgeViews.WEATHER_FORECAST_DAYS_PREFIX.length()));
        if (path.startsWith(KnowledgeViews.CROP_TEMPERATURE_TAG_PREFIX))
            return crops(ExperimentReport.Arg.tag("block", id(path.substring(KnowledgeViews.CROP_TEMPERATURE_TAG_PREFIX.length()))));
        if (path.startsWith(KnowledgeViews.CROP_TEMPERATURE_BLOCK_PREFIX))
            return crops(new ExperimentReport.Arg(id(path.substring(KnowledgeViews.CROP_TEMPERATURE_BLOCK_PREFIX.length())), false, ExperimentReport.Arg.BLOCK));
        var ranges = FHConfig.SERVER.INFRARED_VIEW;
        if (view.equals(KnowledgeViews.INFRARED_TIER_1)) return text(Items.CAMPFIRE, "infrared_view", ranges.tier1RadiusBlocks.get());
        if (view.equals(KnowledgeViews.INFRARED_TIER_2)) return text(Items.CAMPFIRE, "infrared_view", ranges.tier2RadiusBlocks.get());
        if (view.equals(KnowledgeViews.INFRARED_TIER_3)) return text(Items.CAMPFIRE, "infrared_view", ranges.tier3RadiusBlocks.get());
        return null;
    }

    private static KnowledgeEffectTexts.Text text(ItemLike icon, String key, Object... args) {
        return new KnowledgeEffectTexts.Text(new ItemStack(icon), Component.translatable("gui.frostedheart.knowledge_view." + key, args));
    }

    private static KnowledgeEffectTexts.Text crops(ExperimentReport.Arg crops) {
        var icons = crops.icons();
        return new KnowledgeEffectTexts.Text(icons.isEmpty() ? new ItemStack(Items.WHEAT) : icons.get(0),
                Component.translatable("gui.frostedheart.knowledge_view.crop_temperature.some", crops.component()));
    }

    /** The registry id written as {@code <namespace>/<path>} at the end of a crop view. */
    private static String id(String path) {
        return path.replaceFirst("/", ":");
    }
}
