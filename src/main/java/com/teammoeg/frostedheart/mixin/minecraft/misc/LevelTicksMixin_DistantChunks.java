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

import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.Queue;
import java.util.function.LongPredicate;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.LevelTicks;
import net.minecraft.world.ticks.ScheduledTick;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Rechecks a chunk whose scheduled ticks are due but out of range about once per second instead of every tick.
 * Chunks in range are not delayed. Overdue ticks run at most 25 ticks after their chunk comes into range,
 * or together with the next tick that is scheduled in it.
 */
@Mixin(LevelTicks.class)
public abstract class LevelTicksMixin_DistantChunks<T> {
    @Unique
    private static final int FROSTEDHEART$RECHECK_TICKS = 10;
    @Unique
    private static final int FROSTEDHEART$RECHECK_SPREAD_MASK = 15;

    @Shadow
    @Final
    private LongPredicate tickCheck;
    @Shadow
    @Final
    private Long2ObjectMap<LevelChunkTicks<T>> allContainers;
    @Shadow
    @Final
    private Long2LongMap nextTickForContainer;
    @Shadow
    @Final
    private Queue<LevelChunkTicks<T>> containersToTick;

    @Inject(method = "sortContainersToTick", at = @At("HEAD"), cancellable = true)
    private void frostedheart$deferDistantContainers(long gameTime, CallbackInfo callback) {
        callback.cancel();
        ObjectIterator<Long2LongMap.Entry> iterator = Long2LongMaps.fastIterator(nextTickForContainer);
        while (iterator.hasNext()) {
            Long2LongMap.Entry entry = iterator.next();
            if (entry.getLongValue() > gameTime) {
                continue;
            }
            long position = entry.getLongKey();
            LevelChunkTicks<T> container = allContainers.get(position);
            ScheduledTick<T> first = container == null ? null : container.peek();
            if (first == null) {
                iterator.remove();
            } else if (first.triggerTick() > gameTime) {
                entry.setValue(first.triggerTick());
            } else if (tickCheck.test(position)) {
                iterator.remove();
                containersToTick.add(container);
            } else {
                long spread = HashCommon.mix(position) & FROSTEDHEART$RECHECK_SPREAD_MASK;
                entry.setValue(gameTime + FROSTEDHEART$RECHECK_TICKS + spread);
            }
        }
    }

    /** Vanilla reschedules a chunk only for its first tick, which would hide new ticks behind a deferred one. */
    @Inject(method = "schedule", at = @At("TAIL"))
    private void frostedheart$wakeDeferredContainer(ScheduledTick<T> tick, CallbackInfo callback) {
        long container = ChunkPos.asLong(tick.pos());
        if (nextTickForContainer.containsKey(container) && nextTickForContainer.get(container) > tick.triggerTick()) {
            nextTickForContainer.put(container, tick.triggerTick());
        }
    }
}
