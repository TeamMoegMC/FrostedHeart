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

package com.teammoeg.frostedheart.item.townmanager;

import com.teammoeg.frostedheart.FHNetwork;
import com.teammoeg.frostedheart.content.town.network.TownManagerOpenPacket;
import com.teammoeg.frostedheart.item.FHBaseItem;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;

public class TownManagerItem extends FHBaseItem {
    public TownManagerItem(Properties properties) {
        super(properties);
    }

    /** Opens the loaded building whose scanned room contains the player's feet, or returns false. */
    private boolean openCurrentRoom(Level level, ServerPlayer player) {
        var feet = player.blockPosition();
        var cell = new com.teammoeg.frostedheart.content.town.block.blockscanner.RoomPathfinder.OccupiedCell(feet, 1);
        for (var entry : com.teammoeg.frostedheart.content.town.TeamTown.from(player).getTownBuildings().entrySet()) {
            var pos = entry.getKey();
            if (!level.hasChunkAt(pos)) continue;
            if (!(level.getBlockEntity(pos) instanceof com.teammoeg.frostedheart.content.town.block.AbstractTownBuildingBlockEntity buildingEntity)) continue;
            if (buildingEntity.getBuilding().orElse(null) != entry.getValue()) continue;
            var geometry = entry.getValue().getOccupiedVolume();
            if (geometry.getOccupiedCells().stream().noneMatch(room -> room.isOverlap(cell))) continue;
            if (buildingEntity instanceof net.minecraft.world.MenuProvider provider) {
                buildingEntity.refresh_safe(entry.getValue());
                var sealProvider = new net.minecraft.world.SimpleMenuProvider((id, inventory, menuPlayer) -> {
                    var menu = provider.createMenu(id, inventory, menuPlayer);
                    if (menu instanceof com.teammoeg.chorda.menu.CBlockEntityMenu<?> blockMenu) {
                        blockMenu.setOpenedByMayorsSeal();
                    }
                    return menu;
                }, provider.getDisplayName());
                net.minecraftforge.network.NetworkHooks.openScreen(player, sealProvider, pos);
                return true;
            }
        }
        return false;
    }

    @Override
    public @NotNull InteractionResultHolder<ItemStack> use(Level level, Player player, @NotNull InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);

        if (player instanceof ServerPlayer serverPlayer) {
            // Sneaking reaches the overview from inside a room.
            boolean overview = player.isSecondaryUseActive() || !openCurrentRoom(level, serverPlayer);
            // The standalone CUI shares the same baseline as building menus.
            com.teammoeg.frostedheart.content.town.TownSync.ensureCurrent(serverPlayer);
            if (overview) FHNetwork.INSTANCE.sendPlayer(serverPlayer, new TownManagerOpenPacket());
        }

        return InteractionResultHolder.success(stack);
    }
}
