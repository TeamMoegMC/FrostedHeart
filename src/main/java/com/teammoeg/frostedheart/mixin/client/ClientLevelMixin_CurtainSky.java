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

import com.teammoeg.frostedheart.content.climate.ClientClimateData;
import com.teammoeg.frostedheart.content.climate.render.weather.ClientWeatherFrame;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.WritableLevelData;
import org.spongepowered.asm.mixin.Mixin;
import java.util.function.Supplier;

/** During world drawing the sky sees global weather. The local optical band supplies continuous dimming. */
@Mixin(ClientLevel.class)
abstract class ClientLevelMixin_CurtainSky extends Level {
    protected ClientLevelMixin_CurtainSky(WritableLevelData data, ResourceKey<Level> dimension, RegistryAccess registry,
                                         Holder<DimensionType> type, Supplier<ProfilerFiller> profiler,
                                         boolean client, boolean debug, long seed, int neighbourUpdates) {
        super(data, dimension, registry, type, profiler, client, debug, seed, neighbourUpdates);
    }

    @Override public float getRainLevel(float partialTick) {
        if (!ClientWeatherFrame.INSTANCE.drawsSpatialSky()) return super.getRainLevel(partialTick);
        var global = ClientClimateData.globalClimate;
        return global != null && global.isSnowyOrBlizzard() ? 0.8F : 0.0F;
    }

    @Override public float getThunderLevel(float partialTick) {
        if (!ClientWeatherFrame.INSTANCE.drawsSpatialSky()) return super.getThunderLevel(partialTick);
        var global = ClientClimateData.globalClimate;
        return global != null && global.isBlizzard() ? 0.64F : 0.0F;
    }
}
