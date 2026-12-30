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

import net.minecraft.network.FriendlyByteBuf;
import java.util.Set;
import java.util.UUID;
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
    /** Requirement names can repeat across different runs. */
    record Target(UUID run, String requirement) {}
    private final Set<Target> ready;

    public ExperimentTableMenu(int id, Inventory inventory, ExperimentTableBlockEntity table) {
        this(id, inventory, table, Set.of());
    }

    private ExperimentTableMenu(int id, Inventory inventory, ExperimentTableBlockEntity table, Set<Target> ready) {
        super(FRContents.MenuTypes.EXPERIMENT_TABLE.get(), table, id, inventory.player, 0);
        this.ready = ready;
    }

    /** Send just the ready keys once. The viewed row still receives its live, detailed site report. */
    static void writeOpening(FriendlyByteBuf buffer, ExperimentTableBlockEntity table, ServerPlayer player) {
        buffer.writeBlockPos(table.getBlockPos());
        buffer.writeCollection(table.readyAtOpen(player), (buf, key) -> buf.writeUUID(key.run()).writeUtf(key.requirement()));
    }

    /** Read the initial ordering together with the table position before the first screen frame. */
    public static ExperimentTableMenu fromNetwork(int id, Inventory inventory, FriendlyByteBuf buffer) {
        if (!(inventory.player.level().getBlockEntity(buffer.readBlockPos()) instanceof ExperimentTableBlockEntity table)) return null;
        var ready = buffer.readList(buf -> new Target(buf.readUUID(), buf.readUtf()));
        return new ExperimentTableMenu(id, inventory, table, Set.copyOf(ready));
    }

    /** Keep ongoing work accessible. Among equally ready tasks prefer the existing selection. */
    public int priority(String run, String requirement) {
        var table = getBlock();
        var target = new Target(UUID.fromString(run), requirement);
        boolean selected = target.run().equals(table.run()) && requirement.equals(table.requirement());
        if (selected && (table.started() || table.preparing())) return 0;
        if (ready.contains(target)) return selected ? 1 : 2;
        return selected ? 3 : 4;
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
