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

import java.util.*;
import java.util.function.*;
import com.teammoeg.frostedheart.content.town.pattern.*;
import com.teammoeg.frostedheart.content.town.resource.ItemStackResourceKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;

/** Shared work scheduler and pattern execution. Threads are logical capacity, never Java worker threads. */
public final class WorkshopEngine {
    private final ItemStackHandler patterns;
    private final WorkshopRecipe[] recipes;
    private final Runnable changed;
    private static final int CRAFTS_PER_COAL = 8;
    private boolean requiresCoal;
    private int fuelLeft;
    private final List<ItemStack> displaced = new ArrayList<>();

    /** Transfer ownership of cancelled batches to the block for refund, including pending outputs. */
    List<ItemStack> takeDisplaced() {
        if (displaced.isEmpty()) return List.of();
        var result = List.copyOf(displaced);
        displaced.clear();
        return result;
    }

    void requireCoal() { requiresCoal = true; }

    private ItemStack fuel(WorkshopStock stock, Map<ItemStackResourceKey, Long> remaining) {
        int best = Integer.MAX_VALUE;
        ItemStack selected = ItemStack.EMPTY;
        for (var entry : remaining.entrySet()) {
            if (entry.getValue() <= 0) continue;
            ItemStack stack = entry.getKey().toItemStack();
            if (!stack.is(ItemTags.COALS)) continue;
            int priority = stock.fuelPriority(entry.getKey());
            if (priority < 0 || priority >= best) continue;
            selected = stack.copyWithCount(1);
            best = priority;
            if (best == 0) break;
        }
        return selected;
    }
    public WorkshopEngine(int slots, Runnable changed) { this(slots, changed, pattern -> true); }
    public WorkshopEngine(int slots, Runnable changed, Predicate<PatternData.Recorded> accepts) {
        if (slots < 1 || slots > 9) throw new IllegalArgumentException("Workshop pattern slots must be 1..9");
        this.changed = changed; recipes = new WorkshopRecipe[slots];
        patterns = new ItemStackHandler(slots) {
            @Override public int getSlotLimit(int slot) { return 1; }
            @Override public boolean isItemValid(int slot, ItemStack stack) {
                return stack.getItem() instanceof PatternItem && validPattern(stack).filter(accepts).isPresent();
            }
            @Override protected void onContentsChanged(int slot) {
                var old = recipes[slot];
                if (old != null) for (var stack : old.held) if (!stack.isEmpty()) displaced.add(stack);
                rebuild(slot);
                WorkshopEngine.this.changed.run();
            }
        };
    }
    private static Optional<PatternData.Recorded> validPattern(ItemStack stack) {
        return PatternData.read(stack).filter(p -> p.inputs().size() == 9 && !p.outputs().isEmpty()
            && p.inputs().stream().anyMatch(i -> !i.stack().isEmpty()) && p.outputs().stream().noneMatch(ItemStack::isEmpty));
    }
    private void rebuild(int slot) {
        ItemStack stack = patterns.getStackInSlot(slot);
        recipes[slot] = validPattern(stack).map(p -> new WorkshopRecipe(stack, p)).orElse(null);
    }
    public ItemStackHandler patterns() { return patterns; }
    public WorkshopRecipe recipe(int slot) { return slot >= 0 && slot < recipes.length ? recipes[slot] : null; }
    public boolean confirm(int slot, long revision, int[] inputs, int[] outputs, boolean enabled) {
        WorkshopRecipe recipe = recipe(slot);
        if (recipe == null || recipe.revision() != revision || !recipe.confirm(inputs, outputs, enabled)) return false;
        changed.run();
        return true;
    }
    /** Quotient/remainder split in stable slot order; unused allocations are not redistributed. */
    public void tick(ServerLevel level, WorkshopStock stock, int totalThreads,
                     Predicate<PatternData.Recorded> accepts, ToIntFunction<PatternData.Recorded> workPerCraft) {
        tick(level, stock, totalThreads, accepts, workPerCraft, pattern -> Integer.MAX_VALUE);
    }
    /** Shares staff fairly while applying a separate aggregate machine capacity for each recipe type. */
    public void tick(ServerLevel level, WorkshopStock stock, int totalThreads,
                     Predicate<PatternData.Recorded> accepts, ToIntFunction<PatternData.Recorded> workPerCraft,
                     ToIntFunction<PatternData.Recorded> threadsPerType) {
        stop();
        if (totalThreads <= 0) {
            for (var recipe : recipes) if (recipe != null) recipe.state = WorkshopRecipe.State.NO_WORKERS;
            return;
        }
        if (stock == null) return;
        List<Integer> ready = new ArrayList<>();
        Map<net.minecraft.resources.ResourceLocation,Integer> capacity = new HashMap<>();
        for (int i = 0; i < recipes.length; i++) {
            WorkshopRecipe recipe = recipes[i];
            if (recipe == null || !recipe.runnable() || !accepts.test(recipe.pattern)) continue;
            int limit = Math.max(0, threadsPerType.applyAsInt(recipe.pattern));
            if (limit == 0) continue;
            if (recipe.completed) {
                if (deliver(stock, recipe)) changed.run();
                continue;
            }
            if (recipe.held.isEmpty() && !readyToWork(stock, recipe)) continue;
            recipe.state = WorkshopRecipe.State.WAITING;
            ready.add(i); capacity.merge(recipe.pattern.type(), limit, Math::min);
        }
        if (ready.isEmpty()) return;
        allocateThreads(ready, totalThreads, capacity);
        boolean dirty = false;
        for (int n = 0; n < ready.size(); n++) {
            WorkshopRecipe recipe = recipes[ready.get(n)];
            int duration = Math.max(1, workPerCraft.applyAsInt(recipe.pattern));
            if (recipe.threads == 0) continue;
            recipe.state = WorkshopRecipe.State.RUNNING;
            int work = recipe.threads;
            while (work > 0) {
                if (recipe.held.isEmpty() && !startBatch(level, stock, recipe)) break;
                int used = (int) Math.min(work, Math.max(0L, duration - recipe.progress));
                work -= used;
                recipe.progress += used;
                dirty = true;
                if (recipe.progress < duration) break;
                var simulation = stock.simulator().simulate(recipe.pattern.type(), level, recipe.held);
                if (simulation.isEmpty() || !simulation.get().recipe().equals(recipe.pattern.recipe())
                        || !sameOutputs(recipe.pattern.outputs(), simulation.get().outputs())) {
                    recipe.state = WorkshopRecipe.State.BLOCKED;
                    recipe.progress = duration;
                    break;
                }
                recipe.held = simulation.get().outputs();
                recipe.completed = true;
                if (!deliver(stock, recipe)) break;
            }
        }
        if (dirty) changed.run();
    }
    /** Only an allocated line may withdraw one batch. Fuel is spent when work starts. */
    private boolean startBatch(ServerLevel level, WorkshopStock stock, WorkshopRecipe recipe) {
        var selection = plan(level, stock, recipe);
        if (selection == null) return false;
        if (!stock.exchange(selection.costs(), List.of())) {
            recipe.state = WorkshopRecipe.State.SHORTAGE;
            return false;
        }
        recipe.held = selection.inputs();
        if (requiresCoal) fuelLeft = (fuelLeft == 0 ? CRAFTS_PER_COAL : fuelLeft) - 1;
        return true;
    }

    /** Retry only the warehouse transaction after a full warehouse, never the crafting callbacks. */
    private static boolean deliver(WorkshopStock stock, WorkshopRecipe recipe) {
        if (!stock.exchange(List.of(), recipe.held)) {
            recipe.state = WorkshopRecipe.State.FULL;
            return false;
        }
        recipe.held = List.of();
        recipe.completed = false;
        recipe.progress = 0;
        return true;
    }

    /** Batched round-robin allocation: a furnace type cannot lend its machine capacity to another type. */
    private void allocateThreads(List<Integer> ready, int remaining,
                                 Map<net.minecraft.resources.ResourceLocation,Integer> capacity) {
        List<Integer> active = new ArrayList<>(ready);
        while (remaining > 0 && !active.isEmpty()) {
            Map<net.minecraft.resources.ResourceLocation,Integer> counts = new HashMap<>();
            for (int slot : active) counts.merge(recipes[slot].pattern.type(), 1, Integer::sum);
            int rounds = remaining / active.size();
            for (var entry : counts.entrySet()) rounds = Math.min(rounds, capacity.get(entry.getKey()) / entry.getValue());
            if (rounds > 0) {
                for (int slot : active) {
                    WorkshopRecipe recipe = recipes[slot]; recipe.threads += rounds;
                    capacity.put(recipe.pattern.type(), capacity.get(recipe.pattern.type()) - rounds);
                    remaining -= rounds;
                }
            } else {
                for (int slot : active) {
                    WorkshopRecipe recipe = recipes[slot]; int left = capacity.get(recipe.pattern.type());
                    if (remaining > 0 && left > 0) {
                        recipe.threads++; remaining--; capacity.put(recipe.pattern.type(), left - 1);
                    }
                }
            }
            active.removeIf(slot -> capacity.get(recipes[slot].pattern.type()) == 0);
        }
    }
    public void stop() {
        for (WorkshopRecipe recipe : recipes) if (recipe != null) {
            recipe.threads = 0;
            recipe.state = recipe.runnable() ? WorkshopRecipe.State.BLOCKED : WorkshopRecipe.State.OFF;
        }
    }
    private static boolean sameOutputs(List<ItemStack> expected, List<ItemStack> actual) {
        return TownWorkshopStock.aggregate(expected).equals(TownWorkshopStock.aggregate(actual));
    }
    private record Selection(List<ItemStack> inputs, List<ItemStack> costs) {}

    /** A tag is queried once, even when several cells use different representative stacks. */
    private record TagGroup(List<Integer> slots, List<ItemStackResourceKey> keys) {}

    private static boolean withinOutputLimits(WorkshopStock stock, WorkshopRecipe recipe) {
        for (var group : recipe.products) {
            int maximum = recipe.maximum(group.first());
            if (maximum >= 0 && stock.amount(new ItemStackResourceKey(group.total())) > maximum) {
                recipe.state = WorkshopRecipe.State.LIMIT;
                return false;
            }
        }
        return true;
    }

    /** Independent quantity checks may overlap. Only an allocated line assigns actual warehouse items. */
    private boolean readyToWork(WorkshopStock stock, WorkshopRecipe recipe) {
        if (!withinOutputLimits(stock, recipe)) return false;
        for (var group : recipe.ingredients) {
            var input = recipe.pattern.inputs().get(group.first());
            int needed = Math.max(group.total().getCount(), recipe.minimum(group.first()));
            boolean enough = input.tag().isPresent()
                    ? stock.hasItems(TagKey.create(Registries.ITEM, input.tag().get()), needed)
                    : stock.count(new ItemStackResourceKey(input.stack())) >= needed;
            if (!enough) {
                recipe.state = WorkshopRecipe.State.SHORTAGE;
                return false;
            }
        }
        if (requiresCoal && fuelLeft == 0 && !stock.hasFuel()) {
            recipe.state = WorkshopRecipe.State.SHORTAGE;
            return false;
        }
        return true;
    }

    /** Recheck current stock after any preceding crafts, then select concrete inputs for this batch. */
    private Selection plan(ServerLevel level, WorkshopStock stock, WorkshopRecipe recipe) {
        if (!withinOutputLimits(stock, recipe)) return null;
        // Only reserve keys used by this pattern. Tag alternatives must remain distinct for backtracking.
        Map<ItemStackResourceKey, Long> available = new LinkedHashMap<>();
        List<TagGroup> tags = new ArrayList<>();
        for (var group : recipe.ingredients) {
            var input = recipe.pattern.inputs().get(group.first());
            long count = 0;
            if (input.tag().isPresent()) {
                var keys = stock.matchingItems(TagKey.create(Registries.ITEM, input.tag().get()));
                tags.add(new TagGroup(group.slots(), keys));
                for (var key : keys) {
                    count += available.computeIfAbsent(key, stock::count);
                }
            } else {
                count = available.computeIfAbsent(new ItemStackResourceKey(input.stack()), stock::count);
            }
            if (count < Math.max(group.total().getCount(), recipe.minimum(group.first()))) {
                recipe.state = WorkshopRecipe.State.SHORTAGE;
                return null;
            }
        }
        if (requiresCoal && fuelLeft == 0) {
            for (var key : stock.matchingItems(ItemTags.COALS)) available.computeIfAbsent(key, stock::count);
        }
        List<ItemStack> selected = new ArrayList<>(Collections.nCopies(9, ItemStack.EMPTY));
        // Check all thresholds against the original stock before reserving exact ingredients.
        for (var group : recipe.ingredients) {
            var input = recipe.pattern.inputs().get(group.first());
            if (input.tag().isPresent()) continue;
            var key = new ItemStackResourceKey(input.stack());
            available.put(key, available.get(key) - group.total().getCount());
            for (int slot : group.slots()) selected.set(slot, recipe.pattern.inputs().get(slot).stack().copy());
        }
        var previous = recipe.state;
        recipe.state = WorkshopRecipe.State.SHORTAGE;
        if (!select(level, stock, recipe, tags, available, selected)) return null;
        recipe.state = previous;
        if (!requiresCoal || fuelLeft > 0) return new Selection(selected, selected);
        var costs = new ArrayList<>(selected);
        costs.add(fuel(stock, available));
        return new Selection(selected, costs);
    }
    /** Reserve preferred stacks first, then distribute remaining stock in one pass per tag. */
    private boolean select(ServerLevel level, WorkshopStock stock, WorkshopRecipe recipe, List<TagGroup> tags,
                           Map<ItemStackResourceKey, Long> available, List<ItemStack> selected) {
        if (tags.isEmpty()) return validSelection(level, stock, recipe, available, selected);
        boolean complete = true;
        for (var group : tags) {
            for (int slot : group.slots()) {
                var input = recipe.pattern.inputs().get(slot);
                var key = new ItemStackResourceKey(input.stack());
                if (available.getOrDefault(key, 0L) >= input.stack().getCount() && input.matches(input.stack()))
                    reserve(slot, key, input.stack().getCount(), available, selected);
            }
            int cursor = 0;
            for (int slot : group.slots()) {
                if (!selected.get(slot).isEmpty()) continue;
                int needed = recipe.pattern.inputs().get(slot).stack().getCount();
                while (cursor < group.keys().size() && available.get(group.keys().get(cursor)) < needed) cursor++;
                if (cursor == group.keys().size()) { complete = false; break; }
                reserve(slot, group.keys().get(cursor), needed, available, selected);
            }
            if (!complete) break;
        }
        if (complete && validSelection(level, stock, recipe, available, selected)) return true;

        // Undo only tag reservations. Exact slots remain fixed throughout the search.
        for (var group : tags) for (int slot : group.slots()) {
            var stack = selected.set(slot, ItemStack.EMPTY);
            if (!stack.isEmpty()) available.merge(new ItemStackResourceKey(stack), (long) stack.getCount(), Long::sum);
        }
        return backtrack(level, stock, recipe, tags, 0, 0, available, selected);
    }

    private static void reserve(int slot, ItemStackResourceKey key, int count,
                                Map<ItemStackResourceKey, Long> available, List<ItemStack> selected) {
        available.put(key, available.get(key) - count);
        selected.set(slot, key.toItemStack().copyWithCount(count));
    }

    /** Overlapping tags and constrained outputs may require a different assignment. */
    private boolean backtrack(ServerLevel level, WorkshopStock stock, WorkshopRecipe recipe, List<TagGroup> tags,
                              int groupIndex, int cell, Map<ItemStackResourceKey, Long> available, List<ItemStack> selected) {
        if (groupIndex == tags.size()) return validSelection(level, stock, recipe, available, selected);
        var group = tags.get(groupIndex);
        int slot = group.slots().get(cell);
        var stack = recipe.pattern.inputs().get(slot).stack();
        boolean last = cell + 1 == group.slots().size();
        for (int pass = 0; pass < 2; pass++) {
            for (var key : group.keys()) {
                long amount = available.get(key);
                if (amount < stack.getCount() || key.matches(stack) != (pass == 0)) continue;
                reserve(slot, key, stack.getCount(), available, selected);
                if (backtrack(level, stock, recipe, tags, last ? groupIndex + 1 : groupIndex,
                        last ? 0 : cell + 1, available, selected)) return true;
                available.put(key, amount);
                selected.set(slot, ItemStack.EMPTY);
            }
        }
        return false;
    }

    private boolean validSelection(ServerLevel level, WorkshopStock stock, WorkshopRecipe recipe,
                                   Map<ItemStackResourceKey, Long> available, List<ItemStack> selected) {
        if (requiresCoal && fuelLeft == 0 && fuel(stock, available).isEmpty()) return false;
        return compatibleInputs(level, recipe, selected);
    }

    /** Recorded inputs go directly to the real simulation. Only substitutes need a preview for backtracking. */
    private static boolean compatibleInputs(ServerLevel level, WorkshopRecipe recipe, List<ItemStack> selected) {
        boolean substituted = false;
        for (var group : recipe.ingredients) {
            if (recipe.pattern.inputs().get(group.first()).tag().isEmpty()) continue;
            for (int slot : group.slots()) {
                if (!ItemStack.matches(recipe.pattern.inputs().get(slot).stack(), selected.get(slot))) {
                    substituted = true;
                    break;
                }
            }
            if (substituted) break;
        }
        if (!substituted) return true;
        ItemStack preview = PatternTypes.preview(recipe.pattern.type(), level, selected);
        // Custom recorders may omit preview. An empty vanilla crafting result is not a valid substitution.
        if ((preview.isEmpty() && PatternTypes.CRAFTING.equals(recipe.pattern.type()))
                || (!preview.isEmpty() && !ItemStack.matches(preview, recipe.pattern.outputs().get(0)))) {
            if (recipe.state == WorkshopRecipe.State.SHORTAGE) recipe.state = WorkshopRecipe.State.BLOCKED;
            return false;
        }
        return true;
    }
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag(); tag.put("Patterns", patterns.serializeNBT()); ListTag entries = new ListTag();
        for (int i = 0; i < recipes.length; i++) if (recipes[i] != null) {
            CompoundTag entry = recipes[i].saveInstallation(); entry.putInt("Slot", i); entries.add(entry);
        }
        if (requiresCoal) tag.putInt("FuelLeft", fuelLeft);
        tag.put("Recipes", entries); return tag;
    }
    public void load(CompoundTag tag) {
        fuelLeft = Math.max(0, Math.min(CRAFTS_PER_COAL - 1, tag.getInt("FuelLeft")));
        CompoundTag inventory = tag.getCompound("Patterns").copy(); inventory.putInt("Size", recipes.length);
        Arrays.fill(recipes, null);
        displaced.clear();
        patterns.deserializeNBT(inventory);
        for (int i = 0; i < recipes.length; i++) rebuild(i);
        ListTag entries = tag.getList("Recipes", Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i); WorkshopRecipe recipe = recipe(entry.getInt("Slot"));
            if (recipe != null) recipe.load(entry);
        }
    }
}
