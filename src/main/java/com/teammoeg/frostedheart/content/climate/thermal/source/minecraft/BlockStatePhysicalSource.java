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

package com.teammoeg.frostedheart.content.climate.thermal.source.minecraft;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;

/** Identifies material heat sources whose lifecycle follows the block's burning state. */
public enum BlockStatePhysicalSource {
    CAMPFIRE(MinecraftPhysicalSourceProfile.CAMPFIRE),
    FURNACE(MinecraftPhysicalSourceProfile.FURNACE),
    STEAM_BURNER(MinecraftPhysicalSourceProfile.STEAM_BURNER),
    KILN(MinecraftPhysicalSourceProfile.KILN);

    private static final ResourceLocation BRONZE_BURNER = new ResourceLocation("steampowered", "bronze_burner");
    private static final ResourceLocation CAST_IRON_BURNER = new ResourceLocation("steampowered", "cast_iron_burner");
    private static final ResourceLocation STEEL_BURNER = new ResourceLocation("steampowered", "steel_burner");

    private final MinecraftPhysicalSourceProfile profile;

    BlockStatePhysicalSource(MinecraftPhysicalSourceProfile profile) {
        this.profile = profile;
    }

    /** Returns the source type even if the block is currently unlit. */
    public static BlockStatePhysicalSource forState(BlockState state) {
        if (state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE)) return CAMPFIRE;
        return forMachineState(state);
    }

    /** Matches the Steam Powered and Charcoal Pit registry IDs without loading classes from the addons. */
    public static BlockStatePhysicalSource forMachineState(BlockState state) {
        if (!state.hasProperty(BlockStateProperties.LIT)) return PotteryKiln.is(state) ? KILN : null;
        if (state.is(Blocks.FURNACE)) return FURNACE;
        var holder = state.getBlockHolder();
        return holder.is(BRONZE_BURNER) || holder.is(CAST_IRON_BURNER) || holder.is(STEEL_BURNER)
                ? STEAM_BURNER : null;
    }

    /** Reports machine start, stop or replacement without looking up sources for unrelated state writes. */
    public static boolean machineEmissionChanged(BlockState previous, BlockState next) {
        boolean wasLit = isLit(previous);
        boolean isLit = isLit(next);
        if (!wasLit && !isLit || wasLit == isLit && previous.getBlock() == next.getBlock()) return false;
        BlockStatePhysicalSource before = wasLit ? forMachineState(previous) : null;
        BlockStatePhysicalSource after = isLit ? forMachineState(next) : null;
        return before != after;
    }

    int profileId() {
        return profile.profileId();
    }

    static boolean managesProfile(int id) {
        return id == CAMPFIRE.profileId() || id == FURNACE.profileId()
                || id == STEAM_BURNER.profileId() || id == KILN.profileId();
    }

    /** Reads the shared vanilla lit property, or the pottery kiln's own burning stage. */
    public static boolean isLit(BlockState state) {
        return state.hasProperty(BlockStateProperties.LIT)
                ? state.getValue(BlockStateProperties.LIT) : PotteryKiln.isBurning(state);
    }

    /** The configured campfire shares the identifier of its default profile. */
    public MinecraftPhysicalSourceProfile profile(MinecraftPhysicalSourceProfile configuredCampfire) {
        return this == CAMPFIRE ? configuredCampfire : profile;
    }

    /**
     * Charcoal Pit's pottery kiln has no lit property: its "active" stage burns the straw and logs, then turns
     * "complete". Resolved once from the registry because these checks run on every block write.
     */
    private static final class PotteryKiln {
        private static final Block BLOCK = BuiltInRegistries.BLOCK
                .getOptional(new ResourceLocation("charcoal_pit", "pottery_kiln")).orElse(null);
        private static final Property<?> STAGE =
                BLOCK == null ? null : BLOCK.getStateDefinition().getProperty("kiln_type");
        private static final Object BURNING = STAGE == null ? null : STAGE.getValue("active").orElse(null);

        static boolean is(BlockState state) {
            return BURNING != null && state.getBlock() == BLOCK;
        }

        static boolean isBurning(BlockState state) {
            return is(state) && state.getValue(STAGE) == BURNING;
        }
    }
}
