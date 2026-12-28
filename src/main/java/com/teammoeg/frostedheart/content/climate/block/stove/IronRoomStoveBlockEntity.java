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

package com.teammoeg.frostedheart.content.climate.block.stove;

import com.teammoeg.frostedheart.bootstrap.common.FHBlockEntityTypes;
import com.teammoeg.frostedheart.content.climate.thermal.runtime.minecraft.MinecraftThermalInput;
import com.teammoeg.frostedheart.content.climate.thermal.source.minecraft.MinecraftPhysicalSourceProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;

import javax.annotation.Nullable;

/** Owns prepaid furnace-fuel ticks, not room temperature. Unloaded or paused stoves spend nothing. */
public class IronRoomStoveBlockEntity extends BlockEntity {
    public static final int MAX_FUEL_TICKS = 38_400;
    static final MinecraftPhysicalSourceProfile HEAT_PROFILE = MinecraftPhysicalSourceProfile.STOVE;
    /** Gross paid power before the cast-iron stove's air/body split. */
    public static final double OUTPUT_W = HEAT_PROFILE.ratedPowerW();
    private static final String FUEL = "FuelTicks";
    private int fuelTicks;
    private LazyOptional<IItemHandler> fuelInput = LazyOptional.of(FuelInput::new);

    public IronRoomStoveBlockEntity(BlockPos pos, BlockState state) {
        super(FHBlockEntityTypes.IRON_ROOM_STOVE.get(), pos, state);
    }

    /** Converts one whole, dry furnace fuel to 9/4 of its smelting time in ticks, rounding down. */
    static int solidFuelTicks(ItemStack stack) {
        if (stack.isEmpty() || stack.getItem() instanceof BucketItem || stack.hasCraftingRemainingItem()
                || stack.getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM).isPresent()) return 0;
        int furnaceTicks = ForgeHooks.getBurnTime(stack, RecipeType.SMELTING);
        return furnaceTicks > 0 ? (int) Math.min(Integer.MAX_VALUE, 9L * furnaceTicks / 4L) : 0;
    }

    /** All-or-nothing capacity check; the caller removes the one accepted item on the server. */
    boolean addFuel(int ticks) {
        if (ticks <= 0 || ticks > MAX_FUEL_TICKS - fuelTicks) return false;
        fuelTicks += ticks;
        setChanged();
        return true;
    }

    /** Returns ticks still available to burn, including fuel retained while manually paused. */
    public int getFuelTicks() { return fuelTicks; }

    /** Vanilla hoppers on Forge and other item handlers share the insert-only fuel port on every side. */
    @Override public <T> LazyOptional<T> getCapability(Capability<T> capability, @Nullable Direction side) {
        return capability == ForgeCapabilities.ITEM_HANDLER ? fuelInput.cast() : super.getCapability(capability, side);
    }

    @Override public void invalidateCaps() {
        super.invalidateCaps();
        fuelInput.invalidate();
    }

    @Override public void reviveCaps() {
        super.reviveCaps();
        fuelInput = LazyOptional.of(FuelInput::new);
    }

    /** One virtual slot: whole accepted items immediately become fuel ticks, never a second inventory. */
    private final class FuelInput implements IItemHandler {
        @Override public int getSlots() { return 1; }
        @Override public ItemStack getStackInSlot(int slot) { return ItemStack.EMPTY; }
        @Override public ItemStack extractItem(int slot, int amount, boolean simulate) { return ItemStack.EMPTY; }
        @Override public int getSlotLimit(int slot) { return slot == 0 ? 64 : 0; }
        @Override public boolean isItemValid(int slot, ItemStack stack) {
            if (slot != 0) return false;
            int burn = solidFuelTicks(stack);
            return burn > 0 && burn <= MAX_FUEL_TICKS;
        }

        @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (slot != 0 || !(level instanceof ServerLevel server) || isRemoved()) return stack;
            int free = MAX_FUEL_TICKS - fuelTicks;
            if (free == 0) return stack;
            int burn = solidFuelTicks(stack);
            if (burn <= 0) return stack;
            int accepted = Math.min(Math.min(stack.getCount(), getSlotLimit(slot)), free / burn);
            if (accepted == 0) return stack;
            if (!simulate) {
                boolean wasEmpty = fuelTicks == 0;
                if (!addFuel(accepted * burn)) return stack;
                // A nonempty unlit stove is manually paused: refuel without overriding the player's switch.
                BlockState state = getBlockState();
                if (wasEmpty && !state.getValue(IronRoomStoveBlock.LIT))
                    server.setBlock(worldPosition, state.setValue(IronRoomStoveBlock.LIT, true), Block.UPDATE_ALL);
            }
            return accepted == stack.getCount() ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - accepted);
        }
    }

    /** The ticker is installed only on lit server states. No elapsed-time catchup or neighborhood queries. */
    public static void serverTick(Level level, BlockPos pos, BlockState state, IronRoomStoveBlockEntity stove) {
        if (!(level instanceof ServerLevel server) || !state.getValue(IronRoomStoveBlock.LIT)) return;
        if (stove.fuelTicks > 0) {
            if (!MinecraftThermalInput.onStoveOutput(server, pos, HEAT_PROFILE, OUTPUT_W)) return;
            stove.fuelTicks--;
            // This block has no comparator output. Preserve exact save dirtiness without updating neighbors every tick.
            level.blockEntityChanged(pos);
        }
        if (stove.fuelTicks == 0)
            level.setBlock(pos, state.setValue(IronRoomStoveBlock.LIT, false), Block.UPDATE_ALL);
        // The last paid interval still belongs to this tick. Lack of renewal ends it at the next boundary.
    }

    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt(FUEL, fuelTicks);
    }

    @Override public void load(CompoundTag tag) {
        super.load(tag);
        fuelTicks = readFuel(tag);
    }

    private static int readFuel(CompoundTag tag) {
        return Math.max(0, Math.min(MAX_FUEL_TICKS, tag.getInt(FUEL)));
    }

    /** Stores the unburned fuel where vanilla placement reads it. An empty stove stays untagged and stacks with new ones. */
    void saveFuelTo(ItemStack stack) {
        if (fuelTicks == 0) return;
        CompoundTag tag = new CompoundTag();
        tag.putInt(FUEL, fuelTicks);
        BlockItem.setBlockEntityData(stack, getType(), tag);
    }

    /** Fuel ticks carried by a stove item, zero for a new or empty stove. */
    static int fuelTicksIn(ItemStack stack) {
        CompoundTag tag = BlockItem.getBlockEntityData(stack);
        return tag == null ? 0 : readFuel(tag);
    }
}
