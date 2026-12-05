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

package com.teammoeg.frostedheart.content.climate.sound;

import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.AbstractGlassBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StainedGlassPaneBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.Tags;

import java.util.Arrays;

/**
 * Acoustic transmission and surface reflection properties for voxel categories used by {@link AcousticProbe}.
 * Transmission values represent energy fraction passed per solid block traversed in the low, mid, and high bands.
 */
public enum AcousticMaterial {
    AIR_POROUS(1.00F, 1.00F, 1.00F, 0.00F, false),
    LEAVES(0.98F, 0.92F, 0.80F, 0.50F, false),
    GLASS_ICE(0.58F, 0.42F, 0.22F, 0.08F, true),
    WOOD(0.42F, 0.18F, 0.035F, 0.15F, false),
    STONE_BRICK(0.24F, 0.060F, 0.008F, 0.06F, false),
    SNOW_WOOL(0.22F, 0.045F, 0.005F, 0.78F, false),
    DIRT(0.22F, 0.045F, 0.005F, 0.45F, false),
    WATER(0.20F, 0.040F, 0.003F, 0.05F, false);

    private static final AcousticMaterial[] VALUES = values();

    public final float tLow;
    public final float tMid;
    public final float tHigh;
    public final float absorption;
    public final boolean glassWindow;

    AcousticMaterial(float tLow, float tMid, float tHigh, float absorption, boolean glassWindow) {
        this.tLow = tLow;
        this.tMid = tMid;
        this.tHigh = tHigh;
        this.absorption = absorption;
        this.glassWindow = glassWindow;
    }

    /**
     * Returns the material for the given ordinal, or {@link #AIR_POROUS} if out of range.
     */
    public static AcousticMaterial byOrdinal(int ordinal) {
        if (ordinal < 0 || ordinal >= VALUES.length) {
            return AIR_POROUS;
        }
        return VALUES[ordinal];
    }

    /**
     * Classifies a Minecraft block state into an acoustic material category.
     */
    public static AcousticMaterial classify(BlockState state) {
        if (state == null || state.isAir()) {
            return AIR_POROUS;
        }
        if (!state.getFluidState().isEmpty()) {
            return WATER;
        }
        if (state.is(BlockTags.LEAVES)) {
            return LEAVES;
        }
        if (isGlassOrIce(state)) {
            return GLASS_ICE;
        }
        if (isSnowOrWool(state)) {
            return SNOW_WOOL;
        }
        if (isWood(state)) {
            return WOOD;
        }
        if (isDirtOrSoil(state)) {
            return DIRT;
        }
        return STONE_BRICK;
    }

    private static boolean isGlassOrIce(BlockState state) {
        Block block = state.getBlock();
        if (block instanceof AbstractGlassBlock || block == Blocks.GLASS_PANE
                || block instanceof StainedGlassPaneBlock) {
            return true;
        }
        return state.is(Tags.Blocks.GLASS) || state.is(Tags.Blocks.GLASS_PANES) || state.is(BlockTags.ICE);
    }

    private static boolean isSnowOrWool(BlockState state) {
        if (state.is(BlockTags.SNOW) || state.is(BlockTags.WOOL) || state.is(BlockTags.WOOL_CARPETS)
                || state.is(BlockTags.BEDS) || state.getBlock() == Blocks.HAY_BLOCK) {
            return true;
        }
        SoundType sound = state.getSoundType();
        return sound == SoundType.SNOW || sound == SoundType.POWDER_SNOW || sound == SoundType.WOOL
                || sound == SoundType.MOSS;
    }

    private static boolean isWood(BlockState state) {
        if (state.is(BlockTags.LOGS) || state.is(BlockTags.PLANKS) || state.is(BlockTags.WOODEN_DOORS)
                || state.is(BlockTags.WOODEN_TRAPDOORS) || state.is(BlockTags.WOODEN_STAIRS)
                || state.is(BlockTags.WOODEN_SLABS) || state.is(BlockTags.WOODEN_FENCES)
                || state.is(BlockTags.FENCE_GATES) || state.is(BlockTags.MINEABLE_WITH_AXE)) {
            return true;
        }
        SoundType sound = state.getSoundType();
        return sound == SoundType.WOOD || sound == SoundType.CHERRY_WOOD || sound == SoundType.BAMBOO_WOOD
                || sound == SoundType.NETHER_WOOD || sound == SoundType.STEM;
    }

    private static boolean isDirtOrSoil(BlockState state) {
        return state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(BlockTags.MINEABLE_WITH_SHOVEL);
    }

    public static boolean isPorousGrate(BlockState state) {
        if (state == null || state.isAir()) {
            return false;
        }
        return state.is(BlockTags.FENCES) || state.is(BlockTags.FENCE_GATES)
                || state.getBlock() == Blocks.IRON_BARS;
    }

    /**
     * Zero-allocation per-block-state material cache keyed by {@link Block#BLOCK_STATE_REGISTRY} id.
     * Encodes both {@link AcousticMaterial} ordinal and the porous-grate flag in one byte per state.
     * Not thread safe; intended for main client thread or single-threaded GameTests.
     */
    public static final class Cache {
        private static final byte UNINITIALIZED = 0;
        private static final int POROUS_GRATE_BIT = 0x80;
        private static final int ORDINAL_MASK = 0x7F;

        private byte[] stateMaterials;

        public Cache() {
            this.stateMaterials = new byte[Math.max(16, Block.BLOCK_STATE_REGISTRY.size())];
            Arrays.fill(this.stateMaterials, UNINITIALIZED);
        }

        /**
         * Returns the cached acoustic material for the given block state.
         * Allocates nothing after the first lookup of a state (unless the registry grows).
         */
        public AcousticMaterial materialOf(BlockState state) {
            if (state == null || state.isAir()) {
                return AIR_POROUS;
            }
            int encoded = lookupEncoded(state);
            return VALUES[(encoded & ORDINAL_MASK) - 1];
        }

        /**
         * Returns whether the given block state is an acoustically porous grate (fence, fence gate, or iron bars).
         * Allocates nothing after the first lookup of a state.
         */
        public boolean isPorousGrate(BlockState state) {
            if (state == null || state.isAir()) {
                return false;
            }
            return (lookupEncoded(state) & POROUS_GRATE_BIT) != 0;
        }

        /**
         * Clears all cached block-state classifications. Call on tag reload.
         */
        public void clearStateCache() {
            Arrays.fill(stateMaterials, UNINITIALIZED);
        }

        private int lookupEncoded(BlockState state) {
            int stateId = Block.BLOCK_STATE_REGISTRY.getId(state);
            if (stateId < 0) {
                return encode(classify(state), AcousticMaterial.isPorousGrate(state));
            }
            if (stateId < stateMaterials.length) {
                int cached = stateMaterials[stateId] & 0xFF;
                if (cached != UNINITIALIZED) {
                    return cached;
                }
            }
            int encoded = encode(classify(state), AcousticMaterial.isPorousGrate(state));
            if (stateId >= stateMaterials.length) {
                grow(stateId + 1);
            }
            stateMaterials[stateId] = (byte) encoded;
            return encoded;
        }

        private static int encode(AcousticMaterial material, boolean porousGrate) {
            return (material.ordinal() + 1) | (porousGrate ? POROUS_GRATE_BIT : 0);
        }

        private void grow(int minimumLength) {
            int newLength = Math.max(minimumLength, stateMaterials.length * 2);
            byte[] grown = Arrays.copyOf(stateMaterials, newLength);
            Arrays.fill(grown, stateMaterials.length, newLength, UNINITIALIZED);
            stateMaterials = grown;
        }
    }
}
