package com.teammoeg.frostedheart.content.town;

import java.util.*;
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
        if (!new TownResourceManager(stock).addIfHaveCapacity(new ItemStack(item), amount).allSuccess()) throw new AssertionError("Stock fixture full");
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
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void missingTagRetainsExactItemMatching(GameTestHelper h) {
        ItemStack recorded = pattern(h, SMELTING, grid(Items.IRON_ORE));
        var input = PatternData.read(recorded).orElseThrow().inputs().get(0);
        h.assertTrue(input.tag().isEmpty(), "Missing tag interpreted as an actual tag");
        h.assertTrue(input.matches(new ItemStack(Items.IRON_ORE)), "Exact input stopped matching");
        h.assertTrue(!input.matches(new ItemStack(Items.GOLD_ORE)), "Exact input matched wrong item");
        h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void bothThresholdsAndUnlimited(GameTestHelper h) {
        var stock = stock(100); add(stock, Items.IRON_ORE, 4);
        var engine = new WorkshopEngine(1, () -> {});
        engine.patterns().setStackInSlot(0, pattern(h, SMELTING, grid(Items.IRON_ORE)));
        engine.configure(0, false, 0, 5); engine.configure(0, true, 0, 1);
        tick(h, engine, stock, 20, 20);
        h.assertTrue(count(stock, Items.IRON_INGOT) == 0 && count(stock, Items.IRON_ORE) == 4, "Input minimum ignored");
        add(stock, Items.IRON_ORE, 1); tick(h, engine, stock, 20, 20);
        h.assertTrue(count(stock, Items.IRON_INGOT) == 1 && count(stock, Items.IRON_ORE) == 4, "Eligible production missing");
        engine.configure(0, false, 0, -1); tick(h, engine, stock, 20, 20);
        h.assertTrue(count(stock, Items.IRON_INGOT) == 1, "Output maximum ignored");
        engine.configure(0, true, 0, -1); tick(h, engine, stock, 20, 20);
        h.assertTrue(count(stock, Items.IRON_INGOT) == 2 && count(stock, Items.IRON_ORE) == 3, "Unlimited thresholds not applied");
        h.assertTrue(!engine.configure(0, false, 0, -2), "Invalid limit accepted"); h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void projectedOutputCeilingStopsBatch(GameTestHelper h) {
        var stock = stock(100); add(stock, Items.IRON_ORE, 10);
        var engine = new WorkshopEngine(1, () -> {});
        engine.patterns().setStackInSlot(0, pattern(h, SMELTING, grid(Items.IRON_ORE)));
        engine.configure(0, true, 0, 2); tick(h, engine, stock, 100, 20);
        h.assertTrue(count(stock, Items.IRON_INGOT) == 2 && count(stock, Items.IRON_ORE) == 8, "Batch overshot ceiling or lost input"); h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void threadsSplitOnlyAcrossReadyPatterns(GameTestHelper h) {
        var stock = stock(100); add(stock, Items.IRON_ORE, 10); add(stock, Items.GOLD_ORE, 10);
        var engine = new WorkshopEngine(3, () -> {});
        engine.patterns().setStackInSlot(0, pattern(h, SMELTING, grid(Items.IRON_ORE)));
        engine.patterns().setStackInSlot(1, pattern(h, SMELTING, grid(Items.GOLD_ORE)));
        engine.patterns().setStackInSlot(2, pattern(h, SMELTING, grid(Items.IRON_ORE)));
        tick(h, engine, stock, 7, 100);
        h.assertTrue(engine.recipe(0).threads() == 3 && engine.recipe(1).threads() == 2 && engine.recipe(2).threads() == 2, "7/3 thread split wrong");
        h.assertTrue(engine.recipe(0).progress() == 3 && engine.recipe(1).progress() == 2, "Threads did not advance work");
        engine.configure(1, false, 0, 50); tick(h, engine, stock, 7, 100);
        h.assertTrue(engine.recipe(0).threads() == 4 && engine.recipe(1).threads() == 0 && engine.recipe(2).threads() == 3, "Blocked pattern kept threads");
        tick(h, engine, stock, 1, 100);
        h.assertTrue(engine.recipe(0).threads() == 1 && engine.recipe(2).threads() == 0, "Small thread budget exceeded"); h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void sharedIngredientsNeverDoubleSpent(GameTestHelper h) {
        var stock = stock(100); add(stock, Items.IRON_ORE, 1);
        var engine = new WorkshopEngine(2, () -> {});
        ItemStack pattern = pattern(h, SMELTING, grid(Items.IRON_ORE));
        engine.patterns().setStackInSlot(0, pattern.copy()); engine.patterns().setStackInSlot(1, pattern.copy());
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
        tick(h, engine, stock, 1, 1);
        h.assertTrue(count(stock, Items.IRON_INGOT) == 1 && stock.getOccupiedCapacity() == 1, "Net capacity accounting incorrect"); h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void tagsUseActualWarehouseMaterials(GameTestHelper h) {
        var stock = stock(100); add(stock, Items.SPRUCE_PLANKS, 2);
        var engine = new WorkshopEngine(1, () -> {});
        engine.patterns().setStackInSlot(0, pattern(h, PatternTypes.CRAFTING, grid(Items.OAK_PLANKS, Items.AIR, Items.AIR, Items.OAK_PLANKS), 0, 3));
        tick(h, engine, stock, 1, 1);
        h.assertTrue(count(stock, Items.STICK) == 4 && count(stock, Items.SPRUCE_PLANKS) == 0 && count(stock, Items.OAK_PLANKS) == 0, "Tag did not consume actual substitute"); h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void cakeRemaindersAreCountedAndLimited(GameTestHelper h) {
        var stock = stock(100); add(stock, Items.MILK_BUCKET, 3); add(stock, Items.SUGAR, 2); add(stock, Items.EGG, 1); add(stock, Items.WHEAT, 3);
        var engine = new WorkshopEngine(1, () -> {});
        engine.patterns().setStackInSlot(0, pattern(h, PatternTypes.CRAFTING, grid(Items.MILK_BUCKET, Items.MILK_BUCKET, Items.MILK_BUCKET, Items.SUGAR, Items.EGG, Items.SUGAR, Items.WHEAT, Items.WHEAT, Items.WHEAT)));
        var outputs = engine.recipe(0).pattern.outputs(); int bucket = -1;
        for (int i = 0; i < outputs.size(); i++) if (outputs.get(i).is(Items.BUCKET)) { bucket = i; break; }
        h.assertTrue(bucket >= 0, "Fixture lacks bucket output");
        engine.configure(0, true, bucket, 2); tick(h, engine, stock, 1, 1);
        h.assertTrue(count(stock, Items.MILK_BUCKET) == 3 && count(stock, Items.CAKE) == 0, "Duplicate bucket outputs evaded cap");
        engine.configure(0, true, bucket, 3); tick(h, engine, stock, 1, 1);
        h.assertTrue(count(stock, Items.CAKE) == 1 && count(stock, Items.BUCKET) == 3 && count(stock, Items.MILK_BUCKET) == 0, "Remainders missing"); h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void limitsAndProgressSurviveReloadAndReplacement(GameTestHelper h) {
        var stock = stock(100); add(stock, Items.IRON_ORE, 10);
        var engine = new WorkshopEngine(1, () -> {});
        ItemStack installed = pattern(h, SMELTING, grid(Items.IRON_ORE)); engine.patterns().setStackInSlot(0, installed);
        engine.configure(0, false, 0, 3); engine.configure(0, true, 0, 6); tick(h, engine, stock, 5, 20);
        var restored = new WorkshopEngine(1, () -> {}); restored.load(engine.save());
        h.assertTrue(restored.recipe(0).minimum(0) == 3 && restored.recipe(0).maximum(0) == 6 && restored.recipe(0).progress() == 5, "Settings or progress lost");
        tick(h, restored, stock, 15, 20);
        h.assertTrue(count(stock, Items.IRON_INGOT) == 1, "Restored work did not complete");
        restored.patterns().extractItem(0, 1, false); h.assertTrue(restored.recipe(0) == null, "Removed pattern retained recipe");
        restored.patterns().setStackInSlot(0, installed.copy());
        h.assertTrue(restored.recipe(0).minimum(0) == -1 && restored.recipe(0).progress() == 0, "Replacement inherited old configuration");
        h.assertTrue(WorkshopLimit.format(-1).equals("∞") && WorkshopLimit.parse("∞").orElse(0) == -1 && WorkshopLimit.parse("-1").orElse(0) == -1 && WorkshopLimit.parse("-2").isEmpty(), "Infinity mapping incorrect"); h.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void overlappingExactAndTagIngredients(GameTestHelper h) {
        ResourceLocation type = new ResourceLocation("frostedheart_tests", "workshop_overlap");
        PatternTypes.register(type, (level, inputs) -> Optional.of(new PatternTypes.Simulation(type, List.of(new ItemStack(Items.DIAMOND)))));
        var stock = stock(100); add(stock, Items.OAK_PLANKS, 1); add(stock, Items.SPRUCE_PLANKS, 1);
        var engine = new WorkshopEngine(1, () -> {});
        engine.patterns().setStackInSlot(0, pattern(h, type, grid(Items.OAK_PLANKS, Items.OAK_PLANKS), 0));
        tick(h, engine, stock, 1, 1);
        h.assertTrue(count(stock, Items.DIAMOND) == 1 && count(stock, Items.OAK_PLANKS) == 0 && count(stock, Items.SPRUCE_PLANKS) == 0, "Broad tag stole exact ingredient"); h.succeed();
    }
}
