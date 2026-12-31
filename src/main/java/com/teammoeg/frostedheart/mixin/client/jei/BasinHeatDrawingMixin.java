package com.teammoeg.frostedheart.mixin.client.jei;

import com.simibubi.create.compat.jei.category.BasinCategory;
import com.simibubi.create.compat.jei.category.MixingCategory;
import com.simibubi.create.compat.jei.category.PackingCategory;
import com.simibubi.create.content.processing.basin.BasinRecipe;
import com.simibubi.create.content.processing.recipe.HeatCondition;
import com.teammoeg.frostedresearch.compat.BasinHeatDisplay;
import com.teammoeg.frostedresearch.compat.JEICompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Use Create's unheated lighting and machine animation while the heat requirement is unknown. */
@Mixin(value = {BasinCategory.class, MixingCategory.class, PackingCategory.class}, remap = false)
public abstract class BasinHeatDrawingMixin {
    @Redirect(method = "draw(Lcom/simibubi/create/content/processing/basin/BasinRecipe;Lmezz/jei/api/gui/ingredient/IRecipeSlotsView;Lnet/minecraft/client/gui/GuiGraphics;DD)V",
            at = @At(value = "INVOKE", target = "Lcom/simibubi/create/content/processing/basin/BasinRecipe;getRequiredHeat()Lcom/simibubi/create/content/processing/recipe/HeatCondition;"))
    private HeatCondition fh$heatForDrawing(BasinRecipe recipe) {
        if (JEICompat.isBasinHeatConcealed() && BasinHeatDisplay.applies(((BasinCategory) (Object) this).getRecipeType(), recipe))
            return HeatCondition.NONE;
        return recipe.getRequiredHeat();
    }
}
