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

package com.teammoeg.frostedheart.content.climate;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.content.agriculture.tree.CultivatedOakBlock;
import com.teammoeg.frostedheart.content.climate.data.PlantTempData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 方块标签 {@code frostedheart:plant_temperature} 与已加载的植物温度数据一致：有数据的方块都在标签里（地面与动物方块
 * 除外），玩家种下的栽培树苗也在，标签里的方块都有数据。标签由 {@code Scripts/derived_tags.py} 生成，植物温度数据改了要
 * 重新生成。
 * <p>
 * The {@code frostedheart:plant_temperature} block tag agrees with the loaded plant temperature data: every block with
 * data is in it except ground and animal blocks, so are the cultivated saplings that a planted sapling turns into, and
 * every block in it has data. Regenerate it with {@code Scripts/derived_tags.py} after changing the data.
 */
@GameTestHolder("frostedheart_crop_temperature")
@PrefixGameTestTemplate(false)
public final class PlantTemperatureTagGameTests {
    /** Kept in step with NOT_PLANTS in Scripts/derived_tags.py. */
    private static final Set<String> NOT_PLANTS = Set.of("minecraft:grass_block", "minecraft:netherrack", "minecraft:crimson_nylium",
            "minecraft:warped_nylium", "minecraft:rooted_dirt", "caupona:snail_bait", "caupona:snail_block");
    private static final TagKey<Block> PLANTS = TagKey.create(Registries.BLOCK, FHMain.rl("plant_temperature"));

    private PlantTemperatureTagGameTests() {
    }

    @GameTest(template = "phase0a_empty", batch = "plant_temperature_tag", timeoutTicks = 40)
    public static void plantTagFollowsThePlantTemperatureData(GameTestHelper helper) {
        List<String> wrong = new ArrayList<>();
        for (Block block : PlantTempData.cacheList.keySet()) {
            String id = BuiltInRegistries.BLOCK.getKey(block).toString();
            boolean expected = !NOT_PLANTS.contains(id);
            if (block.defaultBlockState().is(PLANTS) != expected)
                wrong.add(id + (expected ? " missing from" : " should not be in") + " the tag");
        }
        for (var holder : BuiltInRegistries.BLOCK.getTagOrEmpty(PLANTS))
            if (!PlantTempData.cacheList.containsKey(holder.value()) && !(holder.value() instanceof CultivatedOakBlock)) wrong.add(holder.unwrapKey().orElseThrow().location() + " has no plant data");
        for (Block block : BuiltInRegistries.BLOCK)
            if (block instanceof CultivatedOakBlock && !block.defaultBlockState().is(PLANTS))
                wrong.add(BuiltInRegistries.BLOCK.getKey(block) + " is what a planted sapling turns into and is missing from the tag");
        helper.assertTrue(PlantTempData.cacheList.size() > 40, "the plant temperature data must be loaded, found " + PlantTempData.cacheList.size());
        helper.assertTrue(wrong.isEmpty(), "run Scripts/derived_tags.py, the plant tag disagrees with the plant data: " + wrong);
        helper.assertTrue(Blocks.GRASS.defaultBlockState().is(PLANTS) && Blocks.MOSS_BLOCK.defaultBlockState().is(PLANTS)
                        && Blocks.CAVE_VINES.defaultBlockState().is(PLANTS) && Blocks.AZALEA.defaultBlockState().is(PLANTS)
                        && !Blocks.GRASS_BLOCK.defaultBlockState().is(PLANTS),
                "grass, moss, cave vines and azalea are plants, a grass block is ground");
        helper.succeed();
    }
}
