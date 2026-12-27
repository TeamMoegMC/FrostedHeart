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

import java.util.*;
import com.mojang.authlib.GameProfile;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import net.minecraftforge.common.util.FakePlayer;

/** Extensible recording strategies. Strategies execute against disposable inventories only. */
public final class PatternTypes {
    private PatternTypes() {}
    /** One successful simulation, including every output and the matched recipe. */
    public record Simulation(ResourceLocation recipe, List<ItemStack> outputs) {}
    /** Implementations return empty when the selected input cannot be processed. */
    public interface Recorder {
        Optional<Simulation> simulate(ServerLevel level, List<ItemStack> inputs);
        /** Number of visible input cells, starting at slot zero. */
        default int inputSlots() { return 9; }
        /** Primary result only; must not take outputs or invoke crafting callbacks. */
        default ItemStack preview(ServerLevel level, List<ItemStack> inputs) { return ItemStack.EMPTY; }
    }
    private static final Map<ResourceLocation, Recorder> TYPES = new LinkedHashMap<>();
    public static final ResourceLocation CRAFTING = new ResourceLocation("minecraft", "crafting");
    static {
        register(CRAFTING, new PlayerRecorder() {
            @Override public Optional<Simulation> simulate(ServerLevel level, List<ItemStack> inputs, RecordingPlayer player) {
                return craft(level, inputs, player);
            }
            @Override public ItemStack preview(ServerLevel level, List<ItemStack> inputs) {
                CraftingContainer grid = new TransientCraftingContainer(new AbstractContainerMenu(null, -1) {
                        @Override public ItemStack quickMoveStack(net.minecraft.world.entity.player.Player player, int slot) { return ItemStack.EMPTY; }
                        @Override public boolean stillValid(net.minecraft.world.entity.player.Player player) { return true; }
                    }, 3, 3);
                for (int i = 0; i < 9; i++) grid.setItem(i, inputs.get(i).copy());
                return level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level)
                    .map(recipe -> recipe.assemble(grid, level.registryAccess())).orElse(ItemStack.EMPTY);
            }
        });
        register(new ResourceLocation("minecraft", "smelting"), cooking(RecipeType.SMELTING));
        register(new ResourceLocation("minecraft", "blasting"), cooking(RecipeType.BLASTING));
    }
    /** Register during common setup (enqueueWork), before menus are opened. */
    public static void register(ResourceLocation id, Recorder recorder) {
        if (TYPES.putIfAbsent(id, Objects.requireNonNull(recorder)) != null)
            throw new IllegalArgumentException("Duplicate pattern type: " + id);
    }
    public static List<ResourceLocation> ids() { return List.copyOf(TYPES.keySet()); }
    public static Optional<Simulation> simulate(ResourceLocation id, ServerLevel level, List<ItemStack> inputs) {
        Recorder recorder = TYPES.get(id);
        return recorder == null ? Optional.empty() : recorder.simulate(level, inputs.stream().map(ItemStack::copy).toList());
    }
    /** Layout metadata is shared by server interaction rules and client rendering. */
    public static int inputSlots(ResourceLocation id) {
        Recorder recorder = TYPES.get(id);
        return recorder == null ? 9 : Math.max(1, Math.min(9, recorder.inputSlots()));
    }
    /** Side-effect-free primary-result preview; encoded output still comes from simulate. */
    public static ItemStack preview(ResourceLocation id, ServerLevel level, List<ItemStack> inputs) {
        Recorder recorder = TYPES.get(id);
        ItemStack result = recorder == null ? ItemStack.EMPTY : recorder.preview(level, inputs.stream().map(ItemStack::copy).toList());
        return result.isEmpty() || !result.isItemEnabled(level.enabledFeatures()) ? ItemStack.EMPTY : result.copy();
    }
    /** Standalone recordings get an isolated player. Only warehouse simulations borrow one. */
    private interface PlayerRecorder extends Recorder {
        Optional<Simulation> simulate(ServerLevel level, List<ItemStack> inputs, RecordingPlayer player);
        @Override default Optional<Simulation> simulate(ServerLevel level, List<ItemStack> inputs) {
            return simulate(level, inputs, new RecordingPlayer(level));
        }
    }

    /** Server-thread cache owned by one warehouse. Never serialize the player or share it across levels. */
    public static final class WorkshopSimulator {
        private RecordingPlayer idle;

        /** A nested callback cannot borrow the active player. Failed callbacks discard their player. */
        public Optional<Simulation> simulate(ResourceLocation id, ServerLevel level, List<ItemStack> inputs) {
            if (!(TYPES.get(id) instanceof PlayerRecorder recorder)) return PatternTypes.simulate(id, level, inputs);
            RecordingPlayer player = idle;
            idle = null;
            if (player == null || player.level() != level) player = new RecordingPlayer(level);
            var result = recorder.simulate(level, inputs.stream().map(ItemStack::copy).toList(), player);
            // All outputs have been copied. Release the temporary menu and any callback gifts.
            player.containerMenu = player.inventoryMenu;
            player.inventoryMenu.setCarried(ItemStack.EMPTY);
            player.getInventory().clearContent();
            player.getInventory().selected = 0;
            player.drops.clear();
            idle = player;
            return result;
        }
    }

    /** Captures overflow dropped by ResultSlot and crafting callbacks without spawning entities. */
    private static final class RecordingPlayer extends FakePlayer {
        final List<ItemStack> drops = new ArrayList<>();
        RecordingPlayer(ServerLevel level) {
            super(level, new GameProfile(UUID.randomUUID(), "[PatternRecorder]"));
        }
        @Override public ItemEntity drop(ItemStack stack, boolean random, boolean trace) {
            if (!stack.isEmpty()) drops.add(stack.copy());
            return null;
        }
    }
    private static Optional<Simulation> craft(ServerLevel level, List<ItemStack> inputs, RecordingPlayer player) {
        CraftingMenu menu = new CraftingMenu(0, player.getInventory());
        player.containerMenu = menu;
        CraftingContainer grid = (CraftingContainer) menu.getSlot(1).container;
        for (int i = 0; i < 9; i++) grid.setItem(i, inputs.get(i).copy());
        var match = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level);
        if (match.isEmpty()) return Optional.empty();
        ItemStack result = match.get().assemble(grid, level.registryAccess());
        if (result.isEmpty() || !result.isItemEnabled(level.enabledFeatures())) return Optional.empty();
        ResultContainer output = (ResultContainer) menu.getSlot(0).container;
        output.setRecipeUsed(match.get());
        output.setItem(0, result.copy());
        Slot slot = menu.getSlot(0);
        ItemStack taken = slot.remove(result.getCount());
        slot.onTake(player, taken);
        List<ItemStack> outputs = new ArrayList<>();
        add(outputs, taken);
        for (int i = 0; i < grid.getContainerSize(); i++) add(outputs, grid.getItem(i));
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) add(outputs, player.getInventory().getItem(i));
        player.drops.forEach(stack -> add(outputs, stack));
        return Optional.of(new Simulation(match.get().getId(), List.copyOf(outputs)));
    }
    private static <T extends AbstractCookingRecipe> Recorder cooking(RecipeType<T> type) {
        return new PlayerRecorder() {
            @Override public int inputSlots() { return 1; }
            @Override public ItemStack preview(ServerLevel level, List<ItemStack> inputs) {
                if (inputs.get(0).isEmpty() || inputs.subList(1, 9).stream().anyMatch(s -> !s.isEmpty())) return ItemStack.EMPTY;
                SimpleContainer inventory = new SimpleContainer(inputs.get(0).copy());
                return level.getRecipeManager().getRecipeFor(type, inventory, level)
                    .map(recipe -> recipe.assemble(inventory, level.registryAccess())).orElse(ItemStack.EMPTY);
            }
            @Override public Optional<Simulation> simulate(ServerLevel level, List<ItemStack> inputs, RecordingPlayer player) {
                if (inputs.get(0).isEmpty() || inputs.subList(1, 9).stream().anyMatch(s -> !s.isEmpty())) return Optional.empty();
                SimpleContainer inventory = new SimpleContainer(inputs.get(0).copy());
                var match = level.getRecipeManager().getRecipeFor(type, inventory, level);
                if (match.isEmpty()) return Optional.empty();
                ItemStack result = match.get().assemble(inventory, level.registryAccess());
                if (result.isEmpty() || !result.isItemEnabled(level.enabledFeatures())) return Optional.empty();
                // Same one-item consumption as AbstractFurnaceBlockEntity: fuel is not a recipe ingredient.
                inventory.removeItem(0, 1);
                List<ItemStack> outputs = new ArrayList<>();
                SimpleContainer furnace = new SimpleContainer(3);
                furnace.setItem(0, inventory.getItem(0));
                furnace.setItem(2, result.copy());
                FurnaceResultSlot slot = new FurnaceResultSlot(player, furnace, 2, 0, 0);
                ItemStack taken = slot.remove(result.getCount());
                slot.onTake(player, taken);
                add(outputs, taken);
                for (int i = 0; i < furnace.getContainerSize(); i++) add(outputs, furnace.getItem(i));
                for (int i = 0; i < player.getInventory().getContainerSize(); i++) add(outputs, player.getInventory().getItem(i));
                player.drops.forEach(stack -> add(outputs, stack));
                return Optional.of(new Simulation(match.get().getId(), List.copyOf(outputs)));
            }
        };
    }
    private static void add(List<ItemStack> outputs, ItemStack stack) {
        if (!stack.isEmpty()) outputs.add(stack.copy());
    }
}
