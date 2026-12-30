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

import com.simibubi.create.content.kinetics.mixer.CompactingRecipe;
import com.simibubi.create.content.kinetics.mixer.MixingRecipe;
import com.simibubi.create.content.processing.basin.BasinRecipe;
import com.simibubi.create.content.processing.recipe.HeatCondition;
import com.teammoeg.frostedresearch.FRMain;
import com.teammoeg.frostedresearch.knowledge.experiment.BasinHeating;
import com.teammoeg.frostedresearch.api.ClientKnowledgeDataAPI;
import com.teammoeg.frostedresearch.knowledge.client.LockedRecipeIndex;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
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


    /** Each JEI runtime owns its display objects. Only original recipes enter the technology index. */
    private static final Map<RecipeType<?>, List<BasinRecipe>> heated = new LinkedHashMap<>();
    private static final Map<BasinRecipe, BasinRecipe> previews = new IdentityHashMap<>();
    @Nullable
    private static Boolean heatConcealed;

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
        heated.clear();
        previews.clear();
        heatConcealed = null;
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
        syncBasinPreviews();
        lastManagedRecipes = currentManagedRecipes;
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

    /** Trial permission lets the team build the burner. Only the permanent result reveals heating in JEI. */
    private static void syncBasinPreviews() {
        var access = ClientKnowledgeDataAPI.technologyProjection();
        boolean conceal = BasinHeating.concealHeat(access);
        boolean changed = !Objects.equals(heatConcealed, conceal);
        heated.forEach((type, originals) -> syncCategory(type, originals, conceal, changed));
        heatConcealed = conceal;
    }

    /** Batch changes per Create category. Hide both versions of independently locked recipes. */
    private static <T> void syncCategory(RecipeType<T> type, List<BasinRecipe> originals, boolean conceal, boolean changed) {
        var access = ClientKnowledgeDataAPI.technologyProjection();
        var hide = new ArrayList<T>();
        var show = new ArrayList<T>();
        var add = new ArrayList<T>();
        var recipeClass = type.getRecipeClass();
        for (var original : originals) {
            // The ordinary permission pass also refreshes managed recipes on each snapshot.
            if (!changed && !access.managedRecipes().contains(original.getId())
                    && !lastManagedRecipes.containsKey(original.getId())) continue;
            boolean allowed = access.recipe(original.getId()).allowed();
            var preview = previews.get(original);
            if (preview == null && conceal && allowed) {
                preview = BasinHeating.unheated(original);
                previews.put(original, preview);
                add.add(recipeClass.cast(preview));
            } else if (preview != null) {
                (conceal && allowed ? show : hide).add(recipeClass.cast(preview));
            }
            if (preview != null) (conceal || !allowed ? hide : show).add(recipeClass.cast(original));
        }
        if (!add.isEmpty()) man.addRecipes(type, add);
        if (!hide.isEmpty()) man.hideRecipes(type, hide);
        if (!show.isEmpty()) man.unhideRecipes(type, show);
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
        if (jei == jeiRuntime) { syncJEI(); return; }
        resetRuntime();
        man = jeiRuntime.getRecipeManager();
        jei = jeiRuntime;
        indexRegisteredRecipes();
        syncJEI();
    }
    @Override
    public void onRuntimeUnavailable() {
        resetRuntime();
    }

    private static void indexRegisteredRecipes() {
        man.createRecipeCategoryLookup().includeHidden().get().forEach(category -> {
            RecipeType<?> type = category.getRecipeType();
            man.createRecipeLookup(type).includeHidden().get().forEach(recipe -> {
                if (recipe instanceof BasinRecipe basin && basin.getRequiredHeat() == HeatCondition.HEATED
                        && (recipe instanceof MixingRecipe || recipe instanceof CompactingRecipe)
                        && type.getUid().getNamespace().equals("create")
                        && (type.getUid().getPath().equals("mixing") || type.getUid().getPath().equals("packing"))) {
                    heated.computeIfAbsent(type, ignored -> new ArrayList<>()).add(basin);
                }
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
