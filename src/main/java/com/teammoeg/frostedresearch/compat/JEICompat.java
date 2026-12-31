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

package com.teammoeg.frostedresearch.compat;

import com.teammoeg.frostedresearch.FRMain;
import com.teammoeg.frostedresearch.api.ClientKnowledgeDataAPI;
import com.teammoeg.frostedresearch.knowledge.client.LockedRecipeIndex;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.IVanillaCategoryExtensionRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import org.jetbrains.annotations.Nullable;

import java.util.*;
@JeiPlugin
public class JEICompat implements IModPlugin {

    public static IRecipeManager man;

    public static IJeiRuntime jei;

    /**
     * JEI may wrap or replace the recipe objects supplied by Minecraft. Keep the
     * actual JEI registrations indexed by the stable recipe id instead of relying
     * on object identity when access changes at runtime.
     */
    private static final Map<ResourceLocation, List<RegisteredRecipe>> registeredRecipes = new LinkedHashMap<>();


    public static Map<ResourceLocation, Recipe<?>> overrides = new HashMap<>();

    private static Map<ResourceLocation, Recipe<?>> lastManagedRecipes = new LinkedHashMap<>();

    /**
     * One notice in {@link LockedRecipeCategory} per output that has ever had locked recipes in this runtime. JEI cannot
     * remove recipes, so a notice is hidden when the output has none left and shown again if it gets some back.
     */
    private static final Map<LockedRecipeIndex.OutputKey, LockedRecipeCategory.Notice> notices = new HashMap<>();
    private static final Set<LockedRecipeIndex.OutputKey> shownNotices = new HashSet<>();
    @Nullable
    private static IRecipeManager noticeRuntime;

    public static void resetRuntime() {
        man = null;
        jei = null;
        registeredRecipes.clear();
        lastManagedRecipes.clear();
        notices.clear();
        shownNotices.clear();
        noticeRuntime = null;
    }

    public static void scheduleSyncJEI() {
        Minecraft.getInstance().execute(JEICompat::syncJEI);
    }

    public static void showJEICategory(ResourceLocation rl) {
    	man.getRecipeType(rl).ifPresent(o->jei.getRecipesGui().showTypes(Arrays.asList(o)));
    }

    public static void showJEIFor(ItemStack stack) {
        jei.getRecipesGui().show(jei.getJeiHelpers().getFocusFactory().createFocus(RecipeIngredientRole.OUTPUT,VanillaTypes.ITEM_STACK,stack));
    }

    public static void syncJEI() {
        if (Minecraft.getInstance().level == null)
            return;
        if (man == null)
            return;

        Map<ResourceLocation, Recipe<?>> currentManagedRecipes = managedRecipesById();
        Map<ResourceLocation, Recipe<?>> recipesToRefresh = new LinkedHashMap<>(lastManagedRecipes);
        recipesToRefresh.putAll(currentManagedRecipes);
        for (Recipe<?> i : recipesToRefresh.values()) {
            boolean currentlyManaged = currentManagedRecipes.containsKey(i.getId());
            boolean locked = currentlyManaged && !ClientKnowledgeDataAPI.technologyProjection().recipe(i.getId()).allowed();
            updateRecipeVisibility(i.getId(), locked);
        }
        lastManagedRecipes = currentManagedRecipes;
        // The retired legacy tree no longer hides JEI categories (EffectShowCategory); only knowledge results lock
        // recipes, through the projection above.
        syncNotices();
    }

    /**
     * Tells the player, on an item's recipe page, that recipes for it exist but are not learned yet.
     */
    private static void syncNotices() {
        if (noticeRuntime != man) {
            // A new runtime has none of the notices added to the previous one.
            notices.clear();
            shownNotices.clear();
            noticeRuntime = man;
        }
        Map<LockedRecipeIndex.OutputKey, LockedRecipeIndex.Entry> wanted = LockedRecipeIndex.entries();
        List<LockedRecipeCategory.Notice> hide = new ArrayList<>(), show = new ArrayList<>(), add = new ArrayList<>();
        notices.forEach((key, notice) -> {
            if (wanted.containsKey(key)) {
                if (shownNotices.add(key)) show.add(notice);
            } else if (shownNotices.remove(key)) {
                hide.add(notice);
            }
        });
        wanted.forEach((key, entry) -> {
            if (notices.containsKey(key)) return;
            var notice = new LockedRecipeCategory.Notice(key, entry.display());
            notices.put(key, notice);
            shownNotices.add(key);
            add.add(notice);
        });
        if (!hide.isEmpty()) man.hideRecipes(LockedRecipeCategory.TYPE, hide);
        if (!show.isEmpty()) man.unhideRecipes(LockedRecipeCategory.TYPE, show);
        if (!add.isEmpty()) man.addRecipes(LockedRecipeCategory.TYPE, add);
    }

    private static Map<ResourceLocation, Recipe<?>> managedRecipesById() {
        Map<ResourceLocation, Recipe<?>> managed = new LinkedHashMap<>();
        RecipeManager recipes = Minecraft.getInstance().level == null
                ? null : Minecraft.getInstance().level.getRecipeManager();
        if (recipes != null) {
            for (ResourceLocation id : ClientKnowledgeDataAPI.technologyProjection().managedRecipes()) {
                recipes.byKey(id).ifPresent(recipe -> managed.put(id, recipe));
            }
        }
        return managed;
    }

    @Override
    public ResourceLocation getPluginUid() {
        return new ResourceLocation(FRMain.MODID, "jei_plugin");
    }
    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        man = jeiRuntime.getRecipeManager();
        jei = jeiRuntime;
        indexRegisteredRecipes();
        syncJEI();
        // man.hideRecipeCategory(RecipeTypes.BLASTING);
        // man.hideRecipeCategory(RecipeTypes.SMOKING);
        // man.hideRecipeCategory(RecipeTypes.SMELTING);


    }
    private static void indexRegisteredRecipes() {
        registeredRecipes.clear();
        man.createRecipeCategoryLookup().includeHidden().get().forEach(category -> {
            RecipeType<?> type = category.getRecipeType();
            man.createRecipeLookup(type).includeHidden().get().forEach(recipe -> {
                if (recipe instanceof Recipe<?> minecraftRecipe) {
                    registeredRecipes.computeIfAbsent(minecraftRecipe.getId(), ignored -> new ArrayList<>())
                            .add(new RegisteredRecipe(type, recipe));
                }
            });
        });
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void updateRecipeVisibility(ResourceLocation recipeId, boolean hidden) {
        for (RegisteredRecipe registered : registeredRecipes.getOrDefault(recipeId, List.of())) {
            try {
                if (hidden) {
                    man.hideRecipes((RecipeType) registered.type(), Collections.singletonList(registered.recipe()));
                } else {
                    man.unhideRecipes((RecipeType) registered.type(), Collections.singletonList(registered.recipe()));
                }
            } catch (RuntimeException exception) {
                FRMain.LOGGER.error("Error updating JEI visibility for recipe {}", recipeId, exception);
            }
        }
    }

    /**
     * A recipe in JEI's own layout, whether or not the team may use it: the first category that shows it. Empty when JEI
     * is not running or has no page for it.
     */
    static Optional<IRecipeLayoutDrawable<?>> layout(ResourceLocation recipeId) {
        if (jei == null) return Optional.empty();
        for (RegisteredRecipe registered : registeredRecipes.getOrDefault(recipeId, List.of())) {
            var layout = layout(registered);
            if (layout.isPresent()) return layout;
        }
        return Optional.empty();
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Optional<IRecipeLayoutDrawable<?>> layout(RegisteredRecipe registered) {
        return man.createRecipeLayoutDrawable(man.getRecipeCategory((RecipeType) registered.type()), registered.recipe(),
                jei.getJeiHelpers().getFocusFactory().getEmptyFocusGroup());
    }

    private record RegisteredRecipe(RecipeType<?> type, Object recipe) {
    }
    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registry) {
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        registration.addRecipeCategories(new LockedRecipeCategory(registration.getJeiHelpers().getGuiHelper()));
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        JEICompat.scheduleSyncJEI();
    }


    @Override
    public void registerVanillaCategoryExtensions(IVanillaCategoryExtensionRegistration registration) {
    }
}
