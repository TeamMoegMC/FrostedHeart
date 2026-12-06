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

/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedresearch.knowledge.experiment;

import com.teammoeg.chorda.client.cui.menu.CUISlot;
import com.teammoeg.chorda.client.cui.menu.CUISlotItemHandler;
import com.teammoeg.chorda.menu.CBlockEntityMenu;
import com.teammoeg.frostedresearch.FRContents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * 实验台菜单：没有格子，材料和产物都在实验桌上。菜单仍用来确认界面开着，以便实时检查和验证界面里的操作。
 * Experiment table menu: no slots, as materials and products stand on experiment benches. The menu still tells the
 * table its screen is open, for the live checks and for checking the screen's actions.
 */
public class ExperimentTableMenu extends CBlockEntityMenu<ExperimentTableBlockEntity> {
    public static final int TAKE_OVER = 101;
    public static final int RETURN = 102;
    private final Player viewer;
    private final net.minecraft.world.inventory.DataSlot commissionMode = net.minecraft.world.inventory.DataSlot.standalone();

    public ExperimentTableMenu(int id, Inventory inventory, ExperimentTableBlockEntity table) {
        super(FRContents.MenuTypes.EXPERIMENT_TABLE.get(), table, id, inventory.player, 0);
        viewer = inventory.player;
        addDataSlot(commissionMode);
    }

    public int commissionMode() { return commissionMode.get(); }

    @Override public void broadcastChanges() {
        if (viewer instanceof ServerPlayer server) {
            var workshop = com.teammoeg.frostedheart.content.town.ExperimentWorkshop.of(
                    com.teammoeg.chorda.dataholders.team.CTeamDataManager.get(server));
            commissionMode.set(workshop == null ? 0 : workshop.modeAt(server.serverLevel(), getBlock().getBlockPos()));
        }
        super.broadcastChanges();
    }

    @Override public boolean clickMenuButton(Player player, int button) {
        if ((button != TAKE_OVER && button != RETURN) || !(player instanceof ServerPlayer server) || !stillValid(player)) return false;
        var workshop = com.teammoeg.frostedheart.content.town.ExperimentWorkshop.of(com.teammoeg.chorda.dataholders.team.CTeamDataManager.get(server));
        if (workshop == null || !workshop.matchesTable(server.serverLevel(), getBlock().getBlockPos())) return false;
        workshop.action(server, button == TAKE_OVER ? 1 : 2);
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    /**
     * The screen closes once the player walks away from the table.
     */
    @Override
    public boolean stillValid(Player player) {
        return super.stillValid(player) && player.distanceToSqr(Vec3.atCenterOf(getBlock().getBlockPos())) <= 64;
    }

    /**
     * Closing the screen ends its live checks; a site preview started from it keeps running.
     */
    @Override
    public void removed(Player player) {
        super.removed(player);
        if (player instanceof ServerPlayer server && getBlock() != null) getBlock().unwatch(server, false);
    }
}
