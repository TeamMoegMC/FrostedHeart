package com.teammoeg.frostedheart.content.town;

import java.util.*;
import com.teammoeg.frostedheart.content.town.buildings.mine.MineBaseBuilding;
import com.teammoeg.frostedheart.content.town.buildings.hunting.HuntingBaseBuilding;
import net.minecraft.core.BlockPos;
import com.teammoeg.frostedheart.content.town.resident.ResidentPublicMenuModel;
import com.teammoeg.frostedheart.content.town.resident.ResidentNutrition;
import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import com.teammoeg.frostedheart.content.town.buildings.workshop.*;
import com.teammoeg.frostedheart.content.town.pattern.*;
import com.teammoeg.frostedheart.content.town.resource.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraftforge.gametest.*;

/** Actual town stock, real recipe execution, per-pattern gates and deterministic logical-thread allocation. */
@GameTestHolder("frostedheart_workshops")
@PrefixGameTestTemplate(false)
public final class WorkshopGameTests {
    private static final ResourceLocation SMELTING = new ResourceLocation("minecraft", "smelting");
    private static List<ItemStack> grid(Item... items) {
        List<ItemStack> inputs = new ArrayList<>(Collections.nCopies(9, ItemStack.EMPTY));
        for (int i = 0; i < items.length; i++) if (items[i] != Items.AIR) inputs.set(i, new ItemStack(items[i]));
        return inputs;
    }
    private static TeamTownResourceHolder stock(double capacity) {
        return new TeamTownResourceHolder(Map.of(VirtualResourceType.MAX_CAPACITY.generateAttribute(0), capacity));
    }
    private static void add(TeamTownResourceHolder stock, Item item, int amount) {
        try (var tx = stock.openTransaction()) {
            if (stock.insert(new ItemStack(item), amount, false, true) != amount)
                throw new AssertionError("Stock fixture full");
            tx.commit();
        }
    }
    private static double count(TeamTownResourceHolder stock, Item item) { return stock.get(new ItemStack(item)); }
    private static ItemStack pattern(GameTestHelper h, ResourceLocation type, List<ItemStack> inputs, int... tagSlots) {
        var simulation = PatternTypes.simulate(type, h.getLevel(), inputs).orElseThrow();
        CompoundTag data = new CompoundTag(); data.putInt("Version", 1); data.putString("Type", type.toString()); data.putString("Recipe", simulation.recipe().toString());
        ListTag ingredients = new ListTag(), outputs = new ListTag();
        for (int i = 0; i < 9; i++) {
            CompoundTag ingredient = new CompoundTag(); ingredient.put("Stack", inputs.get(i).save(new CompoundTag()));
            for (int tagSlot : tagSlots) if (tagSlot == i) ingredient.putString("Tag", "minecraft:planks");
            ingredients.add(ingredient);
        }
        simulation.outputs().forEach(output -> outputs.add(output.save(new CompoundTag())));
        data.put("Inputs", ingredients); data.put("Outputs", outputs);
        ItemStack stack = new ItemStack(FHItems.TOWN_PATTERN.get()); stack.getOrCreateTag().put(PatternItem.DATA, data); return stack;
    }
    private static void tick(GameTestHelper h, WorkshopEngine engine, TeamTownResourceHolder stock, int threads, int duration) {
        engine.tick(h.getLevel(), new TownWorkshopStock(stock), threads, p -> true, p -> duration);
    }
    private static void configureLimit(TeamTownResourceHolder holder, ResourceLocation id, int max, boolean destroy) {
        try (var tx = holder.openTransaction()) {
            holder.configureLimit(id, max, destroy);
            tx.commit();
        }
    }

    private static boolean acceptOverflow(TeamTownResourceHolder holder, ItemStack stack) {
        try (var tx = holder.openTransaction()) {
            double accepted = holder.insert(stack, stack.getCount(), true, true);
            tx.commit();
            return accepted == stack.getCount();
        }
    }

    private static TeamTownResourceHolder.TransactionListener trace(List<String> events, String id) {
        return new TeamTownResourceHolder.TransactionListener() {
            @Override public void onCommit() { events.add("+" + id); }
            @Override public void onRollback() { events.add("-" + id); }
        };
    }

    private static void expectRejected(Runnable action) {
        try {
            action.run();
            throw new AssertionError("Overlapping warehouse transaction allowed");
        } catch (IllegalStateException expected) {
            // The original transaction must remain active.
        }
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void warehousePlayerReuse(GameTestHelper h) {
        var holder = stock(20);
        var first = new TownWorkshopStock(holder);
        var second = new TownWorkshopStock(holder);
        var other = new TownWorkshopStock(stock(20));
        var inputs = grid(Items.OAK_LOG);
        var players = new ArrayList<net.minecraft.world.entity.player.Player>();
        java.util.function.Consumer<net.minecraftforge.event.entity.player.PlayerEvent.ItemCraftedEvent> listener = event -> {
            if (!event.getCrafting().is(Items.OAK_PLANKS)) return;
            var player = event.getEntity();
            players.add(player);
            if (players.size() == 1) {
                player.getInventory().add(new ItemStack(Items.DIAMOND));
                player.drop(new ItemStack(Items.EMERALD), false);
                second.simulator().simulate(PatternTypes.CRAFTING, h.getLevel(), inputs).orElseThrow();
            }
        };
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(listener);
        try {
            var initial = first.simulator().simulate(PatternTypes.CRAFTING, h.getLevel(), inputs).orElseThrow();
            var next = second.simulator().simulate(PatternTypes.CRAFTING, h.getLevel(), inputs).orElseThrow();
            other.simulator().simulate(PatternTypes.CRAFTING, h.getLevel(), inputs).orElseThrow();
            PatternTypes.simulate(PatternTypes.CRAFTING, h.getLevel(), inputs).orElseThrow();
            h.assertTrue(players.size() == 5 && players.get(0) == players.get(2), "Player not reused across adapters");
            h.assertTrue(players.get(0) != players.get(1) && players.get(0) != players.get(3)
                    && players.get(0) != players.get(4), "Player escaped warehouse or nested callback");
            h.assertTrue(initial.outputs().size() == 3 && next.outputs().size() == 1
                    && next.outputs().get(0).is(Items.OAK_PLANKS), "Callback items lost or duplicated");
            h.assertTrue(players.get(0).containerMenu == players.get(0).inventoryMenu
                    && players.get(0).getInventory().isEmpty(), "Player retained crafting state");
        } finally { net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(listener); }
        h.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void warehouseTagExtraction(GameTestHelper h) {
        var holder = stock(20);
        var tag = net.minecraft.tags.ItemTags.PLANKS;
        var marked = new ItemStack(Items.OAK_PLANKS);
        marked.getOrCreateTag().putInt("batch", 7);
        add(holder, Items.OAK_PLANKS, 2);
        add(holder, Items.SPRUCE_PLANKS, 1);
        add(holder, Items.STICK, 1);
        try (var tx = holder.openTransaction()) {
            holder.insert(marked, 1.5, false, false);
            tx.commit();
        }
        var events = new ArrayList<Object>();
        holder.setChangeListener(events::add);
        expectRejected(() -> holder.extract(tag, 1));
        try (var tx = holder.openTransaction()) {
            h.assertTrue(holder.extract(tag, 0).isEmpty(), "Zero request took stock");
            try (var child = tx.openChild()) {
                var parts = holder.extract(tag, 10);
                h.assertTrue(parts.size() == 3 && parts.stream().mapToDouble(p -> p.amount()).sum() == 4
                        && parts.stream().anyMatch(p -> p.key().matches(marked) && p.amount() == 1),
                        "Lost a tag variant or extracted fractional stock");
                h.assertTrue(holder.get(marked) == 0.5 && holder.extract(tag, 1).isEmpty()
                        && count(holder, Items.STICK) == 1, "Nonmatching stock changed");
                child.commit();
            }
        }
        h.assertTrue(events.isEmpty() && holder.getOccupiedCapacity() == 5.5 && holder.get(marked) == 1.5,
                "Root rollback lost stock or published changes");
        try (var tx = holder.openTransaction()) {
            var parts = holder.extract(tag, 3);
            h.assertTrue(parts.stream().mapToDouble(p -> p.amount()).sum() == 3, "Request cap ignored");
            tx.commit();
        }
        h.assertTrue(holder.getOccupiedCapacity() == 2.5 && !events.isEmpty(), "Tag commit failed");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void singleRootPerWarehouse(GameTestHelper h) {
        var holder = stock(10);
        var other = stock(10);
        try (var root = holder.openTransaction(); var independent = other.openTransaction()) {
            expectRejected(holder::openTransaction);
            expectRejected(() -> other.openChild(root));
            java.util.concurrent.CompletableFuture.runAsync(() -> {
                expectRejected(holder::openTransaction);
                expectRejected(root::openChild);
                expectRejected(root::commit);
            }).join();
            try (var child = root.openChild()) {
                expectRejected(holder::openTransaction);
                expectRejected(root::commit);
                holder.insert(new ItemStack(Items.COAL), 2, false, true);
                child.commit();
            }
            root.addListener(new TeamTownResourceHolder.TransactionListener() {
                @Override public void onCommit() { expectRejected(holder::openTransaction); }
            });
            root.commit();
        }
        try (var next = holder.openTransaction()) {
            h.assertTrue(count(holder, Items.COAL) == 2, "Original transaction damaged");
        }
        h.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void childrenPublishAfterFinalCommit(GameTestHelper h) {
        var holder = stock(10);
        var events = new ArrayList<String>();
        holder.setChangeListener(event -> events.add("stock"));
        var coal = new ItemStack(Items.COAL);
        try (var parent = holder.openTransaction()) {
            holder.insert(coal, 1, false, true);
            try (var child = parent.openChild()) {
                child.addListener(trace(events, "child"));
                holder.insert(coal, 2, false, true);
                try (var nested = child.openChild()) {
                    nested.addListener(trace(events, "nested"));
                    nested.commit();
                }
                child.commit();
            }
            h.assertTrue(events.isEmpty(), "Premature child notification");
            try (var child = parent.openChild()) {
                child.addListener(trace(events, "a"));
                holder.insert(coal, 4, false, true);
                child.addListener(trace(events, "b"));
            }
            h.assertTrue(holder.get(coal) == 3 && events.equals(List.of("-b", "-a")), "Child rollback leaked");
            parent.addListener(trace(events, "parent"));
            parent.commit();
        }
        h.assertTrue(events.equals(List.of("-b", "-a", "+child", "+nested", "+parent", "stock")),
                "Inventory notification must follow all commit listeners");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void failedCommitSkipsInventoryNotification(GameTestHelper h) {
        var holder = stock(10);
        var events = new ArrayList<String>();
        holder.setChangeListener(event -> events.add("stock"));
        var failure = new IllegalStateException("commit callback");
        try (var parent = holder.openTransaction()) {
            try (var child = parent.openChild()) {
                holder.insert(new ItemStack(Items.COAL), 1, false, true);
                child.addListener(new TeamTownResourceHolder.TransactionListener() {
                    @Override public void onCommit() { throw failure; }
                });
                child.commit();
            }
            parent.commit();
            throw new AssertionError("Missing callback failure");
        } catch (IllegalStateException ex) {
            if (ex != failure) throw ex;
        }
        h.assertTrue(events.isEmpty(), "Failed callback published stock");
        add(holder, Items.COAL, 1);
        h.assertTrue(events.equals(List.of("stock")), "Next transaction missed its notification");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void inventoryWritesApplyOnlyOnce(GameTestHelper h) {
        var holder = stock(10);
        var stack = new ItemStack(Items.COAL);
        var key = new ItemStackResourceKey(stack);
        var events = new ArrayList<Object>();
        holder.setChangeListener(events::add);
        try (var tx = holder.openTransaction()) {
            holder.insert(stack, 3, false, true);
            holder.extract(key, 3);
            tx.commit();
        }
        h.assertTrue(events.isEmpty() && holder.getCapacityLeft() == 10, "Net-zero write published");
        try (var tx = holder.openTransaction()) {
            holder.insert(stack, 5, false, true);
            holder.extract(key, 2);
            h.assertTrue(holder.get(key) == 3 && events.isEmpty(), "Write not immediately visible");
            tx.commit();
        }
        h.assertTrue(holder.get(key) == 3 && holder.getCapacityLeft() == 7 && events.size() == 1,
                "Commit reapplied inventory changes");
        try (var tx = holder.openTransaction()) {
            holder.extract(key, 3);
        }
        h.assertTrue(holder.get(key) == 3 && holder.getCapacityLeft() == 7 && events.size() == 1,
                "Rollback lost stock or emitted a notification");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void transactionListenerOrder(GameTestHelper h) {
        var holder = stock(10);
        var events = new ArrayList<String>();
        try (var outer = holder.openTransaction()) {
            outer.addListener(trace(events, "a"));
            try (var inner = outer.openChild()) {
                inner.addListener(trace(events, "b"));
                inner.commit();
            }
            h.assertTrue(events.isEmpty(), "Nested commit published early");
            outer.addListener(trace(events, "c"));
            outer.commit();
        }
        h.assertTrue(events.equals(List.of("+a", "+b", "+c")), "Commit order or duplicate close");
        events.clear();
        try (var outer = holder.openTransaction()) {
            outer.addListener(trace(events, "a"));
            try (var inner = outer.openChild()) {
                inner.addListener(trace(events, "b"));
                inner.commit();
            }
            try (var inner = outer.openChild()) {
                inner.addListener(trace(events, "c"));
            }
            h.assertTrue(events.equals(List.of("-c")), "Inner rollback escaped scope");
        }
        h.assertTrue(events.equals(List.of("-c", "-b", "-a")), "Rollback order");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void rollbackSurvivesListenerFailure(GameTestHelper h) {
        var holder = stock(10);
        var failure = new IllegalStateException("listener failed");
        try (var tx = holder.openTransaction()) {
            holder.insert(new ItemStack(Items.COAL), 2, false, true);
            tx.addListener(new TeamTownResourceHolder.TransactionListener() {
                @Override public void onRollback() { throw failure; }
            });
        } catch (IllegalStateException ex) {
            if (ex != failure) throw ex;
            h.assertTrue(holder.getCapacityLeft() == 10 && count(holder, Items.COAL) == 0, "Incomplete rollback");
            h.succeed();
            return;
        }
        throw new AssertionError("Listener failure swallowed");
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void rejectedOutputPersistsUntilDelivery(GameTestHelper h) {
        var holder = stock(2);
        add(holder, Items.IRON_ORE, 1);
        var iron = new ResourceLocation("minecraft:iron_ingot");
        configureLimit(holder, iron, 0, false);
        var engine = new WorkshopEngine(1, () -> {});
        engine.patterns().setStackInSlot(0, pattern(h, SMELTING, grid(Items.IRON_ORE)));
        enable(engine);
        tick(h, engine, holder, 1, 1);
        h.assertTrue(engine.recipe(0).state() == WorkshopRecipe.State.FULL
                && count(holder, Items.IRON_ORE) == 0 && count(holder, Items.IRON_INGOT) == 0
                && holder.getCapacityLeft() == 2, "Rejected output lost its pending batch");
        var saved = engine.save();
        engine = new WorkshopEngine(1, () -> {});
        engine.load(saved);
        configureLimit(holder, iron, TeamTownResourceHolder.ItemLimit.UNLIMITED, false);
        tick(h, engine, holder, 1, 1);
        h.assertTrue(count(holder, Items.IRON_INGOT) == 1, "Unblocked craft did not retry");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void blockedProduction(GameTestHelper h) {
        var warehouse = stock(2);
        var stack = new ItemStack(Items.COAL);
        stack.getOrCreateTag().putInt("batch", 7);
        var key = new ItemStackResourceKey(stack);
        var mine = new MineBaseBuilding(BlockPos.ZERO);
        var buffer = mine.getOutputBuffer();
        buffer.add(key, 3.5);
        try (var outer = warehouse.openTransaction()) {
            buffer.deliver(warehouse, outer);
            h.assertTrue(buffer.amount() == 1.5 && warehouse.get(key) == 2, "Wrong overflow");
        }
        h.assertTrue(buffer.amount() == 3.5 && warehouse.get(key) == 0, "Transfer rollback lost stock");
        buffer.deliver(warehouse);
        var ops = NbtOps.INSTANCE;
        var saved = MineBaseBuilding.CODEC.encodeStart(ops, mine).result().orElseThrow();
        var loaded = MineBaseBuilding.CODEC.parse(ops, saved).result().orElseThrow().getOutputBuffer();
        loaded.deliver(warehouse);
        h.assertTrue(loaded.items().get(key) == 1.5, "Blocked ore lost on reload or retry");
        try (var tx = warehouse.openTransaction()) {
            warehouse.extract(key, 2);
            tx.commit();
        }
        loaded.deliver(warehouse);
        h.assertTrue(!loaded.blocked() && warehouse.get(key) == 1.5, "Retry failed");
        var hunt = new HuntingBaseBuilding(BlockPos.ZERO);
        hunt.getOutputBuffer().add(key, 3);
        var huntTag = HuntingBaseBuilding.CODEC.encodeStart(ops, hunt).result().orElseThrow();
        var pending = HuntingBaseBuilding.CODEC.parse(ops, huntTag).result().orElseThrow().getOutputBuffer();
        configureLimit(warehouse, new ResourceLocation("minecraft:coal"), 0, false);
        pending.deliver(warehouse);
        h.assertTrue(pending.amount() == 3, "Limit lost loot");
        configureLimit(warehouse, new ResourceLocation("minecraft:coal"), 0, true);
        h.assertTrue(warehouse.get(key) == 0 && warehouse.getCapacityLeft() == 2, "Existing fractional excess retained");
        var report = pending.deliver(warehouse);
        h.assertTrue(!pending.blocked() && report.get(0).stored() == 3 && warehouse.get(key) == 0,
                "Warehouse disposal leaked into production");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void warehouseCloseRequiresCommit(GameTestHelper h) {
        var holder = stock(10);
        var coal = new ItemStack(Items.COAL);
        var failure = new IllegalStateException("Simulated failure");
        try (var tx = holder.openTransaction()) {
            holder.insert(coal, 3, false, true);
            tx.commit();
        }
        try (var tx = holder.openTransaction()) {
            holder.insert(coal, 4, false, true);
            throw failure;
        } catch (IllegalStateException ex) {
            if (ex != failure) throw ex;
        }
        h.assertTrue(holder.get(coal) == 3 && holder.getCapacityLeft() == 7,
                "Auto-close lost a commit or retained an exceptional write");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void boundedLevelConsumption(GameTestHelper h) {
        var holder = stock(10);
        var labor = VirtualResourceType.RESEARCH_LABOR;
        try (var tx = holder.openTransaction()) {
            holder.insert(labor.generateAttribute(1), 2);
            holder.insert(labor.generateAttribute(3), 8);
            tx.commit();
        }
        try (var tx = holder.openTransaction()) {
            h.assertTrue(holder.extractLevels(labor, 1, 2, 5, true) == 2, "Counted excluded labor");
        }
        try (var tx = holder.openTransaction()) {
            h.assertTrue(holder.extractLevels(labor, 1, 3, 9, false) == 9
                    && holder.get(labor.generateAttribute(1)) == 1, "Descending consumption or rollback failed");
            tx.commit();
        }
        h.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void rollbackLimitAndStockTogether(GameTestHelper h) {
        var holder = stock(10);
        var id = new ResourceLocation("minecraft:coal");
        var coal = new ItemStack(Items.COAL);
        configureLimit(holder, id, 5, false);
        try (var outer = holder.openTransaction()) {
            try (var child = outer.openChild()) {
                holder.configureLimit(id, 2, true);
                child.commit();
            }
            h.assertTrue(holder.insert(coal, 4, true, true) == 4 && holder.get(coal) == 2,
                    "Nested rule not used for overflow");
            try (var child = outer.openChild()) {
                holder.configureLimit(id, TeamTownResourceHolder.DELETE_LIMIT, false);
                h.assertTrue(!holder.itemLimits().containsKey(id), "Delete left a rule behind");
            }
            h.assertTrue(holder.itemLimits().get(id).destroy(), "Child rollback lost discard rule");
        }
        try (var tx = holder.openTransaction()) {
            h.assertTrue(holder.get(coal) == 0 && holder.getCapacityLeft() == 10
                    && holder.insert(coal, 7, true, true) == 5, "Outer rollback lost original rule or stock");
        }
        h.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void itemLimitOverflow(GameTestHelper h) {
        var holder = stock(6);
        var id = new ResourceLocation("minecraft:coal");
        add(holder, Items.COAL, 2);
        configureLimit(holder, id, 3, false);
        var tagged = new ItemStack(Items.COAL, 4);
        tagged.getOrCreateTag().putInt("batch", 7);
        try (var tx = holder.openTransaction()) {
            h.assertTrue(holder.insert(tagged, 4, true, true) == 1, "Expected partial acceptance");
            tx.commit();
        }
        h.assertTrue(holder.get(tagged) == 1,
                "NBT variants bypassed the shared maximum");
        configureLimit(holder, id, 1, false);
        h.assertTrue(holder.getCapacityLeft() == 3, "Reject mode deleted existing items");
        try (var outer = holder.openTransaction()) {
            try (var child = outer.openChild()) {
                holder.configureLimit(id, 0, true);
                child.commit();
            }
            h.assertTrue(holder.getCapacityLeft() == 6 && holder.get(tagged) == 0, "Zero limit did not clear stock");
        }
        h.assertTrue(!holder.itemLimits().get(id).destroy() && holder.getCapacityLeft() == 3
                && count(holder, Items.COAL) == 2 && holder.get(tagged) == 1, "Discard rollback lost stock or rule");
        configureLimit(holder, id, 1, true);
        h.assertTrue(count(holder, Items.COAL) == 0 && holder.get(tagged) == 1 && holder.getCapacityLeft() == 5
                && acceptOverflow(holder, tagged) && holder.get(tagged) == 1, "Failed to trim or discard excess");
        configureLimit(holder, id, 9, true);
        try (var tx = holder.openTransaction()) {
            h.assertTrue(holder.insert(tagged, 6, true, true) == 5, "Global overflow destroyed");
        }
        configureLimit(holder, id, 4, true);
        var adapter = new TownWorkshopStock(holder);
        h.assertTrue(adapter.exchange(List.of(), List.of(tagged)) && holder.get(tagged) == 4,
                "Workshop failed to discard overflow");
        var codec = TeamTownResourceHolder.CODEC;
        var ops = NbtOps.INSTANCE;
        var saved = codec.encodeStart(ops, holder).result().orElseThrow();
        var restored = codec.parse(ops, saved).result().orElseThrow();
        h.assertTrue(restored.itemLimits().equals(holder.itemLimits()), "Lost overflow policy");
        configureLimit(restored, id, TeamTownResourceHolder.DELETE_LIMIT, false);
        add(restored, Items.COAL, 2);
        h.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void unlimitedItemRuleSurvivesEmptyWarehouse(GameTestHelper h) {
        var holder = stock(6);
        var id = new ResourceLocation("minecraft:coal");
        configureLimit(holder, id, 0, true);
        configureLimit(holder, id, TeamTownResourceHolder.ItemLimit.UNLIMITED, true);
        var codec = TeamTownResourceHolder.CODEC;
        var saved = codec.encodeStart(NbtOps.INSTANCE, holder).result().orElseThrow();
        var restored = codec.parse(NbtOps.INSTANCE, saved).result().orElseThrow();
        var rule = restored.itemLimits().get(id);
        h.assertTrue(rule != null && rule.maximum() == TeamTownResourceHolder.ItemLimit.UNLIMITED
                && !rule.destroy(), "Unlimited rule lost or still discarding");
        try (var tx = restored.openTransaction()) {
            h.assertTrue(restored.insert(new ItemStack(Items.COAL), 7, true, true) == 6,
                    "Unlimited rule must only respect warehouse capacity");
            tx.commit();
        }
        configureLimit(restored, id, TeamTownResourceHolder.DELETE_LIMIT, true);
        h.assertTrue(!restored.itemLimits().containsKey(id) && count(restored, Items.COAL) == 6,
                "Deleting a rule must leave stock intact");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void legacyWarehouseRoundTrip(GameTestHelper h) throws Exception {
        var old = TagParser.parseTag("""
                {itemResources:[{itemStack:{itemStack:{id:"minecraft:coal",Count:1b,tag:{batch:7}}},amount:3.0d}],
                 virtualResources:[{virtualKey:{type:"max_capacity"},amount:12.0d}]}
                """);
        var codec = TeamTownResourceHolder.CODEC;
        var ops = NbtOps.INSTANCE;
        var holder = codec.parse(ops, old).result().orElseThrow();
        var coal = new ItemStack(Items.COAL);
        coal.getOrCreateTag().putInt("batch", 7);
        var key = new ItemStackResourceKey(coal);
        try (var tx = holder.openTransaction()) {
            h.assertTrue(holder.getCapacityLeft() == 9 && holder.extract(key, 2).amount() == 2, "Split inventory lost");
        }
        var unified = (CompoundTag) codec.encodeStart(ops, holder).result().orElseThrow();
        h.assertTrue(unified.contains("resources") && !unified.contains("itemResources")
                && !unified.contains("virtualResources"), "Legacy maps written twice");
        unified.remove("demandOrders");
        var restored = codec.parse(ops, unified).result().orElseThrow();
        h.assertTrue(restored.demands.order(TownDemand.FOOD).isEmpty(), "Old save restricted food");
        try (var tx = restored.openTransaction()) {
            h.assertTrue(restored.get(key) == 3 && restored.getOccupiedCapacity() == 3, "Rollback or capacity lost");
            restored.extract(key, 1);
            tx.commit();
        }
        var saved = codec.encodeStart(ops, restored).result().orElseThrow();
        var reopened = codec.parse(ops, saved).result().orElseThrow();
        h.assertTrue(reopened.get(key) == 2 && reopened.getCapacityLeft() == 10, "Commit lost");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void warehouseUndoOrder(GameTestHelper h) {
        var holder = stock(10);
        var coal = new ItemStack(Items.COAL);
        var key = new ItemStackResourceKey(coal);
        try {
            holder.insert(coal, 1, false, true);
            throw new AssertionError("Write outside transaction");
        } catch (IllegalStateException expected) {
            h.assertTrue(holder.get(key) == 0, "Rejected write leaked");
        }
        try (var outer = holder.openTransaction()) {
            holder.insert(coal, 4, false, true);
            try (var inner = outer.openChild()) {
                holder.extract(key, 3);
                holder.insert(coal, 6, false, true);
                h.assertTrue(holder.get(key) == 7 && holder.getCapacityLeft() == 3, "Writes not visible");
            }
            h.assertTrue(holder.get(key) == 4 && holder.getCapacityLeft() == 6, "Wrong inner rollback order");
            try (var inner = outer.openChild()) {
                holder.applySyncEntry(key, 9);
                holder.setOccupiedCapacity(9);
                inner.commit();
            }
            holder.extract(key, 2);
        }
        h.assertTrue(!holder.getAllResources().containsKey(key) && holder.getCapacityLeft() == 10,
                "Outer rollback did not restore the original inventory");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void foodPriorityBeforeTier(GameTestHelper h) {
        var zero = ResidentNutrition.NutritionIntake.ZERO;
        var low = new ResidentPublicMenuModel.Candidate<>("low", "low", 0, 1, 1, zero, 0);
        var high = new ResidentPublicMenuModel.Candidate<>("high", "high", 4, 2, 1, zero, 1);
        var plan = ResidentPublicMenuModel.plan(2, 1, List.of(high, low), List.of(), null);
        h.assertTrue(plan.itemAmounts().equals(Map.of("low", 1.0, "high", 1.0)), "Food priority ignored");
        var normal = new ResidentPublicMenuModel.Candidate<>("high", "high", 4, 2, 1, zero);
        var original = ResidentPublicMenuModel.plan(2, 1, List.of(normal, low), List.of(), null);
        h.assertTrue(original.itemAmounts().equals(Map.of("high", 2.0)), "Default tier lost");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void demandOrderRoundTrip(GameTestHelper h) {
        var holder = stock(4);
        var coal = new ItemStackResourceKey(Items.COAL);
        var charcoal = new ItemStackResourceKey(Items.CHARCOAL);
        holder.demands.set(TownDemand.FUEL, List.of(new ResourceLocation("minecraft:charcoal"),
                new ResourceLocation("minecraft:coal")));
        holder.demands.set(TownDemand.FOOD, List.of());
        add(holder, Items.COAL, 2);
        add(holder, Items.CHARCOAL, 1);
        add(holder, Items.STICK, 1);
        h.assertTrue(TownDemand.FUEL.available(holder) == 3
                && TownDemand.FUEL.supplies(holder).get(0).key().equals(charcoal), "Wrong virtual fuel supply");
        try (var tx = holder.openTransaction()) {
            holder.extract(charcoal, 1);
            h.assertTrue(TownDemand.FUEL.available(holder) == 2, "Stale supply during transaction");
        }
        h.assertTrue(TownDemand.FUEL.available(holder) == 3, "Supply did not recover");
        var codec = TeamTownResourceHolder.CODEC;
        var ops = NbtOps.INSTANCE;
        var saved = codec.encodeStart(ops, holder).result().orElseThrow();
        var loaded = codec.parse(ops, saved).result().orElseThrow();
        var adapter = new TownWorkshopStock(loaded);
        h.assertTrue(adapter.fuelPriority(charcoal) == 0 && adapter.fuelPriority(coal) == 1, "Fuel order lost");
        h.assertTrue(loaded.demands.priority(TownDemand.FOOD, coal) == 0, "Empty list restricted food");
        loaded.demands.reset(TownDemand.FUEL);
        h.assertTrue(adapter.fuelPriority(coal) == 0 && holder.demands.priority(TownDemand.FUEL, coal) == 1,
                "Reset affected another warehouse");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void callerDecidesPartialExtraction(GameTestHelper h) {
        var holder = stock(4);
        add(holder, Items.COAL, 1);
        add(holder, Items.STICK, 2);
        var adapter = new TownWorkshopStock(holder);
        var inputs = List.of(new ItemStack(Items.COAL), new ItemStack(Items.STICK, 3));
        h.assertTrue(!adapter.exchange(inputs, List.of()), "Workshop accepted partial payment");
        h.assertTrue(count(holder, Items.COAL) == 1 && count(holder, Items.STICK) == 2
                && holder.getCapacityLeft() == 1, "Partial payment did not roll back");
        var key = new ItemStackResourceKey(new ItemStack(Items.STICK));
        try (var tx = holder.openTransaction()) {
            var taken = holder.extract(key, 3);
            h.assertTrue(taken.key().equals(key) && taken.amount() == 2, "Wrong extraction result");
            h.assertTrue(holder.extract(key, 1).amount() == 0, "Empty stock charged twice");
            tx.commit();
        }
        h.assertTrue(count(holder, Items.STICK) == 0 && holder.getCapacityLeft() == 3, "Partial commit lost");
        var capacity = VirtualResourceType.MAX_CAPACITY.generateAttribute(0);
        try (var tx = holder.openTransaction()) {
            var taken = holder.extract(capacity, 6);
            h.assertTrue(taken.key().equals(capacity) && taken.amount() == 4, "Wrong virtual extraction");
        }
        h.assertTrue(holder.get(capacity) == 4, "Virtual rollback failed");
        h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void warehouseTransactions(GameTestHelper h) {
        var holder = stock(2);
        add(holder, Items.COAL, 1);
        var adapter = new TownWorkshopStock(holder);
        var inputs = List.of(new ItemStack(Items.COAL));
        var outputs = List.of(new ItemStack(Items.STICK));
        List<Object> events = new ArrayList<>();
        holder.setChangeListener(events::add);
        h.assertTrue(!adapter.exchange(inputs, List.of(new ItemStack(Items.STICK), new ItemStack(Items.APPLE, 2))),
                "Accepted overflowing second output");
        h.assertTrue(count(holder, Items.COAL) == 1 && count(holder, Items.STICK) == 0
                && holder.getCapacityLeft() == 1 && events.isEmpty(), "Failed exchange leaked changes");
        try (var outer = holder.openTransaction()) {
            h.assertTrue(adapter.exchange(inputs, outputs, outer), "Nested exchange failed");
            h.assertTrue(count(holder, Items.STICK) == 1 && events.isEmpty(), "Nested commit published early");
        }
        h.assertTrue(count(holder, Items.COAL) == 1 && count(holder, Items.STICK) == 0 && events.isEmpty(),
                "Outer rollback lost original stock");
        h.assertTrue(adapter.exchange(inputs, outputs) && events.size() == 2, "Expected two committed changes");
        h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void birchLogTagKeepsRecipe(GameTestHelper h) {
        var player = net.minecraftforge.common.util.FakePlayerFactory.getMinecraft(h.getLevel());
        var menu = new PatternWorkbenchMenu(79, player.getInventory());
        menu.setCarried(new ItemStack(Items.BIRCH_LOG, 16));
        menu.clicked(4, 0, net.minecraft.world.inventory.ClickType.PICKUP, player);
        menu.setCarried(ItemStack.EMPTY);
        var logs = new ResourceLocation("minecraft", "logs");
        var preview = menu.getSlot(PatternWorkbenchMenu.PREVIEW_SLOT);
        h.assertTrue(preview.getItem().is(Items.BIRCH_PLANKS), "No exact birch preview");
        do {
            menu.clicked(4, 0, net.minecraft.world.inventory.ClickType.PICKUP, player);
            h.assertTrue(menu.selectedTag(4).isPresent(), "Missing logs tag");
            h.assertTrue(ItemStack.matches(preview.getItem(), new ItemStack(Items.BIRCH_PLANKS, 4)), "Tag changed preview");
        } while (!menu.selectedTag(4).orElseThrow().equals(logs));
        menu.getSlot(9).set(new ItemStack(FHItems.TOWN_PATTERN.get()));
        h.assertTrue(menu.clickMenuButton(player, 1), "Could not record birch log");
        var written = menu.getSlot(10).getItem();
        var data = PatternData.read(written).orElseThrow();
        h.assertTrue(data.inputs().get(4).stack().is(Items.BIRCH_LOG) && data.inputs().get(4).tag().orElseThrow().equals(logs)
                && data.recipe().equals(new ResourceLocation("minecraft", "birch_planks"))
                && ItemStack.matches(data.outputs().get(0), preview.getItem()), "Lost concrete birch recipe");
        var stock = stock(100);
        add(stock, Items.OAK_LOG, 1);
        var engine = new WorkshopEngine(1, () -> {});
        engine.patterns().setStackInSlot(0, written);
        enable(engine);
        tick(h, engine, stock, 1, 1);
        h.assertTrue(count(stock, Items.OAK_LOG) == 1 && count(stock, Items.BIRCH_PLANKS) == 0
                && count(stock, Items.OAK_PLANKS) == 0, "Broad tag changed recipe");
        add(stock, Items.STRIPPED_BIRCH_LOG, 1);
        tick(h, engine, stock, 1, 1);
        h.assertTrue(count(stock, Items.STRIPPED_BIRCH_LOG) == 0 && count(stock, Items.BIRCH_PLANKS) == 4
                && count(stock, Items.OAK_LOG) == 1, "Did not select compatible birch substitute");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void missingTagRetainsExactItemMatching(GameTestHelper h) {
        ItemStack recorded = pattern(h, SMELTING, grid(Items.IRON_ORE));
        var input = PatternData.read(recorded).orElseThrow().inputs().get(0);
        h.assertTrue(input.tag().isEmpty(), "Missing tag interpreted as an actual tag");
        h.assertTrue(input.matches(new ItemStack(Items.IRON_ORE)), "Exact input stopped matching");
        h.assertTrue(!input.matches(new ItemStack(Items.GOLD_ORE)), "Exact input matched wrong item");
        h.succeed();
    }
    /** Menu synchronization can observe a successful edit before the next block tick. */
    @GameTest(template = "phase0a_empty")
    public static void configurationPreservesScheduledStatus(GameTestHelper h) {
        var stock = stock(100);
        add(stock, Items.OAK_LOG, 4);
        var engine = new WorkshopEngine(1, () -> {});
        engine.patterns().setStackInSlot(0, pattern(h, PatternTypes.CRAFTING, grid(Items.OAK_LOG)));
        var recipe = engine.recipe(0);
        tick(h, engine, stock, 0, 20);
        h.assertTrue(recipe.state() == WorkshopRecipe.State.OFF, "Disabled pattern exposed worker status");
        enable(engine);
        h.assertTrue(recipe.state() == WorkshopRecipe.State.NO_WORKERS, "Enabling lost the zero-worker result");
        h.assertTrue(configure(engine, 0, false, 0, 1) && recipe.state() == WorkshopRecipe.State.NO_WORKERS,
                "Input edit changed the badge before scheduling");
        h.assertTrue(configure(engine, 0, true, 0, 8) && recipe.state() == WorkshopRecipe.State.NO_WORKERS,
                "Output edit changed the badge before scheduling");
        tick(h, engine, stock, 0, 20);
        h.assertTrue(recipe.state() == WorkshopRecipe.State.NO_WORKERS && recipe.progress() == 0,
                "Unstaffed pattern changed state or progressed");
        tick(h, engine, stock, 1, 20);
        h.assertTrue(configure(engine, 0, true, 0, 9) && recipe.state() == WorkshopRecipe.State.RUNNING
                && recipe.threads() == 1 && recipe.progress() == 1, "Edit interrupted an allocated batch");
        var settings = recipe.save();
        h.assertTrue(engine.confirm(0, recipe.revision(), settings.getIntArray("Minimums"),
                settings.getIntArray("Maximums"), false), "Could not disable pattern");
        enable(engine);
        h.assertTrue(recipe.state() == WorkshopRecipe.State.OFF && recipe.threads() == 0,
                "Same-tick restart showed a released line");
        tick(h, engine, stock, 1, 20);
        h.assertTrue(recipe.state() == WorkshopRecipe.State.RUNNING && recipe.progress() == 2,
                "Restart did not resume the batch");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void bothThresholdsAndUnlimited(GameTestHelper h) {
        var stock = stock(100); add(stock, Items.IRON_ORE, 4);
        var engine = new WorkshopEngine(1, () -> {});
        engine.patterns().setStackInSlot(0, pattern(h, SMELTING, grid(Items.IRON_ORE)));
        enable(engine);
        tick(h, engine, stock, 0, 20);
        h.assertTrue(engine.recipe(0).state() == WorkshopRecipe.State.NO_WORKERS, "No worker badge");
        configure(engine, 0, false, 0, 5); configure(engine, 0, true, 0, 1);
        tick(h, engine, stock, 20, 20);
        h.assertTrue(count(stock, Items.IRON_INGOT) == 0 && count(stock, Items.IRON_ORE) == 4, "Input minimum ignored");
        h.assertTrue(engine.recipe(0).state() == WorkshopRecipe.State.SHORTAGE, "Expected SHORTAGE badge");
        add(stock, Items.IRON_ORE, 1); tick(h, engine, stock, 20, 20);
        h.assertTrue(count(stock, Items.IRON_INGOT) == 1 && count(stock, Items.IRON_ORE) == 4, "Eligible production missing");
        h.assertTrue(engine.recipe(0).state() == WorkshopRecipe.State.RUNNING, "Expected RUNNING badge");
        configure(engine, 0, false, 0, -1); tick(h, engine, stock, 20, 20);
        h.assertTrue(count(stock, Items.IRON_INGOT) == 2, "Equality should allow one more craft");
        tick(h, engine, stock, 20, 20);
        h.assertTrue(count(stock, Items.IRON_INGOT) == 2, "Output maximum ignored");
        h.assertTrue(engine.recipe(0).state() == WorkshopRecipe.State.LIMIT, "Expected LIMIT badge");
        configure(engine, 0, true, 0, -1); tick(h, engine, stock, 20, 20);
        h.assertTrue(count(stock, Items.IRON_INGOT) == 3 && count(stock, Items.IRON_ORE) == 2, "Unlimited thresholds not applied");
        h.assertTrue(!configure(engine, 0, false, 0, -2), "Invalid limit accepted"); h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void currentOutputStockStopsNextCraft(GameTestHelper h) {
        var stock = stock(100); add(stock, Items.IRON_ORE, 10);
        var engine = new WorkshopEngine(1, () -> {});
        engine.patterns().setStackInSlot(0, pattern(h, SMELTING, grid(Items.IRON_ORE)));
        enable(engine);
        configure(engine, 0, true, 0, 2); tick(h, engine, stock, 100, 20);
        h.assertTrue(count(stock, Items.IRON_INGOT) == 3 && count(stock, Items.IRON_ORE) == 7, "Did not recheck stock within the tick"); h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void zeroLimitAllowsOneBatchFromEmptyStock(GameTestHelper h) {
        var holder = stock(100);
        add(holder, Items.OAK_LOG, 2);
        var engine = new WorkshopEngine(1, () -> {});
        engine.patterns().setStackInSlot(0, pattern(h, PatternTypes.CRAFTING, grid(Items.OAK_LOG)));
        enable(engine);
        configure(engine, 0, true, 0, 0);
        tick(h, engine, holder, 2, 1);
        h.assertTrue(count(holder, Items.OAK_PLANKS) == 4 && count(holder, Items.OAK_LOG) == 1,
                "Zero threshold should allow exactly one batch from empty stock");
        h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void threadsSplitOnlyAcrossReadyPatterns(GameTestHelper h) {
        var stock = stock(100); add(stock, Items.IRON_ORE, 10); add(stock, Items.GOLD_ORE, 10);
        var engine = new WorkshopEngine(3, () -> {});
        engine.patterns().setStackInSlot(0, pattern(h, SMELTING, grid(Items.IRON_ORE)));
        enable(engine);
        engine.patterns().setStackInSlot(1, pattern(h, SMELTING, grid(Items.GOLD_ORE)));
        enable(engine);
        engine.patterns().setStackInSlot(2, pattern(h, SMELTING, grid(Items.IRON_ORE)));
        enable(engine);
        tick(h, engine, stock, 7, 100);
        h.assertTrue(engine.recipe(0).threads() == 3 && engine.recipe(1).threads() == 2 && engine.recipe(2).threads() == 2, "7/3 thread split wrong");
        h.assertTrue(engine.recipe(0).progress() == 3 && engine.recipe(1).progress() == 2, "Threads did not advance work");
        configure(engine, 1, false, 0, 50); tick(h, engine, stock, 7, 100);
        h.assertTrue(engine.recipe(1).threads() == 2 && count(stock, Items.GOLD_ORE) == 9,
                "Changed minimum stopped or recharged a paid batch");
        tick(h, engine, stock, 7, 4);
        tick(h, engine, stock, 7, 100);
        h.assertTrue(engine.recipe(0).threads() == 4 && engine.recipe(1).threads() == 0 && engine.recipe(2).threads() == 3, "Blocked pattern kept threads");
        tick(h, engine, stock, 1, 100);
        h.assertTrue(engine.recipe(0).threads() == 1 && engine.recipe(2).threads() == 0, "Small thread budget exceeded");
        h.assertTrue(engine.recipe(2).state() == WorkshopRecipe.State.WAITING, "Unallocated ready pattern lost its waiting badge");
        h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void sharedIngredientsNeverDoubleSpent(GameTestHelper h) {
        var stock = stock(100); add(stock, Items.IRON_ORE, 1);
        var engine = new WorkshopEngine(2, () -> {});
        ItemStack pattern = pattern(h, SMELTING, grid(Items.IRON_ORE));
        engine.patterns().setStackInSlot(0, pattern.copy()); engine.patterns().setStackInSlot(1, pattern.copy());
        enable(engine);
        tick(h, engine, stock, 2, 1);
        h.assertTrue(count(stock, Items.IRON_INGOT) == 1 && count(stock, Items.IRON_ORE) == 0, "Shared input duplicated or stock went negative");
        tick(h, engine, stock, 2, 1);
        h.assertTrue(count(stock, Items.IRON_INGOT) == 1 && engine.recipe(0).threads() == 0, "Unlimited minimum invented ingredients"); h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void fullWarehouseCanReplaceConsumedItems(GameTestHelper h) {
        var stock = stock(1); add(stock, Items.IRON_ORE, 1);
        var engine = new WorkshopEngine(1, () -> {});
        engine.patterns().setStackInSlot(0, pattern(h, SMELTING, grid(Items.IRON_ORE)));
        enable(engine);
        tick(h, engine, stock, 1, 1);
        h.assertTrue(count(stock, Items.IRON_INGOT) == 1 && stock.getOccupiedCapacity() == 1, "Net capacity accounting incorrect"); h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void tagsUseActualWarehouseMaterials(GameTestHelper h) {
        var stock = stock(100); add(stock, Items.SPRUCE_PLANKS, 2);
        var engine = new WorkshopEngine(1, () -> {});
        engine.patterns().setStackInSlot(0, pattern(h, PatternTypes.CRAFTING, grid(Items.OAK_PLANKS, Items.AIR, Items.AIR, Items.OAK_PLANKS), 0, 3));
        enable(engine);
        tick(h, engine, stock, 1, 1);
        h.assertTrue(count(stock, Items.STICK) == 4 && count(stock, Items.SPRUCE_PLANKS) == 0 && count(stock, Items.OAK_PLANKS) == 0, "Tag did not consume actual substitute"); h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void repeatedTagFillsChestWithoutDoubleSpending(GameTestHelper h) {
        var holder = stock(100);
        add(holder, Items.OAK_PLANKS, 3);
        add(holder, Items.SPRUCE_PLANKS, 2);
        add(holder, Items.BIRCH_PLANKS, 2);
        var engine = new WorkshopEngine(1, () -> {});
        var inputs = grid(Items.OAK_PLANKS, Items.OAK_PLANKS, Items.OAK_PLANKS,
                Items.OAK_PLANKS, Items.AIR, Items.OAK_PLANKS, Items.OAK_PLANKS, Items.OAK_PLANKS, Items.OAK_PLANKS);
        engine.patterns().setStackInSlot(0, pattern(h, PatternTypes.CRAFTING, inputs, 0, 1, 2, 3, 5, 6, 7, 8));
        enable(engine);
        tick(h, engine, holder, 1, 1);
        h.assertTrue(holder.getOccupiedCapacity() == 7 && count(holder, Items.CHEST) == 0, "Spent incomplete inputs");
        add(holder, Items.BIRCH_PLANKS, 1);
        add(holder, Items.CHEST, 1);
        configure(engine, 0, true, 0, 0);
        tick(h, engine, holder, 1, 1);
        h.assertTrue(engine.recipe(0).state() == WorkshopRecipe.State.LIMIT
                && holder.getOccupiedCapacity() == 9, "Output cap consumed planks");
        configure(engine, 0, true, 0, 1);
        tick(h, engine, holder, 1, 1);
        h.assertTrue(count(holder, Items.CHEST) == 2 && holder.getOccupiedCapacity() == 2, "Mixed chest failed");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void workshopChecksSubstitutionAtStartAndCraftsAtCompletion(GameTestHelper h) {
        var type = new ResourceLocation("frostedheart_tests", "deferred_recipe_check");
        class Counter implements PatternTypes.Recorder {
            int previews, simulations;
            @Override public Optional<PatternTypes.Simulation> simulate(net.minecraft.server.level.ServerLevel level,
                                                                         List<ItemStack> inputs) {
                simulations++;
                return Optional.of(new PatternTypes.Simulation(type, List.of(new ItemStack(Items.STICK))));
            }
            @Override public ItemStack preview(net.minecraft.server.level.ServerLevel level, List<ItemStack> inputs) {
                previews++;
                return new ItemStack(Items.STICK);
            }
        }
        var counter = new Counter();
        PatternTypes.register(type, counter);
        var holder = stock(10);
        add(holder, Items.OAK_PLANKS, 1);
        add(holder, Items.SPRUCE_PLANKS, 1);
        var engine = new WorkshopEngine(1, () -> {});
        engine.patterns().setStackInSlot(0, pattern(h, type, grid(Items.OAK_PLANKS), 0));
        enable(engine);
        counter.simulations = 0;
        tick(h, engine, holder, 1, 2);
        h.assertTrue(counter.previews == 0 && counter.simulations == 0, "Early recipe check");
        tick(h, engine, holder, 1, 2);
        h.assertTrue(counter.previews == 0 && counter.simulations == 1, "Recorded material previewed");
        tick(h, engine, holder, 1, 2);
        h.assertTrue(counter.previews == 1 && counter.simulations == 1, "Expected substitute check only at start");
        tick(h, engine, holder, 1, 2);
        h.assertTrue(counter.previews == 1 && counter.simulations == 2 && count(holder, Items.STICK) == 2,
                "Expected one substitute preview and one simulation per completed craft");
        h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void onlyAllocatedPatternsWithdrawMaterials(GameTestHelper h) {
        class CountingStock extends TeamTownResourceHolder {
            int selections;
            CountingStock() { super(Map.of(VirtualResourceType.MAX_CAPACITY.generateAttribute(0), 20.0)); }
            @Override public List<ItemStackResourceKey> matchingItems(net.minecraft.tags.TagKey<Item> tag) {
                selections++;
                return super.matchingItems(tag);
            }
        }
        var holder = new CountingStock();
        add(holder, Items.OAK_PLANKS, 2);
        var engine = new WorkshopEngine(2, () -> {});
        var sticks = pattern(h, PatternTypes.CRAFTING, grid(Items.OAK_PLANKS, Items.AIR, Items.AIR, Items.OAK_PLANKS), 0, 3);
        engine.patterns().setStackInSlot(0, sticks.copy());
        engine.patterns().setStackInSlot(1, sticks.copy());
        enable(engine);
        tick(h, engine, holder, 1, 2);
        h.assertTrue(holder.selections == 1 && engine.recipe(0).progress() == 1
                && engine.recipe(1).threads() == 0 && count(holder, Items.OAK_PLANKS) == 0
                && count(holder, Items.STICK) == 0, "Only the assigned slot should hold a batch");
        add(holder, Items.SPRUCE_PLANKS, 2);
        var restored = new WorkshopEngine(2, () -> {});
        restored.load(engine.save());
        tick(h, restored, holder, 0, 2);
        h.assertTrue(restored.recipe(0).progress() == 1 && count(holder, Items.STICK) == 0, "Unstaffed batch advanced");
        tick(h, restored, holder, 1, 2);
        h.assertTrue(holder.selections == 1 && count(holder, Items.STICK) == 4
                && count(holder, Items.SPRUCE_PLANKS) == 2, "Reloaded batch withdrew materials twice");
        h.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void repeatedTagRetriesRejectedPreview(GameTestHelper h) {
        var type = new ResourceLocation("frostedheart_tests", "ordered_planks");
        PatternTypes.register(type, new PatternTypes.Recorder() {
            @Override public Optional<PatternTypes.Simulation> simulate(net.minecraft.server.level.ServerLevel level,
                                                                         List<ItemStack> inputs) {
                return Optional.of(new PatternTypes.Simulation(type, List.of(preview(level, inputs))));
            }
            @Override public ItemStack preview(net.minecraft.server.level.ServerLevel level, List<ItemStack> inputs) {
                return new ItemStack(inputs.get(1).is(Items.OAK_PLANKS) ? Items.STICK : Items.DIAMOND);
            }
        });
        var holder = stock(10);
        add(holder, Items.OAK_PLANKS, 1);
        add(holder, Items.SPRUCE_PLANKS, 1);
        var engine = new WorkshopEngine(1, () -> {});
        engine.patterns().setStackInSlot(0, pattern(h, type, grid(Items.OAK_PLANKS, Items.OAK_PLANKS), 0, 1));
        enable(engine);
        tick(h, engine, holder, 1, 1);
        h.assertTrue(count(holder, Items.STICK) == 1 && holder.getOccupiedCapacity() == 1, "Fallback lost inputs");
        h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void repeatedInputsShareOneMinimum(GameTestHelper h) {
        var item = pattern(h, PatternTypes.CRAFTING, grid(Items.OAK_PLANKS, Items.AIR, Items.AIR, Items.OAK_PLANKS));
        var settings = item.getOrCreateTagElement("WorkshopSettings");
        settings.putIntArray("Minimums", new int[]{2, -1, -1, 5});
        var engine = new WorkshopEngine(1, () -> {});
        engine.patterns().setStackInSlot(0, item);
        var recipe = engine.recipe(0);
        var groups = WorkshopRecipe.ingredients(recipe.pattern);
        h.assertTrue(groups.size() == 1 && groups.get(0).total().getCount() == 2, "Duplicate slots not summed");
        h.assertTrue(recipe.minimum(0) == 5 && recipe.minimum(3) == 5, "Lost strictest legacy limit");
        enable(engine);
        var stock = stock(100);
        add(stock, Items.OAK_PLANKS, 4);
        tick(h, engine, stock, 1, 1);
        h.assertTrue(count(stock, Items.STICK) == 0, "Legacy minimum bypassed");
        add(stock, Items.OAK_PLANKS, 1);
        tick(h, engine, stock, 1, 1);
        h.assertTrue(count(stock, Items.STICK) == 4 && count(stock, Items.OAK_PLANKS) == 3, "Wrong shared gate or consumption");
        h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void cakeRemaindersAreCountedAndLimited(GameTestHelper h) {
        var stock = stock(100); add(stock, Items.MILK_BUCKET, 3); add(stock, Items.SUGAR, 2); add(stock, Items.EGG, 1); add(stock, Items.WHEAT, 3);
        var engine = new WorkshopEngine(1, () -> {});
        engine.patterns().setStackInSlot(0, pattern(h, PatternTypes.CRAFTING, grid(Items.MILK_BUCKET, Items.MILK_BUCKET, Items.MILK_BUCKET, Items.SUGAR, Items.EGG, Items.SUGAR, Items.WHEAT, Items.WHEAT, Items.WHEAT)));
        enable(engine);
        h.assertTrue(WorkshopRecipe.ingredients(engine.recipe(0).pattern).size() == 4, "Cake should have four input limits");
        var outputs = engine.recipe(0).pattern.outputs(); int bucket = -1;
        for (int i = 0; i < outputs.size(); i++) if (outputs.get(i).is(Items.BUCKET)) { bucket = i; break; }
        h.assertTrue(bucket >= 0, "Fixture lacks bucket output");
        var recipe = engine.recipe(0);
        var products = WorkshopRecipe.products(recipe.pattern);
        h.assertTrue(products.size() == 2 && products.get(1).total().getCount() == 3, "Expected one three-bucket group");
        int[] caps = recipe.save().getIntArray("Maximums");
        caps[bucket] = 5;
        caps[products.get(1).slots().get(1)] = 2;
        engine.confirm(0, recipe.revision(), recipe.save().getIntArray("Minimums"), caps, true);
        for (int slot : products.get(1).slots()) h.assertTrue(recipe.maximum(slot) == 2, "Lost strictest finite cap");
        add(stock, Items.BUCKET, 3);
        tick(h, engine, stock, 1, 1);
        h.assertTrue(count(stock, Items.MILK_BUCKET) == 3 && count(stock, Items.CAKE) == 0, "Duplicate bucket outputs evaded cap");
        configure(engine, 0, true, bucket, 3); tick(h, engine, stock, 1, 1);
        h.assertTrue(count(stock, Items.CAKE) == 1 && count(stock, Items.BUCKET) == 6 && count(stock, Items.MILK_BUCKET) == 0, "Remainders missing"); h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void limitsAndProgressSurviveReloadAndReplacement(GameTestHelper h) {
        var stock = stock(100); add(stock, Items.IRON_ORE, 10);
        var engine = new WorkshopEngine(1, () -> {});
        ItemStack installed = pattern(h, SMELTING, grid(Items.IRON_ORE)); engine.patterns().setStackInSlot(0, installed);
        enable(engine);
        configure(engine, 0, false, 0, 3); configure(engine, 0, true, 0, 6); tick(h, engine, stock, 5, 20);
        var restored = new WorkshopEngine(1, () -> {}); restored.load(engine.save());
        h.assertTrue(restored.recipe(0).minimum(0) == 3 && restored.recipe(0).maximum(0) == 6 && restored.recipe(0).progress() == 5, "Settings or progress lost");
        tick(h, restored, stock, 15, 20);
        h.assertTrue(count(stock, Items.IRON_INGOT) == 1, "Restored work did not complete");
        ItemStack removed = restored.patterns().extractItem(0, 1, false); h.assertTrue(restored.recipe(0) == null, "Removed pattern retained recipe");
        restored.patterns().setStackInSlot(0, removed);
        h.assertTrue(restored.recipe(0).minimum(0) == 3 && restored.recipe(0).maximum(0) == 6 && !restored.recipe(0).runnable() && restored.recipe(0).progress() == 0, "Reinserted settings or work state incorrect");
        h.assertTrue(WorkshopLimit.format(-1).equals("∞") && WorkshopLimit.parse("∞").orElse(0) == -1 && WorkshopLimit.parse("-1").orElse(0) == -1 && WorkshopLimit.parse("-2").isEmpty(), "Infinity mapping incorrect"); h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void overlappingExactAndTagIngredients(GameTestHelper h) {
        ResourceLocation type = new ResourceLocation("frostedheart_tests", "workshop_overlap");
        PatternTypes.register(type, (level, inputs) -> Optional.of(new PatternTypes.Simulation(type, List.of(new ItemStack(Items.DIAMOND)))));
        var stock = stock(100); add(stock, Items.OAK_PLANKS, 1); add(stock, Items.SPRUCE_PLANKS, 1);
        var engine = new WorkshopEngine(1, () -> {});
        engine.patterns().setStackInSlot(0, pattern(h, type, grid(Items.OAK_PLANKS, Items.OAK_PLANKS), 0));
        enable(engine);
        h.assertTrue(WorkshopRecipe.ingredients(engine.recipe(0).pattern).size() == 2, "Exact and tag merged");
        tick(h, engine, stock, 1, 1);
        h.assertTrue(count(stock, Items.DIAMOND) == 1 && count(stock, Items.OAK_PLANKS) == 0 && count(stock, Items.SPRUCE_PLANKS) == 0, "Broad tag stole exact ingredient"); h.succeed();
    }

    static void enable(WorkshopEngine engine) {
        for (int i = 0; i < engine.patterns().getSlots(); i++) {
            var recipe = engine.recipe(i);
            if (recipe != null && !recipe.runnable()) {
                var settings = recipe.save();
                engine.confirm(i, recipe.revision(), settings.getIntArray("Minimums"), settings.getIntArray("Maximums"), true);
            }
        }
    }
    private static boolean configure(WorkshopEngine engine, int slot, boolean output, int index, int limit) {
        var recipe = engine.recipe(slot);
        var state = recipe.save();
        int[] min = state.getIntArray("Minimums"), max = state.getIntArray("Maximums");
        var groups = output ? WorkshopRecipe.products(recipe.pattern) : WorkshopRecipe.ingredients(recipe.pattern);
        for (var group : groups) if (group.slots().contains(index))
            for (int slotIndex : group.slots()) (output ? max : min)[slotIndex] = limit;
        return engine.confirm(slot, recipe.revision(), min, max, true);
    }

    @GameTest(template = "phase0a_empty")
    public static void powerAndPortableLimits(GameTestHelper h) {
        var engine = new WorkshopEngine(2, () -> {});
        var stock = stock(100);
        add(stock, Items.IRON_ORE, 10);
        var fresh = pattern(h, SMELTING, grid(Items.IRON_ORE));
        engine.patterns().setStackInSlot(0, fresh.copy());
        tick(h, engine, stock, 20, 20);
        var recipe = engine.recipe(0);
        h.assertTrue(recipe.threads() == 0 && count(stock, Items.IRON_ORE) == 10, "new pattern started automatically");
        h.assertTrue(engine.recipe(0).state() == WorkshopRecipe.State.OFF, "Expected OFF badge");
        long revision = recipe.revision();
        int[] min = recipe.save().getIntArray("Minimums");
        min[0] = 5;
        h.assertTrue(!engine.confirm(0, revision, min, new int[]{-2}, true) && recipe.minimum(0) == -1, "partial apply");
        h.assertTrue(engine.confirm(0, revision, min, new int[]{2}, false), "disable");
        h.assertTrue(!engine.confirm(0, revision, min, new int[]{3}, true), "stale draft");
        tick(h, engine, stock, 20, 20);
        h.assertTrue(count(stock, Items.IRON_ORE) == 10, "disabled recipe ran");
        h.assertTrue(engine.confirm(0, recipe.revision(), min, new int[]{2}, true), "switch on");
        h.assertTrue(recipe.state() == WorkshopRecipe.State.OFF, "Enabling exposed a disabled slot as blocked");
        engine.load(engine.save());
        h.assertTrue(engine.recipe(0).runnable() && engine.recipe(0).state() == WorkshopRecipe.State.OFF,
                "Loaded installation reported a line status before scheduling");
        tick(h, engine, stock, 0, 20);
        h.assertTrue(engine.recipe(0).state() == WorkshopRecipe.State.NO_WORKERS, "Loaded installation ignored staffing");
        engine.patterns().setStackInSlot(1, engine.patterns().extractItem(0, 1, false));
        engine.patterns().setStackInSlot(0, fresh);
        h.assertTrue(engine.recipe(0).minimum(0) == -1 && engine.recipe(1).minimum(0) == 5
                && engine.recipe(1).maximum(0) == 2 && !engine.recipe(1).save().getBoolean("Enabled"), "portable limits");
        engine.load(engine.save());
        h.assertTrue(!engine.recipe(0).runnable() && !engine.recipe(1).runnable(), "load started disabled pattern");
        h.succeed();
    }
}
