package com.teammoeg.frostedheart.content.town;

import java.util.*;
import com.teammoeg.frostedheart.content.town.buildings.workshop.WorkshopLimit;
import com.teammoeg.frostedheart.content.town.pattern.*;
import com.teammoeg.frostedheart.bootstrap.common.FHItems;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.nbt.*;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.*;

/** Real recipe execution checks, including bucket remainders and menu ownership. */
@GameTestHolder("frostedheart_patterns")
@PrefixGameTestTemplate(false)
public class PatternGameTests {
    private static List<ItemStack> emptyGrid() {
        List<ItemStack> grid = new ArrayList<>();
        for (int i = 0; i < 9; i++) grid.add(ItemStack.EMPTY);
        return grid;
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void cakeIncludesAllBuckets(GameTestHelper helper) {
        List<ItemStack> inputs = emptyGrid();
        Item[] items = {Items.MILK_BUCKET, Items.MILK_BUCKET, Items.MILK_BUCKET, Items.SUGAR, Items.EGG, Items.SUGAR, Items.WHEAT, Items.WHEAT, Items.WHEAT};
        for (int i = 0; i < 9; i++) inputs.set(i, new ItemStack(items[i]));
        var result = PatternTypes.simulate(PatternTypes.CRAFTING, helper.getLevel(), inputs).orElseThrow();
        helper.assertTrue(count(result.outputs(), Items.CAKE) == 1, "Missing cake");
        helper.assertTrue(count(result.outputs(), Items.BUCKET) == 3, "Missing crafting remainders");
        helper.assertTrue(inputs.get(0).is(Items.MILK_BUCKET), "Simulation mutated caller input");
        helper.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void furnaceAndBlastFurnace(GameTestHelper helper) {
        List<ItemStack> inputs = emptyGrid(); inputs.set(0, new ItemStack(Items.IRON_ORE));
        for (String type : List.of("smelting", "blasting")) {
            var result = PatternTypes.simulate(new ResourceLocation("minecraft", type), helper.getLevel(), inputs).orElseThrow();
            helper.assertTrue(count(result.outputs(), Items.IRON_INGOT) == 1, "Missing smelted iron: " + type);
        }
        inputs.set(1, new ItemStack(Items.STONE));
        helper.assertTrue(PatternTypes.simulate(new ResourceLocation("minecraft", "smelting"), helper.getLevel(), inputs).isEmpty(), "Extra furnace inputs ignored");
        helper.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void recordTagAndSaveWorkbench(GameTestHelper helper) {
        var player = FakePlayerFactory.getMinecraft(helper.getLevel());
        var pos = helper.absolutePos(new net.minecraft.core.BlockPos(1, 1, 1));
        var state = com.teammoeg.frostedheart.bootstrap.common.FHBlocks.PATTERN_WORKBENCH.get().defaultBlockState();
        var bench = new PatternWorkbenchBlockEntity(pos, state);
        var access = net.minecraft.world.inventory.ContainerLevelAccess.NULL;
        var menu = new PatternWorkbenchMenu(31, player.getInventory(), access, bench);
        menu.setCarried(new ItemStack(Items.OAK_LOG));
        menu.clicked(0, 0, ClickType.PICKUP, player);
        helper.assertTrue(menu.getCarried().getCount() == 1, "Ghost grid consumed material");
        menu.setCarried(ItemStack.EMPTY);
        menu.clicked(0, 0, ClickType.PICKUP, player);
        menu.getSlot(9).set(new ItemStack(FHItems.TOWN_PATTERN.get(), 64));
        helper.assertTrue(menu.getSlot(9).getItem().getMaxStackSize() == 64, "Stack limit");
        helper.assertTrue(menu.clickMenuButton(player, 1), "Recording failed");
        var pattern = menu.getSlot(10).getItem();
        var data = PatternData.read(pattern).orElseThrow();
        helper.assertTrue(data.inputs().get(0).tag().isPresent(), "Tag not persisted");
        helper.assertTrue(count(data.outputs(), Items.OAK_PLANKS) == 4, "Wrong output");
        helper.assertTrue(menu.getSlot(9).getItem().getCount() == 63, "Expected one blank consumed");
        helper.assertTrue(!menu.clickMenuButton(player, 1), "Recorded twice without blank");
        menu.removed(player);
        var restored = new PatternWorkbenchBlockEntity(pos, state);
        restored.load(bench.saveWithoutMetadata());
        var reopened = new PatternWorkbenchMenu(33, player.getInventory(), access, restored);
        helper.assertTrue(reopened.getSlot(9).getItem().getCount() == 63
                && ItemStack.matches(pattern, reopened.getSlot(10).getItem())
                && reopened.selectedTag(0).equals(data.inputs().get(0).tag())
                && reopened.getSlot(PatternWorkbenchMenu.PREVIEW_SLOT).getItem().is(Items.OAK_PLANKS), "Saved bench lost data");
        helper.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void capturesCraftingGiftsAndDrops(GameTestHelper helper) {
        java.util.function.Consumer<net.minecraftforge.event.entity.player.PlayerEvent.ItemCraftedEvent> listener = event -> {
            if (!event.getCrafting().is(Items.OAK_PLANKS)) return;
            event.getEntity().getInventory().add(new ItemStack(Items.DIAMOND, 2));
            event.getEntity().drop(new ItemStack(Items.EMERALD, 3), false);
        };
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(listener);
        try {
            List<ItemStack> inputs = emptyGrid(); inputs.set(0, new ItemStack(Items.OAK_LOG));
            var result = PatternTypes.simulate(PatternTypes.CRAFTING, helper.getLevel(), inputs).orElseThrow();
            helper.assertTrue(count(result.outputs(), Items.OAK_PLANKS) == 4, "Missing main result");
            helper.assertTrue(count(result.outputs(), Items.DIAMOND) == 2, "Crafting gift not captured");
            helper.assertTrue(count(result.outputs(), Items.EMERALD) == 3, "Dropped gift not captured");
        } finally { net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(listener); }
        helper.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void singleInputModeAndReadonlyPreview(GameTestHelper helper) {
        var player = FakePlayerFactory.getMinecraft(helper.getLevel());
        var menu = new PatternWorkbenchMenu(32, player.getInventory());
        menu.setCarried(new ItemStack(Items.IRON_ORE)); menu.clicked(0, 0, ClickType.PICKUP, player);
        menu.setCarried(new ItemStack(Items.WHEAT)); menu.clicked(1, 0, ClickType.PICKUP, player);
        menu.setCarried(ItemStack.EMPTY);
        menu.clickMenuButton(player, 0);
        helper.assertTrue(menu.visibleInputSlots() == 1 && !menu.getSlot(1).isActive(), "Furnace exposes extra input cells");
        helper.assertTrue(menu.getSlot(PatternWorkbenchMenu.PREVIEW_SLOT).getItem().is(Items.IRON_INGOT), "Furnace preview includes hidden crafting inputs");
        menu.setCarried(new ItemStack(Items.DIAMOND)); menu.clicked(1, 0, ClickType.PICKUP, player);
        helper.assertTrue(menu.getSlot(1).getItem().is(Items.WHEAT), "Hidden input accepted click");
        menu.setCarried(ItemStack.EMPTY);
        menu.clicked(PatternWorkbenchMenu.PREVIEW_SLOT, 0, ClickType.PICKUP, player);
        menu.clicked(PatternWorkbenchMenu.PREVIEW_SLOT, 0, ClickType.CLONE, player);
        helper.assertTrue(menu.getCarried().isEmpty(), "Preview yielded a real item");
        helper.assertTrue(menu.quickMoveStack(player, PatternWorkbenchMenu.PREVIEW_SLOT).isEmpty(), "Preview shift-click yielded item");
        menu.getSlot(9).set(new ItemStack(FHItems.TOWN_PATTERN.get()));
        helper.assertTrue(menu.clickMenuButton(player, 1), "Hidden ingredients prevented furnace recording");
        var recorded = PatternData.read(menu.getSlot(10).getItem()).orElseThrow();
        helper.assertTrue(recorded.inputs().get(1).stack().isEmpty(), "Hidden ingredient persisted in furnace pattern");
        helper.assertTrue(count(recorded.outputs(), Items.IRON_INGOT) == 1, "Preview was counted as extra output");
        menu.clickMenuButton(player, 0);
        helper.assertTrue(menu.visibleInputSlots() == 1 && menu.getSlot(PatternWorkbenchMenu.PREVIEW_SLOT).getItem().is(Items.IRON_INGOT), "Blast furnace preview missing");
        menu.clicked(0, 1, ClickType.PICKUP, player);
        helper.assertTrue(menu.getSlot(PatternWorkbenchMenu.PREVIEW_SLOT).getItem().isEmpty(), "Clearing input left stale preview");
        menu.clickMenuButton(player, 0);
        helper.assertTrue(menu.visibleInputSlots() == 9 && menu.getSlot(1).isActive() && menu.getSlot(1).getItem().is(Items.WHEAT), "Crafting layout was not restored");
        menu.removed(player);
        helper.succeed();
    }
    @GameTest(template = "phase0a_empty", timeoutTicks = 100)
    public static void previewDoesNotFireCraftingCallbacks(GameTestHelper helper) {
        int[] calls = {0};
        java.util.function.Consumer<net.minecraftforge.event.entity.player.PlayerEvent.ItemCraftedEvent> listener = event -> calls[0]++;
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(listener);
        try {
            List<ItemStack> inputs = emptyGrid(); inputs.set(0, new ItemStack(Items.OAK_LOG));
            for (int i = 0; i < 3; i++) {
                ItemStack preview = PatternTypes.preview(PatternTypes.CRAFTING, helper.getLevel(), inputs);
                helper.assertTrue(preview.is(Items.OAK_PLANKS) && preview.getCount() == 4, "Crafting preview wrong");
            }
            helper.assertTrue(calls[0] == 0 && inputs.get(0).is(Items.OAK_LOG), "Preview ran crafting or consumed input");
        } finally { net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(listener); }
        helper.succeed();
    }
    private static int count(List<ItemStack> stacks, Item item) {
        return stacks.stream().filter(s -> s.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    @GameTest(template = "phase0a_empty")
    public static void transferAndErase(GameTestHelper helper) {
        var player = FakePlayerFactory.getMinecraft(helper.getLevel());
        var menu = new PatternWorkbenchMenu(40, player.getInventory());
        helper.assertTrue(menu.fillRecipe(new ResourceLocation("minecraft:stick")), "stick transfer rejected");
        helper.assertTrue(menu.getSlot(0).hasItem() && menu.getSlot(3).hasItem() && !menu.getSlot(1).hasItem()
                && menu.getSlot(PatternWorkbenchMenu.PREVIEW_SLOT).getItem().is(Items.STICK), "wrong shaped layout");
        helper.assertTrue(!menu.fillRecipe(new ResourceLocation("frostedheart:missing_test_recipe")), "invalid recipe");
        for (String type : List.of("smelting", "blasting")) {
            helper.assertTrue(menu.fillRecipe(new ResourceLocation("minecraft:iron_ingot_from_" + type + "_iron_ore"))
                    && menu.selectedType().getPath().equals(type) && !menu.getSlot(3).hasItem()
                    && menu.getSlot(0).getItem().is(Items.IRON_ORE), "cooking transfer " + type);
        }
        menu.getSlot(9).set(new ItemStack(FHItems.TOWN_PATTERN.get()));
        helper.assertTrue(menu.clickMenuButton(player, 1), "record transferred recipe");
        var item = menu.getSlot(10).remove(1);
        item.getOrCreateTagElement("WorkshopSettings").putBoolean("Enabled", true);
        item.setHoverName(net.minecraft.network.chat.Component.literal("Mine"));
        helper.assertTrue(menu.getSlot(10).mayPlace(item), "written pattern refused");
        item.setCount(3);
        menu.getSlot(10).set(item);
        helper.assertTrue(!menu.clickMenuButton(player, 1) && menu.clickMenuButton(player, 2), "erase action");
        var blank = menu.getSlot(10).getItem();
        helper.assertTrue(blank.is(FHItems.TOWN_PATTERN.get()) && blank.getHoverName().getString().equals("Mine")
                && PatternData.read(blank).isEmpty() && blank.getTagElement("WorkshopSettings") == null
                && !menu.getSlot(9).hasItem() && !menu.clickMenuButton(player, 2), "erase lost name or duplicated pattern");
        menu.getSlot(9).set(new ItemStack(FHItems.TOWN_PATTERN.get(), 5));
        helper.assertTrue(menu.clickMenuButton(player, 1) && menu.getSlot(9).getItem().getCount() == 5
                && menu.getSlot(10).getItem().getCount() == 3 && PatternData.read(menu.getSlot(10).getItem()).isPresent(),
                "Writing an existing stack consumed input");
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty")
    public static void workshopScrollSteps(GameTestHelper helper) {
        helper.assertTrue(WorkshopLimit.adjust(-1, 1, false, false) == 1
                && WorkshopLimit.adjust(0, 1, true, false) == 16
                && WorkshopLimit.adjust(0, 1, false, true) == 64
                && WorkshopLimit.adjust(0, 1, true, true) == 576
                && WorkshopLimit.adjust(Integer.MAX_VALUE, 1, true, true) == Integer.MAX_VALUE
                && WorkshopLimit.adjust(0, -1, false, false) == -1, "wrong scroll increment");
        helper.succeed();
    }
}
