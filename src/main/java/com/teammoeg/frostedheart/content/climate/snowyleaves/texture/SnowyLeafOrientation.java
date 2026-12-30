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

import net.minecraft.core.Direction;

/**
 * Face orientation classes for procedural snowy leaf overlay sprites.
 */
public enum SnowyLeafOrientation {
    TOP("top", 0.26F, 0.54F, 0.80F),
    SIDE("side", 0.26F, 0.54F, 0.80F),
    BOTTOM("bottom", 0.06F, 0.16F, 0.30F);

    private final String serializedName;
    private final float tier1Coverage;
    private final float tier2Coverage;
    private final float tier3Coverage;

    SnowyLeafOrientation(String serializedName, float tier1Coverage, float tier2Coverage, float tier3Coverage) {
        this.serializedName = serializedName;
        this.tier1Coverage = tier1Coverage;
        this.tier2Coverage = tier2Coverage;
        this.tier3Coverage = tier3Coverage;
    }

    /**
     * Returns the lowercase token used in generated sprite IDs and noise seeds.
     */
    public String serializedName() {
        return this.serializedName;
    }

    /**
     * Returns the target fraction of opaque leaf texels covered by snow for the given tier.
     */
    public float targetCoverage(int tier) {
        if (tier <= 0) {
            return 0.0F;
        }
        if (tier == 1) {
            return this.tier1Coverage;
        }
        if (tier == 2) {
            return this.tier2Coverage;
        }
        return this.tier3Coverage;
    }

    /**
     * Maps a quad facing direction to its snow overlay orientation class.
     */
    public static SnowyLeafOrientation fromDirection(Direction direction) {
        if (direction == Direction.UP) {
            return TOP;
        }
        if (direction == Direction.DOWN) {
            return BOTTOM;
        }
        return SIDE;
    }
}
