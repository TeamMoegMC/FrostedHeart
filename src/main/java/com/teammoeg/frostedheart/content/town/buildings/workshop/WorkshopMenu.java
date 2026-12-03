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

package com.teammoeg.frostedheart.content.town.buildings.workshop;

import com.teammoeg.chorda.client.cui.menu.CUISlotItemHandler;
import com.teammoeg.chorda.menu.CBlockEntityMenu;
import com.teammoeg.chorda.menu.CCustomMenuSlot.CDataSlot;
import com.teammoeg.frostedheart.bootstrap.common.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.*;

/** Shared workshop inventory and selected-pattern configuration, synchronized by Chorda data slots. */
public class WorkshopMenu extends CBlockEntityMenu<AbstractWorkshopBlockEntity<?>> {
    private final Player owner;
    private final CDataSlot<CompoundTag> configuration;
    private int selected;
    public WorkshopMenu(int id, Inventory inventory, AbstractWorkshopBlockEntity<?> block) {
        super(FHMenuTypes.WORKSHOP.get(), block, id, inventory.player, block.workshop().patterns().getSlots());
        owner = inventory.player;
        for (int i = 0; i < block.workshop().patterns().getSlots(); i++)
            addSlot(new CUISlotItemHandler(block.workshop().patterns(), i, 8 + i * 18, 20));
        configuration = FHMenuSlots.WORKSHOP_CONFIGURATION_SLOT.create(this);
        if (!owner.level().isClientSide) configuration.bind(() -> {
            CompoundTag state = new CompoundTag(); state.putInt("Selected", selected);
            WorkshopRecipe recipe = block.workshop().recipe(selected);
            if (recipe != null) state.put("Recipe", recipe.save());
            return state;
        });
        addPlayerInventory(inventory, 8, 140, 198);
    }
    public int patternSlots() { return getBlock().workshop().patterns().getSlots(); }
    public CompoundTag state() { return configuration.getValue(); }
    public int selected() { return state().getInt("Selected"); }
    public void select(int slot) { sendMessage(0, slot); }
    public void setLimit(boolean output, int index, int value) { sendMessage((output ? 10 : 1) + index, value); }
    @Override public void receiveMessage(short command, int value) {
        if (!stillValid(owner)) return;
        if (command == 0) {
            if (value >= 0 && value < patternSlots()) selected = value;
        } else if (value >= -1) {
            if (command >= 1 && command <= 9) blockEntity.workshop().configure(selected, false, command - 1, value);
            else if (command >= 10) blockEntity.workshop().configure(selected, true, command - 10, value);
        }
    }
    @Override public boolean stillValid(Player player) {
        return player == owner && !blockEntity.isRemoved() && player.level() == blockEntity.getLevel()
            && (isOpenedByMayorsSeal() || player.distanceToSqr(blockEntity.getBlockPos().getCenter()) <= 64);
    }
}
