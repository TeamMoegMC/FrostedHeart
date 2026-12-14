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

package com.teammoeg.frostedheart.content.climate.render;

import java.util.StringJoiner;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;
import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.climate.render.cloud.CloudRenderer;
import com.teammoeg.frostedheart.content.climate.render.fog.WeatherFogRenderer;
import com.teammoeg.frostedheart.content.climate.render.sky.CalculatedSkyRenderer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Keeps vanilla's loading screen of a world entry open until the calculated sky and the weather renderer are ready, so
 * they do not appear after the screen closed.
 * The world draws behind ReceivingLevelScreen, so the sky build and the weather's background textures progress there.
 * After each frame behind the screen this starts what the weather still needs, compiles the weather shaders at once,
 * and checks readiness with the frame's own partial tick. ReceivingLevelScreenMixin asks holdsLoadingScreen when
 * vanilla would close the screen, and the screen closes anyway MAXIMUM_HOLD_NANOS after that.
 * Render thread only.
 */
@OnlyIn(Dist.CLIENT)
@Mod.EventBusSubscriber(modid = FHMain.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class WorldEntryWait {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final long MAXIMUM_HOLD_NANOS = 10_000_000_000L;
    private static final double NANOSECONDS_PER_MILLISECOND = 1.0e6;

    /**
     * The level whose sky and weather the last frame behind the loading screen found ready, or null.
     */
    @Nullable
    private static ClientLevel readyLevel;
    private static String pending = "";
    private static boolean failed;

    private WorldEntryWait() {
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        readyLevel = null;
        if (failed || level == null || !(minecraft.screen instanceof ReceivingLevelScreen)) {
            pending = "";
            return;
        }
        try {
            WeatherFogRenderer.prepareWorldEntry(level);
            CloudRenderer.prepareWorldEntry(level);
            StringJoiner waiting = new StringJoiner(", ");
            boolean weatherReady = WeatherFogRenderer.isReadyForWorldEntry(level, waiting);
            boolean cloudsReady = CloudRenderer.isReadyForWorldEntry(level, waiting);
            boolean skyReady = !CalculatedSkyRenderer.isAllowed(level)
                    || CalculatedSkyRenderer.isSettled(level, event.renderTickTime);
            if (!skyReady) {
                waiting.add("calculated sky");
            }
            pending = waiting.toString();
            if (skyReady && weatherReady && cloudsReady) {
                readyLevel = level;
            }
        } catch (RuntimeException exception) {
            failed = true;
            LOGGER.error("Preparing the sky and weather behind the loading screen failed, so loading screens close "
                    + "without waiting for them.", exception);
        }
    }

    /**
     * Whether the loading screen stays open where vanilla would close it, after it has been held for heldNanos. Logs
     * how long a hold lasted when it ends.
     */
    public static boolean holdsLoadingScreen(long heldNanos) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        LocalPlayer player = minecraft.player;
        if (failed || level == null || player == null || !player.isAlive()) {
            return false;
        }
        if (readyLevel == level) {
            if (heldNanos > 0) {
                LOGGER.info("The loading screen waited {} ms for the calculated sky and weather.",
                        Math.round(heldNanos / NANOSECONDS_PER_MILLISECOND));
            }
            return false;
        }
        if (heldNanos >= MAXIMUM_HOLD_NANOS) {
            LOGGER.warn("The loading screen closed after waiting {} ms for {}.",
                    Math.round(heldNanos / NANOSECONDS_PER_MILLISECOND),
                    pending.isEmpty() ? "a frame of the level" : pending);
            return false;
        }
        return true;
    }
}
