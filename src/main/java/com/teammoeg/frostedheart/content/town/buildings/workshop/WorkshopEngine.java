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

    void requireCoal() { requiresCoal = true; }

    private ItemStack fuel(WorkshopStock stock, Map<ItemStackResourceKey, Long> remaining) {
        int best = Integer.MAX_VALUE;
        ItemStack selected = ItemStack.EMPTY;
        for (var entry : remaining.entrySet()) {
            if (entry.getValue() <= 0) continue;
            ItemStack stack = entry.getKey().toItemStack();
            if (!stack.is(net.minecraft.tags.ItemTags.COALS)) continue;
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
            @Override protected void onContentsChanged(int slot) { rebuild(slot); WorkshopEngine.this.changed.run(); }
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
            if (limit == 0 || plan(level, stock, recipe) == null) continue;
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
            recipe.progress = Math.min(Long.MAX_VALUE - recipe.threads, recipe.progress) + recipe.threads;
            dirty = true;
            while (recipe.progress >= duration) {
                List<ItemStack> inputs = plan(level, stock, recipe);
                if (inputs == null) { recipe.progress = duration; break; }
                var simulation = PatternTypes.simulate(recipe.pattern.type(), level, inputs);
                List<ItemStack> costs = inputs;
                if (requiresCoal && fuelLeft == 0) {
                    var remaining = new HashMap<>(stock.snapshot());
                    TownWorkshopStock.aggregate(inputs).forEach((key, count) -> remaining.merge(key, -count, Long::sum));
                    ItemStack coal = fuel(stock, remaining);
                    if (coal.isEmpty()) { recipe.state = WorkshopRecipe.State.SHORTAGE; break; }
                    costs = new ArrayList<>(inputs);
                    costs.add(coal);
                }
                if (simulation.isEmpty() || !simulation.get().recipe().equals(recipe.pattern.recipe())
                        || !sameOutputs(recipe.pattern.outputs(), simulation.get().outputs())
                        || !fits(stock, recipe, costs, simulation.get().outputs())
                        || !stock.exchange(costs, simulation.get().outputs())) {
                    if (recipe.state == WorkshopRecipe.State.RUNNING) recipe.state = WorkshopRecipe.State.BLOCKED;
                    recipe.progress = duration; break;
                }
                if (requiresCoal) fuelLeft = (fuelLeft == 0 ? CRAFTS_PER_COAL : fuelLeft) - 1;
                recipe.progress -= duration;
            }
        }
        if (dirty) changed.run();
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
            recipe.state = WorkshopRecipe.State.BLOCKED;
        }
    }
    private static boolean sameOutputs(List<ItemStack> expected, List<ItemStack> actual) {
        return TownWorkshopStock.aggregate(expected).equals(TownWorkshopStock.aggregate(actual));
    }
    private List<ItemStack> plan(ServerLevel level, WorkshopStock stock, WorkshopRecipe recipe) {
        Map<ItemStackResourceKey, Long> available = stock.snapshot();
        List<Integer> order = new ArrayList<>();
        for (var group : recipe.ingredients) {
            var input = recipe.pattern.inputs().get(group.first());
            long count = 0;
            for (var entry : available.entrySet()) if (input.matches(entry.getKey().toItemStack())) count += entry.getValue();
            if (count < Math.max(group.total().getCount(), recipe.minimum(group.first()))) {
                recipe.state = WorkshopRecipe.State.SHORTAGE;
                return null;
            }
            order.addAll(group.slots());
        }
        // Exact ingredients first; backtracking prevents a broad tag from stealing a constrained ingredient.
        order.sort(Comparator.<Integer, Boolean>comparing(i -> recipe.pattern.inputs().get(i).tag().isPresent()).thenComparingInt(i -> i));
        List<ItemStack> selected = new ArrayList<>(Collections.nCopies(9, ItemStack.EMPTY));
        // A complete candidate can fail a cap, then a different tag substitution can still fit.
        var previous = recipe.state;
        recipe.state = WorkshopRecipe.State.SHORTAGE;
        if (!select(level, stock, recipe, order, 0, available, selected)) return null;
        recipe.state = previous;
        return selected;
    }
    private boolean select(ServerLevel level, WorkshopStock stock, WorkshopRecipe recipe, List<Integer> order,
                                  int at, Map<ItemStackResourceKey, Long> available, List<ItemStack> selected) {
        if (at == order.size()) {
            if (requiresCoal && fuelLeft == 0 && fuel(stock, available).isEmpty()) return false;
            ItemStack preview = PatternTypes.preview(recipe.pattern.type(), level, selected);
            if (!preview.isEmpty() && !ItemStack.matches(preview, recipe.pattern.outputs().get(0))) {
                if (recipe.state == WorkshopRecipe.State.SHORTAGE) recipe.state = WorkshopRecipe.State.BLOCKED;
                return false;
            }
            return fits(stock, recipe, selected, recipe.pattern.outputs());
        }
        int index = order.get(at); var input = recipe.pattern.inputs().get(index);
        List<ItemStackResourceKey> candidates = new ArrayList<>(available.keySet());
        candidates.sort(Comparator.comparing(key -> !key.matches(input.stack())));
        int needed = input.stack().getCount();
        for (var key : candidates) {
            long amount = available.get(key);
            if (amount < needed || !input.matches(key.toItemStack())) continue;
            selected.set(index, key.toItemStack().copyWithCount(needed)); available.put(key, amount - needed);
            if (select(level, stock, recipe, order, at + 1, available, selected)) return true;
            available.put(key, amount); selected.set(index, ItemStack.EMPTY);
        }
        return false;
    }
    private static boolean fits(WorkshopStock stock, WorkshopRecipe recipe, List<ItemStack> inputs, List<ItemStack> outputs) {
        Map<ItemStackResourceKey, Long> costs = TownWorkshopStock.aggregate(inputs), gains = TownWorkshopStock.aggregate(outputs);
        Map<ItemStackResourceKey, Long> current = stock.snapshot();
        for (var group : recipe.products) {
            int maximum = recipe.maximum(group.first());
            if (maximum < 0) continue;
            var key = new ItemStackResourceKey(recipe.pattern.outputs().get(group.first()));
            long projected = current.getOrDefault(key, 0L) - costs.getOrDefault(key, 0L) + gains.getOrDefault(key, 0L);
            if (projected > maximum) {
                recipe.state = WorkshopRecipe.State.LIMIT;
                return false;
            }
        }
        long consumed = costs.values().stream().mapToLong(Long::longValue).sum();
        long produced = gains.values().stream().mapToLong(Long::longValue).sum();
        if (stock.fits(inputs, outputs, produced - consumed)) return true;
        recipe.state = WorkshopRecipe.State.FULL;
        return false;
    }
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag(); tag.put("Patterns", patterns.serializeNBT()); ListTag entries = new ListTag();
        for (int i = 0; i < recipes.length; i++) if (recipes[i] != null) {
            CompoundTag entry = recipes[i].save(); entry.putInt("Slot", i); entries.add(entry);
        }
        if (requiresCoal) tag.putInt("FuelLeft", fuelLeft);
        tag.put("Recipes", entries); return tag;
    }
    public void load(CompoundTag tag) {
        fuelLeft = Math.max(0, Math.min(CRAFTS_PER_COAL - 1, tag.getInt("FuelLeft")));
        CompoundTag inventory = tag.getCompound("Patterns").copy(); inventory.putInt("Size", recipes.length);
        patterns.deserializeNBT(inventory);
        for (int i = 0; i < recipes.length; i++) rebuild(i);
        ListTag entries = tag.getList("Recipes", Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i); WorkshopRecipe recipe = recipe(entry.getInt("Slot"));
            if (recipe != null) recipe.load(entry);
        }
    }
}
