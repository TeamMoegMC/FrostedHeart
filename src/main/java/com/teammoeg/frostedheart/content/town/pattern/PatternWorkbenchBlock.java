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

package com.teammoeg.frostedheart.content.town.pattern;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public class PatternWorkbenchBlock extends Block implements EntityBlock {
    public PatternWorkbenchBlock() { super(Properties.copy(Blocks.CRAFTING_TABLE)); }
    @Override public PatternWorkbenchBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PatternWorkbenchBlockEntity(pos, state);
    }

    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!state.is(next.getBlock()) && !level.isClientSide && level.getBlockEntity(pos) instanceof PatternWorkbenchBlockEntity bench)
            Containers.dropContents(level, pos, bench.patterns);
        super.onRemove(state, level, pos, next, moving);
    }

    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        // Workbenches placed before persistent storage was introduced have no saved entity.
        if (!level.isClientSide && level.getBlockEntity(pos) == null)
            level.setBlockEntity(newBlockEntity(pos, state));
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof PatternWorkbenchBlockEntity bench) server.openMenu(new SimpleMenuProvider(
            (id, inv, owner) -> new PatternWorkbenchMenu(id, inv, ContainerLevelAccess.create(level, pos), bench),
            Component.translatable("block.frostedheart.pattern_workbench")));
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
