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

package com.teammoeg.frostedheart.content.health;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.health.recipe.NutritionRecipe;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * 四类营养物品标签 {@code frostedheart:nutrition/*} 与已加载的膳食数据一致：某类营养占一种食物膳食值至少四分之一时，
 * 它就在该类标签里，反之不在。标签由 {@code Scripts/derived_tags.py} 生成，膳食数据改了要重新生成。
 * <p>
 * The four nutrition item tags agree with the loaded diet values: a food is in a channel's tag exactly when that channel
 * is at least a quarter of its diet value. Regenerate them with {@code Scripts/derived_tags.py} after changing the
 * diet values.
 */
@GameTestHolder("frostedheart_nutrition_config")
@PrefixGameTestTemplate(false)
public final class NutritionTagGameTests {
    private static final TagKey<Item> CARBOHYDRATE = tag("carbohydrate"), PROTEIN = tag("protein"),
            VEGETABLE = tag("vegetable"), FAT = tag("fat");

    private NutritionTagGameTests() {
    }

    private static TagKey<Item> tag(String channel) {
        return TagKey.create(Registries.ITEM, FHMain.rl("nutrition/" + channel));
    }

    private static boolean shareOf(float part, float total) {
        return total > 0 && part / total >= 0.25F;
    }

    @GameTest(template = "phase0a_empty", batch = "nutrition_tags", timeoutTicks = 40)
    public static void nutritionTagsFollowTheDietValues(GameTestHelper helper) {
        List<String> wrong = new ArrayList<>();
        int checked = 0;
        for (NutritionRecipe recipe : helper.getLevel().getRecipeManager().getAllRecipesFor(NutritionRecipe.TYPE.get())) {
            ItemStack[] stacks = recipe.getIngredient().getItems();
            if (stacks.length == 0 || stacks[0].isEmpty() || stacks[0].is(Items.AIR)) continue;
            ItemStack stack = stacks[0];
            float total = recipe.rawCarbohydrate() + recipe.rawProtein() + recipe.rawVegetable() + recipe.rawFat();
            if (total <= 0) continue;
            checked++;
            check(wrong, stack, CARBOHYDRATE, shareOf(recipe.rawCarbohydrate(), total));
            check(wrong, stack, PROTEIN, shareOf(recipe.rawProtein(), total));
            check(wrong, stack, VEGETABLE, shareOf(recipe.rawVegetable(), total));
            check(wrong, stack, FAT, shareOf(recipe.rawFat(), total));
        }
        helper.assertTrue(checked > 40, "the diet values must be loaded, found " + checked);
        helper.assertTrue(wrong.isEmpty(), "run Scripts/derived_tags.py, the nutrition tags disagree with the diet values: " + wrong);
        helper.assertTrue(new ItemStack(Items.APPLE).is(VEGETABLE) && new ItemStack(Items.DRIED_KELP).is(VEGETABLE)
                        && new ItemStack(Items.BREAD).is(CARBOHYDRATE) && new ItemStack(Items.COOKED_CHICKEN).is(PROTEIN)
                        && new ItemStack(Items.COOKED_PORKCHOP).is(FAT),
                "apples and dried kelp are vegetables, bread a staple, cooked chicken protein and cooked pork fat");
        helper.succeed();
    }

    private static void check(List<String> wrong, ItemStack stack, TagKey<Item> tag, boolean expected) {
        if (stack.is(tag) != expected)
            wrong.add(stack.getItem() + (expected ? " missing from " : " should not be in ") + tag.location());
    }
}
