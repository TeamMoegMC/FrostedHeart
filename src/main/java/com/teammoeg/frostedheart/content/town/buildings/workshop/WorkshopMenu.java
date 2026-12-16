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
import com.teammoeg.chorda.network.CMessage;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;
import net.minecraft.world.entity.player.*;

/** Shared workshop inventory and selected-pattern configuration, synchronized by Chorda data slots. */
public class WorkshopMenu extends CBlockEntityMenu<AbstractWorkshopBlockEntity<?>> {
    private final Player owner;
    // Align the two nine-slot rows with the left margin of the board.
    static final int SLOT_X = 47;
    private final CDataSlot<CompoundTag> configuration;
    private int selected;
    private long nextSample;
    private CompoundTag overview;
    public WorkshopMenu(int id, Inventory inventory, AbstractWorkshopBlockEntity<?> block) {
        super(FHMenuTypes.WORKSHOP.get(), block, id, inventory.player, block.workshop().patterns().getSlots());
        owner = inventory.player;
        for (int i = 0; i < block.workshop().patterns().getSlots(); i++)
            addSlot(new CUISlotItemHandler(block.workshop().patterns(), i, SLOT_X + i * 18, 39));
        configuration = FHMenuSlots.WORKSHOP_CONFIGURATION_SLOT.create(this);
        if (!owner.level().isClientSide) configuration.bind(() -> {
            long now = owner.level().getGameTime();
            if (overview == null || now >= nextSample) {
                overview = new CompoundTag();
                block.overview(overview);
                overview.putFloat("Temperature", com.teammoeg.frostedheart.content.climate.WorldTemperature
                        .getTempAtBlock(owner.level(), block.getBlockPos()));
                nextSample = now + 20;
            }
            CompoundTag state = overview.copy();
            state.putInt("Selected", selected);
            for (int slot = 0; slot < patternSlots(); slot++) {
                var installed = block.workshop().recipe(slot);
                if (installed != null) state.putString("State" + slot, installed.state().name());
            }
            WorkshopRecipe recipe = block.workshop().recipe(selected);
            if (recipe != null) {
                state.put("Recipe", recipe.save());
                state.putLong("Revision", recipe.revision());
            }
            return state;
        });
        addPlayerInventory(inventory, SLOT_X, 147, 205);
    }
    public int patternSlots() { return getBlock().workshop().patterns().getSlots(); }
    public CompoundTag state() { return configuration.getValue(); }
    public int selected() { return state().getInt("Selected"); }
    public void select(int slot) { sendMessage(0, slot); }
    @Override public void receiveMessage(short command, int value) {
        if (stillValid(owner) && command == 0 && value >= 0 && value < patternSlots()) selected = value;
    }

    /** A single submission is bound to the open menu, slot and exact installation revision. */
    public record Apply(int menuId, int slot, long revision, int[] inputs, int[] outputs, boolean enabled) implements CMessage {
        public Apply(FriendlyByteBuf buf) {
            this(buf.readVarInt(), buf.readVarInt(), buf.readLong(), buf.readVarIntArray(9),
                buf.readVarIntArray(4096), buf.readBoolean());
        }
        public void encode(FriendlyByteBuf buf) {
            buf.writeVarInt(menuId).writeVarInt(slot).writeLong(revision);
            buf.writeVarIntArray(inputs).writeVarIntArray(outputs).writeBoolean(enabled);
        }
        public void handle(Supplier<NetworkEvent.Context> supplier) {
            var ctx = supplier.get();
            var player = ctx.getSender();
            if (player != null) ctx.enqueueWork(() -> {
                if (player.containerMenu instanceof WorkshopMenu menu && menu.containerId == menuId
                        && menu.selected == slot && menu.stillValid(player))
                    menu.getBlock().workshop().confirm(slot, revision, inputs, outputs, enabled);
            });
            ctx.setPacketHandled(true);
        }
    }
    @Override public boolean stillValid(Player player) {
        return player == owner && !blockEntity.isRemoved() && player.level() == blockEntity.getLevel()
            && (isOpenedByMayorsSeal() || player.distanceToSqr(blockEntity.getBlockPos().getCenter()) <= 64);
    }
}
