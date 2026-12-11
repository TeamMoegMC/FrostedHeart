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

package com.teammoeg.frostedheart.content.climate.snowyleaves.texture;

import com.teammoeg.frostedheart.content.climate.snowyleaves.SnowyLeaves;
import net.minecraft.resources.ResourceLocation;

/**
 * Deterministic atlas sprite identifiers for generated opaque base and snowy leaf overlay textures.
 */
public final class SnowyLeafSpriteIds {
    public static final String NAMESPACE = "frostedheart";
    public static final String PATH_PREFIX = "snowy_leaves";
    public static final int GENERATED_SPRITES_PER_TEXTURE =
            1
                    + (SnowyLeaves.MAX_TIER * SnowyLeafOrientation.values().length)
                    + SnowyLeaves.MAX_TIER
                    + (SnowyLeaves.MAX_TIER * 2);

    private SnowyLeafSpriteIds() {
    }

    /**
     * Builds the atlas sprite ID for the Fast-mode opaque base derived from a source leaf sprite.
     */
    public static ResourceLocation opaqueBase(ResourceLocation sourceSprite) {
        return new ResourceLocation(
                NAMESPACE,
                PATH_PREFIX + "/" + sourceSprite.getNamespace() + "/" + sourceSprite.getPath() + "/opaque"
        );
    }

    /**
     * Builds the atlas sprite ID for a Fancy-mode frosted base sprite used by untinted pre-colored leaves.
     */
    public static ResourceLocation frostedBase(ResourceLocation sourceSprite, int tier) {
        int clampedTier = Math.max(1, Math.min(SnowyLeaves.MAX_TIER, tier));
        return new ResourceLocation(
                NAMESPACE,
                PATH_PREFIX
                        + "/"
                        + sourceSprite.getNamespace()
                        + "/"
                        + sourceSprite.getPath()
                        + "/t"
                        + clampedTier
                        + "_frosted"
        );
    }

    /**
     * Builds the atlas sprite ID for a Fast-mode opaque frosted base sprite used by untinted pre-colored leaves.
     */
    public static ResourceLocation frostedOpaqueBase(ResourceLocation sourceSprite, int tier) {
        int clampedTier = Math.max(1, Math.min(SnowyLeaves.MAX_TIER, tier));
        return new ResourceLocation(
                NAMESPACE,
                PATH_PREFIX
                        + "/"
                        + sourceSprite.getNamespace()
                        + "/"
                        + sourceSprite.getPath()
                        + "/t"
                        + clampedTier
                        + "_frosted_opaque"
        );
    }

    /**
     * Builds the atlas sprite ID for a snow overlay sprite at the given tier and face orientation.
     */
    public static ResourceLocation snowOverlay(
            ResourceLocation sourceSprite,
            int tier,
            SnowyLeafOrientation orientation
    ) {
        int clampedTier = Math.max(1, Math.min(SnowyLeaves.MAX_TIER, tier));
        return new ResourceLocation(
                NAMESPACE,
                PATH_PREFIX
                        + "/"
                        + sourceSprite.getNamespace()
                        + "/"
                        + sourceSprite.getPath()
                        + "/t"
                        + clampedTier
                        + "_"
                        + orientation.serializedName()
        );
    }

    /**
     * Builds the atlas sprite ID for a SIDE snow overlay with the hanging snow drape under a snow layer.
     */
    public static ResourceLocation drapedSideOverlay(ResourceLocation sourceSprite, int tier) {
        int clampedTier = Math.max(1, Math.min(SnowyLeaves.MAX_TIER, tier));
        return new ResourceLocation(
                NAMESPACE,
                PATH_PREFIX
                        + "/"
                        + sourceSprite.getNamespace()
                        + "/"
                        + sourceSprite.getPath()
                        + "/t"
                        + clampedTier
                        + "_side_draped"
        );
    }

    /**
     * Checks whether an atlas sprite ID belongs to the procedural snowy leaf namespace.
     */
    public static boolean isGeneratedSprite(ResourceLocation spriteId) {
        return NAMESPACE.equals(spriteId.getNamespace())
                && spriteId.getPath().startsWith(PATH_PREFIX + "/");
    }
}
