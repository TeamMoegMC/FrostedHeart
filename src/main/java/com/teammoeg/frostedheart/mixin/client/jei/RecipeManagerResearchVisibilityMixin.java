package com.teammoeg.frostedheart.mixin.client.jei;

import com.teammoeg.frostedresearch.FRMain;
import com.teammoeg.frostedresearch.compat.BasinHeatDisplay;
import com.teammoeg.frostedresearch.compat.JEICompat;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.library.recipes.RecipeManagerInternal;
import mezz.jei.library.recipes.collect.RecipeTypeDataMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/** Intersect JEI's visible rows with team permissions. JEI retains ownership of its own hidden set. */
@Mixin(value = RecipeManagerInternal.class, remap = false)
public abstract class RecipeManagerResearchVisibilityMixin {
    @Shadow private List<IRecipeCategory<?>> recipeCategoriesVisibleCache;
    @Shadow @Final private RecipeTypeDataMap recipeTypeDataMap;
    @Unique private Set<ResourceLocation> fh$cachedLocks;

    @Inject(method = "getRecipesStream", at = @At("RETURN"), cancellable = true)
    private <T> void fh$filterResearchLocks(RecipeType<T> type, IFocusGroup focuses, boolean includeHidden,
                                            CallbackInfoReturnable<Stream<T>> cir) {
        var locks = JEICompat.lockedRecipeIds();
        if (!includeHidden && !locks.isEmpty()) {
            cir.setReturnValue(cir.getReturnValue().filter(row ->
                    !(row instanceof Recipe<?> recipe) || !locks.contains(recipe.getId())));
        }
    }

    @Inject(method = "getRecipeCategoriesCached", at = @At("HEAD"))
    private void fh$refreshVisibleCategories(Collection<RecipeType<?>> types, IFocusGroup focuses, boolean includeHidden,
                                             CallbackInfoReturnable<Stream<IRecipeCategory<?>>> cir) {
        var locks = JEICompat.lockedRecipeIds();
        if (fh$cachedLocks != locks) {
            fh$cachedLocks = locks;
            recipeCategoriesVisibleCache = null;
        }
    }

    /** Record explicit hides at the call site, once per actual visible-to-hidden transition. */
    @Inject(method = "hideRecipes", at = @At("HEAD"))
    private <T> void fh$traceHiddenBasinRecipe(RecipeType<T> type, Collection<T> rows, CallbackInfo ci) {
        var alreadyHidden = recipeTypeDataMap.get(type).getHiddenRecipes();
        for (var row : rows) {
            if (row instanceof Recipe<?> recipe && BasinHeatDisplay.applies(type, recipe) && !alreadyHidden.contains(row)) {
                var caller = StackWalker.getInstance().walk(frames -> frames
                        .filter(frame -> !frame.getClassName().startsWith("mezz.jei."))
                        .findFirst().map(StackWalker.StackFrame::toString).orElse("unknown"));
                FRMain.LOGGER.info("JEI hideRecipes: {} in {} was explicitly hidden by {}. Unlocking basin heat only changes its heat hint.",
                        recipe.getId(), type.getUid(), caller);
            }
        }
    }
}
