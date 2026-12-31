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
package com.teammoeg.frostedresearch.knowledge;

import com.teammoeg.chorda.events.TeamCreatedEvent;
import com.teammoeg.chorda.events.TeamLoadedEvent;
import com.teammoeg.frostedresearch.FRMain;
import com.teammoeg.frostedresearch.api.TeamResearchService;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.WorldClimate;
import com.teammoeg.frostedheart.content.climate.gamedata.climate.WorldClockSource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.SleepFinishedTimeEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.common.Mod;

/**
 * 队伍初始化及符合条件的睡眠联想。 / Lifecycle wiring and successful-sleep association.
 */
@Mod.EventBusSubscriber(modid = FRMain.MODID)
public final class KnowledgeRuntime {
    private KnowledgeRuntime() {
    }

    public static long day(ServerPlayer player) {
        return WorldClimate.getSec(player.server.overworld()) / WorldClockSource.secondsPerDay;
    }

    @SubscribeEvent
    public static void created(TeamCreatedEvent event) {
        KnowledgeService.forTeam(event.getTeamData(), 0).initialize();
    }

    @SubscribeEvent
    public static void loaded(TeamLoadedEvent event) {
        KnowledgeService.forTeam(event.getTeamData(), 0).initialize();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        // Architectury/FTB Teams establishes a new player's team earlier in this event.
        if (event.getEntity() instanceof ServerPlayer player) {
            KnowledgeInfoLocks.clearIfUnauthorized(player);
            KnowledgeEditMode.clearIfUnauthorized(player);
            var team = com.teammoeg.frostedresearch.api.KnowledgeDataAPI.getData(player).team();
            KnowledgeService.forPlayer(player).initialize();
            if (LegacyResearchBridge.handOverGifts(team, player))
                player.sendSystemMessage(Component.translatable("knowledge.frostedresearch.old_gifts"));
            TeamResearchService.send(player, team);
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        // Started experiments and site preparations keep time first, so a state they change goes out with this tick's
        // snapshots.
        var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        if (server != null) {
            com.teammoeg.frostedresearch.knowledge.experiment.FieldExperiments.tick(server);
            com.teammoeg.frostedresearch.knowledge.experiment.ExperimentRunClock.tick(server);
            com.teammoeg.frostedresearch.knowledge.experiment.ExperimentPreparations.tick(server);
        }
        TeamResearchService.flush();
    }

    @SubscribeEvent
    public static void slept(SleepFinishedTimeEvent event) {
        if (!(event.getLevel() instanceof net.minecraft.server.level.ServerLevel level)) return;
        for (ServerPlayer player : level.players())
            if (player.isSleeping() && player.getSleepTimer() >= 100) {
                var service = KnowledgeService.forPlayer(player);
                var result = service.dreamDetailed(player.getUUID(), day(player));
                if (result.succeeded()) {
                    Component msg = switch (result.outcome()) {
                        case EPIPHANY -> Component.translatable("knowledge.frostedresearch.dream_epiphany",
                                Component.translatableWithFallback(service.describe(result.idea()).title(), service.describe(result.idea()).title()));
                        case HINT_DEEPENED -> Component.translatable("knowledge.frostedresearch.dream_hint_deepened",
                                result.hintMessage());
                        case HINT_NEW -> Component.translatable("knowledge.frostedresearch.dream_hint_new",
                                result.hintMessage());
                        default -> Component.translatable("knowledge.frostedresearch.dream_hint");
                    };
                    player.sendSystemMessage(msg);
                }
            }
    }

    @SubscribeEvent
    public static void datapackSync(net.minecraftforge.event.OnDatapackSyncEvent event) {
        // The player-targeted form fires before PlayerLoggedInEvent, while a first-time
        // player's FTB team does not exist yet. Login sends knowledge after team setup.
        if (event.getPlayer() != null) return;
        LegacyResearchBridge.refreshDefinitions();
        TemporaryResearchRecipes.refresh();
        com.teammoeg.frostedresearch.knowledge.furnace.RefractoryObservationIndex.refresh(net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer());
        // A reload targets already logged-in players, with the final tags installed. The marks below become one
        // snapshot per team at the end of the tick.
        java.util.Set<java.util.UUID> sent = new java.util.HashSet<>();
        for (ServerPlayer player : event.getPlayerList().getPlayers()) {
            var closure = com.teammoeg.frostedresearch.api.KnowledgeDataAPI.getData(player);
            if (sent.add(closure.team().getId())) {
                KnowledgeService.forPlayer(player).initialize();
                TeamResearchService.sync(closure.team());
            }
        }
    }

    @SubscribeEvent
    public static void started(net.minecraftforge.event.server.ServerStartedEvent event) {
        LegacyResearchBridge.refreshDefinitions();
        TemporaryResearchRecipes.refresh();
        com.teammoeg.frostedresearch.knowledge.furnace.RefractoryObservationIndex.refresh(net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer());
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        LegacyResearchBridge.clear();
        TemporaryResearchRecipes.clear();
        com.teammoeg.frostedresearch.knowledge.furnace.RefractoryObservationIndex.clear();
        KnowledgeDiscussion.clear();
        KnowledgeLinkSessions.clear();
        TeamResearchService.clear();
    }
}
