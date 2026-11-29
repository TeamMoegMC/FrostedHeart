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

package com.teammoeg.frostedheart.mixin.client.stratadrill;

import com.mojang.blaze3d.vertex.PoseStack;
import com.teammoeg.frostedheart.content.handheld.stratadrill.client.StrataDrillViewBob;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Observes vanilla and Oculus hand bob without modifying either render pass. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin_StrataDrillViewBob {
    @Inject(method = "render", at = @At("HEAD"))
    private void fh$clearViewBob(float partialTick, long nanoTime, boolean renderLevel, CallbackInfo callback) {
        StrataDrillViewBob.clear();
    }

    @Inject(method = "bobView", at = @At("HEAD"))
    private void fh$beforeViewBob(PoseStack poses, float partialTick, CallbackInfo callback) {
        StrataDrillViewBob.before(poses);
    }

    @Inject(method = "bobView", at = @At("RETURN"))
    private void fh$afterViewBob(PoseStack poses, float partialTick, CallbackInfo callback) {
        StrataDrillViewBob.after(poses);
    }
}
