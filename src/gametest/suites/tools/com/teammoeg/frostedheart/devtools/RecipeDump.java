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

package com.teammoeg.frostedheart.devtools;

import com.google.common.collect.Lists;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Supplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraftforge.common.crafting.IShapedRecipe;
import net.minecraftforge.fluids.FluidStack;

/**
 * Lists the recipes the server really uses, after KubeJS and datapacks. Every recipe has its id, type, result and
 * ingredients; a shaped one also has its {@code pattern}, row by row with "" for an empty place. {@code fields} adds what a
 * mod's own recipe class stores, such as fluids, chances, heat or processing time.
 */
final class RecipeDump {
    private static final int MAX_DEPTH = 6;
    /** Library objects say nothing about a recipe and lead into the whole game. */
    private static final List<String> OPAQUE = List.of("java.", "javax.", "net.minecraft.", "net.minecraftforge.", "com.google.",
            "com.mojang.", "it.unimi.", "org.", "dev.latvian.");

    private RecipeDump() {}

    static List<Object> all(MinecraftServer server) {
        List<Object> recipes = new ArrayList<>();
        for (Recipe<?> recipe : server.getRecipeManager().getRecipes()) recipes.add(describe(server, recipe));
        return recipes;
    }

    private static Map<String, Object> describe(MinecraftServer server, Recipe<?> recipe) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", recipe.getId().toString());
        out.put("type", String.valueOf(BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType())));
        out.put("result", item(recipe.getResultItem(server.registryAccess())));
        Map<String, Integer> ingredients = new TreeMap<>();
        for (Ingredient ingredient : recipe.getIngredients()) if (!ingredient.isEmpty()) ingredients.merge(choices(ingredient), 1, Integer::sum);
        out.put("ingredients", ingredients);
        if (recipe instanceof IShapedRecipe<?> shaped)
            out.put("pattern", Lists.partition(recipe.getIngredients(), shaped.getRecipeWidth()).stream()
                    .map(row -> row.stream().map(RecipeDump::choices).toList()).toList());
        out.put("fields", fields(recipe, 0));
        return out;
    }

    private static String item(ItemStack stack) {
        return stack.isEmpty() ? null : BuiltInRegistries.ITEM.getKey(stack.getItem()) + " x" + stack.getCount();
    }

    private static String choices(Ingredient ingredient) {
        var names = new TreeSet<String>();
        for (ItemStack stack : ingredient.getItems()) names.add(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString());
        return String.join("|", names);
    }

    private static Map<String, Object> fields(Object owner, int depth) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Class<?> type = owner.getClass(); type != null && !opaque(type); type = type.getSuperclass()) {
            for (var field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) continue;
                try {
                    field.setAccessible(true);
                    Object value = value(field.get(owner), depth + 1);
                    if (value != null) out.putIfAbsent(field.getName(), value);
                } catch (RuntimeException | IllegalAccessException unreadable) {
                    // A field that cannot be read is left out; the rest of the recipe is still useful.
                }
            }
        }
        return out.isEmpty() ? null : out;
    }

    private static boolean opaque(Class<?> type) {
        return OPAQUE.stream().anyMatch(type.getName()::startsWith);
    }

    private static Object value(Object value, int depth) {
        if (value == null || depth > MAX_DEPTH) return null;
        if (value instanceof Number number && !Double.isFinite(number.doubleValue())) return number.toString(); // not valid in JSON
        if (value instanceof Number || value instanceof Boolean || value instanceof String) return value;
        if (value instanceof Enum<?> || value instanceof ResourceLocation) return value.toString();
        if (value instanceof ItemStack stack) return item(stack);
        if (value instanceof FluidStack fluid)
            return fluid.isEmpty() ? null : "fluid " + BuiltInRegistries.FLUID.getKey(fluid.getFluid()) + " " + fluid.getAmount() + "mB";
        if (value instanceof Ingredient ingredient) return ingredient.isEmpty() ? null : choices(ingredient);
        if (value instanceof Optional<?> optional) return value(optional.orElse(null), depth);
        if (value instanceof Supplier<?> supplier) return value(supplier.get(), depth + 1);
        if (value instanceof Object[] array) return value(Arrays.asList(array), depth);
        if (value instanceof Iterable<?> many) {
            List<Object> out = new ArrayList<>();
            for (Object one : many) {
                Object converted = value(one, depth + 1);
                if (converted != null) out.add(converted);
            }
            return out.isEmpty() ? null : out;
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> out = new LinkedHashMap<>();
            map.forEach((key, entry) -> {
                Object converted = value(entry, depth + 1);
                if (converted != null) out.put(String.valueOf(key), converted);
            });
            return out.isEmpty() ? null : out;
        }
        return opaque(value.getClass()) ? null : fields(value, depth);
    }
}
