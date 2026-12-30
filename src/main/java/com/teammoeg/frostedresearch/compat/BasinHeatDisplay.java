package com.teammoeg.frostedresearch.compat;

import com.simibubi.create.content.kinetics.mixer.CompactingRecipe;
import com.simibubi.create.content.kinetics.mixer.MixingRecipe;
import com.simibubi.create.content.processing.basin.BasinRecipe;
import com.simibubi.create.content.processing.recipe.HeatCondition;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.gui.inputs.RecipeSlotUnderMouse;
import mezz.jei.api.gui.widgets.ISlottedRecipeWidget;
import mezz.jei.api.recipe.RecipeType;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenPosition;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;

/** Create's render-only burner slot, whose drawing and hit testing follow the current team's heat knowledge. */
public record BasinHeatDisplay(IRecipeSlotDrawable burner) implements ISlottedRecipeWidget {
    private static final ScreenPosition ORIGIN = new ScreenPosition(0, 0);
    private static final ResourceLocation MIXING = new ResourceLocation("create", "mixing");
    private static final ResourceLocation PACKING = new ResourceLocation("create", "packing");

    /** Only the two standard basin categories participate. Brewing and automatic crafting have their own displays. */
    public static boolean applies(RecipeType<?> type, Object recipe) {
        return ((MIXING.equals(type.getUid()) && recipe instanceof MixingRecipe)
                || (PACKING.equals(type.getUid()) && recipe instanceof CompactingRecipe))
                && ((BasinRecipe) recipe).getRequiredHeat() == HeatCondition.HEATED;
    }

    @Override
    public ScreenPosition getPosition() {
        return ORIGIN;
    }

    @Override
    public void drawWidget(GuiGraphics graphics, double mouseX, double mouseY) {
        if (!JEICompat.isBasinHeatConcealed()) burner.draw(graphics);
    }

    @Override
    public Optional<RecipeSlotUnderMouse> getSlotUnderMouse(double mouseX, double mouseY) {
        if (JEICompat.isBasinHeatConcealed() || !burner.isMouseOver(mouseX, mouseY)) return Optional.empty();
        return Optional.of(new RecipeSlotUnderMouse(burner, ORIGIN));
    }
}
