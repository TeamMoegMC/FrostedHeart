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

package com.teammoeg.chorda.compat.jei;

import com.teammoeg.chorda.Chorda;
import com.teammoeg.chorda.client.cui.screenadapter.CUIOverlay;
import com.teammoeg.chorda.client.cui.screenadapter.CUIScreen;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.handlers.IGlobalGuiHandler;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocus;
import mezz.jei.api.recipe.IFocusFactory;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.IVanillaCategoryExtensionRegistration;
import mezz.jei.api.runtime.IClickableIngredient;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.RecipeManager;
import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

@JeiPlugin
public class JEIPlugin implements IModPlugin {
    public static IRecipeManager man;

    public static IJeiRuntime jei;


    public static <T> void checkNotNull(@Nullable T object, String name) {
        if (object == null) {
            throw new NullPointerException(name + " must not be null.");
        }
    }
    public static void resetRuntime() {
        man = null;
        jei = null;
    }



    public static void showJEICategory(ResourceLocation rl) {
    	man.getRecipeType(rl).ifPresent(o->jei.getRecipesGui().showTypes(Arrays.asList(o)));
    }

    public static void showJEIFor(Object ingredient) {
        show(ingredient, RecipeIngredientRole.OUTPUT);
    }

    /** The same pages as JEI's own key for uses. */
    public static void showJEIUsageFor(Object ingredient) {
        show(ingredient, RecipeIngredientRole.INPUT, RecipeIngredientRole.CATALYST);
    }

    private static <T> void show(T ingredient, RecipeIngredientRole... roles) {
        IFocusFactory focuses = jei.getJeiHelpers().getFocusFactory();
        jei.getIngredientManager().getIngredientTypeChecked(ingredient).ifPresent(type -> {
            List<IFocus<?>> shown = Stream.of(roles).<IFocus<?>>map(role -> focuses.createFocus(role, type, ingredient)).toList();
            jei.getRecipesGui().show(shown);
        });
    }

    /**
     * 把 CUI 界面里鼠标下的物品告诉 JEI，JEI 自己看不见元素画的物品。正在打字时不报，免得搜索框里的 r 和 u 被当成 JEI 的键。
     * <p>
     * Tells JEI which item a CUI screen has under the mouse, since JEI cannot see what elements draw. While something is
     * being typed it says nothing, so that an r or u meant for a search box is not taken for one of JEI's keys.
     */
    private static final class ElementIngredients implements IGlobalGuiHandler {
        @Override
        public Optional<IClickableIngredient<?>> getClickableIngredientUnderMouse(double mouseX, double mouseY) {
            if (!(Minecraft.getInstance().screen instanceof CUIScreen screen) || screen.getPrimaryLayer().isTyping()) return Optional.empty();
            Object ingredient = screen.getPrimaryLayer().getIngredientUnderMouse();
            if (ingredient == null) return Optional.empty();
            return jei.getIngredientManager().createClickableIngredient(ingredient, new Rect2i((int) mouseX, (int) mouseY, 1, 1), true).map(found -> found);
        }
    }

    @Override
    public ResourceLocation getPluginUid() {
        return new ResourceLocation(Chorda.MODID, "jei_plugin");
    }
    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        man = jeiRuntime.getRecipeManager();
        jei = jeiRuntime;

    }
    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        IGuiHelper guiHelper = registration.getJeiHelpers().getGuiHelper();

    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registry) {
        CUIOverlay.CUI_OVERLAYS.forEach(registry::addGlobalGuiHandler);
        registry.addGlobalGuiHandler(new ElementIngredients());
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {

    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        ClientLevel world = Minecraft.getInstance().level;
        checkNotNull(world, "minecraft world");
        RecipeManager recipeManager = world.getRecipeManager();

    }


    @Override
    public void registerVanillaCategoryExtensions(IVanillaCategoryExtensionRegistration registration) {
    }
}
