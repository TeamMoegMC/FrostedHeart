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

import com.teammoeg.frostedheart.content.climate.sound.StormOpenAlOutput;
import net.minecraft.client.Options;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundEngineExecutor;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hooks Minecraft's SoundEngine lifecycle so StormOpenAlOutput creates and destroys its OpenAL sources
 * cleanly across startup, F3+T reloads, audio device changes, pause/resume, stopAll, and slider changes.
 */
@Mixin(SoundEngine.class)
public abstract class SoundEngineMixin_WeatherSound {
    @Shadow
    private boolean loaded;

    @Shadow
    @Final
    private SoundEngineExecutor executor;

    @Shadow
    @Final
    private Options options;

    @Inject(method = "loadLibrary", at = @At("TAIL"))
    private void fh$onLoadLibraryTail(CallbackInfo ci) {
        if (this.loaded) {
            StormOpenAlOutput.INSTANCE.onSoundEngineLoaded((SoundEngine) (Object) this, this.executor, this.options);
        }
    }

    @Inject(method = "destroy", at = @At("HEAD"))
    private void fh$onDestroyHead(CallbackInfo ci) {
        if (this.loaded) {
            StormOpenAlOutput.INSTANCE.onSoundEngineDestroying();
        }
    }

    @Inject(method = "destroy", at = @At("TAIL"))
    private void fh$onDestroyTail(CallbackInfo ci) {
        StormOpenAlOutput.INSTANCE.onSoundEngineDestroyed();
    }

    @Inject(method = "stopAll", at = @At("TAIL"))
    private void fh$onStopAllTail(CallbackInfo ci) {
        StormOpenAlOutput.INSTANCE.onSoundEngineStopAll();
    }

    @Inject(method = "pause", at = @At("TAIL"))
    private void fh$onPauseTail(CallbackInfo ci) {
        if (this.loaded) {
            StormOpenAlOutput.INSTANCE.onPausedChanged(true);
        }
    }

    @Inject(method = "resume", at = @At("TAIL"))
    private void fh$onResumeTail(CallbackInfo ci) {
        if (this.loaded) {
            StormOpenAlOutput.INSTANCE.onPausedChanged(false);
        }
    }

    @Inject(method = "updateCategoryVolume", at = @At("TAIL"))
    private void fh$onUpdateCategoryVolumeTail(SoundSource category, float volume, CallbackInfo ci) {
        if (this.loaded) {
            StormOpenAlOutput.INSTANCE.onCategoryVolumeChanged(category, volume);
        }
    }
}
