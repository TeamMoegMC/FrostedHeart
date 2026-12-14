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

package com.teammoeg.frostedresearch;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;

public class FRConfig {

    public static class Client {

        Client(ForgeConfigSpec.Builder builder) {

        }

    }

    public static class Common {

        Common(ForgeConfigSpec.Builder builder) {

        }

    }

    public static class Server {
        public final ForgeConfigSpec.ConfigValue<Integer> rangeInsight;
        public final ForgeConfigSpec.IntValue knowledgeArchiveObservations;
        public final ForgeConfigSpec.IntValue knowledgeInboxObservations;

        public final ForgeConfigSpec.DoubleValue knowledgeBehaviorChance, knowledgeBehaviorOptionalBonus;
        public final ForgeConfigSpec.IntValue knowledgePonderEnergyCost;
        public final ForgeConfigSpec.BooleanValue knowledgeDreamEpiphanyWhenStuck;
        public final ForgeConfigSpec.BooleanValue enableKnowledgeInfoLocks;

        Server(ForgeConfigSpec.Builder builder) {
            knowledgeBehaviorChance = builder.defineInRange("knowledgeBehaviorChance", 0.15, 0, 1);
            knowledgeBehaviorOptionalBonus = builder.defineInRange("knowledgeBehaviorOptionalBonus", 0.1, 0, 1);
            knowledgePonderEnergyCost = builder.comment("Player energy spent when pondering at the drawing desk while the team already has an open idea; pondering to deepen an active clue with zero open ideas is free.")
                    .defineInRange("knowledgePonderEnergyCost", 2000, 0, 100000);
            knowledgeDreamEpiphanyWhenStuck = builder.comment("When a team has no open idea, all hints of a fully linkable frontier rule have been revealed, and a member sleeps, the dream directly produces that idea.")
                    .define("knowledgeDreamEpiphanyWhenStuck", true);
            enableKnowledgeInfoLocks = builder.comment("When true, enabled Finding views gate their corresponding informational HUDs and tooltips (weather forecast horizon, crop temperature bands, food nutrition breakdown, infrared scan radius). When false, all players bypass knowledge info locks.")
                    .define("enableKnowledgeInfoLocks", true);
            knowledgeArchiveObservations = builder.comment("Base archived observation records per team, before capacity granted by other systems such as town research institute bookshelves; existing records are retained when the limit drops.").defineInRange("knowledgeArchiveObservations", 128, 0, Integer.MAX_VALUE);
            knowledgeInboxObservations = builder.comment("Base inbox observation records per team, before capacity granted by other systems such as town research institute bookshelves.").defineInRange("knowledgeInboxObservations", 64, 0, Integer.MAX_VALUE);
            rangeInsight = builder.comment("Range Radius for each insight visitable rings")
                    .defineInRange("insightAreaRange", 128, 1, Integer.MAX_VALUE);
        }

    }
    public static void register() {
        //ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, CLIENT_CONFIG);
        //ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, COMMON_CONFIG);
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, SERVER_CONFIG);
    }

    public static final ForgeConfigSpec CLIENT_CONFIG;
    public static final ForgeConfigSpec COMMON_CONFIG;
    public static final ForgeConfigSpec SERVER_CONFIG;
    public static final Client CLIENT;
    public static final Common COMMON;
    public static final Server SERVER;

    static {
        ForgeConfigSpec.Builder CLIENT_BUILDER = new ForgeConfigSpec.Builder();
        CLIENT = new Client(CLIENT_BUILDER);
        CLIENT_CONFIG = CLIENT_BUILDER.build();
        ForgeConfigSpec.Builder COMMON_BUILDER = new ForgeConfigSpec.Builder();
        COMMON = new Common(COMMON_BUILDER);
        COMMON_CONFIG = COMMON_BUILDER.build();
        ForgeConfigSpec.Builder SERVER_BUILDER = new ForgeConfigSpec.Builder();
        SERVER = new Server(SERVER_BUILDER);
        SERVER_CONFIG = SERVER_BUILDER.build();
    }
}
