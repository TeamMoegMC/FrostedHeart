package com.teammoeg.frostedheart.compat.jei.category;

import com.google.gson.JsonElement;
import com.mojang.blaze3d.platform.InputConstants;
import com.simibubi.create.content.kinetics.crafter.MechanicalCraftingRecipe;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import com.teammoeg.frostedheart.content.assembly.AssemblyPlan;
import com.teammoeg.frostedheart.content.assembly.AssemblyPlan.Part;
import com.teammoeg.frostedheart.content.assembly.AssemblyPlan.Tool;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.inputs.IJeiInputHandler;
import mezz.jei.api.gui.inputs.IJeiUserInput;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.gui.widgets.IRecipeWidget;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenPosition;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeManager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * JEI uses the very same recipe objects as mechanical crafting. The research visibility
 * index therefore hides and reveals both categories together, including temporary access.
 */
public final class HandAssemblyCategory implements IRecipeCategory<MechanicalCraftingRecipe> {
    public static final RecipeType<MechanicalCraftingRecipe> TYPE =
            RecipeType.create("frostedheart", "hand_assembly", MechanicalCraftingRecipe.class);
    private final Map<MechanicalCraftingRecipe, List<Step>> layouts = new LinkedHashMap<>();
    private final IDrawable icon;

    public HandAssemblyCategory(IGuiHelper gui) {
        icon = gui.createDrawableItemStack(FHBlocks.ASSEMBLY_TABLE.asStack());
    }

    /** Split a stage only where the table actually requires a previous group to be finished. */
    public void register(IRecipeRegistration registration, RecipeManager manager) {
        layouts.clear();
        for (var entry : manager.getAllRecipesFor(AssemblyPlan.TYPE.get().type())) {
            var plan = entry.getData();
            var steps = new ArrayList<Step>();
            for (var stage : plan.stages()) {
                var groups = stage.parts().stream().collect(Collectors.groupingBy(Part::order, TreeMap::new, Collectors.toList()));
                for (var group : groups.values()) steps.add(new Step(stage.name(), group));
            }
            plan.recipes().sorted().forEach(id -> {
                if (manager.byKey(id).orElse(null) instanceof MechanicalCraftingRecipe recipe && plan.covers(recipe))
                    layouts.put(recipe, steps);
            });
        }
        registration.addRecipes(TYPE, List.copyOf(layouts.keySet()));
    }

    @Override public RecipeType<MechanicalCraftingRecipe> getRecipeType() { return TYPE; }
    @Override public Component getTitle() { return FHBlocks.ASSEMBLY_TABLE.get().getName(); }
    @Override public IDrawable getIcon() { return icon; }
    @Override public int getWidth() { return 156; }
    @Override public int getHeight() { return 118; }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, MechanicalCraftingRecipe recipe, IFocusGroup focuses) {
        var totals = new LinkedHashMap<JsonElement, List<ItemStack>>();
        for (var input : recipe.getIngredients()) {
            if (input.isEmpty()) continue;
            totals.compute(input.toJson(), (key, choices) -> {
                if (choices == null) return Arrays.stream(input.getItems()).map(stack -> stack.copyWithCount(1)).toList();
                choices.forEach(stack -> stack.grow(1));
                return choices;
            });
        }
        int x = 5;
        for (var choices : totals.values()) {
            builder.addInputSlot(x, 4).setStandardSlotBackground().addItemStacks(choices);
            x += 21;
        }
        builder.addOutputSlot(133, 4).setOutputSlotBackground()
                .addItemStack(recipe.getResultItem(Minecraft.getInstance().level.registryAccess()));
        var tools = builder.addInvisibleIngredients(RecipeIngredientRole.CATALYST);
        layouts.get(recipe).stream().flatMap(step -> step.parts.stream()).flatMap(part -> part.tools().stream())
                .distinct().forEach(tool -> tools.addIngredients(tool.ingredient()));
    }

    @Override
    public void createRecipeExtras(IRecipeExtrasBuilder builder, MechanicalCraftingRecipe recipe, IFocusGroup focuses) {
        builder.addRecipeArrow().setPosition(97, 4);
        var pages = new Pages(recipe, layouts.get(recipe));
        builder.addWidget(pages);
        builder.addInputHandler(pages);
    }

    private record Step(String name, List<Part> parts) {}

    private static Component tr(String key) {
        return Component.translatable("assembly.frostedheart." + key);
    }

    /** Page state belongs to one open recipe layout, never to the global recipe or category. */
    private static final class Pages implements IRecipeWidget, IJeiInputHandler {
        private final MechanicalCraftingRecipe recipe;
        private final List<Step> steps;
        private int page;

        private Pages(MechanicalCraftingRecipe recipe, List<Step> steps) {
            this.recipe = recipe;
            this.steps = steps;
        }

        @Override public ScreenPosition getPosition() { return new ScreenPosition(0, 0); }
        @Override public ScreenRectangle getArea() { return new ScreenRectangle(0, 0, 156, 118); }

        private static int arrow(double x, double y) {
            if (y < 28 || y >= 44) return 0;
            if (x >= 2 && x < 20) return -1;
            return x >= 136 && x < 154 ? 1 : 0;
        }

        @Override
        public boolean handleInput(double x, double y, IJeiUserInput input) {
            int delta = arrow(x, y);
            if (delta == 0 || !input.getKey().equals(InputConstants.Type.MOUSE.getOrCreate(0))) return false;
            if (!input.isSimulate()) page = Math.floorMod(page + delta, steps.size());
            return true;
        }

        private static int x(int slot) { return 6 + slot % 3 * 19; }
        private static int y(int slot) { return 60 + slot / 3 * 19; }

        private ItemStack material(Part part) {
            var items = recipe.getIngredients().get(part.cell()).getItems();
            return items.length == 0 ? ItemStack.EMPTY : items[0];
        }

        private Part selected(double mouseX, double mouseY) {
            var step = steps.get(page);
            for (var part : step.parts)
                if (over(mouseX, mouseY, x(part.slot()), y(part.slot()))) return part;
            return step.parts.get(0);
        }

        private static boolean over(double mx, double my, int x, int y) {
            return mx >= x && mx < x + 16 && my >= y && my < y + 16;
        }

        @Override
        public void drawWidget(GuiGraphics g, double mx, double my) {
            var font = Minecraft.getInstance().font;
            var step = steps.get(page);
            g.fill(2, 28, 154, 44, 0xff465850);
            int hovered = arrow(mx, my);
            for (int dir : new int[]{-1, 1}) {
                int left = dir < 0 ? 2 : 136;
                g.fill(left, 28, left + 18, 44, dir == hovered ? 0xff997049 : 0xff657b6f);
                g.drawCenteredString(font, dir < 0 ? "<" : ">", left + 9, 32, 0xffffffff);
            }
            var title = Component.literal((page + 1) + "/" + steps.size() + "  ").append(tr(step.name));
            g.drawCenteredString(font, title, 78, 32, 0xffffffff);
            var north = tr("north");
            g.drawString(font, north, 33 - font.width(north) / 2, 48, 0xff35463f, false);
            for (int i = 0; i < 9; i++) {
                int x = x(i), y = y(i);
                g.fill(x - 1, y - 1, x + 17, y + 17, i == 4 ? 0xff997047 : 0xff8f9691);
                g.fill(x, y, x + 16, y + 16, i == 4 ? 0xffe0c29a : 0xffbfc6c0);
            }
            for (var part : step.parts) {
                int x = x(part.slot()), y = y(part.slot());
                g.fill(x, y, x + 16, y + 16, 0xfff5f1da);
                g.renderItem(material(part), x, y);
            }
            var caption = tr("tools");
            g.drawString(font, caption, 110 - font.width(caption) / 2, 64, 0xff35463f, false);
            var tools = selected(mx, my).tools();
            int left = 102 - (tools.size() - 1) * 14;
            for (int i = 0; i < tools.size(); i++) {
                int x = left + i * 28;
                if (i > 0) g.drawString(font, "→", x - 10, 85, 0xff5c4533, false);
                g.renderItem(tools.get(i).icon(), x, 81);
            }
        }

        @Override
        public void getTooltip(ITooltipBuilder tooltip, double mx, double my) {
            int dir = arrow(mx, my);
            if (dir != 0) tooltip.add(tr(dir < 0 ? "previous" : "next"));
            var part = selected(mx, my);
            if (over(mx, my, x(part.slot()), y(part.slot()))) {
                tooltip.add(material(part).getHoverName());
                tooltip.add(tr("part." + part.model()));
            }
            List<Tool> tools = part.tools();
            int left = 102 - (tools.size() - 1) * 14;
            for (int i = 0; i < tools.size(); i++) {
                if (!over(mx, my, left + i * 28, 81)) continue;
                var tool = tools.get(i);
                tooltip.add(tool.name());
                if (tool.hammer()) tooltip.add(tr("hammer_choices"));
            }
        }
    }
}
