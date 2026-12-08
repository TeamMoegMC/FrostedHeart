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
import com.teammoeg.frostedheart.bootstrap.common.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;

/** Server-owned ghost grid and real blank/result slots; menu button packets select type and encode. */
public class PatternWorkbenchMenu extends AbstractContainerMenu {
    private final SimpleContainer grid = new SimpleContainer(9);
    private final SimpleContainer patterns = new SimpleContainer(2);
    private final SimpleContainer preview = new SimpleContainer(1);
    private final Player owner;
    public static final int PREVIEW_SLOT = 47;
    private final ResourceLocation[] tags = new ResourceLocation[9];
    private final DataSlot[] tagChoices = new DataSlot[9];
    private final ContainerLevelAccess access;
    private final DataSlot type = DataSlot.standalone();
    public PatternWorkbenchMenu(int id, Inventory inv) { this(id, inv, ContainerLevelAccess.NULL); }
    public PatternWorkbenchMenu(int id, Inventory inv, ContainerLevelAccess access) {
        super(FHMenuTypes.PATTERN_WORKBENCH.get(), id);
        this.access = access;
        this.owner = inv.player;
        addDataSlot(type);
        for (int i = 0; i < 9; i++) {
            tagChoices[i] = DataSlot.standalone();
            addDataSlot(tagChoices[i]);
        }
        for (int i = 0; i < 9; i++) addSlot(new Slot(grid, i, 12 + i % 3 * 18, 24 + i / 3 * 18) {
            @Override public boolean mayPlace(ItemStack stack) { return false; }
            @Override public boolean mayPickup(Player player) { return false; }
            @Override public boolean isActive() { return getContainerSlot() < visibleInputSlots(); }
        });
        addSlot(new Slot(patterns, 0, 111, 48) {
            @Override public boolean mayPlace(ItemStack stack) {
                return stack.is(FHItems.TOWN_PATTERN.get()) && (stack.getTag() == null || !stack.getTag().contains(PatternItem.DATA));
            }
        });
        addSlot(new Slot(patterns, 1, 143, 48) {
            @Override public boolean mayPlace(ItemStack stack) { return false; }
        });
        for (int y = 0; y < 3; y++) for (int x = 0; x < 9; x++) addSlot(new Slot(inv, x + y * 9 + 9, 8 + x * 18, 106 + y * 18));
        for (int x = 0; x < 9; x++) addSlot(new Slot(inv, x, 8 + x * 18, 164));
        addSlot(new Slot(preview, 0, 111, 24) {
            @Override public boolean mayPlace(ItemStack stack) { return false; }
            @Override public boolean mayPickup(Player player) { return false; }
        });
    }
    public ResourceLocation selectedType() {
        var ids = PatternTypes.ids();
        return ids.get(Math.floorMod(type.get(), ids.size()));
    }
    /** Hidden crafting cells are preserved, but never participate in single-input processing. */
    public int visibleInputSlots() { return PatternTypes.inputSlots(selectedType()); }
    private List<ItemStack> activeInputs() {
        List<ItemStack> inputs = new ArrayList<>();
        for (int i = 0; i < 9; i++) inputs.add(i < visibleInputSlots() ? grid.getItem(i).copy() : ItemStack.EMPTY);
        return inputs;
    }
    private void refreshPreview() {
        if (owner.level() instanceof ServerLevel level)
            preview.setItem(0, PatternTypes.preview(selectedType(), level, activeInputs()));
    }
    /** Current tag selection, synchronized through vanilla menu data slots. */
    public Optional<ResourceLocation> selectedTag(int slot) {
        List<ResourceLocation> choices = grid.getItem(slot).getTags().map(TagKey::location).sorted().toList();
        int index = tagChoices[slot].get() - 1;
        return index >= 0 && index < choices.size() ? Optional.of(choices.get(index)) : Optional.empty();
    }
    @Override public boolean stillValid(Player player) { return stillValid(access, player, FHBlocks.PATTERN_WORKBENCH.get()); }
    @Override public void clicked(int slot, int button, ClickType click, Player player) {
        if (slot == PREVIEW_SLOT) return;
        if (slot >= 0 && slot < 9) {
            if (slot >= visibleInputSlots() || player.level().isClientSide) return;
            if (click != ClickType.PICKUP) return;
            ItemStack carried = getCarried();
            if (!carried.isEmpty()) {
                grid.setItem(slot, carried.copyWithCount(1));
                tags[slot] = null;
            } else if (button == 1) {
                grid.setItem(slot, ItemStack.EMPTY);
                tags[slot] = null;
            } else {
                List<ResourceLocation> choices = grid.getItem(slot).getTags().map(TagKey::location).sorted().toList();
                int next = tags[slot] == null ? 0 : choices.indexOf(tags[slot]) + 1;
                tags[slot] = next < choices.size() ? choices.get(next) : null;
                player.displayClientMessage(tags[slot] == null ? Component.translatable("pattern.frostedheart.exact") : Component.literal("#" + tags[slot]), true);
            }
            List<ResourceLocation> current = grid.getItem(slot).getTags().map(TagKey::location).sorted().toList();
            tagChoices[slot].set(tags[slot] == null ? 0 : current.indexOf(tags[slot]) + 1);
            refreshPreview();
            broadcastChanges();
            return;
        }
        super.clicked(slot, button, click, player);
    }
    @Override public boolean clickMenuButton(Player player, int button) {
        if (player.level().isClientSide) return false;
        if (button == 0) {
            type.set((type.get() + 1) % PatternTypes.ids().size());
            refreshPreview(); broadcastChanges(); return true;
        }
        if (button != 1 || patterns.getItem(0).isEmpty() || !patterns.getItem(1).isEmpty()) return false;
        List<ItemStack> inputs = activeInputs();
        var simulation = PatternTypes.simulate(selectedType(), (ServerLevel) player.level(), inputs);
        if (simulation.isEmpty()) {
            player.displayClientMessage(Component.translatable("pattern.frostedheart.invalid"), true);
            return false;
        }
        CompoundTag data = new CompoundTag();
        data.putInt("Version", 1);
        data.putString("Type", selectedType().toString());
        data.putString("Recipe", simulation.get().recipe().toString());
        ListTag ingredients = new ListTag();
        for (int i = 0; i < 9; i++) {
            CompoundTag ingredient = new CompoundTag();
            ingredient.put("Stack", inputs.get(i).save(new CompoundTag()));
            if (!inputs.get(i).isEmpty() && tags[i] != null && inputs.get(i).is(TagKey.create(Registries.ITEM, tags[i]))) ingredient.putString("Tag", tags[i].toString());
            ingredients.add(ingredient);
        }
        data.put("Inputs", ingredients);
        ListTag outputs = new ListTag();
        simulation.get().outputs().forEach(stack -> outputs.add(stack.save(new CompoundTag())));
        data.put("Outputs", outputs);
        ItemStack pattern = patterns.removeItem(0, 1);
        pattern.getOrCreateTag().put(PatternItem.DATA, data);
        patterns.setItem(1, pattern);
        broadcastChanges();
        return true;
    }
    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (index < 9 || index >= PREVIEW_SLOT) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        ItemStack stack = slot.getItem(), original = stack.copy();
        if (index < 11) { if (!moveItemStackTo(stack, 11, PREVIEW_SLOT, true)) return ItemStack.EMPTY; }
        else if (!moveItemStackTo(stack, 9, 10, false)) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        return original;
    }
    @Override public void removed(Player player) {
        super.removed(player);
        if (!player.level().isClientSide) clearContainer(player, patterns);
    }
}
