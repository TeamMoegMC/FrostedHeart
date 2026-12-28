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

package com.teammoeg.frostedheart.content.utility.seld;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** A sled climbs one block with snow on top, but fences still stop it. */
@GameTestHolder("frostedheart_sled")
@PrefixGameTestTemplate(false)
public final class SledStepHeightGameTests {
    private static final int LENGTH = 8;

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void climbsOneBlockUnderFourSnowLayers(GameTestHelper helper) {
        BlockState snow = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 4);
        Vec3 moved = drive(helper, Blocks.STONE.defaultBlockState(), snow);
        helper.assertTrue(moved.x > 3 && Math.abs(moved.y - 1.375) < 1.0E-4, "the sled did not climb the snowy block: " + moved);
        helper.succeed();
    }

    @GameTest(template = "phase0a_empty", timeoutTicks = 40)
    public static void fencesStillStopTheSled(GameTestHelper helper) {
        Vec3 moved = drive(helper, Blocks.OAK_FENCE.defaultBlockState(), Blocks.AIR.defaultBlockState());
        // The front reaches the fence posts, which stand 0.375 into their block, after 2.1875 blocks.
        helper.assertTrue(moved.x < 2.2 && moved.y < 1.0E-4, "the sled climbed a fence: " + moved);
        helper.succeed();
    }

    /** Drives a sled east over a flat floor into a raised half of the track; returns how far it got from its start. */
    private static Vec3 drive(GameTestHelper helper, BlockState step, BlockState top) {
        var level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(0, 1, 0));
        for (int x = 0; x < LENGTH; x++) for (int z = 0; z < 3; z++) {
            boolean raised = x >= LENGTH / 2;
            level.setBlockAndUpdate(origin.offset(x, 0, z), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(origin.offset(x, 1, z), raised ? step : Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(origin.offset(x, 2, z), raised ? top : Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(origin.offset(x, 3, z), Blocks.AIR.defaultBlockState());
        }
        Vec3 start = new Vec3(origin.getX() + 1.5, origin.getY() + 1, origin.getZ() + 1.5);
        SledEntity sled = new SledEntity(level, start.x, start.y, start.z);
        sled.setOnGround(true);
        Vec3 push = new Vec3(0.25, -0.04, 0);
        for (int i = 0; i < 20; i++) {
            sled.setDeltaMovement(push);
            sled.move(MoverType.SELF, push);
        }
        Vec3 moved = sled.position().subtract(start);
        sled.discard();
        return moved;
    }
}
