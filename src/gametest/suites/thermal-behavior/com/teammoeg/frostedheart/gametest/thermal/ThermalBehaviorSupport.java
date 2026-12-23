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
package com.teammoeg.frostedheart.gametest.thermal;

import com.teammoeg.frostedheart.content.climate.WorldTemperature;
import com.teammoeg.frostedheart.content.climate.thermal.query.ThermalEnvironmentSample;
import com.teammoeg.frostedheart.util.mixin.ICampfireExtra;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.common.capabilities.ForgeCapabilities;

public final class ThermalBehaviorSupport {
    private ThermalBehaviorSupport() {
    }

    public static BlockPos alignedOrigin(GameTestHelper helper) {
        BlockPos raw = helper.absolutePos(new BlockPos(4, 8, 4));
        return new BlockPos(raw.getX() & ~3, raw.getY() & ~3, raw.getZ() & ~3);
    }

    public static void fill(ServerLevel level, BlockPos origin, int sizeX, int sizeY, int sizeZ, BlockState state) {
        for (int x = 0; x < sizeX; x++) {
            for (int y = 0; y < sizeY; y++) {
                for (int z = 0; z < sizeZ; z++) {
                    level.setBlockAndUpdate(origin.offset(x, y, z), state);
                }
            }
        }
    }

    /** Clears a box and closes it off from caves, lava and loose blocks of the natural terrain. Open sky stays open. */
    public static void clearAir(ServerLevel level, BlockPos origin, int sizeX, int sizeY, int sizeZ) {
        closeTerrain(level, origin.offset(-2, -2, -2), sizeX + 4, sizeY + 4, sizeZ + 4);
        fill(level, origin, sizeX, sizeY, sizeZ, Blocks.AIR.defaultBlockState());
    }

    /** Replaces every underground block that is loose, fluid or not a full cube with stone. */
    public static void closeTerrain(ServerLevel level, BlockPos origin, int sizeX, int sizeY, int sizeZ) {
        BlockState stone = Blocks.STONE.defaultBlockState();
        for (int x = 0; x < sizeX; x++) {
            for (int z = 0; z < sizeZ; z++) {
                int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, origin.getX() + x, origin.getZ() + z);
                for (int y = 0; y < sizeY && origin.getY() + y < surfaceY; y++) {
                    BlockPos position = origin.offset(x, y, z);
                    BlockState state = level.getBlockState(position);
                    if (!state.isSolidRender(level, position) || state.getBlock() instanceof FallingBlock) {
                        level.setBlockAndUpdate(position, stone);
                    }
                }
            }
        }
    }

    public static void placeLitCampfire(ServerLevel level, BlockPos pos) {
        level.setBlockAndUpdate(pos, Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true));
        BlockEntity entity = level.getBlockEntity(pos);
        if (entity != null) {
            entity.getCapability(ForgeCapabilities.ITEM_HANDLER).ifPresent(handler -> {
                handler.insertItem(0, new ItemStack(Items.COAL, 8), false);
            });
            if (entity instanceof ICampfireExtra campfire && campfire.getLifeTime() <= 0) {
                campfire.setLifeTime(12000);
            }
        }
    }

    public static void buildHollowBox(
            ServerLevel level,
            BlockPos origin,
            int sizeX,
            int sizeY,
            int sizeZ,
            BlockState wallState,
            BlockState floorState,
            BlockState roofState) {
        for (int x = 0; x < sizeX; x++) {
            for (int y = 0; y < sizeY; y++) {
                for (int z = 0; z < sizeZ; z++) {
                    BlockPos pos = origin.offset(x, y, z);
                    if (y == 0) {
                        level.setBlockAndUpdate(pos, floorState);
                    } else if (y == sizeY - 1) {
                        level.setBlockAndUpdate(pos, roofState);
                    } else if (x == 0 || x == sizeX - 1 || z == 0 || z == sizeZ - 1) {
                        level.setBlockAndUpdate(pos, wallState);
                    } else {
                        level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                    }
                }
            }
        }
    }

    public static double sampleAirC(ServerLevel level, BlockPos pos) {
        return WorldTemperature.getTempAtBlock(level, pos);
    }

    public static double sampleItemRadiationC(ServerLevel level, BlockPos pos) {
        ItemEntity item = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.25, pos.getZ() + 0.5, new ItemStack(Items.STICK));
        ThermalEnvironmentSample sample = new ThermalEnvironmentSample();
        return WorldTemperature.sampleDroppedItemAirTemperature(item, sample);
    }

    public static double sampleItemRadiationDelta(ServerLevel level, BlockPos pos) {
        ItemEntity item = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.25, pos.getZ() + 0.5, new ItemStack(Items.STICK));
        ThermalEnvironmentSample sample = new ThermalEnvironmentSample();
        WorldTemperature.sampleDroppedItemAirTemperature(item, sample);
        return sample.radiantFluxWPerM2();
    }

    public static void assertFinite(GameTestHelper helper, double value, String label) {
        helper.assertTrue(Double.isFinite(value), label + " must be finite, got " + value);
    }
}
