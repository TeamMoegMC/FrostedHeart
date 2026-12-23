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
import java.util.BitSet;
import net.minecraft.server.level.ChunkHolder;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Exposes the condition under which {@link ChunkHolder#broadcastChanges} does any work. */
@Mixin(ChunkHolder.class)
public abstract class ChunkHolderMixin_PendingBroadcast implements PendingBroadcastHolder {
    @Shadow
    private boolean hasChangedSections;
    @Shadow
    @Final
    private BitSet blockChangedLightSectionFilter;
    @Shadow
    @Final
    private BitSet skyChangedLightSectionFilter;

    @Override
    public boolean frostedheart$hasPendingBroadcast() {
        return hasChangedSections || !skyChangedLightSectionFilter.isEmpty() || !blockChangedLightSectionFilter.isEmpty();
    }
}
