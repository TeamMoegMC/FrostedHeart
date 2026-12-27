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

import com.teammoeg.frostedheart.content.climate.snowyleaves.client.SnowyLeafSpriteSource;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.texture.atlas.SpriteResourceLoader;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Appends {@link SnowyLeafSpriteSource} to the blocks atlas sprite source list when the atlas loads.
 */
@Mixin(SpriteResourceLoader.class)
public abstract class SpriteResourceLoaderMixin_SnowyLeaves {
    @Shadow
    @Final
    @Mutable
    private List<SpriteSource> sources;

    @Inject(method = "load", at = @At("RETURN"))
    private static void fh$onLoadReturn(
            ResourceManager resourceManager,
            ResourceLocation location,
            CallbackInfoReturnable<SpriteResourceLoader> cir
    ) {
        if (!SnowyLeafSpriteSource.BLOCKS_ATLAS_INFO.equals(location)) {
            return;
        }
        SpriteResourceLoader loader = cir.getReturnValue();
        if (loader != null) {
            ((SpriteResourceLoaderMixin_SnowyLeaves) (Object) loader).fh$appendSnowyLeafSpriteSource();
        }
    }

    @Unique
    private void fh$appendSnowyLeafSpriteSource() {
        if (this.sources instanceof ArrayList) {
            this.sources.add(SnowyLeafSpriteSource.INSTANCE);
        } else {
            List<SpriteSource> mutableSources = new ArrayList<>(this.sources);
            mutableSources.add(SnowyLeafSpriteSource.INSTANCE);
            this.sources = mutableSources;
        }
    }
}
