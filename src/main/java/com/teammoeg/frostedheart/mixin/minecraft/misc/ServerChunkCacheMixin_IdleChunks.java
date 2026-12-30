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

package com.teammoeg.frostedheart.mixin.minecraft.misc;

import com.teammoeg.frostedheart.util.mixin.PendingBroadcastHolder;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.DistanceManager;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Leaves loaded chunks that have nothing to do out of the chunk tick.
 * A chunk far from all players is only ticked when a ticket forces it, and otherwise only sends pending changes.
 */
@Mixin(ServerChunkCache.class)
public abstract class ServerChunkCacheMixin_IdleChunks {
    @Shadow
    @Final
    private DistanceManager distanceManager;

    @Redirect(method = "tickChunks", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ChunkHolder;getTickingChunk()Lnet/minecraft/world/level/chunk/LevelChunk;"))
    private LevelChunk frostedheart$skipIdleChunk(ChunkHolder holder) {
        return frostedheart$isIdle(holder) ? null : holder.getTickingChunk();
    }

    @Unique
    private boolean frostedheart$isIdle(ChunkHolder holder) {
        if (((PendingBroadcastHolder) holder).frostedheart$hasPendingBroadcast()) {
            return false;
        }
        long position = holder.getPos().toLong();
        return !distanceManager.hasPlayersNearby(position) && !distanceManager.shouldForceTicks(position);
    }
}
