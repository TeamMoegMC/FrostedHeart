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

package com.teammoeg.frostedheart.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.teammoeg.frostedheart.content.climate.render.WorldEntryWait;

import net.minecraft.client.gui.screens.ReceivingLevelScreen;

/**
 * Keeps the loading screen of a world entry open while WorldEntryWait holds it, once the player's chunk is ready.
 * Vanilla's own 30 second limit still closes it.
 */
@Mixin(ReceivingLevelScreen.class)
public abstract class ReceivingLevelScreenMixin {
    @Unique
    private boolean fh$held;
    @Unique
    private long fh$holdStartNanos;

    /**
     * Runs at the second onClose call of tick, the one for a ready chunk, a spectator, or a dead player.
     */
    @Inject(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/ReceivingLevelScreen;onClose()V", ordinal = 1),
            cancellable = true)
    private void fh$waitForSkyAndWeather(CallbackInfo callbackInfo) {
        long now = System.nanoTime();
        if (!fh$held) {
            fh$held = true;
            fh$holdStartNanos = now;
        }
        if (WorldEntryWait.holdsLoadingScreen(now - fh$holdStartNanos)) {
            callbackInfo.cancel();
        }
    }
}
