package com.teammoeg.frostedheart.mixin.client.jei;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.compat.jei.category.BasinCategory;
import com.simibubi.create.content.processing.basin.BasinRecipe;
import com.teammoeg.frostedresearch.compat.BasinHeatDisplay;
import com.teammoeg.frostedresearch.compat.JEICompat;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** Leave Create's ingredient layout intact and omit the heat legend while it is unknown. */
@Mixin(value = BasinCategory.class, remap = false)
public abstract class BasinHeatBarMixin implements IRecipeCategory<BasinRecipe> {
    @Inject(method = "draw(Lcom/simibubi/create/content/processing/basin/BasinRecipe;Lmezz/jei/api/gui/ingredient/IRecipeSlotsView;Lnet/minecraft/client/gui/GuiGraphics;DD)V",
            at = @At(value = "FIELD", target = "Lcom/simibubi/create/compat/jei/category/BasinCategory;needsHeating:Z"), cancellable = true)
    private void fh$omitUnknownHeatBar(BasinRecipe recipe, IRecipeSlotsView slots, GuiGraphics graphics,
                                       double mouseX, double mouseY, CallbackInfo ci) {
        if (JEICompat.isBasinHeatConcealed() && BasinHeatDisplay.applies(getRecipeType(), recipe))
            ci.cancel();
    }

    /** Use JEI's existing burner slot so the original ingredients, their index and their tooltip stay intact. */
    @Override
    public void createRecipeExtras(IRecipeExtrasBuilder extras, BasinRecipe recipe, IFocusGroup focuses) {
        if (!BasinHeatDisplay.applies(getRecipeType(), recipe)) return;
        for (var slot : extras.getRecipeSlots().getSlots(RecipeIngredientRole.RENDER_ONLY)) {
            if (slot.getItemStacks().anyMatch(stack -> stack.is(AllBlocks.BLAZE_BURNER.asItem()))) {
                extras.addSlottedWidget(new BasinHeatDisplay(slot), List.of(slot));
                return;
            }
        }
    }
}
