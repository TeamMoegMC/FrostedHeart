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

/* Copyright (c) 2026 TeamMoeg */
package com.teammoeg.frostedheart.content.climate.thermal.profile.minecraft;

import com.teammoeg.frostedheart.FHMain;
import com.teammoeg.frostedheart.bootstrap.reference.FHTags;
import com.teammoeg.frostedheart.content.climate.block.sensor.TemperatureSensorBlock;
import com.teammoeg.frostedheart.content.climate.block.stove.IronRoomStoveBlock;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EndGatewayBlock;
import net.minecraft.world.level.block.EndPortalBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.block.StructureVoidBlock;
import net.minecraftforge.common.Tags;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Whole-block defaults in J/K and W/K. Solid bases are scaled once when compiling profiles. */
enum GameplayMaterial {
    GENERIC_SOLID(3900, 1),
    MASONRY(5400, 1.4),
    EARTH(6600, 1),
    WOOD(2700, .45),
    METAL(4200, 6),
    GLASS(1500, .7),
    INSULATING_FABRIC(720, .12),
    CROP(720, 2.5, Trait.INHERIT_AIR),
    CAMPFIRE(390, 1.5, Trait.FULL_CONTACT, Trait.NO_STATIC_FIRE),
    IRON_STOVE(METAL.capacityJPerK, CAMPFIRE.airBase, METAL.solidBase, 75, Trait.FULL_CONTACT),
    LAVA(6600, 0, Trait.REFERENCE_ONLY),
    // The frame has a full collision box but leaves its thermal cell entirely open.
    OPEN_FRAME(0, 0, 0, 100),
    NO_BODY(0, 0);

    enum Trait { INHERIT_AIR, FULL_CONTACT, NO_STATIC_FIRE, REFERENCE_ONLY }

    private static final List<Block> LOOSE_FOLIAGE = List.of(
            Blocks.GRASS, Blocks.TALL_GRASS, Blocks.FERN, Blocks.LARGE_FERN, Blocks.DEAD_BUSH, Blocks.VINE,
            Blocks.GLOW_LICHEN, Blocks.HANGING_ROOTS, Blocks.SWEET_BERRY_BUSH, Blocks.COBWEB);

    final double capacityJPerK, airBase, solidBase;
    final int ventilationOverride;
    private final Set<Trait> traits;

    GameplayMaterial(double capacityJPerK, double base, Trait... traits) {
        this(capacityJPerK, base, base, -1, traits);
    }

    GameplayMaterial(double capacityJPerK, double airBase, double solidBase, int ventilationOverride, Trait... traits) {
        this.capacityJPerK = capacityJPerK;
        this.airBase = airBase;
        this.solidBase = solidBase;
        this.ventilationOverride = ventilationOverride;
        this.traits = Set.of(traits);
    }

    boolean has(Trait trait) {
        return traits.contains(trait);
    }

    /** Build once per snapshot. Later groups win, so broad mining tags never mask specific materials. */
    static Map<Block, GameplayMaterial> register(List<Block> blocks) {
        var byBlock = new IdentityHashMap<Block, GameplayMaterial>(blocks.size());
        assign(byBlock, MASONRY, BlockTags.MINEABLE_WITH_PICKAXE, BlockTags.BASE_STONE_OVERWORLD,
                BlockTags.BASE_STONE_NETHER, BlockTags.STONE_BRICKS, BlockTags.TERRACOTTA,
                Tags.Blocks.STONE, Tags.Blocks.COBBLESTONE, Tags.Blocks.ORES, Tags.Blocks.END_STONES,
                Tags.Blocks.NETHERRACK, Tags.Blocks.OBSIDIAN, Tags.Blocks.SANDSTONE);
        assign(byBlock, EARTH, BlockTags.MINEABLE_WITH_SHOVEL, FHTags.Blocks.SOIL.tag,
                BlockTags.DIRT, BlockTags.SAND, Tags.Blocks.GRAVEL);
        assign(byBlock, WOOD, BlockTags.MINEABLE_WITH_AXE, FHTags.Blocks.WOODEN_MACHINES.tag,
                BlockTags.LOGS, BlockTags.PLANKS, BlockTags.WOODEN_DOORS, BlockTags.WOODEN_STAIRS,
                BlockTags.WOODEN_SLABS, BlockTags.WOODEN_FENCES, BlockTags.WOODEN_TRAPDOORS);
        assign(byBlock, METAL, FHTags.Blocks.METAL_MACHINES.tag, BlockTags.ANVIL,
                Tags.Blocks.STORAGE_BLOCKS_IRON, Tags.Blocks.STORAGE_BLOCKS_GOLD,
                Tags.Blocks.STORAGE_BLOCKS_COPPER, Tags.Blocks.STORAGE_BLOCKS_NETHERITE,
                Tags.Blocks.STORAGE_BLOCKS_RAW_IRON, Tags.Blocks.STORAGE_BLOCKS_RAW_GOLD,
                Tags.Blocks.STORAGE_BLOCKS_RAW_COPPER);
        assign(byBlock, GLASS, Tags.Blocks.GLASS, Tags.Blocks.GLASS_PANES);
        // Loose foliage does not hold heat or block air.
        assign(byBlock, NO_BODY, BlockTags.FLOWERS, BlockTags.SAPLINGS, BlockTags.REPLACEABLE);
        for (Block block : LOOSE_FOLIAGE) {
            byBlock.put(block, NO_BODY);
        }
        assign(byBlock, INSULATING_FABRIC, BlockTags.LEAVES, BlockTags.WOOL);
        for (Block block : blocks) {
            if (block instanceof LeavesBlock) byBlock.put(block, INSULATING_FABRIC);
        }
        assign(byBlock, CROP, BlockTags.CROPS);
        byBlock.put(Blocks.SUGAR_CANE, CROP);
        assign(byBlock, EARTH, BlockTags.SNOW, BlockTags.ICE);
        for (Block block : blocks) {
            if (block instanceof LiquidBlock) byBlock.put(block, GENERIC_SOLID);
        }

        // Optional pack assignments take priority over inferred categories.
        override(byBlock, "stone", MASONRY);
        override(byBlock, "earth", EARTH);
        override(byBlock, "wood", WOOD);
        override(byBlock, "metal", METAL);
        override(byBlock, "glass", GLASS);
        override(byBlock, "insulation", INSULATING_FABRIC);
        override(byBlock, "crop", CROP);
        byBlock.put(Blocks.CAMPFIRE, CAMPFIRE);
        byBlock.put(Blocks.SOUL_CAMPFIRE, CAMPFIRE);
        byBlock.put(Blocks.LAVA, LAVA);
        for (Block block : blocks) {
            var fixed = classDefault(block);
            if (fixed != null) byBlock.put(block, fixed);
        }
        return byBlock;
    }

    /** Blocks with their own contact, radiation or energy semantics keep those rules across tag reloads. */
    static GameplayMaterial classDefault(Block block) {
        if (block instanceof TemperatureSensorBlock) return OPEN_FRAME;
        if (block instanceof IronRoomStoveBlock) return IRON_STOVE;
        if (block instanceof BaseFireBlock || block instanceof NetherPortalBlock || block instanceof EndPortalBlock
                || block instanceof EndGatewayBlock || block instanceof StructureVoidBlock || block instanceof LightBlock)
            return NO_BODY;
        return null;
    }

    private static void override(Map<Block, GameplayMaterial> byBlock, String name, GameplayMaterial material) {
        assign(byBlock, material, BlockTags.create(FHMain.rl("thermal/" + name)));
    }

    @SafeVarargs
    private static void assign(Map<Block, GameplayMaterial> byBlock, GameplayMaterial material, TagKey<Block>... tags) {
        for (var tag : tags)
            for (var holder : BuiltInRegistries.BLOCK.getTagOrEmpty(tag))
                byBlock.put(holder.value(), material);
    }
}
