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

package com.teammoeg.frostedheart.mixin.oculus;

import com.teammoeg.frostedheart.content.climate.render.weather.ClientWeatherFrame;
import com.teammoeg.frostedheart.content.climate.render.weather.CurtainExtinction;
import net.irisshaders.iris.api.v0.IrisApi;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.shaderpack.loading.ProgramId;
import net.irisshaders.iris.shaderpack.programs.ProgramFallbackResolver;
import net.irisshaders.iris.targets.RenderTargets;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Makes the opaque snow scene available to the pack's lighting, refraction and translucency passes. */
@Mixin(value = IrisRenderingPipeline.class, remap = false)
public abstract class IrisRenderingPipelineAccess {
    @Shadow @Final private RenderTargets renderTargets;
    @Shadow @Final private ProgramFallbackResolver resolver;
    @Shadow private boolean isMainBound;
    @Unique private int fh$terrainColor;

    /** Resolve the opaque terrain output once, including packs that inherit their terrain program. */
    @Inject(method = "<init>", at = @At("RETURN"))
    private void fh$selectSceneColor(CallbackInfo ci) {
        fh$terrainColor = resolver.resolve(ProgramId.TerrainSolid).map(program -> {
            int[] outputs = program.getDirectives().getDrawBuffers();
            return outputs.length > 0 ? outputs[0] : -1;
        }).orElse(0);
    }

    /** Compose before Oculus copies the depth and derives the background sampled by refractive materials. */
    @Inject(method = "beginTranslucents", at = @At(value = "INVOKE",
            target = "Lnet/irisshaders/iris/targets/RenderTargets;copyPreTranslucentDepth()V"))
    private void fh$drawCurtain(CallbackInfo ci) {
        ClientWeatherFrame frame = ClientWeatherFrame.INSTANCE;
        if (!frame.packExtinction() || IrisApi.getInstance().isRenderingShadowPass()) return;
        var scene = fh$terrainColor < 0 ? null : renderTargets.get(fh$terrainColor);
        var target = Minecraft.getInstance().getMainRenderTarget();
        if (scene == null || scene.getWidth() != target.width || scene.getHeight() != target.height) {
            frame.useGeometryExtinction();
            return;
        }
        IrisRenderingPipeline pipeline = (IrisRenderingPipeline)(Object)this;
        int color = pipeline.getFlippedAfterPrepare().contains(fh$terrainColor) ? scene.getAltTexture() : scene.getMainTexture();
        var state = CapturedRenderingState.INSTANCE;
        // Our scratch FBO borrows the pack textures. Oculus masks native shader writes while it thinks the main target is bound.
        boolean wasMainBound = isMainBound;
        isMainBound = false;
        try {
            CurtainExtinction.renderPack(state.getGbufferProjection(), state.getGbufferModelView(), color,
                    renderTargets.getDepthTexture(), scene.getWidth(), scene.getHeight());
        } finally {
            isMainBound = wasMainBound;
        }
    }
}
