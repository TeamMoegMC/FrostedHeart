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

package com.teammoeg.frostedheart.mixin.minecraft.climate;

import com.teammoeg.frostedheart.content.climate.ClimateTickCache;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Stores the cached climate tick flags of a block state. */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateBaseMixin_ClimateTick implements ClimateTickCache {
    @Unique
    private int frostedheart$climateTickFlags;

    @Override
    public int frostedheart$getClimateTickFlags() {
        return frostedheart$climateTickFlags;
    }

    @Override
    public void frostedheart$setClimateTickFlags(int packedFlags) {
        frostedheart$climateTickFlags = packedFlags;
    }
}
