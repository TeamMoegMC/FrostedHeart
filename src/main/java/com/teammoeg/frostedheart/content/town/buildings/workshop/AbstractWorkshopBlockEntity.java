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

import com.teammoeg.frostedheart.content.town.TeamTown;
import com.teammoeg.frostedheart.content.town.block.AbstractTownBuildingBlockEntity;
import com.teammoeg.frostedheart.content.town.building.AbstractTownBuilding;
import com.teammoeg.frostedheart.content.town.pattern.PatternData;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** Town workshop template: subclasses provide their building, structure rules and available thread count. */
public abstract class AbstractWorkshopBlockEntity<T extends AbstractTownBuilding>
        extends AbstractTownBuildingBlockEntity<T> implements MenuProvider {
    private final WorkshopEngine workshop;
    protected AbstractWorkshopBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, int patternSlots) {
        super(type, pos, state);
        workshop = new WorkshopEngine(patternSlots, this::workshopChanged, this::acceptsPattern);
    }
    /** Pattern extraction also runs during core removal, before the town binding is detached. */
    private void workshopChanged() {
        if (!(level instanceof ServerLevel server)) return;
        setChanged();
        var returns = workshop.takeDisplaced();
        if (returns.isEmpty()) return;
        if (getTown() instanceof TeamTown town) {
            var holder = town.getResourceHolder();
            try (var tx = holder.openTransaction()) {
                for (var stack : returns) stack.shrink(holder.returnItems(stack));
                tx.commit();
            }
        }
        for (var stack : returns) if (!stack.isEmpty())
            net.minecraft.world.Containers.dropItemStack(server, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(), stack);
    }

    public final WorkshopEngine workshop() { return workshop; }
    /** Logical work units available each server tick, after staffing/power/environment modifiers. */
    protected abstract int getWorkThreadCount(T building);
    /** Work units required by one production cycle; subclasses may specialize machine speed. */
    protected int getWorkPerCraft(PatternData.Recorded pattern) { return 20; }
    /** Restrict accepted pattern types for a specialized furnace/crafting/etc. workshop. */
    protected boolean acceptsPattern(PatternData.Recorded pattern) { return true; }
    /** Aggregate machine limit shared by all runnable patterns of the same type. */
    protected int getRecipeTypeThreadLimit(T building, PatternData.Recorded pattern) { return Integer.MAX_VALUE; }
    /** Defaults to shared town stock; override to adapt another main-thread inventory. */
    protected WorkshopStock getWorkshopStock() {
        return getTown() instanceof TeamTown town ? new TownWorkshopStock(town.getResourceHolder()) : null;
    }
    /** Shared live values for the crafting and smithing overview. */
    void overview(CompoundTag view) {
        int installed = 0, enabled = 0, running = 0, shortages = 0;
        for (int i = 0; i < workshop.patterns().getSlots(); i++) {
            WorkshopRecipe recipe = workshop.recipe(i);
            if (recipe == null) continue;
            installed++;
            if (recipe.runnable()) enabled++;
            if (recipe.state() == WorkshopRecipe.State.RUNNING) running++;
            if (recipe.state() == WorkshopRecipe.State.SHORTAGE) shortages++;
        }
        view.putInt("Installed", installed);
        view.putInt("Enabled", enabled);
        view.putInt("Running", running);
        view.putInt("Shortages", shortages);
        getBuilding().ifPresent(building -> {
            view.putBoolean("Ready", building.isBuildingWorkable());
            view.putBoolean("Road", building.isConnectivityWorkable());
            view.putInt("Workers", getWorkThreadCount(building));
            if (building instanceof com.teammoeg.frostedheart.content.town.building.AbstractTownResidentWorkBuilding work) {
                view.putInt("Seats", work.getMaxResidents());
                view.putInt("Assigned", work.getResidentsID().size());
            }
            if (building instanceof BlacksmithBuilding smith) {
                view.putInt("Furnaces", smith.getFurnaces());
                view.putInt("Blast", smith.getBlastFurnaces());
            }
        });
    }

    @Override public void tick() {
        super.tick();
        if (!(level instanceof ServerLevel server)) return;
        T building = getBuilding().filter(AbstractTownBuilding::isBuildingWorkable).orElse(null);
        if (building == null) { workshop.stop(); return; }
        workshop.tick(server, getWorkshopStock(), Math.max(0, getWorkThreadCount(building)), this::acceptsPattern, this::getWorkPerCraft, pattern -> getRecipeTypeThreadLimit(building, pattern));
    }
    @Override public void readCustomNBT(CompoundTag tag, boolean packet) {
        super.readCustomNBT(tag, packet); workshop.load(tag.getCompound("Workshop"));
    }
    @Override public void writeCustomNBT(CompoundTag tag, boolean packet) {
        super.writeCustomNBT(tag, packet); tag.put("Workshop", workshop.save());
    }
    @Override public Component getDisplayName() { return Component.translatable("workshop.frostedheart.title"); }
    @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new WorkshopMenu(id, inventory, this);
    }
}
