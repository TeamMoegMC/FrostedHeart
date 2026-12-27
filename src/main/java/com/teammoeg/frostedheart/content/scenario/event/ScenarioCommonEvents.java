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

package com.teammoeg.frostedheart.content.scenario.event;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.bootstrap.common.FHCapabilities;
import com.teammoeg.frostedheart.bootstrap.common.FHGameRules;
import com.teammoeg.frostedheart.content.scenario.FHScenario;
import com.teammoeg.frostedheart.content.scenario.objectives.ObjectiveManager;
import com.teammoeg.frostedheart.content.scenario.objectives.ObjectiveRegistry;
import com.teammoeg.frostedheart.content.scenario.runner.ScenarioConductor;
import com.teammoeg.frostedheart.infrastructure.config.FHConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = FHMain.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class ScenarioCommonEvents {
    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            var runner = FHScenario.getNullable(player);
            if (runner != null) runner.objectives.leaveTeamPlayback(player);
        }
    }

    /** Evaluate shared triggers and ballots once after all online players have advanced their scripts. */
    @SubscribeEvent
    public static void tickTeams(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && ObjectiveRegistry.hasTeams() && FHConfig.SERVER.MISC.enableScenario.get())
            ObjectiveManager.tickTeams(event.getServer().getPlayerList().getPlayers());
    }

    @SubscribeEvent
    public static void attachToPlayer(AttachCapabilitiesEvent<Entity> event) {
        if (event.getObject() instanceof ServerPlayer) {//server-side only capabilities
            ServerPlayer player = (ServerPlayer) event.getObject();
            if (!(player instanceof FakePlayer)) {
                event.addCapability(new ResourceLocation(FHMain.MODID, "scenario"       ), FHCapabilities.SCENARIO.provider());
            }
        }
    }

    @SubscribeEvent
    public static void tickPlayer(TickEvent.PlayerTickEvent event) {
        if (FHConfig.SERVER.MISC.enableScenario.get() && event.side == LogicalSide.SERVER && event.phase == TickEvent.Phase.END && event.player instanceof ServerPlayer player) {
            // Scenario runner
            ScenarioConductor runner= FHScenario.getNullable(player);
            if (runner != null)
                runner.tick(player);
        }
    }

    /**
     * 新建创造模式世界时关闭剧情自动开始，进测试世界就不用每次跳过序章。
     * <p>
     * Turns off scenario auto-start when a world is created in creative mode, so test worlds don't open the prologue.
     */
    @SubscribeEvent(receiveCanceled = true)
    public static void disableAutoStartInCreativeWorlds(LevelEvent.CreateSpawnPosition event) {
        // Only fires while a brand-new world is set up; receiveCanceled so a mod that places spawn itself can't skip it.
        ServerLevelData world = event.getSettings();
        if (world.getGameType() == GameType.CREATIVE)
            world.getGameRules().getRule(FHGameRules.SCENARIO_AUTO_START).set(false, event.getLevel().getServer());
    }
}
