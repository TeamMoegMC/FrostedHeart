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

import com.teammoeg.chorda.dataholders.SpecialDataHolder;
import com.teammoeg.chorda.dataholders.team.TeamDataHolder;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedresearch.FRSpecialDataTypes;
import com.teammoeg.frostedresearch.data.ResearchVariant;
import com.teammoeg.frostedresearch.knowledge.KnowledgeProjection;
import com.teammoeg.frostedresearch.knowledge.ResearchResult;
import com.teammoeg.frostedresearch.knowledge.TechnologyAccessResolver;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;

/**
 * Numbers that a team's results raise: the tower's, and what refugees and villagers think of the team. Each key is the one
 * a {@link ResearchResult.Prototype} names in its {@code modifiers}; amounts of several results add up.
 *
 * <p>A team that finished the old study of the same name keeps its {@link ResearchVariant}. The larger of the two
 * counts and they are never added together, because old progress is also carried over into the new results.</p>
 */
public final class KnowledgeModifiers {
    /** Added to {@code baseFuelDurationMultiplier}: how much longer one fuel item burns. */
    public static final ResourceLocation GENERATOR_EFFICIENCY = new ResourceLocation(FHMain.MODID, "generator_efficiency");
    /** Added to 1: heat that a tier two tower sends out for the same fuel, and the most it can send at once. */
    public static final ResourceLocation GENERATOR_HEAT = new ResourceLocation(FHMain.MODID, "generator_heat");
    /** Added to 1: how fast the overdrive gauge falls. */
    public static final ResourceLocation OVERDRIVE_RECOVER = new ResourceLocation(FHMain.MODID, "overdrive_recover");
    /** Added to what every refugee and villager thinks of a member of the team. */
    public static final ResourceLocation VILLAGER_RELATIONSHIP = new ResourceLocation(FHMain.MODID, "villager_relationship");
    /** How many killings of refugees and villagers are no longer held against a member of the team. */
    public static final ResourceLocation VILLAGER_FORGIVENESS = new ResourceLocation(FHMain.MODID, "villager_forgiveness");

    /** The number of the old studies that each key took over; the two share one name. */
    public static final Map<ResourceLocation, ResearchVariant> VARIANTS = Map.of(
            GENERATOR_EFFICIENCY, ResearchVariant.GENERATOR_EFFICIENCY,
            GENERATOR_HEAT, ResearchVariant.GENERATOR_HEAT,
            OVERDRIVE_RECOVER, ResearchVariant.OVERDRIVE_RECOVER,
            VILLAGER_RELATIONSHIP, ResearchVariant.VILLAGER_RELATION,
            VILLAGER_FORGIVENESS, ResearchVariant.VILLAGER_FORGIVENESS);

    private KnowledgeModifiers() {
    }

    /** @return the team's bonus for {@link #GENERATOR_EFFICIENCY}, 0 without any upgrade */
    public static double generatorEfficiency(SpecialDataHolder<?> team) {
        return value(team, GENERATOR_EFFICIENCY);
    }

    /** @return the team's bonus for {@link #GENERATOR_HEAT}, 0 without any upgrade */
    public static double generatorHeat(SpecialDataHolder<?> team) {
        return value(team, GENERATOR_HEAT);
    }

    /** @return the team's bonus for {@link #OVERDRIVE_RECOVER}, 0 without any upgrade */
    public static double overdriveRecover(SpecialDataHolder<?> team) {
        return value(team, OVERDRIVE_RECOVER);
    }

    /** @return the team's bonus for {@link #VILLAGER_RELATIONSHIP}, 0 without any */
    public static double villagerRelationship(SpecialDataHolder<?> team) {
        return value(team, VILLAGER_RELATIONSHIP);
    }

    /** @return the team's amount of {@link #VILLAGER_FORGIVENESS}, 0 without any */
    public static double villagerForgiveness(SpecialDataHolder<?> team) {
        return value(team, VILLAGER_FORGIVENESS);
    }

    /** Whether the key's amount is a share of something, such as 0.1 for ten percent, rather than a plain number. */
    public static boolean percent(ResourceLocation key) {
        return !key.equals(VILLAGER_RELATIONSHIP) && !key.equals(VILLAGER_FORGIVENESS);
    }

    private static double value(SpecialDataHolder<?> team, ResourceLocation key) {
        double legacy = team.getData(FRSpecialDataTypes.RESEARCH_DATA).getVariantDouble(VARIANTS.get(key));
        if (!(team instanceof TeamDataHolder holder)) return legacy;
        KnowledgeProjection knowledge = TechnologyAccessResolver.projectKnowledge(holder);
        return Math.max(legacy, knowledge.modifier(key));
    }
}
