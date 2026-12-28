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

package com.teammoeg.frostedheart.content.machine;

import blusunrize.immersiveengineering.common.util.inventory.IIEInventory;
import com.teammoeg.frostedheart.bootstrap.common.FHBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Machines that hold items must return them when the block goes away, and only then. */
@GameTestHolder("frostedheart_machine_drops")
@PrefixGameTestTemplate(false)
public final class MachineContentsDropGameTests {
    private MachineContentsDropGameTests() {}

    @GameTest(template = "phase0a_empty", batch = "machine_drops", timeoutTicks = 40)
    public static void incubatorDropsItsContents(GameTestHelper helper) {
        check(helper, FHBlocks.INCUBATOR.get());
    }

    @GameTest(template = "phase0a_empty", batch = "machine_drops", timeoutTicks = 40)
    public static void heatIncubatorDropsItsContents(GameTestHelper helper) {
        check(helper, FHBlocks.HEAT_INCUBATOR.get());
    }

    @GameTest(template = "phase0a_empty", batch = "machine_drops", timeoutTicks = 40)
    public static void saunaVentDropsItsContents(GameTestHelper helper) {
        check(helper, FHBlocks.SAUNA_VENT.get());
    }

    private static void check(GameTestHelper helper, Block block) {
        var level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(2, 2, 2));
        var state = block.defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        var inventory = ((IIEInventory) level.getBlockEntity(pos)).getInventory();
        for (int slot = 0; slot < inventory.size(); slot++) inventory.set(slot, new ItemStack(Items.DIAMOND, slot + 1));
        int stored = inventory.size() * (inventory.size() + 1) / 2;
        // Turning on is a state change of the same block and must keep the contents inside.
        if (state.hasProperty(BlockStateProperties.LIT)) {
            level.setBlockAndUpdate(pos, state.cycle(BlockStateProperties.LIT));
        }
        helper.assertTrue(diamonds(helper, pos) == 0, "a state change drops nothing");
        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        int dropped = diamonds(helper, pos);
        helper.assertTrue(dropped == stored, "expected " + stored + " items on the ground, found " + dropped);
        level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2)).forEach(ItemEntity::discard);
        helper.succeed();
    }

    private static int diamonds(GameTestHelper helper, BlockPos pos) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2)).stream()
                .map(ItemEntity::getItem).filter(stack -> stack.is(Items.DIAMOND)).mapToInt(ItemStack::getCount).sum();
    }
}
